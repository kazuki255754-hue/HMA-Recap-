package com.example.data.local

import com.example.model.ScenePart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SegmentDashboardSummary(
    val totalCount: Int = 0,
    val pendingCount: Int = 0,
    val extractingAudioCount: Int = 0,
    val translatingCount: Int = 0,
    val dubbingCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val overallProgressPercent: Int = 0
) {
    val activeCount: Int get() = extractingAudioCount + translatingCount + dubbingCount
}

class MovieSegmentRepository(private val dao: MovieSegmentDao) {

    fun observeSegments(projectKey: String): Flow<List<MovieSegmentEntity>> =
        dao.observeSegmentsForProject(projectKey)

    fun observeDashboardSummary(projectKey: String): Flow<SegmentDashboardSummary> =
        dao.observeSegmentsForProject(projectKey).map { segments ->
            computeSummary(segments)
        }

    suspend fun syncProjectSegments(
        projectKey: String,
        movieTitle: String,
        scenes: List<ScenePart>,
        resetExistingStatus: Boolean = false
    ) {
        if (resetExistingStatus) {
            dao.clearProjectSegments(projectKey)
        }
        val now = System.currentTimeMillis()
        val entities = scenes.map { scene ->
            MovieSegmentEntity(
                projectKey = projectKey,
                movieTitle = movieTitle,
                partNumber = scene.id,
                startSec = scene.startSec,
                endSec = scene.endSec,
                status = SegmentProcessingStatus.PENDING,
                progressPercent = 0,
                stageMessage = "Queued (20s segment)",
                updatedAt = now
            )
        }
        if (entities.isNotEmpty()) {
            dao.upsertAll(entities)
        }
    }

    suspend fun updateSegmentStatus(
        projectKey: String,
        partNumber: Int,
        status: SegmentProcessingStatus,
        progressPercent: Int = 0,
        stageMessage: String = ""
    ) {
        dao.updateSegmentStatus(
            projectKey = projectKey,
            partNumber = partNumber,
            status = status,
            progressPercent = progressPercent.coerceIn(0, 100),
            stageMessage = stageMessage,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun updateBatchStatus(
        projectKey: String,
        partNumbers: List<Int>,
        status: SegmentProcessingStatus,
        progressPercent: Int = 0,
        stageMessage: String = ""
    ) {
        if (partNumbers.isEmpty()) return
        // SQLite bind parameter safety: chunk large movie lists
        partNumbers.chunked(200).forEach { chunk ->
            dao.updateBatchStatus(
                projectKey = projectKey,
                partNumbers = chunk,
                status = status,
                progressPercent = progressPercent.coerceIn(0, 100),
                stageMessage = stageMessage,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun clearProject(projectKey: String) {
        dao.clearProjectSegments(projectKey)
    }

    companion object {
        fun computeSummary(segments: List<MovieSegmentEntity>): SegmentDashboardSummary {
            if (segments.isEmpty()) return SegmentDashboardSummary()
            var pending = 0
            var extracting = 0
            var translating = 0
            var dubbing = 0
            var completed = 0
            var failed = 0
            var weightedSum = 0f

            for (seg in segments) {
                when (seg.status) {
                    SegmentProcessingStatus.PENDING -> pending++
                    SegmentProcessingStatus.EXTRACTING_AUDIO -> {
                        extracting++
                        weightedSum += 0.25f
                    }
                    SegmentProcessingStatus.TRANSLATING -> {
                        translating++
                        weightedSum += 0.55f
                    }
                    SegmentProcessingStatus.DUBBING -> {
                        dubbing++
                        weightedSum += 0.75f + (seg.progressPercent.coerceIn(0, 100) / 100f) * 0.20f
                    }
                    SegmentProcessingStatus.COMPLETED -> {
                        completed++
                        weightedSum += 1.0f
                    }
                    SegmentProcessingStatus.FAILED -> failed++
                }
            }
            val pct = ((weightedSum / segments.size.toFloat()) * 100f).toInt().coerceIn(0, 100)
            return SegmentDashboardSummary(
                totalCount = segments.size,
                pendingCount = pending,
                extractingAudioCount = extracting,
                translatingCount = translating,
                dubbingCount = dubbing,
                completedCount = completed,
                failedCount = failed,
                overallProgressPercent = pct
            )
        }
    }
}
