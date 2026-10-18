package com.example.alpr.featurehistory.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.featurehistory.export.ExportHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class HistoryUiState(
    val searchQuery: String = "",
    val scans: List<ScanRecordEntity> = emptyList(),
    val totalCount: Int = 0,
    val isExporting: Boolean = false
)

class HistoryViewModel(
    private val scanHistoryDao: ScanHistoryDao
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HistoryUiState> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                scanHistoryDao.getAllScans()
            } else {
                scanHistoryDao.searchScans(query)
            }
        }
        .map { records ->
            HistoryUiState(
                searchQuery = _searchQuery.value,
                scans = records,
                totalCount = records.size
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HistoryUiState()
        )

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun deleteScan(record: ScanRecordEntity) {
        viewModelScope.launch {
            scanHistoryDao.deleteScan(record)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            scanHistoryDao.clearAll()
        }
    }

    fun generateCsvExport(): String {
        return ExportHelper.exportToCsv(uiState.value.scans)
    }

    fun generateJsonExport(): String {
        return ExportHelper.exportToJson(uiState.value.scans)
    }
}
