package de.mptfire.woofwoof.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.analysis.ExclusionStore
import de.mptfire.woofwoof.core.notify.ChangeAlertNotifier
import de.mptfire.woofwoof.core.privileged.PrivilegedInspectorPort
import de.mptfire.woofwoof.core.privileged.SettingsActions
import de.mptfire.woofwoof.core.relay.RelayCatalog
import de.mptfire.woofwoof.core.relay.RelayEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val appContext: Context,
    private val exclusions: ExclusionStore,
    private val port: PrivilegedInspectorPort,
    private val actions: SettingsActions,
    private val relays: RelayCatalog,
) : ViewModel() {

    private val _alertsEnabled = MutableStateFlow(false)
    val alertsEnabled: StateFlow<Boolean> = _alertsEnabled

    private val _remindersEnabled = MutableStateFlow(false)
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled

    val excluded: StateFlow<Set<String>> = exclusions.excludedFlow

    private val _tier = MutableStateFlow("STANDARD")
    val tier: StateFlow<String> = _tier

    private val relayRefresh = MutableStateFlow(0)

    val relayEntries: StateFlow<List<RelayEntry>> = relayRefresh
        .map { relays.all() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val canAuthorizeShizuku: Boolean = actions.authorizeShizuku != null

    init {
        _alertsEnabled.value = ChangeAlertNotifier.enabled(appContext)
        _remindersEnabled.value =
            de.mptfire.woofwoof.core.work.AnalysisReminderWorker.analysisRemindersEnabled(appContext)
        viewModelScope.launch(Dispatchers.IO) {
            _tier.value = runCatching { port.currentTier().name }.getOrDefault("STANDARD")
        }
    }

    fun setAnalysisReminders(enabled: Boolean) {
        de.mptfire.woofwoof.core.work.AnalysisReminderWorker.setRemindersEnabled(appContext, enabled)
        _remindersEnabled.value = enabled
    }

    fun setAlerts(enabled: Boolean) {
        ChangeAlertNotifier.setEnabled(appContext, enabled)
        _alertsEnabled.value = enabled
    }

    fun authorizeShizuku() {
        actions.authorizeShizuku?.invoke()
    }

    fun removeExclusion(pkg: String) {
        exclusions.toggle(pkg)
    }

    fun addRelay(url: String) {
        relays.add(url)
        relayRefresh.update { it + 1 }
    }

    fun removeRelay(url: String) {
        relays.remove(url)
        relayRefresh.update { it + 1 }
    }

    fun toggleRelayDirection(entry: RelayEntry) {
        relays.toggleDirection(entry.url, !entry.read, !entry.write)
        relayRefresh.update { it + 1 }
    }
}
