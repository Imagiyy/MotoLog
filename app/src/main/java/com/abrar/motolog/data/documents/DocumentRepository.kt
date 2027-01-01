package com.abrar.motolog.data.documents

import com.abrar.motolog.data.local.dao.DocumentDao
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Saves and removes rider documents together with their attachment files. */
@Singleton
class DocumentRepository @Inject constructor(
    private val documentDao: DocumentDao,
    private val fileStore: DocumentFileStore
) {
    fun observeAll(): Flow<List<DocumentEntity>> = documentDao.observeAll()

    fun observeForBike(bikeId: Long): Flow<List<DocumentEntity>> = documentDao.observeForBike(bikeId)

    fun observe(id: Long): Flow<DocumentEntity?> = documentDao.observeById(id)

    suspend fun get(id: Long): DocumentEntity? = withContext(Dispatchers.IO) { documentDao.getById(id) }

    /**
     * Inserts or updates [document]. When the expiry date is new or changed, the reminder stage
     * starts from whatever is already due today: the rider has just typed the date, so only
     * later reminders are worth sending. Attachments dropped from an existing document are
     * deleted from storage.
     */
    suspend fun save(document: DocumentEntity, today: LocalDate = LocalDate.now()): Long = withContext(Dispatchers.IO) {
        val existing = if (document.id != 0L) documentDao.getById(document.id) else null
        val now = System.currentTimeMillis()
        val expiryChanged = existing == null || existing.expiryDateEpochDay != document.expiryDateEpochDay
        val stage = when {
            !expiryChanged -> existing!!.lastReminderStage
            document.expiryDateEpochDay == null -> DocumentExpiryCalculator.STAGE_NONE
            else -> DocumentExpiryCalculator.stageFor(document.expiryDateEpochDay - today.toEpochDay())
        }
        val toSave = document.copy(
            lastReminderStage = stage,
            createdAt = existing?.createdAt ?: document.createdAt,
            updatedAt = now
        )
        val id = if (existing == null) {
            documentDao.insert(toSave.copy(id = 0, createdAt = now))
        } else {
            documentDao.update(toSave)
            toSave.id
        }
        if (existing != null) {
            val removed = existing.attachments - toSave.attachments.toSet()
            if (removed.isNotEmpty()) fileStore.delete(removed)
        }
        id
    }

    suspend fun delete(document: DocumentEntity) = withContext(Dispatchers.IO) {
        documentDao.delete(document)
        fileStore.delete(document.attachments)
    }
}
