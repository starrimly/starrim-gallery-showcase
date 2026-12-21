package com.inferno.gallery.data

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.sqlite.db.SimpleSQLiteQuery
import com.inferno.gallery.data.db.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.PriorityQueue

@OptIn(ExperimentalCoroutinesApi::class)
class PhotographyStore(
    private val context: Context,
    private val db: GalleryDatabase,
    settings: SettingsRepository,
    scope: CoroutineScope
) {
    private val dao = db.photography()
    private val rules = combine(settings.excludedFoldersFlow, settings.excludedPathRulesFlow) { hidden, paths ->
        MediaQueryBuilder.buildMediaConditions(null, 0, excluded = hidden, excludedPaths = paths)
    }.distinctUntilChanged()

    private fun MediaQueryBuilder.QueryConditions.sql(fields: String, tail: String = "", join: String = "") =
        SimpleSQLiteQuery("SELECT $fields FROM core_media cm $join " + MediaQueryBuilder.buildWhereClause(this) +
            " AND cm.isVideo=0 $tail", args.toTypedArray())

    private val factsJoin = "JOIN photo_facts p ON ${PhotoSource.valid}"
    private val catalogRevision = MutableStateFlow(0L)
    private val sourceRevision = MutableStateFlow(0L)
    val sourceChanges = sourceRevision.asStateFlow()
    val hasNikon = rules.flatMapLatest { rule ->
        val query = rule.sql("1", "AND p.source=2 LIMIT 1", factsJoin)
        dao.observeExists(SimpleSQLiteQuery("SELECT EXISTS(${query.sql})", rule.args.toTypedArray()))
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val records = combine(rules, catalogRevision) { rule, _ -> rule }.flatMapLatest { rule ->
        dao.observeShots(rule.sql("p.*, cm.uriString AS uri, cm.bucketName AS folder",
            "ORDER BY p.taken DESC, cm.id DESC", factsJoin))
    }
    internal val catalog = combine(records, dao.observeReviews().distinctUntilChanged()) { rows, reviews ->
        StudioCatalog(rows, reviews)
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(1500, 0), StudioCatalog.Empty)

    val indexing = MutableStateFlow(false)
    val scanned = MutableStateFlow(0)
    val paused = MutableStateFlow(false)
    private val exifDate = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)

    init {
        scope.launch(Dispatchers.IO) {
            dao.clean()
            rules.collectLatest { rule ->
                val missing = "AND NOT EXISTS(SELECT 1 FROM photo_facts p WHERE ${PhotoSource.valid})"
                val query = rule.sql("1", "$missing LIMIT 1")
                // Watch media changes, not our own writes. Conflate imports during a scan into one follow-up pass.
                dao.observePending(SimpleSQLiteQuery("SELECT EXISTS(${query.sql})", rule.args.toTypedArray()))
                    .conflate().collect { pending ->
                        if (pending) scan(rule, missing)
                    }
            }
        }
    }

    private suspend fun scan(rule: MediaQueryBuilder.QueryConditions, missing: String) {
        var before: Long? = null
        var dirty = false
        var affectsSource = false
        var previousPublish = 0L
        fun publish() {
            if (dirty) catalogRevision.value++
            if (affectsSource) sourceRevision.value++
            dirty = false
            affectsSource = false
            previousPublish = android.os.SystemClock.elapsedRealtime()
        }
        scanned.value = 0
        indexing.value = true
        try {
            while (currentCoroutineContext().isActive) {
                if (paused.value) {
                    publish()
                    paused.first { !it }
                }
                val boundary = before?.let { "AND cm.id < $it" }.orEmpty()
                // id is the INTEGER PRIMARY KEY. A secondary isVideo/bucketName scan otherwise
                // sorts the remaining library again for every page. Keep the lookup on p indexed.
                val items = db.mediaDao().getMediaEntitiesRaw(
                    rule.sql("cm.*", "$boundary $missing ORDER BY cm.id DESC LIMIT 128", "NOT INDEXED"))
                if (items.isEmpty()) break
                val old = dao.existing(items.map { it.id }).associateBy { it.mediaId }
                val batch = items.map { item ->
                    currentCoroutineContext().ensureActive()
                    read(item, old[item.id]?.takeIf { it.filename == item.name && it.path == item.filePath })
                }
                dao.save(batch)
                before = items.last().id
                scanned.value += items.size
                dirty = true
                // Ordinary camera images already match the provisional home query.
                affectsSource = affectsSource || batch.indices.any { i ->
                    val folder = items[i].bucketName
                    val source = batch[i].source
                    source == PhotoSource.Z30 || (source != PhotoSource.PHONE &&
                        (folder.equals("Camera", true) || folder.equals("100MEDIA", true)))
                }
                if (android.os.SystemClock.elapsedRealtime() - previousPublish >= 1800L) publish()
                delay(100)
            }
        } finally {
            publish()
            indexing.value = false
            paused.value = false
        }
    }

    private fun read(item: CoreMediaEntity, prior: PhotoFacts?): PhotoFacts {
        val exif = try {
            context.contentResolver.openFileDescriptor(Uri.parse(item.uriString),"r")?.use { ExifInterface(it.fileDescriptor) }
        } catch (_: Exception) { null }
        fun attr(key: String) = exif?.getAttribute(key)?.trim().orEmpty()
        fun number(key: String) = exif?.getAttributeDouble(key,0.0)?.takeIf { it.isFinite() && it > 0 } ?: 0.0
        val capture = if (item.name.endsWith(".nef", true)) {
            com.inferno.gallery.data.decoder.RawImageHelper.nefCapture(context, Uri.parse(item.uriString))
        } else null
        val model = attr(ExifInterface.TAG_MODEL).ifBlank { capture?.model.orEmpty() }
        val source = PhotoSource.classify(model, attr(ExifInterface.TAG_MAKE), item.bucketName)
        val stamp = attr(ExifInterface.TAG_DATETIME_ORIGINAL).ifBlank { capture?.taken.orEmpty() }
        val time = runCatching { LocalDateTime.parse(stamp,exifDate).atZone(ZoneId.systemDefault()).toEpochSecond() }
            .getOrDefault(if (item.dateAdded>100000000000L) item.dateAdded/1000 else item.dateAdded)
        val ext = item.name.substringAfterLast('.', "").uppercase(Locale.ROOT)
        val format = when {
            ext in setOf("JPEG","JPG") || item.mimeType == "image/jpeg" && ext!="NEF" -> "JPEG"
            else -> ext
        }
        val pixels = (number(ExifInterface.TAG_IMAGE_WIDTH) * number(ExifInterface.TAG_IMAGE_LENGTH)).toLong()
        return PhotoFacts(item.id,item.name,item.filePath,pixels,item.dateModified,item.size,source,model,attr(ExifInterface.TAG_LENS_MODEL),
            number(ExifInterface.TAG_FOCAL_LENGTH),number(ExifInterface.TAG_F_NUMBER),number(ExifInterface.TAG_EXPOSURE_TIME),
            exif?.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,0) ?: 0, time,
            PhotoSource.pairKey(item.filePath,item.name,source,stamp),format,prior?.rating ?: 0,prior?.stage.orEmpty())
    }

    suspend fun rate(photo: StudioPhoto, stars: Int, stage: String): Boolean {
        val f = photo.facts
        return dao.rate(f.mediaId, f.filename, f.path, f.modified, f.bytes, stars.coerceIn(0,5), stage) == 1
    }

    suspend fun visible(photo: StudioPhoto): Boolean = withContext(Dispatchers.IO) {
        val f = photo.facts
        db.mediaDao().getIntRaw(rules.first().sql("COUNT(*)", "AND cm.id=${f.mediaId} AND cm.size=${f.bytes} AND cm.dateModified=${f.modified}",factsJoin)) == 1 &&
            db.mediaDao().getMediaById(f.mediaId)?.let {
                it.uriString == photo.uri && it.filePath == f.path && it.name == f.filename
            } == true
    }

    // Rank only visible, up-to-date embeddings. Stream the cursor to avoid loading an entire vector library.
    suspend fun similar(photo: StudioPhoto): List<Long> = withContext(Dispatchers.IO) {
        val f = photo.facts
        val vector = db.embeddingDao().getEmbedding(f.mediaId)?.takeIf { it.dateModified==f.modified && it.size==f.bytes }?.embedding
            ?: return@withContext emptyList()
        val converter = EmbeddingConverter()
        val best = PriorityQueue<Pair<Long,Double>>(compareBy { it.second })
        val query = rules.first().sql("cm.id, e.embedding", "AND cm.id<>${f.mediaId}",
            "JOIN media_embeddings e ON e.mediaId=cm.id AND e.size=cm.size AND e.dateModified=cm.dateModified")
        db.openHelper.readableDatabase.query(query).use { c ->
            while (c.moveToNext()) {
                ensureActive()
                val other = converter.toFloatArray(c.getBlob(1)) ?: continue
                if (other.size!=vector.size) continue
                var score = 0.0
                for(i in vector.indices) score+=vector[i]*other[i]
                best.add(c.getLong(0) to score)
                if (best.size>36) best.poll()
            }
        }
        best.sortedByDescending { it.second }.map { it.first }
    }
}
