package com.inferno.gallery.data

import android.content.ContentResolver
import android.net.Uri
import com.inferno.gallery.data.db.StudioPhoto
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.BufferedSink
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A one-shot backup to an existing folder. No credentials or file lists are persisted. */
class WebDavBackup(address:String, user:String, password:String) {
    private val folder = address.trim().trimEnd('/').plus("/").toHttpUrl().also {
        require(it.isHttps && it.username.isBlank() && it.password.isBlank() && it.query==null && it.fragment==null)
    }
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(15,TimeUnit.SECONDS).readTimeout(60,TimeUnit.SECONDS).writeTimeout(60,TimeUnit.SECONDS)
        .build()
    private val auth = Credentials.basic(user,password, Charsets.UTF_8)

    private fun hash(input:InputStream):ByteArray = input.use {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65536)
        while(true) {
            val count=it.read(buf)
            if(count<0) break
            md.update(buf,0,count)
        }
        md.digest()
    }

    suspend fun send(cr:ContentResolver, photo:StudioPhoto):Boolean {
        val job = currentCoroutineContext()
        val uri = Uri.parse(photo.uri)
        fun read() = checkNotNull(cr.openInputStream(uri))
        val sha = hash(read())
        val suffix = sha.take(12).joinToString("") { "%02x".format(Locale.ROOT,it) }
        val file = photo.facts.filename.replace('/','_').replace('\\','_')
        val name = file.substringBeforeLast('.').take(60)+"_"+suffix+"."+file.substringAfterLast('.')
        val address = folder.newBuilder().addPathSegment(name).build()
        fun request() = Request.Builder().url(address).header("Authorization",auth)
        val mime = cr.getType(uri)?.toMediaTypeOrNull()
        val upload = object: RequestBody() {
            override fun contentType()=mime
            override fun contentLength()=photo.facts.bytes.takeIf { it>0 } ?: -1L
            override fun writeTo(sink: BufferedSink) {
                read().use {
                    val bytes=ByteArray(65536)
                    while(true) {
                        job.ensureActive()
                        val count=it.read(bytes)
                        if(count<0) break
                        sink.write(bytes,0,count)
                    }
                }
            }
        }
        job.ensureActive()
        val created = client.newCall(request().header("If-None-Match","*").put(upload).build()).execute().use {
            check(it.isSuccessful || it.code==412)
            it.isSuccessful
        }
        job.ensureActive()
        // Also check the bytes when a server reports that a copy already exists.
        client.newCall(request().get().build()).execute().use {
            check(it.isSuccessful && sha.contentEquals(hash(checkNotNull(it.body).byteStream())))
        }
        return created
    }
}
