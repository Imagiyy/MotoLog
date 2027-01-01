package com.abrar.motolog.ui.documents

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.abrar.motolog.data.documents.DocumentFileStore
import com.abrar.motolog.data.documents.DocumentRepository
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.shared.domain.model.DocumentType
import com.abrar.motolog.ui.navigation.DocumentEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DocumentForm(
    val type: DocumentType = DocumentType.INSURANCE,
    val customName: String = "",
    val bikeId: Long? = null,
    val number: String = "",
    val issuedDateEpochDay: Long? = null,
    val expiryDateEpochDay: Long? = null,
    val provider: String = "",
    val notes: String = "",
    val attachments: List<String> = emptyList()
) {
    /** Problem that blocks saving, in plain words; null when the form can be saved. */
    val error: String?
        get() = when {
            type == DocumentType.OTHER && customName.isBlank() -> "Give this document a name"
            issuedDateEpochDay != null && expiryDateEpochDay != null && expiryDateEpochDay < issuedDateEpochDay ->
                "Expiry date is before the issue date"
            else -> null
        }
}

data class DocumentEditUiState(
    val isLoading: Boolean = true,
    val isNew: Boolean = true,
    val form: DocumentForm = DocumentForm(),
    /** Bikes to link to: active bikes, plus the linked bike if it has since been archived. */
    val bikes: List<BikeEntity> = emptyList(),
    val isSaving: Boolean = false,
    val isAttaching: Boolean = false,
    val message: String? = null,
    val savedId: Long? = null
)

@HiltViewModel
class DocumentEditViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    bikeDao: BikeDao,
    val fileStore: DocumentFileStore,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val route: DocumentEditRoute = runCatching { savedStateHandle.toRoute<DocumentEditRoute>() }
        .getOrElse {
            DocumentEditRoute(
                documentId = savedStateHandle.get<Long>("documentId") ?: 0L,
                bikeId = savedStateHandle.get<Long>("bikeId") ?: -1L
            )
        }

    private var original: DocumentEntity? = null

    /** Files copied in during this edit; removed again if the rider leaves without saving. */
    private val importedThisSession = mutableSetOf<String>()

    private val _state = MutableStateFlow(DocumentEditUiState(isNew = route.documentId <= 0L))

    val uiState: StateFlow<DocumentEditUiState> = combine(_state, bikeDao.getAllBikes()) { state, bikes ->
        val linked = state.form.bikeId
        state.copy(bikes = bikes.filter { !it.isArchived || it.id == linked })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), _state.value)

    init {
        viewModelScope.launch {
            val existing = if (route.documentId > 0L) documentRepository.get(route.documentId) else null
            original = existing
            val form = if (existing != null) {
                DocumentForm(
                    type = DocumentType.fromName(existing.type),
                    customName = existing.customName,
                    bikeId = existing.bikeId,
                    number = existing.number,
                    issuedDateEpochDay = existing.issuedDateEpochDay,
                    expiryDateEpochDay = existing.expiryDateEpochDay,
                    provider = existing.provider,
                    notes = existing.notes,
                    attachments = existing.attachments
                )
            } else if (route.bikeId > 0L) {
                DocumentForm(type = DocumentType.INSURANCE, bikeId = route.bikeId)
            } else {
                DocumentForm()
            }
            _state.update { it.copy(isLoading = false, isNew = existing == null, form = form) }
        }
    }

    fun updateForm(transform: (DocumentForm) -> DocumentForm) {
        _state.update { it.copy(form = transform(it.form)) }
    }

    fun setType(type: DocumentType) = updateForm {
        // The licence belongs to the rider, so it drops any bike link.
        it.copy(type = type, bikeId = if (type.belongsToBike) it.bikeId else null)
    }

    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isAttaching = true) }
            val names = uris.mapNotNull { fileStore.importFromUri(it) }
            importedThisSession += names
            _state.update {
                it.copy(
                    isAttaching = false,
                    form = it.form.copy(attachments = it.form.attachments + names),
                    message = if (names.size < uris.size) "Some files could not be added" else null
                )
            }
        }
    }

    fun removeAttachment(name: String) {
        updateForm { it.copy(attachments = it.attachments - name) }
        if (name in importedThisSession) {
            importedThisSession -= name
            viewModelScope.launch { fileStore.delete(listOf(name)) }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val state = _state.value
        val form = state.form
        if (state.isSaving || state.isLoading) return
        form.error?.let { msg ->
            _state.update { it.copy(message = msg) }
            return
        }
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val base = original ?: DocumentEntity(type = form.type.name)
            val entity = base.copy(
                type = form.type.name,
                customName = if (form.type == DocumentType.OTHER) form.customName.trim() else "",
                bikeId = if (form.type.belongsToBike) form.bikeId else null,
                number = form.number.trim(),
                issuedDateEpochDay = form.issuedDateEpochDay,
                expiryDateEpochDay = form.expiryDateEpochDay,
                provider = form.provider.trim(),
                notes = form.notes.trim(),
                attachmentPaths = DocumentEntity.joinAttachments(form.attachments)
            )
            val id = documentRepository.save(entity)
            importedThisSession.clear()
            _state.update { it.copy(isSaving = false, savedId = id) }
        }
    }

    override fun onCleared() {
        if (importedThisSession.isNotEmpty()) {
            importedThisSession.forEach { name -> fileStore.fileFor(name)?.delete() }
            importedThisSession.clear()
        }
        super.onCleared()
    }
}
