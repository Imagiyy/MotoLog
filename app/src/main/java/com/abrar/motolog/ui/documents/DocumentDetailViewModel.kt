package com.abrar.motolog.ui.documents

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.abrar.motolog.data.documents.DocumentFileStore
import com.abrar.motolog.data.documents.DocumentRepository
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.ui.navigation.DocumentDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DocumentDetailUiState(
    val isLoading: Boolean = true,
    val item: DocumentListItem? = null,
    val bikeName: String? = null,
    /** Attachments whose files are still on this phone (a restore elsewhere drops the files). */
    val attachments: List<String> = emptyList(),
    val missingAttachmentCount: Int = 0
)

@HiltViewModel
class DocumentDetailViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    private val bikeDao: BikeDao,
    val fileStore: DocumentFileStore,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val documentId: Long = runCatching { savedStateHandle.toRoute<DocumentDetailRoute>().documentId }
        .getOrElse { savedStateHandle.get<Long>("documentId") ?: -1L }

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    val uiState: StateFlow<DocumentDetailUiState> = combine(
        documentRepository.observe(documentId),
        bikeDao.getAllBikes()
    ) { doc, bikes ->
        if (doc == null) {
            DocumentDetailUiState(isLoading = false)
        } else {
            val present = doc.attachments.filter { fileStore.fileFor(it) != null }
            DocumentDetailUiState(
                isLoading = false,
                item = DocumentListBuilder.item(doc, LocalDate.now().toEpochDay()),
                bikeName = doc.bikeId?.let { id -> bikes.firstOrNull { it.id == id }?.name },
                attachments = present,
                missingAttachmentCount = doc.attachments.size - present.size
            )
        }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DocumentDetailUiState())

    fun delete() {
        val doc = uiState.value.item?.document ?: return
        viewModelScope.launch {
            documentRepository.delete(doc)
            _deleted.value = true
        }
    }
}
