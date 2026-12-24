package de.mptfire.woofwoof.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mptfire.woofwoof.core.db.AppSnapshotDao
import de.mptfire.woofwoof.core.export.ApkExtractor
import de.mptfire.woofwoof.core.export.ExportFields
import de.mptfire.woofwoof.core.export.ExportFormat
import de.mptfire.woofwoof.core.export.IconSaver
import de.mptfire.woofwoof.core.export.ReportExporter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ExportViewModel(
    snapshotDao: AppSnapshotDao,
    private val exporter: ReportExporter,
    private val extractor: ApkExtractor,
    private val iconSaver: IconSaver,
) : ViewModel() {

    val includeSystem = MutableStateFlow(false) // default USER scope

    val apps = combine(snapshotDao.observeAll(), includeSystem) { all, incSys ->
        if (incSys) all else all.filter { !it.isSystemApp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val format = MutableStateFlow(ExportFormat.CSV)
    val fields = MutableStateFlow(ExportFields())
    val exportState = MutableStateFlow<String?>(null)
    val extracted = MutableStateFlow(extractor.list())

    fun toggleScope() { includeSystem.update { !it } }
    fun setFormat(f: ExportFormat) { format.value = f }
    fun toggleField(toggle: (ExportFields) -> ExportFields) { fields.update(toggle) }

    fun exportTo(uri: android.net.Uri) {
        val f = format.value
        val fl = fields.value
        viewModelScope.launch(Dispatchers.IO) {
            val rows = apps.value
            val result = exporter.writeTo(uri, f, fl, rows)
            exportState.value = result.fold(
                onSuccess = { "Exported $it apps as ${f.name}" },
                onFailure = { "Export failed: ${it.message}" },
            )
        }
    }

    fun exportToCache(onFileReady: ((File) -> Unit)? = null) {
        val f = format.value
        val fl = fields.value
        viewModelScope.launch(Dispatchers.IO) {
            val rows = apps.value
            val file = exporter.cacheFile(f)
            val result = exporter.writeTo(file, f, fl, rows)
            result.fold(
                onSuccess = {
                    exportState.value = "Saved ${rows.size} apps: ${file.name}"
                    onFileReady?.invoke(file)
                },
                onFailure = { exportState.value = "Export failed: ${it.message}" },
            )
        }
    }

    fun extractApk(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val r = extractor.extract(packageName)
            exportState.value = r.fold(
                onSuccess = { "APK extracted: ${it.name}" },
                onFailure = { "Extract failed: ${it.message}" },
            )
            extracted.value = extractor.list()
        }
    }

    fun saveIcon(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val r = iconSaver.save(packageName)
            exportState.value = r.fold(
                onSuccess = { "Icon saved: $it" },
                onFailure = { "Icon save failed: ${it.message}" },
            )
        }
    }

    fun deleteExtracted(file: File) {
        extractor.delete(file)
        extracted.value = extractor.list()
    }

    fun clearState() { exportState.value = null }
}
