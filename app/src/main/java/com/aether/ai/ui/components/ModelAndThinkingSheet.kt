package com.aether.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.domain.llm.ThinkingLevel
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.screens.MinimalPill
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard

/**
 * Instant Model & Thinking Level switcher accessible right from the top of Chat or Studio.
 * Displays live-fetched models directly from the active provider API.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelAndThinkingSheet(
    viewModel: AetherViewModel,
    onDismiss: () -> Unit
) {
    val profile by viewModel.profile.collectAsState()
    val discovered by viewModel.discoveredModels.collectAsState()
    val isFetching by viewModel.isFetchingModels.collectAsState()
    var search by remember { mutableStateOf("") }

    val availableLevels = remember(profile.chatModel, profile.activeProvider, discovered) {
        viewModel.getSupportedThinkingLevelsForCurrentModel()
    }

    val models = remember(discovered, search) {
        val raw = discovered?.chatModels.orEmpty()
        if (search.isBlank()) raw else raw.filter {
            it.id.contains(search, ignoreCase = true) || it.displayName.contains(search, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CosmicColors.DeepSpace
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "${profile.activeProvider.displayName} Models",
                        color = CosmicColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Active: ${profile.chatModel}",
                        color = CosmicColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                if (isFetching) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = CosmicColors.Pearl)
                } else {
                    IconButton(onClick = { viewModel.refreshCurrentProviderModels() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Fetch models", tint = CosmicColors.TextPrimary)
                    }
                }
            }

            // ---------- THINKING LEVEL SELECTOR ----------
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = CosmicColors.AccentIris, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thinking Level", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    availableLevels.forEach { lvl ->
                        MinimalPill(lvl.label, profile.thinkingLevel == lvl) {
                            viewModel.selectThinkingLevel(lvl)
                        }
                    }
                }
            }

            HorizontalDivider(color = CosmicColors.GlassBorder)

            // Search models box
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .refinedCard(cornerRadius = 14.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (search.isEmpty()) {
                        Text(
                            text = if (models.isEmpty()) "Tap refresh to fetch live models..." else "Filter ${models.size} live models...",
                            color = CosmicColors.TextMuted,
                            fontSize = 13.5.sp
                        )
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = TextStyle(color = CosmicColors.TextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(CosmicColors.Pearl),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (models.isEmpty()) {
                Text(
                    text = discovered?.errorMessage
                        ?: "No models cached yet — tap the refresh icon above (or save your API key in Studio → AI Brain) to fetch all available models.",
                    color = CosmicColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 310.dp)
                ) {
                    items(models, key = { it.id }) { m ->
                        val selected = m.id == profile.chatModel
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .refinedCard(
                                    cornerRadius = 14.dp,
                                    borderColor = if (selected) CosmicColors.Pearl.copy(alpha = 0.6f) else CosmicColors.GlassBorder
                                )
                                .clickable {
                                    viewModel.selectChatModel(m.id)
                                    // Reset thinking level cleanly if model doesn't support current tier
                                    if (profile.thinkingLevel !in m.supportedThinkingLevels) {
                                        viewModel.selectThinkingLevel(
                                            if (ThinkingLevel.MEDIUM in m.supportedThinkingLevels) ThinkingLevel.MEDIUM else ThinkingLevel.AUTO
                                        )
                                    }
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = m.displayName,
                                    color = CosmicColors.TextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(m.id)
                                        if (m.supportsThinking) append(" • Thinking")
                                        if (m.inputTokenLimit > 0) append(" • ${m.inputTokenLimit / 1000}k ctx")
                                    },
                                    color = CosmicColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(22.dp).clip(CircleShape).background(CosmicColors.Pearl)
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = CosmicColors.Obsidian, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}
