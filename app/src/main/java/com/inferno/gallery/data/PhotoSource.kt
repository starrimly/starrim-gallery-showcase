package com.inferno.gallery.data

import com.inferno.gallery.data.db.StudioPhoto
import java.util.Locale

object PhotoSource {
    const val ALL = 0
    const val PHONE = 1
    const val Z30 = 2
    const val OTHER = 3

    fun homeChoice(preferred: Int, hasNikon: Boolean): Int = when {
        preferred == ALL -> ALL
        preferred == Z30 && hasNikon -> Z30
        else -> PHONE
    }

    // Same validity check as the scanner. A reused MediaStore ID must never inherit a camera.
    const val valid = "p.mediaId=cm.id AND p.modified=cm.dateModified AND p.bytes=cm.size AND p.filename=cm.name AND p.path=cm.filePath"

    // Older indexes put *every* model different from Build.MODEL in OTHER. A phone
    // upgrade must not remove the old camera roll once background indexing finishes.
    // Only exclude identifiable standalone cameras, never use a phone-model allowlist.
    private val standaloneModels = listOf("NIKON", "Canon EOS", "Canon PowerShot", "ILCE-", "ILME-", "DSC-", "FUJIFILM X-")
    private val standaloneModelSql = standaloneModels.joinToString(" OR ") { "p.model LIKE '$it%'" }
    val phoneCondition = """(cm.isVideo=0 AND cm.bucketName COLLATE NOCASE IN ('camera','100media') AND (
        lower(cm.filePath) LIKE '%/dcim/camera/%' OR lower(cm.filePath) LIKE '%/dcim/100media/%'
        OR (cm.filePath='' AND lower(cm.bucketName) IN ('camera','100media')))
        AND cm.name NOT LIKE 'Screenshot%' AND cm.name NOT LIKE 'Screen_record%'
        AND cm.name NOT LIKE '截屏%' AND cm.name NOT LIKE '截图%'
        AND cm.name NOT LIKE '%.nef'
        AND NOT EXISTS(SELECT 1 FROM photo_facts p WHERE $valid AND
          (p.source=2 OR (p.source=3 AND (p.model='' OR $standaloneModelSql)))))"""

    val nikonCondition = """(cm.isVideo=0 AND EXISTS(
        SELECT 1 FROM photo_facts p WHERE $valid AND p.source=2
        AND (p.format<>'NEF' OR p.pairKey='' OR NOT EXISTS(
          SELECT 1 FROM photo_facts j JOIN core_media c ON c.id=j.mediaId
          WHERE j.pairKey=p.pairKey AND j.format='JPEG' AND j.source=2 AND c.bucketName=cm.bucketName
            AND c.name=j.filename AND c.filePath=j.path AND c.dateModified=j.modified AND c.size=j.bytes
            AND c.uriString NOT IN (SELECT originalUri FROM vault_media)
            AND c.filePath NOT IN (SELECT originalPath FROM vault_media)
        ))))"""

    private fun cameraFolder(folder: String) =
        folder.equals("Camera", true) || folder.equals("100MEDIA", true)

    private fun standalone(model: String) = standaloneModels.any { model.startsWith(it, true) }

    fun classify(model: String, make: String, bucket: String): Int {
        val normalized = model.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        if (normalized == "NIKONZ30" || (normalized == "Z30" && make.contains("nikon",true))) return Z30
        if (!cameraFolder(bucket) || make.contains("nikon",true) || standalone(model)) return OTHER
        return PHONE
    }

    // Reinterpret old rows in the review UI without rescanning files or rewriting ratings.
    fun catalogSource(source: Int, model: String, folder: String): Int =
        if (source == OTHER && cameraFolder(folder) && model.isNotBlank() && !standalone(model)) PHONE else source

    fun pairKey(path: String, name: String, source: Int, original: String): String {
        if (source != Z30 || path.isBlank() || original.isBlank()) return ""
        return path.substringBeforeLast('/') + "/" + name.substringBeforeLast('.').uppercase(Locale.ROOT) + "|" + original
    }
}

fun StudioPhoto.matchesPhotoQuery(raw: String): Boolean = PhotoSearch(raw).matches(this)
