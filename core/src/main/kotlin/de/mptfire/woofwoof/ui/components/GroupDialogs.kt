package de.mptfire.woofwoof.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.mptfire.woofwoof.core.db.AppGroupEntity
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors

/** Sharp 0dp borderless dialog to assign/move an app into a group or create a new one. */
@Composable
fun MoveToGroupDialog(
    appLabel: String,
    groups: List<AppGroupEntity>,
    currentGroupId: Long?,
    onSelectGroup: (Long?) -> Unit,
    onCreateAndAssign: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ext = LocalWoofSemanticColors.current
    var newName by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.blockCard)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "> MOVE GROUP",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = appLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "none") {
                    val active = currentGroupId == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) ext.blockMid else ext.blockSoft)
                            .clickable { onSelectGroup(null); onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "[ UNGROUPED ]",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (active) {
                            Text(
                                "[ * ]",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(groups, key = { it.id }) { g ->
                    val active = currentGroupId == g.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (active) ext.blockMid else ext.blockSoft)
                            .clickable { onSelectGroup(g.id); onDismiss() }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            g.name,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (active) {
                            Text(
                                "[ * ]",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TermTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "new group…",
                    prefix = "+",
                    containerColor = ext.blockSoft,
                    modifier = Modifier.weight(1f),
                )
                TermButton(
                    text = "[ ADD ]",
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateAndAssign(trimmed)
                            onDismiss()
                        }
                    },
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TermTonalButton(text = "[ CLOSE ]", onClick = onDismiss)
            }
        }
    }
}

/** Sharp 0dp borderless dialog to create, rename, or delete app groups. */
@Composable
fun ManageGroupsDialog(
    groups: List<AppGroupEntity>,
    memberCounts: Map<Long, Int>,
    onCreate: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onExportPresets: (() -> Unit)? = null,
    onImportPresets: (() -> Unit)? = null,
    onAutoGroupByCategory: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val ext = LocalWoofSemanticColors.current
    var newName by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var editingText by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ext.blockCard)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "> MANAGE GROUPS",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TermTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "create group…",
                    prefix = "+",
                    containerColor = ext.blockSoft,
                    modifier = Modifier.weight(1f),
                )
                TermButton(
                    text = "[ ADD ]",
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreate(trimmed)
                            newName = ""
                        }
                    },
                )
            }
            LazyColumn(
                modifier = Modifier.heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(groups, key = { it.id }) { g ->
                    val count = memberCounts[g.id] ?: 0
                    if (editingId == g.id) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(ext.blockMid)
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TermTextField(
                                value = editingText,
                                onValueChange = { editingText = it },
                                placeholder = "rename…",
                                prefix = "~",
                                containerColor = ext.blockCard,
                                modifier = Modifier.weight(1f),
                            )
                            TermButton(
                                text = "[ OK ]",
                                enabled = editingText.isNotBlank(),
                                onClick = {
                                    onRename(g.id, editingText.trim())
                                    editingId = null
                                },
                            )
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(ext.blockSoft)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "${g.name} ($count)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TermTag(
                                text = "[ REN ]",
                                containerColor = ext.blockMid,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                onClick = {
                                    editingId = g.id
                                    editingText = g.name
                                },
                            )
                            TermTag(
                                text = "[ DEL ]",
                                containerColor = ext.criticalBlock,
                                contentColor = ext.criticalText,
                                onClick = { onDelete(g.id) },
                            )
                        }
                    }
                }
            }
            Text(
                text = "Deleting a group ungroups its apps safely.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onAutoGroupByCategory != null) {
                TermTonalButton(
                    text = "[ AUTO-GROUP UNGROUPED ]",
                    onClick = onAutoGroupByCategory,
                    containerColor = ext.blockSoft,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onExportPresets != null && onImportPresets != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TermTonalButton(
                        text = "[ EXPORT JSON ]",
                        onClick = onExportPresets,
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TermTonalButton(
                        text = "[ IMPORT JSON ]",
                        onClick = onImportPresets,
                        containerColor = ext.blockSoft,
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TermTonalButton(text = "[ DONE ]", onClick = onDismiss)
            }
        }
    }
}
