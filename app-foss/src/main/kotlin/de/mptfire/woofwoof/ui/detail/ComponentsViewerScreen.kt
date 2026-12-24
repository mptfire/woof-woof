package de.mptfire.woofwoof.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mptfire.woofwoof.core.model.ComponentEntry
import de.mptfire.woofwoof.ui.components.TermTag
import de.mptfire.woofwoof.ui.components.TermTonalButton
import de.mptfire.woofwoof.ui.theme.LocalWoofSemanticColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val compJson = Json { ignoreUnknownKeys = true }

@Composable
fun ComponentsViewerScreen(
    packageName: String,
    onBack: () -> Unit,
    vm: SnapshotDetailViewModel,
) {
    val ext = LocalWoofSemanticColors.current
    val app by vm.app.collectAsStateWithLifecycle()
    val tabLabels = listOf("ACT", "SRV", "RCV", "PRV")
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabLabels.size })
    val scope = rememberCoroutineScope()

    val components: List<ComponentEntry> = app?.componentsJson?.let {
        runCatching { compJson.decodeFromString<List<ComponentEntry>>(it) }.getOrDefault(emptyList())
    } ?: emptyList()

    val buckets = listOf(
        components.filter { it.t == "activity" },
        components.filter { it.t == "service" },
        components.filter { it.t == "receiver" },
        components.filter { it.t == "provider" },
    )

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
                "COMP // ${app?.label ?: packageName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabLabels.forEachIndexed { idx, label ->
                    TermTonalButton(
                        text = "$label ${buckets[idx].size}",
                        selected = pagerState.currentPage == idx,
                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                val list = buckets[page]
                if (list.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(ext.blockCard)
                            .padding(16.dp),
                    ) {
                        Text(
                            "(none declared)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        items(list, key = { it.n }) { c ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(ext.blockCard)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        c.n.substringAfterLast('.'),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        c.n.substringBeforeLast('.'),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                when {
                                    c.e && c.p == null -> TermTag(
                                        text = "OPEN",
                                        containerColor = ext.criticalBlock,
                                        contentColor = ext.criticalText,
                                    )
                                    c.e -> TermTag(
                                        text = "GUARDED",
                                        containerColor = ext.warnBlock,
                                        contentColor = ext.warnText,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
