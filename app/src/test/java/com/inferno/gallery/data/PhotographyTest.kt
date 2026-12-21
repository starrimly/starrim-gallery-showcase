package com.inferno.gallery.data

import com.inferno.gallery.data.ai.DocumentClassifier
import com.inferno.gallery.data.db.PhotoFacts
import com.inferno.gallery.data.db.ReviewEntry
import com.inferno.gallery.data.db.StudioPhoto
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class PhotographyTest {
    private val shot = StudioPhoto(
        PhotoFacts(23,"DSC_1.NEF","/DCIM/DSC_1.NEF",20600000,111,23000000,PhotoSource.Z30,
            "NIKON Z 30","NIKKOR Z DX 16-50mm",35.0,4.0,0.004,1600,12,"","NEF",5),
        "content://media/external/images/media/23","Nikon")

    @Test fun shutterFractionSearchIsPreciseAtFastSpeeds() {
        assertTrue(shot.matchesPhotoQuery("1/250s 4星以上"))
        assertTrue(shot.matchesPhotoQuery("快门1/250 5★+ ISO≥1600"))
        assertTrue(shot.matchesPhotoQuery("f/4 35mm 1/250"))
        assertFalse(shot.matchesPhotoQuery("1/300s"))
        assertFalse(shot.matchesPhotoQuery("1/0s"))
        assertFalse(shot.matchesPhotoQuery("4星"))
        assertFalse(shot.matchesPhotoQuery("4星以上 ISO>1600"))
    }

    @Test fun unreviewedQueueSupportsUndoAndSkipsRejectedPhotos() {
        val base = shot.copy(facts = shot.facts.copy(rating=0))
        fun catalog(vararg edits: ReviewEntry) = StudioCatalog(listOf(base), edits.toList())
        fun accepts(catalog: StudioCatalog) = ReviewFilter.UNREVIEWED.accepts(catalog.photos.single().facts, catalog.pending)
        assertTrue(accepts(catalog()))
        assertFalse(accepts(catalog(ReviewEntry(23, 2, ""))))
        assertFalse(accepts(catalog(ReviewEntry(23, 0, "reject"))))
        assertFalse(accepts(catalog(ReviewEntry(23, 0, "edit"))))
        val restored = StudioCatalog(listOf(shot), emptyList())
        assertTrue(accepts(restored))
        assertEquals(0, restored.byId.getValue(23).facts.rating)
    }

    @Test fun queueRejectsReusedIdsOrChangedFilesButAcceptsNewStars() {
        val keys = setOf(shot.key())
        fun queue(photo: StudioPhoto) = StudioCatalog(listOf(photo), listOf(ReviewEntry(23, 2, "done"))).queue(keys)
        assertEquals(2, queue(shot).single().facts.rating)
        assertTrue(queue(shot.copy(facts = shot.facts.copy(modified=777))).isEmpty())
        assertTrue(queue(shot.copy(facts = shot.facts.copy(bytes=1))).isEmpty())
        assertTrue(queue(shot.copy(facts = shot.facts.copy(path="/other/DSC_1.NEF"))).isEmpty())
        assertTrue(queue(shot.copy(uri="content://media/other/23")).isEmpty())
        assertTrue(StudioCatalog.Empty.queue(keys).isEmpty())
    }

    @Test fun previewQueueDropsPairedOrRejectedAndHidesEmptyNikon() {
        val preview = shot.copy(facts=shot.facts.copy(mediaId=24, pairKey="pair", pixels=2000000, format="JPEG"))
        val original = shot.copy(facts=shot.facts.copy(pairKey="pair"))
        val pick = listOf(ReviewEntry(24, 1, ""))
        assertTrue(StudioCatalog(listOf(preview),pick).hasZ30)
        assertEquals(setOf(24L), StudioCatalog(listOf(preview),pick).pending)
        assertTrue(StudioCatalog(listOf(preview,original),pick).pending.isEmpty())
        assertTrue(StudioCatalog(listOf(preview),listOf(ReviewEntry(24,1,"reject"))).pending.isEmpty())
        assertFalse(StudioCatalog.Empty.hasZ30)
    }

    @Test fun largeCatalogKeepsOrderingAndSearchCounts() {
        val rows = List(24208) { i ->
            shot.copy(facts=shot.facts.copy(mediaId=i.toLong(), rating=0,
                iso=if (i%2==0) 1600 else 100))
        }
        val reviews = (0 until 24208 step 4).map { ReviewEntry(it.toLong(),4,"") }
        val data = StudioCatalog(rows, reviews)
        assertEquals(24208,data.byId.size)
        val search = PhotoSearch("Z30 35mm 1/250s 4星以上 ISO>=1600")
        assertEquals(6052, data.photos.count { search.matches(it) })
        assertEquals(18156, data.photos.count { ReviewFilter.UNREVIEWED.accepts(it.facts,data.pending) })
        assertEquals(24207L,data.photos.last().facts.mediaId)
    }

    @Test fun homeChoiceKeepsAllAndFallsBackOnlyForUnavailableCameras() {
        assertEquals(PhotoSource.PHONE, PhotoSource.homeChoice(PhotoSource.PHONE, true))
        assertEquals(PhotoSource.ALL, PhotoSource.homeChoice(PhotoSource.ALL, false))
        assertEquals(PhotoSource.ALL, PhotoSource.homeChoice(PhotoSource.ALL, true))
        assertEquals(PhotoSource.PHONE, PhotoSource.homeChoice(PhotoSource.Z30, false))
        assertEquals(PhotoSource.Z30, PhotoSource.homeChoice(PhotoSource.Z30, true))
        assertEquals(PhotoSource.PHONE, PhotoSource.homeChoice(999, true))
    }

    @Test fun cameraRequiresKnownModelForNikon() {
        assertEquals(2, PhotoSource.classify("NIKON Z 30","NIKON CORPORATION","Downloads"))
        assertEquals(2, PhotoSource.classify("Z30","Nikon","Camera"))
        assertEquals(3, PhotoSource.classify("","", "SnapBridge"))
        assertEquals(3, PhotoSource.classify("NIKON Z 50","","Camera"))
        assertEquals(1, PhotoSource.classify("Pixel","","Camera"))
        assertEquals(3, PhotoSource.classify("Pixel","","Screenshots"))
    }

    @Test fun cameraRollIncludesMigratedPhonesBeforeAndAfterIdentification() {
        for (folder in listOf("Camera", "100MEDIA")) {
            for (model in listOf("PKT110", "OPPO Find X8s", "iPhone 12", "Pixel 6", "SM-G9910")) {
                assertEquals(PhotoSource.PHONE, PhotoSource.classify(model, "", folder))
                assertEquals(PhotoSource.PHONE, PhotoSource.catalogSource(PhotoSource.OTHER, model, folder))
                assertEquals(PhotoSource.OTHER, PhotoSource.classify(model, "", "Downloads"))
            }
        }
        assertEquals(PhotoSource.PHONE, PhotoSource.classify("", "", "Camera"))
        assertEquals(PhotoSource.OTHER, PhotoSource.catalogSource(PhotoSource.OTHER, "NIKON Z 50", "Camera"))
        assertEquals(PhotoSource.OTHER, PhotoSource.catalogSource(PhotoSource.OTHER, "Canon EOS R6", "Camera"))
        assertEquals(PhotoSource.Z30, PhotoSource.catalogSource(PhotoSource.Z30, "Z30", "Camera"))
    }

    @Test fun legacyCameraIndexKeepsReviewsWhenRestoringOldPhones() {
        val old = shot.copy(folder = "Camera", facts = shot.facts.copy(
            source = PhotoSource.OTHER, model = "iPhone 12", format = "JPEG",
            filename = "IMG_1001.JPG", path = "/storage/emulated/0/DCIM/Camera/IMG_1001.JPG"
        ))
        val catalog = StudioCatalog(listOf(old), listOf(ReviewEntry(old.facts.mediaId, 4, "edit")))
        val restored = catalog.photos.single()
        assertTrue(ReviewFilter.PHONE.accepts(restored.facts, catalog.pending))
        assertTrue(restored.matchesPhotoQuery("手机拍摄"))
        assertEquals(4, restored.facts.rating)
        assertEquals("edit", restored.facts.stage)
        assertEquals(old.key(), restored.key())
    }

    @Test fun syncOnlyUsesDirectChildrenOfTheDedicatedFolder() {
        fun included(folder: String) = shot.facts.copy(path = "$folder/DSC_1.NEF").isGalleryImport()
        assertTrue(included("/storage/emulated/0/Pictures/Gallery Imports"))
        assertTrue(included("/storage/1234-4321/Pictures/Gallery Imports"))
        assertFalse(included("/storage/emulated/0/Download/Gallery Imports"))
        assertFalse(included("/storage/emulated/0/Download/Pictures/Gallery Imports"))
        assertFalse(included("/storage/emulated/0/Pictures/Gallery Imports/Private"))
        assertFalse(included(""))
    }

    @Test fun sameBaseNeedsSameFolderAndCaptureTime() {
        fun key(dir:String, ext:String, stamp:String) =
            PhotoSource.pairKey("/$dir/DSC_1.$ext","DSC_1.$ext",2,stamp)
        assertEquals(key("a","jpg","12"),key("a","NEF","12"))
        assertNotEquals(key("b","jpg","12"),key("a","NEF","12"))
        assertNotEquals(key("a","jpg","13"),key("a","NEF","12"))
        assertEquals("",key("a","NEF",""))
    }

    @Test fun cameraScopeOnlyAffectsHome() {
        fun sql(album:String?,source:Int) = MediaQueryBuilder.buildMediaConditions(album,source).conditions.joinToString(" ")
        assertTrue(sql(null,1).contains("cm.isVideo=0"))
        assertTrue(sql(null,1).contains("/dcim/camera/"))
        assertFalse(sql(null,1).contains("'%/dcim/%'"))
        assertTrue(sql(null,2).contains("p.source=2"))
        assertFalse(sql(null,0).contains("photo_facts"))
        assertFalse(sql("Downloads",1).contains("photo_facts"))
        for(i in 0..2) assertTrue(sql(null,i).contains("vault_media"))
    }

    @Test fun combinationsMatchOnExifNotLensName() {
        assertTrue(shot.matchesPhotoQuery("Z30 35mm ISO>=1600 f/4"))
        assertTrue(shot.matchesPhotoQuery("尼康 RAW 5星"))
        assertFalse(shot.matchesPhotoQuery("50mm"))
        assertFalse(shot.matchesPhotoQuery("ISO>1600"))
        assertFalse(shot.matchesPhotoQuery("手机"))
    }

    @Test fun chineseQueryPeriodsRespectCalendarBoundaries() {
        fun parse(q:String) = ChinesePhotoQuery.condition(q,LocalDate.of(2026,1,1),ZoneOffset.UTC)
        val previousMonth = parse("上个月的截图")!!
        assertTrue(previousMonth.contains("screenshot"))
        assertTrue(previousMonth.contains("1764547200"))
        assertTrue(previousMonth.contains("1767225600"))
        assertTrue(parse("昨天的Z30照片")!!.contains("p.source=2"))
        assertNull(parse("人像"))
        assertNull(parse("昨天' OR 1=1"))
    }

    @Test fun cjkCategoriesDoNotRequireLatinWords() {
        assertTrue(BucketNames.DOC_PAYMENTS in DocumentClassifier.classify("支付成功",null,null))
        assertTrue(BucketNames.DOC_EVENTS in DocumentClassifier.classify("检票口",null,null))
        assertTrue(BucketNames.DOC_RECEIPTS in DocumentClassifier.classify("电子发票",null,null))
    }
}
