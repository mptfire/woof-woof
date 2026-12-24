package de.mptfire.woofwoof.core.di

import androidx.room.Room
import de.mptfire.woofwoof.core.analysis.ExclusionStore
import de.mptfire.woofwoof.core.db.MIGRATION_1_2
import de.mptfire.woofwoof.core.db.MIGRATION_2_3
import de.mptfire.woofwoof.core.db.WOOF_DB_CREATE_CALLBACK
import de.mptfire.woofwoof.core.db.WoofDatabase
import de.mptfire.woofwoof.core.export.ApkExtractor
import de.mptfire.woofwoof.core.export.IconSaver
import de.mptfire.woofwoof.core.export.ReportExporter
import de.mptfire.woofwoof.core.relay.NoopRelayCatalog
import de.mptfire.woofwoof.core.relay.RelayCatalog
import de.mptfire.woofwoof.core.repo.ScanRepository
import de.mptfire.woofwoof.core.scanner.AppScanner
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreModule = module {
    single {
        Room.databaseBuilder(
            androidContext(),
            WoofDatabase::class.java,
            "woof-woof.db"
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .addCallback(WOOF_DB_CREATE_CALLBACK)
            .build()
    }
    single { get<WoofDatabase>().snapshotDao() }
    single { get<WoofDatabase>().changeDao() }
    single { get<WoofDatabase>().groupDao() }
    single { get<WoofDatabase>().postureHistoryDao() }
    single { get<WoofDatabase>().rpcNonceDao() }
    single { AppScanner(androidContext()) }
    single { ScanRepository(get(), get(), get(), get()) }
    single { ExclusionStore(androidContext()) }
    single { ReportExporter(androidContext()) }
    single { ApkExtractor(androidContext()) }
    single { IconSaver(androidContext()) }
    single<RelayCatalog> { NoopRelayCatalog() } // :app-nostr overrides
}
