package de.mptfire.woofwoof.ui.detail

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.model.PermTier
import de.mptfire.woofwoof.core.model.PermissionEntry
import de.mptfire.woofwoof.core.model.PermissionTiers
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import kotlinx.serialization.json.Json

private val permJson = Json { ignoreUnknownKeys = true }

private fun shortName(perm: String): String =
    perm.substringAfterLast('.').replace('_', ' ').lowercase()

@Composable
fun PermissionsScreen(
    packageName: String,
    onBack: () -> Unit,
    vm: SnapshotDetailViewModel,
) {
    val context = LocalContext.current
    val ext = LocalWoofSemanticColors.current
    val app by vm.app.collectAsStateWithLifecycle()

    val perms: List<PermissionEntry> = app?.permissionsJson?.let {
        runCatching { permJson.decodeFromString<List<PermissionEntry>>(it) }.getOrDefault(emptyList())
    } ?: emptyList()

    val sensitive = perms.filter { PermissionTiers.tierOf(it.n) == PermTier.SENSITIVE }
    val special = perms.filter { PermissionTiers.tierOf(it.n) == PermTier.SPECIAL }
    val standard = perms.filter { PermissionTiers.tierOf(it.n) == PermTier.STANDARD }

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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TermTonalButton(
                text = "<-",
                onClick = onBack,
                containerColor = ext.blockSoft,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "PERM // ${app?.label ?: packageName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        ) {
            listOf(
                "> SENSITIVE (${sensitive.size})" to sensitive,
                "> SPECIAL ACCESS (${special.size})" to special,
                "> STANDARD (${standard.size})" to standard,
            ).forEach { (title, list) ->
                if (list.isEmpty()) return@forEach
                item(key = title) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    )
                }
                items(list, key = { it.n }) { p ->
                    val tier = PermissionTiers.tierOf(p.n)
                    val (bg, fg, lbl) = when {
                        p.g && tier == PermTier.SENSITIVE -> Triple(ext.emberBlock, ext.emberText, "GRANTED")
                        p.g -> Triple(ext.verifiedBlock, ext.verifiedText, "GRANTED")
                        else -> Triple(ext.blockSoft, MaterialTheme.colorScheme.onSurfaceVariant, "DENIED")
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(ext.blockCard)
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:$packageName"),
                                        )
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            shortName(p.n),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TermTag(text = lbl, containerColor = bg, contentColor = fg)
                    }
                }
            }
        }
    }
}
