package com.inferno.gallery.data

import com.inferno.gallery.data.db.PhotoFacts
import com.inferno.gallery.data.db.ReviewEntry
import com.inferno.gallery.data.db.StudioPhoto
import java.util.Locale
import kotlin.math.abs

/** Match a queued file, even across rating edits, but never a reused MediaStore ID. */
internal data class ShotKey(
    val id: Long, val path: String, val filename: String, val modified: Long, val bytes: Long, val uri: String
)
internal fun StudioPhoto.key() = ShotKey(facts.mediaId, facts.path, facts.filename, facts.modified, facts.bytes, uri)

/** Built away from the main thread. Only visible media can enter any derived list. */
internal class StudioCatalog(rows: List<StudioPhoto>, edits: List<ReviewEntry>) {
    val photos: List<StudioPhoto>
    val byId: Map<Long, StudioPhoto>
    val paired: Map<String, List<StudioPhoto>>
    val pending: Set<Long>
    val imports: List<StudioPhoto>
    val hasZ30: Boolean

    init {
        val markers = edits.associateBy { it.mediaId }
        photos = rows.map { shot ->
            val f = shot.facts
            val entry = markers[f.mediaId]
            val stars = entry?.rating ?: 0
            val stage = entry?.stage.orEmpty()
            val source = PhotoSource.catalogSource(f.source, f.model, shot.folder)
            if (stars == f.rating && stage == f.stage && source == f.source) shot
            else shot.copy(facts = f.copy(rating = stars, stage = stage, source = source))
        }
        byId = photos.associateBy { it.facts.mediaId }
        paired = photos.asSequence().filter { it.facts.pairKey.isNotEmpty() }.groupBy { it.facts.pairKey }
        hasZ30 = photos.any { it.facts.source == PhotoSource.Z30 }
        imports = photos.filter { it.facts.isGalleryImport() }
        pending = photos.asSequence().map { it.facts }.filter { f ->
            f.source == PhotoSource.Z30 && f.format == "JPEG" && f.stage != "reject" &&
                f.rating > 0 && f.pixels in 1L..2500000L &&
                paired[f.pairKey].orEmpty().none { it.facts.format == "NEF" || it.facts.pixels > 2500000L }
        }.map { it.mediaId }.toSet()
    }

    fun queue(keys: Set<ShotKey>): List<StudioPhoto> = keys.mapNotNull { key ->
        byId[key.id]?.takeIf { it.key() == key }
    }

    companion object { val Empty = StudioCatalog(emptyList(), emptyList()) }
}

internal enum class ReviewFilter {
    ALL, UNREVIEWED, PICKS, EDIT, DONE, REJECTED, PHONE, NIKON, PENDING;

    fun accepts(f: PhotoFacts, pending: Set<Long>) = when (this) {
        ALL -> true
        UNREVIEWED -> f.rating == 0 && f.stage.isEmpty()
        PICKS -> f.rating > 0 && f.stage != "reject"
        EDIT -> f.stage == "edit"
        DONE -> f.stage == "done"
        REJECTED -> f.stage == "reject"
        PHONE -> f.source == PhotoSource.PHONE
        NIKON -> f.source == PhotoSource.Z30
        PENDING -> f.mediaId in pending
    }
}

/** Parse each term once per input change, including common EXIF shutter fractions. */
internal class PhotoSearch(raw: String) {
    private val tests = mutableListOf<(PhotoFacts) -> Boolean>()
    private val words = mutableListOf<String>()

    init {
        for (term in raw.trim().lowercase(Locale.ROOT).split(spaces).filter { it.isNotBlank() }) {
            val star = stars.matchEntire(term)
            val m = parameter.matchEntire(term)
            if (star != null) {
                val minimum = star.groupValues[1].toInt()
                val above = star.groupValues[2].isNotEmpty()
                tests.add { if (above) it.rating >= minimum else it.rating == minimum }
                continue
            }
            if (m == null || (m.groupValues[1].isEmpty() && m.groupValues[4].isEmpty() && m.groupValues[5].isEmpty())) {
                words.add(term)
                continue
            }
            val (prefix, op, amount, denominator, unit) = m.destructured
            val target = amount.toDouble() / (denominator.toDoubleOrNull() ?: 1.0)
            val get: (PhotoFacts) -> Double = when {
                prefix == "iso" -> { f -> f.iso.toDouble() }
                prefix == "f" || prefix == "f/" || prefix == "光圈" -> { f -> f.aperture }
                prefix == "快门" || unit == "秒" || unit == "s" || denominator.isNotEmpty() -> { f -> f.exposure }
                else -> { f -> f.focal }
            }
            tests.add { f ->
                val x = get(f)
                target.isFinite() && x > 0 && when (op) {
                    ">=", "≥" -> x >= target
                    "<=", "≤" -> x <= target
                    ">" -> x > target
                    "<" -> x < target
                    else -> abs(x - target) <= maxOf(0.0000001, target * 0.00001)
                }
            }
        }
    }

    fun matches(shot: StudioPhoto): Boolean {
        val f = shot.facts
        if (!tests.all { it(f) }) return false
        if (words.isEmpty()) return true
        val corpus = buildString {
            append(f.filename); append('|'); append(f.model); append('|'); append(f.lens)
            append('|'); append(f.format); append('|'); append(shot.folder); append('|'); append(f.stage)
            if (f.source == PhotoSource.Z30) append("|尼康|Z30|Nikon")
            if (f.source == PhotoSource.PHONE) append("|手机拍摄")
            if (f.format == "NEF") append("|raw|原片")
            if (f.rating > 0 && f.stage != "reject") append("|精选")
        }.lowercase(Locale.ROOT).replace(" ", "")
        return words.all { it in corpus }
    }

    private companion object {
        val parameter = Regex("""(iso|f/|f|焦距|光圈|快门)?(>=|<=|>|<|=|≥|≤)?(\d+(?:\.\d+)?)(?:/(\d+(?:\.\d+)?))?(mm|秒|s)?""")
        val stars = Regex("""([0-5])(?:星|★)(以上|\+)?""")
        val spaces = Regex("""\s+""")
    }
}
