package com.nlsound.app.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nlsound.app.R
import com.nlsound.app.ui.components.AppIcons
import com.nlsound.app.ui.components.BentoCard
import com.nlsound.app.ui.components.ExpressiveScreenTopBar
import com.nlsound.app.ui.components.ExpressiveTopBarBackButton
import com.nlsound.app.ui.components.ExpressiveTopBarIconButton
import com.nlsound.app.ui.components.expressive.ExpressiveExpandChevron
import com.nlsound.app.ui.components.expressive.ExpressiveExpandable
import com.nlsound.app.ui.components.rememberAppHaptics
import com.nlsound.app.ui.state.AmpTunerUiState
import com.nlsound.app.ui.theme.tabularMono
import com.nlsound.core.smartpa.model.AmpRawInspectorNode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmpInspectorScreen(
    state: AmpTunerUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val queryState = rememberTextFieldState()
    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }

    Scaffold(
        topBar = {
            ExpressiveScreenTopBar(
                title = stringResource(R.string.amp_tuner_inspector_title),
                subtitle = state.workspace?.family?.takeIf { it.name != "UNKNOWN" }?.name,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    ExpressiveTopBarBackButton(onClick = { haptics.click(); onBack() })
                },
                actions = {
                    ExpressiveTopBarIconButton(
                        onClick = { haptics.click(); onRefresh() },
                        icon = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.amp_tuner_inspector_title),
                    )
                },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { innerPadding ->
        val roots = state.workspace?.inspectorTree.orEmpty()
        val q = queryState.text.toString().trim().lowercase()
        val filteredRoots = remember(roots, q) {
            if (q.isEmpty()) roots else roots.mapNotNull { filterNode(it, q) }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                state = queryState,
                placeholder = { Text(stringResource(R.string.amp_tuner_inspector_search)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredRoots, key = { it.id }) { node ->
                    BentoCard(modifier = Modifier.fillMaxWidth().animateItem()) {
                        InspectorNodeView(
                            node = node,
                            depth = 0,
                            expandedMap = expandedMap,
                            forceExpand = q.isNotEmpty(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorNodeView(
    node: AmpRawInspectorNode,
    depth: Int,
    expandedMap: MutableMap<String, Boolean>,
    forceExpand: Boolean,
) {
    val hasChildren = node.children.isNotEmpty()
    val expanded = forceExpand || (expandedMap[node.id] ?: (depth == 0))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 12).dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (hasChildren) {
                        Modifier.clickable { expandedMap[node.id] = !expanded }
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.label,
                    style = if (depth == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                    fontWeight = if (hasChildren) FontWeight.SemiBold else FontWeight.Normal,
                )
                if (node.subtitle.isNotBlank()) {
                    Text(
                        text = node.subtitle,
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (hasChildren) {
                ExpressiveExpandChevron(
                    expanded = expanded,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 18.dp,
                )
            }
        }
        ExpressiveExpandable(visible = expanded && hasChildren) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                node.children.forEach { child ->
                    InspectorNodeView(
                        node = child,
                        depth = depth + 1,
                        expandedMap = expandedMap,
                        forceExpand = forceExpand,
                    )
                }
            }
        }
    }
}

private fun filterNode(node: AmpRawInspectorNode, query: String): AmpRawInspectorNode? {
    val selfMatch = node.label.lowercase().contains(query) || node.subtitle.lowercase().contains(query)
    if (selfMatch) return node
    val matchingChildren = node.children.mapNotNull { filterNode(it, query) }
    return if (matchingChildren.isNotEmpty()) node.copy(children = matchingChildren) else null
}
