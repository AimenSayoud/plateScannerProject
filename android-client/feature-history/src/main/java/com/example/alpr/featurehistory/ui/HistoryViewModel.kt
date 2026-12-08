package com.example.alpr.featurehistory.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.database.format.AlgerianPlateFormat
import com.example.alpr.database.storage.PlateCropStore
import com.example.alpr.featurehistory.export.ExportHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WilayaFilterOption(
    val code: String,
    val name: String,
    val count: Int
)

data class HistoryUiState(
    val searchQuery: String = "",
    val selectedWilaya: String? = null,
    val wilayaFilters: List<WilayaFilterOption> = emptyList(),
    val scans: List<ScanRecordEntity> = emptyList(),
    val totalCount: Int = 0
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val dao: ScanHistoryDao,
    private val crops: PlateCropStore
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val selectedWilaya = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HistoryUiState> = combine(query, selectedWilaya, dao.getAllScans()) { q, wilayaFilter, allScans ->
        val wilayaCounts = LinkedHashMap<String, Pair<String, Int>>()
        for (scan in allScans) {
            val info = AlgerianPlateFormat.parse(scan.plateNumber, scan.regionCode) ?: continue
            val prev = wilayaCounts[info.wilayaCode]
            wilayaCounts[info.wilayaCode] = info.wilayaName to ((prev?.second ?: 0) + 1)
        }
        val wilayaOptions = wilayaCounts.entries
            .sortedByDescending { it.value.second }
            .map { (code, pair) -> WilayaFilterOption(code, pair.first, pair.second) }

        val activeWilaya = wilayaFilter?.takeIf { code -> wilayaCounts.containsKey(code) }
        val trimmed = q.trim()

        val filtered = allScans.filter { scan ->
            val info = AlgerianPlateFormat.parse(scan.plateNumber, scan.regionCode)
            val matchesWilaya = activeWilaya == null || info?.wilayaCode == activeWilaya
            if (!matchesWilaya) return@filter false

            if (trimmed.isEmpty()) return@filter true
            val digitsOnly = trimmed.filter { it.isDigit() }
            scan.plateNumber.contains(trimmed, ignoreCase = true) ||
                (digitsOnly.isNotEmpty() && scan.plateNumber.contains(digitsOnly)) ||
                (info != null && (
                    info.formattedHyphen.contains(trimmed, ignoreCase = true) ||
                        info.wilayaName.contains(trimmed, ignoreCase = true) ||
                        info.categoryLabel.contains(trimmed, ignoreCase = true)
                    ))
        }

        HistoryUiState(
            searchQuery = q,
            selectedWilaya = activeWilaya,
            wilayaFilters = wilayaOptions,
            scans = filtered,
            totalCount = allScans.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    fun onSearchQueryChanged(newQuery: String) {
        query.value = newQuery
    }

    fun onWilayaSelected(code: String?) {
        selectedWilaya.value = if (selectedWilaya.value == code) null else code
    }

    fun deleteScan(record: ScanRecordEntity) = viewModelScope.launch(Dispatchers.IO) {
        dao.deleteScan(record)
        crops.delete(record.cropImagePath)
    }

    fun csvExport(): String = ExportHelper.exportToCsv(uiState.value.scans)
}
