package com.inferno.gallery.data.db

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "photo_facts", indices = [Index("source"), Index("pairKey")])
data class PhotoFacts(
    @PrimaryKey val mediaId: Long,
    val filename: String,
    val path: String,
    val pixels: Long,
    val modified: Long,
    val bytes: Long,
    val source: Int,
    val model: String,
    val lens: String,
    val focal: Double,
    val aperture: Double,
    val exposure: Double,
    val iso: Int,
    val taken: Long,
    val pairKey: String,
    val format: String,
    val rating: Int = 0,
    val stage: String = ""
)

data class StudioPhoto(
    @Embedded val facts: PhotoFacts,
    val uri: String,
    val folder: String
)

data class ReviewEntry(val mediaId: Long, val rating: Int, val stage: String)

@Dao
interface PhotographyDao {
    @Upsert suspend fun save(records: List<PhotoFacts>)

    @Query("SELECT * FROM photo_facts WHERE mediaId IN (:ids)")
    suspend fun existing(ids: List<Long>): List<PhotoFacts>

    @Query("""UPDATE photo_facts SET rating=:stars, stage=:stage
        WHERE mediaId=:id AND filename=:name AND path=:path AND modified=:modified AND bytes=:bytes
          AND EXISTS(SELECT 1 FROM core_media c WHERE c.id=:id AND c.filePath=:path
            AND c.name=:name AND c.dateModified=:modified AND c.size=:bytes AND c.bucketName!='Trash')""")
    suspend fun rate(id: Long, name: String, path: String, modified: Long, bytes: Long, stars: Int, stage: String): Int

    // EXIF batches are published by the scanner. Star edits only refresh the small projection.
    @RawQuery(observedEntities = [CoreMediaEntity::class, VaultMediaEntity::class])
    fun observeShots(query: SupportSQLiteQuery): Flow<List<StudioPhoto>>

    @Query("SELECT mediaId, rating, stage FROM photo_facts WHERE rating!=0 OR stage!='' ORDER BY mediaId")
    fun observeReviews(): Flow<List<ReviewEntry>>

    @RawQuery(observedEntities = [CoreMediaEntity::class, VaultMediaEntity::class])
    fun observePending(query: SupportSQLiteQuery): Flow<Boolean>

    @RawQuery(observedEntities = [CoreMediaEntity::class, VaultMediaEntity::class, PhotoFacts::class])
    fun observeExists(query: SupportSQLiteQuery): Flow<Boolean>

    @Query("DELETE FROM photo_facts WHERE mediaId NOT IN (SELECT id FROM core_media)")
    suspend fun clean()
}
