package com.aether.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors

/**
 * Unified calm command Hub with sleek 3-segment switcher: Memory | Schedule | Apps.
 */
@Composable
fun HubScreen(viewModel: AetherViewModel, initialSegment: Int = 0) {
    var segment by rememberSaveable { mutableIntStateOf(initialSegment) }
    val labels = listOf("Memory", "Schedule", "Apps")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .statusBarsPadding()
    ) {
        // Refined segmented pill control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CosmicColors.SurfaceCard)
                .border(0.75.dp, CosmicColors.GlassBorder, RoundedCornerShape(14.dp))
                .padding(4.dp)
        ) {
            labels.forEachIndexed { idx, title ->
                val selected = segment == idx
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) CosmicColors.SurfaceElevated else Color.Transparent)
                        .clickable { segment = idx }
                        .padding(vertical = 9.dp)
                ) {
                    Text(
                        text = title,
                        color = if (selected) CosmicColors.TextPrimary else CosmicColors.TextMuted,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.5.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (segment) {
                0 -> MemoryScreen(viewModel)
                1 -> TasksScreen(viewModel)
                else -> ConnectorsScreen(viewModel)
            }
        }
    }
}
