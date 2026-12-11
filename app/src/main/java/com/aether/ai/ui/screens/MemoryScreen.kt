package com.aether.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.db.MemoryCategory
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.LivingAvatar
import com.aether.ai.ui.theme.cosmicGlassCard

@Composable
fun MemoryScreen(viewModel: AetherViewModel) {
    val memories by viewModel.memories.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val emotion by viewModel.emotionState.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(memories, searchQuery, selectedCategory) {
        memories.filter { m ->
            val catOk = selectedCategory == null || m.category == selectedCategory
            val qOk = searchQuery.isBlank() ||
                m.content.contains(searchQuery, ignoreCase = true) ||
                m.sourceThreadTitle.contains(searchQuery, ignoreCase = true) ||
                m.tagsCsv.contains(searchQuery, ignoreCase = true)
            catOk && qOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CosmicColors.Obsidian)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text("Single Memory Pool", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("${memories.size} memories shared across Main Chat & all Topic Chats", color = CosmicColors.TextSecondary, fontSize = 12.sp)
            }
            Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add", fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---------- DOT + MUSE EMOTIONAL BOND CARD ----------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .cosmicGlassCard(
                    cornerRadius = 18.dp,
                    borderColor = Color(emotion.mood.auraEndHex).copy(alpha = 0.55f)
                )
                .padding(14.dp)
        ) {
            LivingAvatar(
                avatarUri = profile.avatarUri,
                preset = profile.avatarPreset,
                mood = emotion.mood,
                assistantName = profile.assistantName,
                size = 52.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${profile.assistantName} feels ${emotion.mood.displayName} ${emotion.mood.emoji}",
                    color = CosmicColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(emotion.feelingNote, color = CosmicColors.TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { emotion.warmthBond },
                    color = CosmicColors.AuroraMint,
                    trackColor = CosmicColors.GlassBorder,
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
                )
                Text("Bond Warmth ${(emotion.warmthBond * 100).toInt()}%", color = CosmicColors.AuroraMint, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CosmicColors.TextSecondary) },
            placeholder = { Text("Search unified memories...", color = CosmicColors.TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CosmicColors.GlassSurface,
                unfocusedContainerColor = CosmicColors.GlassSurface,
                focusedBorderColor = CosmicColors.StarlightCyan,
                unfocusedBorderColor = CosmicColors.GlassBorder,
                focusedTextColor = CosmicColors.TextPrimary,
                unfocusedTextColor = CosmicColors.TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            FilterChip(selected = selectedCategory == null, onClick = { selectedCategory = null }, label = { Text("All") })
            MemoryCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat.name,
                    onClick = { selectedCategory = if (selectedCategory == cat.name) null else cat.name },
                    label = { Text(cat.displayName, fontSize = 12.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                Text("Your Single Memory Pool is ready ✦", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Chat in Main Chat or any Topic Chat, or tap + Add to teach ${profile.assistantName} permanent facts, preferences, and standing instructions.",
                    color = CosmicColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .cosmicGlassCard(
                                cornerRadius = 15.dp,
                                borderColor = if (item.pinned) CosmicColors.SolarAmber else CosmicColors.GlassBorder
                            )
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${item.category} • from ${item.sourceThreadTitle}",
                                color = CosmicColors.StarlightCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.toggleMemoryPin(item) }, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    Icons.Default.PushPin,
                                    contentDescription = "Pin",
                                    tint = if (item.pinned) CosmicColors.SolarAmber else CosmicColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { viewModel.deleteMemory(item.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = CosmicColors.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(item.content, color = CosmicColors.TextPrimary, fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Importance ${"★".repeat(item.importance.coerceIn(1, 5))} • Recalled ${item.accessCount}x",
                            color = CosmicColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var content by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(MemoryCategory.FACT) }
        var importance by remember { mutableIntStateOf(4) }
        var pinned by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CosmicColors.DeepSpace,
            title = { Text("Add to Single Memory Pool", color = CosmicColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("What should ${profile.assistantName} always remember?") },
                        maxLines = 4
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            MemoryCategory.FACT,
                            MemoryCategory.PREFERENCE,
                            MemoryCategory.INSTRUCTION,
                            MemoryCategory.GOAL,
                            MemoryCategory.PERSON
                        ).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                        Text("Pin as high-priority core memory", color = CosmicColors.TextPrimary, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addManualMemory(content, category, importance, pinned)
                    showAddDialog = false
                }) { Text("Save Memory") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
