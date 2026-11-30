package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "export_history")
data class ExportHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val aspectLabel: String,
    val voiceLabel: String,
    val partsCount: Int,
    val fileSizeLabel: String,
    val outputUriString: String,
    val srtContent: String,
    val createdAtFormatted: String,
    val timestamp: Long = System.currentTimeMillis()
)
