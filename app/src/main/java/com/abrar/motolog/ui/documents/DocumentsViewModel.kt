package com.abrar.motolog.ui.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.documents.DocumentRepository
import com.abrar.motolog.data.local.dao.BikeDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class DocumentsUiState(
    val isLoading: Boolean = true,
    val groups: List<DocumentGroup> = emptyList(),
    val summary: DocumentsSummary = DocumentsSummary()
) {
    fun itemsForBike(bikeId: Long): List<DocumentListItem> =
        groups.firstOrNull { it.bikeId == bikeId }?.items.orEmpty()
}

/** All documents, grouped for the Documents screen, the Garage entry and bike detail. */
@HiltViewModel
class DocumentsViewModel @Inject constructor(
    documentRepository: DocumentRepository,
    bikeDao: BikeDao
) : ViewModel() {

    val uiState: StateFlow<DocumentsUiState> = combine(
        documentRepository.observeAll(),
        bikeDao.getAllBikes()
    ) { documents, bikes ->
        val today = LocalDate.now().toEpochDay()
        DocumentsUiState(
            isLoading = false,
            groups = DocumentListBuilder.groups(documents, bikes, today),
            summary = DocumentListBuilder.summary(documents, today)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), DocumentsUiState())
}
