package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MovieSegmentDao {

    @Query("SELECT * FROM movie_segments WHERE projectKey = :projectKey ORDER BY partNumber ASC")
    fun observeSegmentsForProject(projectKey: String): Flow<List<MovieSegmentEntity>>

    @Query("SELECT * FROM movie_segments ORDER BY updatedAt DESC")
    fun observeAllSegments(): Flow<List<MovieSegmentEntity>>

    @Query(
        "SELECT status, COUNT(*) AS count FROM movie_segments " +
            "WHERE projectKey = :projectKey GROUP BY status"
    )
    fun observeStatusCounts(projectKey: String): Flow<List<SegmentStatusCount>>

    @Query("SELECT COUNT(*) FROM movie_segments WHERE projectKey = :projectKey")
    fun observeTotalCount(projectKey: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(segment: MovieSegmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(segments: List<MovieSegmentEntity>)

    @Query(
        "UPDATE movie_segments " +
            "SET status = :status, progressPercent = :progressPercent, stageMessage = :stageMessage, updatedAt = :updatedAt " +
            "WHERE projectKey = :projectKey AND partNumber = :partNumber"
    )
    suspend fun updateSegmentStatus(
        projectKey: String,
        partNumber: Int,
        status: SegmentProcessingStatus,
        progressPercent: Int = 0,
        stageMessage: String = "",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE movie_segments " +
            "SET status = :status, progressPercent = :progressPercent, stageMessage = :stageMessage, updatedAt = :updatedAt " +
            "WHERE projectKey = :projectKey AND partNumber IN (:partNumbers)"
    )
    suspend fun updateBatchStatus(
        projectKey: String,
        partNumbers: List<Int>,
        status: SegmentProcessingStatus,
        progressPercent: Int = 0,
        stageMessage: String = "",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM movie_segments WHERE projectKey = :projectKey")
    suspend fun clearProjectSegments(projectKey: String)

    @Query("DELETE FROM movie_segments")
    suspend fun clearAll()
}
