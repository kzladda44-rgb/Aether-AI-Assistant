package com.aether.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.db.MemoryCategory
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(viewModel: AetherViewModel) {
    val memories by viewModel.memories.collectAsState()
    val profile by viewModel.profile.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }

    val filtered = remember(memories, searchQuery, selectedCategory) {
        memories.filter { m ->
            val catOk = selectedCategory == null || m.category == selectedCategory
            val qOk = searchQuery.isBlank() ||
                m.content.contains(searchQuery, ignoreCase = true) ||
                m.sourceThreadTitle.contains(searchQuery, ignoreCase = true)
            catOk && qOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Search pill + Add button row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .refinedCard(cornerRadius = 14.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("Search ${memories.size} unified memories...", color = CosmicColors.TextMuted, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = CosmicColors.TextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(CosmicColors.Pearl),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(CosmicColors.Pearl)
                    .clickable { showAddSheet = true }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Memory", tint = CosmicColors.Obsidian, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Clean slim category pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            MinimalPill("All", selectedCategory == null) { selectedCategory = null }
            MemoryCategory.entries.forEach { cat ->
                MinimalPill(cat.displayName, selectedCategory == cat.name) {
                    selectedCategory = if (selectedCategory == cat.name) null else cat.name
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp)
            ) {
                Text("Single Memory Pool", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Facts, preferences, and standing rules learned in any chat live here automatically.",
                    color = CosmicColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(
                                cornerRadius = 16.dp,
                                borderColor = if (item.pinned) CosmicColors.AccentAmber.copy(alpha = 0.4f) else CosmicColors.GlassBorder
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${item.category.lowercase().replaceFirstChar(Char::uppercase)} • ${item.sourceThreadTitle}",
                                color = CosmicColors.TextMuted,
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.toggleMemoryPin(item) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = "Pin",
                                    tint = if (item.pinned) CosmicColors.AccentAmber else CosmicColors.TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(onClick = { viewModel.deleteMemory(item.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = CosmicColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(item.content, color = CosmicColors.TextPrimary, fontSize = 14.5.sp, lineHeight = 20.sp)
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        var content by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(MemoryCategory.FACT) }
        var importance by remember { mutableIntStateOf(4) }
        var pinned by remember { mutableStateOf(true) }

        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Add Memory", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("What should ${profile.assistantName} always remember?") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        MemoryCategory.FACT,
                        MemoryCategory.PREFERENCE,
                        MemoryCategory.INSTRUCTION,
                        MemoryCategory.GOAL,
                        MemoryCategory.PERSON
                    ).forEach { cat ->
                        MinimalPill(cat.displayName, category == cat) { category = cat }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                    Text("Pin as core memory", color = CosmicColors.TextPrimary, fontSize = 13.5.sp)
                }
                Button(
                    onClick = {
                        viewModel.addManualMemory(content, category, importance, pinned)
                        showAddSheet = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Save Memory", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
fun MinimalPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) CosmicColors.Pearl else CosmicColors.SurfaceCard)
            .border(0.75.dp, if (selected) Color.Transparent else CosmicColors.GlassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) CosmicColors.Obsidian else CosmicColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
