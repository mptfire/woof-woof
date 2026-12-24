package de.mptfire.woofwoof.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** Shared VM for the M1 detail sub-screens (components, permissions). */
class SnapshotDetailViewModel(
    snapshotDao: AppSnapshotDao,
    packageName: String,
) : ViewModel() {

    val app: StateFlow<AppSnapshotEntity?> = snapshotDao.observeOne(packageName)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
