package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class SegmentProcessingStatus(
    val dbValue: String,
    val label: String
) {
    PENDING("pending", "Pending"),
    EXTRACTING_AUDIO("extracting audio", "Extracting Audio"),
    TRANSLATING("translating", "Translating"),
    DUBBING("dubbing", "Dubbing"),
    COMPLETED("completed", "Completed"),
    FAILED("failed", "Failed");

    companion object {
        fun fromDbValue(raw: String?): SegmentProcessingStatus {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.dbValue == normalized } ?: PENDING
        }
    }
}

class SegmentStatusConverters {
    @TypeConverter
    fun fromStatus(status: SegmentProcessingStatus): String = status.dbValue

    @TypeConverter
    fun toStatus(value: String?): SegmentProcessingStatus = SegmentProcessingStatus.fromDbValue(value)
}

@Entity(
    tableName = "movie_segments",
    indices = [
        Index(value = ["projectKey", "partNumber"], unique = true),
        Index(value = ["projectKey", "status"])
    ]
)
data class MovieSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectKey: String,
    val movieTitle: String,
    val partNumber: Int,
    val startSec: Long,
    val endSec: Long,
    val status: SegmentProcessingStatus = SegmentProcessingStatus.PENDING,
    val progressPercent: Int = 0,
    val stageMessage: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class SegmentStatusCount(
    val status: SegmentProcessingStatus,
    val count: Int
)
