package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ExportHistoryRepository(private val dao: ExportHistoryDao) {
    val allExports: Flow<List<ExportHistoryEntity>> = dao.observeAll()

    suspend fun saveExport(item: ExportHistoryEntity): Long = dao.insert(item)

    suspend fun deleteExport(id: Long) = dao.deleteById(id)

    suspend fun clearAllExports() = dao.clearAll()
}
