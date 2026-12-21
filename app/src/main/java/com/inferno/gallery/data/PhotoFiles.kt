package com.inferno.gallery.data

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.MediaStore.Images.Media as Images
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.inferno.gallery.data.db.PhotoFacts
import com.inferno.gallery.data.db.StudioPhoto
import kotlinx.coroutines.*
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

fun PhotoFacts.parameters(): String = listOfNotNull(
    focal.takeIf { it>0 }?.let { "${it.roundToInt()} mm" },
    aperture.takeIf { it>0 }?.let { "f/$it" },
    exposure.takeIf { it>0 }?.let { if(it<0.5) "1/${(1/it).roundToInt()} s" else "$it s" },
    iso.takeIf { it>0 }?.let { "ISO $it" }
).joinToString("  ·  ")

fun PhotoFacts.localDate() = Instant.ofEpochSecond(taken).atZone(ZoneId.systemDefault()).toLocalDate()

private const val importPath = "Pictures/Gallery Imports/"

// Bucket display names are not unique. Limit the preview to direct children of
// the import folder, then check the MediaStore relative path and ID before I/O.
internal fun PhotoFacts.isGalleryImport(): Boolean {
    if (filename.isEmpty() || '/' in filename) return false
    val suffix = "/$importPath$filename"
    if (!path.endsWith(suffix)) return false
    val root = path.removeSuffix(suffix)
    if (root == "/sdcard") return true
    if (root.startsWith("/storage/emulated/")) return root.substringAfterLast('/').toIntOrNull() != null &&
        root.count { it == '/' } == 3
    return root.startsWith("/storage/") && root.count { it == '/' } == 2
}

data class TransferResult(val saved: Int, val skipped: Int, val failed: Int)

/** SAF also works with remote DocumentsProviders. No stored credentials and no remote deletes. */
class PhotoFiles(context: Context) {
    private val context = context.applicationContext
    private val cr = context.contentResolver
    private val supported = setOf("jpg","jpeg","heic","heif","png","webp","nef","dng","arw","cr2","raf","avif","tif","tiff")

    private fun decode(uri: Uri, edge: Int) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr,uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val scale = minOf(1f,edge.toFloat()/maxOf(size.width,size.height))
        decoder.setTargetSize(maxOf(1,(size.width*scale).roundToInt()),maxOf(1,(size.height*scale).roundToInt()))
    }

    private fun render(uri: Uri, edge: Int, nef: Boolean): Bitmap {
        return if (nef) {
            checkNotNull(com.inferno.gallery.data.decoder.RawImageHelper.decodeRawBitmap(context, uri, edge))
        } else decode(uri, edge)
    }

    suspend fun tint(uri: Uri, nef: Boolean = false): Int = withContext(Dispatchers.IO) {
        try {
            val sample = render(uri,12,nef)
            var red=0; var green=0; var blue=0
            val n = sample.width*sample.height
            for(y in 0 until sample.height) for(x in 0 until sample.width) {
                val c=sample.getPixel(x,y)
                red+=Color.red(c); green+=Color.green(c); blue+=Color.blue(c)
            }
            sample.recycle()
            Color.rgb(red/n/3,green/n/3,blue/n/3)
        } catch (_: Exception) { Color.BLACK }
    }

    private fun createLocal(filename: String, path: String, type: String, write: (Uri)->Unit) {
        val values = ContentValues().apply {
            put(Images.DISPLAY_NAME,filename)
            put(Images.MIME_TYPE,type)
            put(Images.RELATIVE_PATH,path)
            put(Images.IS_PENDING,1)
        }
        val dest = checkNotNull(cr.insert(Images.EXTERNAL_CONTENT_URI,values))
        try {
            write(dest)
            check(cr.update(dest,ContentValues().apply { put(Images.IS_PENDING,0) },null,null)>0)
        } catch(e: Throwable) {
            runCatching { cr.delete(dest,null,null) }
            throw e
        }
    }

    /** Render from the oriented source. The export is a new JPEG and contains no source EXIF. */
    fun frame(photo: StudioPhoto, dark: Boolean) {
        val edge = (Runtime.getRuntime().maxMemory() / 1024 / 1024 * 7).toInt().coerceIn(1280, 3600)
        val bitmap = render(Uri.parse(photo.uri), edge, photo.facts.format == "NEF")
        try {
            val pad = (bitmap.width*.045f).roundToInt().coerceAtLeast(1)
            val w=bitmap.width+pad*2
            val h=bitmap.height+pad*4
            val result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(result)
                canvas.drawColor(if(dark) Color.BLACK else Color.WHITE)
                canvas.drawBitmap(bitmap,pad.toFloat(),pad.toFloat(),null)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=if(dark) Color.WHITE else Color.BLACK }
                fun line(text:String, left:Boolean) {
                    paint.typeface=if(left) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    paint.textAlign=if(left) Paint.Align.LEFT else Paint.Align.RIGHT
                    paint.textSize=w*(if(left) .035f else .024f)
                    val width=paint.measureText(text)
                    if(width>0) paint.textSize*=minOf(1f,(if(left) .32f else .55f)*w/width)
                    canvas.drawText(text,if(left) pad.toFloat() else (w-pad).toFloat(),h-1.5f*pad-(paint.descent()+paint.ascent())/2,paint)
                }
                val f=photo.facts
                line(f.model.ifBlank{"Gallery"},true)
                line(f.parameters().ifEmpty { f.localDate().toString() },false)
                createLocal(f.filename.substringBeforeLast('.')+"_Gallery.jpg","Pictures/Gallery/","image/jpeg") { dest ->
                    checkNotNull(cr.openOutputStream(dest)).use { check(result.compress(Bitmap.CompressFormat.JPEG,95,it)) }
                }
            } finally { result.recycle() }
        } finally { bitmap.recycle() }
    }

    private fun digest(uri: Uri, output: OutputStream?=null): ByteArray {
        val hash=MessageDigest.getInstance("SHA-256")
        checkNotNull(cr.openInputStream(uri)).use { input ->
            val buf=ByteArray(128*1024)
            var total=0L
            while(true) {
                val count=input.read(buf)
                if(count<0) break
                output?.write(buf,0,count)
                hash.update(buf,0,count)
                total+=count
            }
            check(total>0)
        }
        return hash.digest()
    }

    private fun copyVerified(source:Uri,dest:Uri) {
        val hash=checkNotNull(cr.openOutputStream(dest,"w")).use { digest(source,it) }
        check(hash.contentEquals(digest(dest)))
    }

    private fun type(name:String):String {
        val ext=name.substringAfterLast('.').lowercase()
        require(ext in supported)
        return if(ext=="nef") "image/x-nikon-nef" else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "image/x-$ext"
    }

    private fun documents(tree:Uri): MutableMap<String,Uri> {
        val files=mutableMapOf<String,Uri>()
        val children=Docs.buildChildDocumentsUriUsingTree(tree,Docs.getTreeDocumentId(tree))
        checkNotNull(cr.query(children,arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_MIME_TYPE),null,null,null)).use { c ->
            while(c.moveToNext()) {
                val n=c.getString(1) ?: continue
                if (c.getString(2)!=Docs.Document.MIME_TYPE_DIR && n.substringAfterLast('.').lowercase() in supported)
                    files[n]=Docs.buildDocumentUriUsingTree(tree,c.getString(0))
            }
        }
        return files
    }

    private fun localImports():MutableMap<String,Uri> {
        val files=mutableMapOf<String,Uri>()
        checkNotNull(cr.query(Images.EXTERNAL_CONTENT_URI,arrayOf(Images._ID,Images.DISPLAY_NAME),
            "${Images.RELATIVE_PATH} = ?",arrayOf(importPath),null)).use { c ->
            while(c.moveToNext()) files[c.getString(1)] = Uri.withAppendedPath(Images.EXTERNAL_CONTENT_URI,c.getLong(0).toString())
        }
        return files
    }

    // Conflicting names are retained under a stable suffix so subsequent syncs are idempotent.
    private fun availableName(files:Map<String,Uri>,source:Uri,raw:String):String? {
        val name=raw.replace('/','_').replace('\\','_').trim()
        require(name.isNotBlank() && !name.startsWith("."))
        val existing=files[name] ?: return name
        val sha=digest(source)
        if(sha.contentEquals(digest(existing))) return null
        val suffix=sha.take(8).joinToString("") { "%02x".format(Locale.ROOT,it) }
        val next=name.substringBeforeLast('.')+"_"+suffix+"."+name.substringAfterLast('.')
        files[next]?.let { check(sha.contentEquals(digest(it))); return null }
        return next
    }

    suspend fun transfer(
        store:PhotographyStore, photos:List<StudioPhoto>, tree:Uri?, imports:List<Uri>,
        sync:Boolean, frameDark:Boolean?, nas: WebDavBackup?=null, progress:suspend (Int,Int)->Unit
    ):TransferResult = withContext(Dispatchers.IO) {
        val remote=if(tree!=null) documents(tree) else mutableMapOf()
        val inbound=if(sync) remote.values.toList() else imports
        val local=if(sync || inbound.isNotEmpty()) localImports() else mutableMapOf()
        var saved=0; var failed=0; var skipped=0
        val total=photos.size+inbound.size
        suspend fun runOne(action:suspend ()->Boolean) {
            ensureActive()
            progress(saved+failed+skipped+1,total)
            try { if(action()) saved++ else skipped++ }
            catch (cancel:CancellationException) { throw cancel }
            catch (_:Exception) { failed++ }
        }
        for(photo in photos) runOne {
            if (sync) {
                check(photo.facts.isGalleryImport())
                check(local[photo.facts.filename]?.lastPathSegment?.toLongOrNull() == photo.facts.mediaId)
            }
            check(store.visible(photo))
            if(nas!=null) {
                if (!nas.send(cr,photo)) return@runOne false
            } else if(frameDark!=null) {
                frame(photo,frameDark)
            } else {
                val parent=Docs.buildDocumentUriUsingTree(checkNotNull(tree),Docs.getTreeDocumentId(tree))
                val source=Uri.parse(photo.uri)
                val name=availableName(remote,source,photo.facts.filename) ?: return@runOne false
                val dest=checkNotNull(Docs.createDocument(cr,parent,type(name),name))
                check(dest !in remote.values && dest!=source)
                copyVerified(source,dest)
                remote[name]=dest
            }
            true
        }
        for(source in inbound) runOne {
            val raw=checkNotNull(cr.query(source,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)).use {
                check(it.moveToFirst());it.getString(0)
            }
            val name=availableName(local,source,raw) ?: return@runOne false
            createLocal(name,importPath,type(name)) { dest ->
                copyVerified(source,dest)
                local[name]=dest
            }
            true
        }
        TransferResult(saved,skipped,failed)
    }
}
