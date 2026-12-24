package de.mptfire.woofwoof.ui.export

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.export.CreateDocumentWithMime
import de.mptfire.woofwoof.core.export.ExportDocRequest
import de.mptfire.woofwoof.core.export.ExportFormat
import de.mptfire.woofwoof.core.verify.ApkVerifier
import de.mptfire.woofwoof.core.verify.BundleMatchRow
import de.mptfire.woofwoof.core.verify.OfflineVerifyStatus
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.components.TermCard
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(
    vm: ExportViewModel,
    onOpenApp: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val format by vm.format.collectAsStateWithLifecycle()
    val fields by vm.fields.collectAsStateWithLifecycle()
    val includeSystem by vm.includeSystem.collectAsStateWithLifecycle()
    val extracted by vm.extracted.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    var bundleMatches by remember { mutableStateOf<List<BundleMatchRow>?>(null) }
    var bundleStatus by remember { mutableStateOf<String?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        CreateDocumentWithMime()
    ) { uri -> uri?.let(vm::exportTo) }

    val verifyBundleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Empty bundle")
                val entries = ApkVerifier.parseBundle(raw)
                val matches = ApkVerifier.matchAgainstInstalled(
                    entries,
                    apps.map { Triple(it.packageName, it.label, it.baseApkSha256 to it.signingCertSha256) },
                )
                bundleMatches = matches
                bundleStatus = "Parsed ${entries.size} entries · matched ${matches.size} installed app(s)"
            }.onFailure { err ->
                bundleStatus = "Bundle error: ${err.message}"
                bundleMatches = emptyList()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(ext.canvas),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(ext.blockCard)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "> EXPORT & VERIFY",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            TermTonalButton(
                text = if (includeSystem) "[ SCOPE: ALL ]" else "[ SCOPE: USER ]",
                selected = includeSystem,
                onClick = vm::toggleScope,
            )
        }

        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
        ) {
            // 1. Report Export card
            item(key = "report-card") {
                TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        "> REPORT FORMAT",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ExportFormat.entries.forEach { f ->
                            TermTonalButton(
                                text = f.name,
                                selected = format == f,
                                onClick = { vm.setFormat(f) },
                            )
                        }
                    }
                    Text(
                        "> FIELD GROUPS",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TermTonalButton("identity", selected = fields.identity, onClick = { vm.toggleField { it.copy(identity = !it.identity) } })
                        TermTonalButton("dates", selected = fields.dates, onClick = { vm.toggleField { it.copy(dates = !it.dates) } })
                        TermTonalButton("security", selected = fields.security, onClick = { vm.toggleField { it.copy(security = !it.security) } })
                        TermTonalButton("crypto", selected = fields.crypto, onClick = { vm.toggleField { it.copy(crypto = !it.crypto) } })
                        TermTonalButton("sources", selected = fields.sources, onClick = { vm.toggleField { it.copy(sources = !it.sources) } })
                        TermTonalButton("components", selected = fields.components, onClick = { vm.toggleField { it.copy(components = !it.components) } })
                    }
                    Row(
                        Modifier.padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TermButton(
                            text = "[ SAVE FILE (${apps.size}) ]",
                            onClick = {
                                safLauncher.launch(ExportDocRequest("woof-report.${format.ext}", format.mime))
                            },
                        )
                        TermTonalButton(
                            text = "[ QUICK SHARE ]",
                            onClick = {
                                vm.exportToCache { file ->
                                    runCatching {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = format.mime
                                            putExtra(
                                                Intent.EXTRA_STREAM,
                                                FileProvider.getUriForFile(
                                                    context, "${context.packageName}.fileprovider", file,
                                                ),
                                            )
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(share, "Share report")
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                            },
                            containerColor = ext.blockSoft,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // 2. Extracted APKs
            item(key = "extracted-header") {
                Text(
                    "> EXTRACTED APKS (${extracted.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp, start = 2.dp),
                )
            }
            if (extracted.isEmpty()) {
                item(key = "extracted-empty") {
                    TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            "None yet — extract from App Detail or row ⋮ menu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(extracted, key = { it.absolutePath }) { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(ext.blockCard)
                            .clickable {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/vnd.android.package-archive"
                                    putExtra(
                                        Intent.EXTRA_STREAM,
                                        FileProvider.getUriForFile(
                                            context, "${context.packageName}.fileprovider", f,
                                        ),
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Share APK"))
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            f.name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TermTag(
                            text = "${f.length() / 1024}KB",
                            containerColor = ext.blockSoft,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TermTag(
                            text = "[ DEL ]",
                            containerColor = ext.criticalBlock,
                            contentColor = ext.criticalText,
                            onClick = { vm.deleteExtracted(f) },
                        )
                    }
                }
            }

            // 3. Offline Hash Bundle Verifier (NIP-82 / local hash bundles, zero network)
            item(key = "verify-bundle-card") {
                TermCard(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        "> OFFLINE BUNDLE VERIFY",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Import a local SHA256SUMS, GitHub release JSON, F-Droid index-v2, or NIP-82 bundle to verify installed APKs without network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TermButton(
                            text = "[ IMPORT VERIFY BUNDLE ]",
                            onClick = { verifyBundleLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                        )
                        if (bundleMatches != null) {
                            TermTonalButton(
                                text = "[ CLEAR ]",
                                onClick = { bundleMatches = null; bundleStatus = null },
                                containerColor = ext.blockSoft,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    bundleStatus?.let { msg ->
                        Text(
                            msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.emberText,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    bundleMatches?.forEach { row ->
                        val (bg, fg, lbl) = when (row.status) {
                            OfflineVerifyStatus.MATCH_BOTH -> Triple(ext.verifiedBlock, ext.verifiedText, "OK+CERT")
                            OfflineVerifyStatus.MATCH_APK -> Triple(ext.verifiedBlock, ext.verifiedText, "OK")
                            OfflineVerifyStatus.MATCH_CERT -> Triple(ext.warnBlock, ext.warnText, "CERT OK")
                            OfflineVerifyStatus.CERT_MISMATCH -> Triple(ext.criticalBlock, ext.criticalText, "CERT!")
                            else -> Triple(ext.criticalBlock, ext.criticalText, "DIFF")
                        }
                        Row(
                            Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth()
                                .background(ext.blockSoft)
                                .clickable { onOpenApp(row.packageName) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(row.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(row.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TermTag(text = lbl, containerColor = bg, contentColor = fg)
                        }
                    }
                }
            }
        }
    }
}
