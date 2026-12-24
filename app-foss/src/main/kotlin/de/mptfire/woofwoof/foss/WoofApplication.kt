package de.mptfire.woofwoof.foss

import android.app.Application
import de.mptfire.woofwoof.core.di.coreModule
import de.mptfire.woofwoof.core.privileged.NoopInspectorPort
import de.mptfire.woofwoof.core.privileged.PrivilegedInspectorPort
import de.mptfire.woofwoof.core.privileged.SettingsActions
import de.mptfire.woofwoof.core.work.scheduleChangeMonitor
import de.mptfire.woofwoof.ui.analysis.SmartAnalysisViewModel
import de.mptfire.woofwoof.ui.changes.ChangeLogViewModel
import de.mptfire.woofwoof.ui.detail.AppDetailViewModel
import de.mptfire.woofwoof.ui.detail.SnapshotDetailViewModel
import de.mptfire.woofwoof.ui.export.ExportViewModel
import de.mptfire.woofwoof.ui.list.AppListViewModel
import de.mptfire.woofwoof.ui.settings.SettingsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

class WoofApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        scheduleChangeMonitor(this)
        startKoin {
            androidContext(this@WoofApplication)
            modules(coreModule, fossAppModule)
        }
    }
}

val fossAppModule = module {
    single<PrivilegedInspectorPort> { NoopInspectorPort() }
    single { SettingsActions(null) } // offline: no Shizuku UI
    viewModel { AppListViewModel(androidContext(), get(), get(), get(), get()) }
    viewModel { params -> AppDetailViewModel(get(), get(), params.get()) }
    viewModel { params -> SnapshotDetailViewModel(get(), params.get()) }
    viewModel { SmartAnalysisViewModel(androidContext(), get(), get(), get(), get(), get()) }
    viewModel { ChangeLogViewModel(get(), get(), get()) }
    viewModel { ExportViewModel(get(), get(), get(), get()) }
    viewModel { SettingsViewModel(androidContext(), get(), get(), get(), get()) }
}
