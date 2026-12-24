package de.mptfire.woofwoof.ui.changes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.db.ChangeSeverity
import de.mptfire.woofwoof.core.db.ChangeType
import de.mptfire.woofwoof.ui.components.AppIcon
import de.mptfire.woofwoof.ui.components.TermButton
import de.mptfire.woofwoof.ui.components.TermTextField
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChangeLogScreen(
    onOpenApp: (String) -> Unit,
    vm: ChangeLogViewModel,
) {
    val ext = LocalWoofSemanticColors.current
    val rows by vm.rows.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val checking by vm.checking.collectAsStateWithLifecycle()
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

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
                "> CHANGE LOG",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            TermButton(
                text = if (checking) "[ CHECKING… ]" else "[ CHECK NOW ]",
                enabled = !checking,
                onClick = vm::checkNow,
            )
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TermTextField(
                value = query,
                onValueChange = vm::setQuery,
                placeholder = "grep app or package…",
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (query.isBlank()) "$ woof log --changes (${rows.size})"
                else "$ woof log | grep \"$query\" (${rows.size})",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )

            if (rows.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(ext.blockCard)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "(no changes recorded yet)",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Baseline snapshot is stored silently. Only real installs, updates, removals, and security diffs after baseline appear here.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(rows, key = { it.change.id }) { row ->
                        val sevColor = when (row.change.severity) {
                            ChangeSeverity.INFO -> ext.severityInfo
                            ChangeSeverity.MEDIUM -> ext.severityMedium
                            ChangeSeverity.HIGH -> ext.severityHigh
                            ChangeSeverity.CRITICAL -> ext.severityCritical
                        }
                        val oldText = formatChangeValue(row.change.oldValueJson)
                        val newText = formatChangeValue(row.change.newValueJson)
                        val detail = when {
                            oldText == null && newText != null -> newText
                            oldText != null && newText != null -> "$oldText -> $newText"
                            oldText != null -> oldText
                            else -> null
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(ext.blockCard)
                                .clickable { onOpenApp(row.change.packageName) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    fmt.format(Date(row.change.detectedAtMs)),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "[${shortTag(row.change.changeType)}]",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = sevColor,
                                )
                                AppIcon(
                                    packageName = row.change.packageName,
                                    label = row.appLabel,
                                    size = 18.dp,
                                )
                                Text(
                                    row.appLabel,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (detail != null) {
                                Text(
                                    "  $detail",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shortTag(t: ChangeType): String = when (t) {
    ChangeType.INSTALLED -> "INST"
    ChangeType.UPDATED -> "UPDT"
    ChangeType.VERSION_DOWNGRADE -> "DOWN"
    ChangeType.REMOVED -> "RMVD"
    ChangeType.CERT_CHANGED -> "CERT"
    ChangeType.APK_HASH_CHANGED -> "HASH"
    ChangeType.NEW_DANGEROUS_PERMISSION -> "PERM"
    ChangeType.TRACKER_ADDED -> "TRKR"
    ChangeType.INSTALLER_CHANGED -> "SRC "
    ChangeType.TARGET_SDK_DOWNGRADE -> "SDK "
    ChangeType.APP_SIZE_CHANGED -> "SIZE"
}

private val VERSION_JSON_RE = Regex("^\\{\\s*\"version\"\\s*:\\s*\"([^\"]+)\"\\s*\\}$")

private fun formatChangeValue(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val match = VERSION_JSON_RE.matchEntire(raw.trim())
    return if (match != null) "v${match.groupValues[1]}" else raw
}
