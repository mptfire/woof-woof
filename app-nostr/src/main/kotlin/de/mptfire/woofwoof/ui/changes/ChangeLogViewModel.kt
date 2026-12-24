package de.mptfire.woofwoof.ui.changes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.db.AppChangeDao
import de.mptfire.woofwoof.core.db.AppChangeEntity
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.repo.ScanRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChangeRow(
    val change: AppChangeEntity,
    val appLabel: String,
)

class ChangeLogViewModel(
    changeDao: AppChangeDao,
    snapshotDao: AppSnapshotDao,
    private val repo: ScanRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _checking = MutableStateFlow(false)

    val rows: StateFlow<List<ChangeRow>> = combine(
        changeDao.observeAll(), snapshotDao.observeAll(), _query
    ) { changes, snapshots, q ->
        val labels = snapshots.associate { it.packageName to it.label }
        changes
            .filter {
                q.isBlank() || it.packageName.contains(q, ignoreCase = true) ||
                    (labels[it.packageName] ?: "").contains(q, ignoreCase = true)
            }
            .map { ChangeRow(it, labels[it.packageName] ?: it.packageName) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val query: StateFlow<String> = _query
    val checking: StateFlow<Boolean> = _checking

    fun setQuery(q: String) { _query.value = q }

    fun checkNow() {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.fastScan() }
            _checking.value = false
        }
    }
}
