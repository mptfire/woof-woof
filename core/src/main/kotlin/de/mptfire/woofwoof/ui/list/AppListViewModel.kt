package de.mptfire.woofwoof.ui.list

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import de.mptfire.woofwoof.core.analysis.AppAutoGrouper
import de.mptfire.woofwoof.core.db.AppGroupDao
import de.mptfire.woofwoof.core.db.AppGroupEntity
import de.mptfire.woofwoof.core.db.AppGroupMemberEntity
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.db.AppSnapshotEntity
import de.mptfire.woofwoof.core.db.WoofDatabase
import de.mptfire.woofwoof.core.repo.ScanRepository
import de.mptfire.woofwoof.ui.theme.WoofPrefsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SortMode(val label: String) {
    NAME("NAME"), PACKAGE("PKG"), NEWEST("NEW"), UPDATED("UPD")
}

/** Filter sentinel values for the horizontal group bar. */
object GroupFilter {
    const val ALL = -1L
    const val UNGROUPED = -2L
}

enum class TrackerLevel { CLEAN, SOME, MANY }

class AppListViewModel(
    private val appContext: Context,
    private val repo: ScanRepository,
    private val snapshotDao: AppSnapshotDao,
    private val groupDao: AppGroupDao,
    private val db: WoofDatabase,
) : ViewModel() {

    private val _loading = MutableStateFlow(false)
    private val _scanError = MutableStateFlow<String?>(null)
    private val _query = MutableStateFlow("")
    private val _showSystem = MutableStateFlow(false)
    private val _sort = MutableStateFlow(SortMode.NAME)
    private val _groupFilter = MutableStateFlow(GroupFilter.ALL)

    val scanProgress: StateFlow<ScanRepository.ScanProgress> = repo.scanProgress

    val groups: StateFlow<List<AppGroupEntity>> = groupDao.observeGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val membership: StateFlow<Map<String, Long>> = groupDao.observeMembers()
        .combine(groups) { members, gList ->
            val validIds = gList.mapTo(HashSet()) { it.id }
            members.filter { it.groupId in validIds }.associate { it.packageName to it.groupId }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val apps: StateFlow<List<AppSnapshotEntity>> =
        combine(
            snapshotDao.observeAll(),
            _query,
            _showSystem,
            _sort,
            _groupFilter,
            membership,
        ) { arr ->
            @Suppress("UNCHECKED_CAST")
            val list = arr[0] as List<AppSnapshotEntity>
            val q = arr[1] as String
            val sys = arr[2] as Boolean
            val mode = arr[3] as SortMode
            val gFilter = arr[4] as Long
            @Suppress("UNCHECKED_CAST")
            val members = arr[5] as Map<String, Long>

            list
                .filter { sys || !it.isSystemApp }
                .filter {
                    when (gFilter) {
                        GroupFilter.ALL -> true
                        GroupFilter.UNGROUPED -> it.packageName !in members
                        else -> members[it.packageName] == gFilter
                    }
                }
                .filter {
                    q.isBlank() ||
                        it.label.contains(q, ignoreCase = true) ||
                        it.packageName.contains(q, ignoreCase = true)
                }
                .sortedWith(
                    when (mode) {
                        SortMode.NAME -> compareBy { it.label.lowercase() }
                        SortMode.PACKAGE -> compareBy { it.packageName }
                        SortMode.NEWEST -> compareByDescending { it.firstInstallTimeMs }
                        SortMode.UPDATED -> compareByDescending { it.lastUpdateTimeMs }
                    }
                )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scopeTotal: StateFlow<Int> = combine(snapshotDao.observeAll(), _showSystem) { list, sys ->
        if (sys) list.size else list.count { !it.isSystemApp }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val loading: StateFlow<Boolean> = _loading
    val scanError: StateFlow<String?> = _scanError
    val query: StateFlow<String> = _query
    val showSystem: StateFlow<Boolean> = _showSystem
    val sort: StateFlow<SortMode> = _sort
    val groupFilter: StateFlow<Long> = _groupFilter

    private var lastAutoScanMs = 0L

    init {
        refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (_loading.value) return
        if (!force && lastAutoScanMs > 0L && now - lastAutoScanMs < 60_000L) return
        _loading.value = true
        _scanError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.fastScan() }
                .onSuccess {
                    lastAutoScanMs = System.currentTimeMillis()
                    runInitialAutoGroupIfEmpty()
                }
                .onFailure { err ->
                    android.util.Log.e("WoofScan", "fastScan failed", err)
                    _scanError.value = err.message ?: err::class.java.simpleName
                }
            _loading.value = false
        }
    }

    fun setQuery(q: String) { _query.value = q }
    fun setSort(mode: SortMode) { _sort.value = mode }
    fun toggleSystem() { _showSystem.update { !it } }
    fun setGroupFilter(filterId: Long) { _groupFilter.value = filterId }

    fun createGroup(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nextOrder = (groupDao.getAllGroupsNow().maxOfOrNull { it.sortOrder } ?: 0) + 1
            groupDao.insertGroup(AppGroupEntity(name = clean, sortOrder = nextOrder))
        }
    }

    fun createGroupAndAssign(name: String, packageName: String) {
        batchAssignToNewGroup(name, setOf(packageName))
    }

    fun batchAssignGroup(packageNames: Collection<String>, groupId: Long?) {
        if (packageNames.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.withTransaction {
                if (groupId == null) {
                    packageNames.forEach { groupDao.removeMember(it) }
                } else {
                    groupDao.assignMembers(packageNames.map { AppGroupMemberEntity(it, groupId) })
                }
            }
        }
    }

    /** Atomic Room transaction: resolves/creates group by name directly in SQLite (zero StateFlow race). */
    fun batchAssignToNewGroup(name: String, packageNames: Collection<String>) {
        val clean = name.trim()
        if (clean.isEmpty() || packageNames.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.withTransaction {
                val targetId = resolveOrCreateGroupId(clean)
                groupDao.assignMembers(packageNames.map { AppGroupMemberEntity(it, targetId) })
            }
        }
    }

    fun importGroupStacks(stacks: List<Pair<String, List<String>>>, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            db.withTransaction {
                for ((name, pkgs) in stacks) {
                    val clean = name.trim()
                    if (clean.isEmpty() || pkgs.isEmpty()) continue
                    val gid = resolveOrCreateGroupId(clean)
                    groupDao.assignMembers(pkgs.map { AppGroupMemberEntity(it, gid) })
                }
            }
            withContext(Dispatchers.Main) { onDone(stacks.size) }
        }
    }

    /** One-tap smart auto-group for ungrouped user apps (never touches already-grouped apps). */
    fun autoGroupUngrouped(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val moved = autoGroupUngroupedInternal()
            withContext(Dispatchers.Main) { onDone(moved) }
        }
    }

    fun assignGroup(packageName: String, groupId: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            if (groupId == null) {
                groupDao.removeMember(packageName)
            } else {
                groupDao.assignMember(AppGroupMemberEntity(packageName, groupId))
            }
        }
    }

    fun renameGroup(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            groupDao.renameGroup(id, clean)
        }
    }

    fun deleteGroup(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_groupFilter.value == id) _groupFilter.value = GroupFilter.ALL
            groupDao.deleteGroup(id)
        }
    }

    private suspend fun runInitialAutoGroupIfEmpty() {
        val curVer = WoofPrefsStore.state.value.autoGroupVersion
        if (curVer >= AppAutoGrouper.AUTO_GROUP_VERSION) return
        // Only touches ungrouped apps — never overwrites any user-assigned group!
        autoGroupUngroupedInternal()
        WoofPrefsStore.setAutoGroupVersion(appContext, AppAutoGrouper.AUTO_GROUP_VERSION)
    }

    private suspend fun autoGroupUngroupedInternal(): Int {
        val assigned = groupDao.getAssignedPackagesNow().toHashSet()
        val ungroupedUserApps = snapshotDao.getAllNow()
            .filter { !it.isSystemApp && it.packageName !in assigned }
        if (ungroupedUserApps.isEmpty()) return 0

        val classifications = AppAutoGrouper.classify(appContext, ungroupedUserApps)
        if (classifications.isEmpty()) return 0

        db.withTransaction {
            val idCache = groupDao.getAllGroupsNow()
                .associate { it.name.lowercase() to it.id }
                .toMutableMap()
            var nextOrder = (groupDao.getAllGroupsNow().maxOfOrNull { it.sortOrder } ?: 0) + 1
            val toInsert = ArrayList<AppGroupMemberEntity>(classifications.size)
            for ((pkg, groupName) in classifications) {
                val key = groupName.lowercase()
                val gid = idCache[key] ?: run {
                    val inserted = groupDao.insertGroup(AppGroupEntity(name = groupName, sortOrder = nextOrder++))
                    val resolved = if (inserted > 0L) inserted else groupDao.getGroupByName(groupName)?.id
                    if (resolved != null) idCache[key] = resolved
                    resolved
                }
                if (gid != null) {
                    toInsert += AppGroupMemberEntity(pkg, gid)
                }
            }
            if (toInsert.isNotEmpty()) {
                groupDao.assignMembers(toInsert)
            }
        }
        return classifications.size
    }

    private suspend fun resolveOrCreateGroupId(cleanName: String): Long {
        groupDao.getGroupByName(cleanName)?.let { return it.id }
        val nextOrder = (groupDao.getAllGroupsNow().maxOfOrNull { it.sortOrder } ?: 0) + 1
        val inserted = groupDao.insertGroup(AppGroupEntity(name = cleanName, sortOrder = nextOrder))
        return if (inserted > 0L) inserted else groupDao.getGroupByName(cleanName)!!.id
    }

    companion object {
        fun trackerLevel(count: Int) = when {
            count <= 0 -> TrackerLevel.CLEAN
            count <= 3 -> TrackerLevel.SOME
            else -> TrackerLevel.MANY
        }
    }
}
