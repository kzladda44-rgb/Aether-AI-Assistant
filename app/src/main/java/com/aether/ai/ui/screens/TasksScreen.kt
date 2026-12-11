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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.cosmicGlassCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TasksScreen(viewModel: AetherViewModel) {
    val tasks by viewModel.scheduledTasks.collectAsState()
    val profile by viewModel.profile.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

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
            Column(modifier = Modifier.weight(1f)) {
                Text("Autonomous Scheduler", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "Works automatically on schedule & messages you itself",
                    color = CosmicColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick 1-Tap Automation Presets
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            OutlinedButton(
                onClick = {
                    viewModel.createScheduledTask(
                        title = "Morning Briefing",
                        instructionPrompt = "Check my Gmail unread emails, GitHub notifications, and today's calendar events, then send me a concise warm morning briefing.",
                        delayMinutes = 720,
                        frequency = ScheduleFrequency.DAILY,
                        useBackgroundBrowser = false
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("+ Daily Briefing", fontSize = 12.sp) }

            OutlinedButton(
                onClick = {
                    viewModel.createScheduledTask(
                        title = "Background Web Monitor",
                        instructionPrompt = "Open my tracked news/prices page in your background browser, inspect it visually with browser_see_page, and message me any important changes.",
                        delayMinutes = 60,
                        frequency = ScheduleFrequency.HOURLY,
                        useBackgroundBrowser = true
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("+ Web Watcher", fontSize = 12.sp) }

            OutlinedButton(
                onClick = { viewModel.triggerProactiveCheckInNow() },
                shape = RoundedCornerShape(12.dp)
            ) { Text("✦ Check-in Now", fontSize = 12.sp, color = CosmicColors.AuroraMint) }
        }

        Spacer(Modifier.height(12.dp))

        if (tasks.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = CosmicColors.NebulaViolet, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text("No scheduled tasks yet", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tap + New or simply tell ${profile.assistantName} in chat: \"Every morning check my Gmail & GitHub and message me.\"",
                    color = CosmicColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(tasks, key = { it.id }) { task ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .cosmicGlassCard(
                                cornerRadius = 16.dp,
                                borderColor = if (task.enabled) CosmicColors.NebulaViolet.copy(alpha = 0.7f) else CosmicColors.GlassBorder
                            )
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(task.title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text(
                                        if (task.createdByAi) "✦ AI-Scheduled" else "You",
                                        color = if (task.createdByAi) CosmicColors.AuroraMint else CosmicColors.StarlightCyan,
                                        fontSize = 10.sp
                                    )
                                }
                                Text(
                                    "${task.frequency} • Next: ${dateFmt.format(Date(task.nextRunAt))}" +
                                        if (task.useBackgroundBrowser) " • BG Browser" else "",
                                    color = CosmicColors.TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = task.enabled,
                                onCheckedChange = { viewModel.toggleScheduledTask(task, it) }
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(task.instructionPrompt, color = CosmicColors.TextPrimary, fontSize = 13.sp)

                        if (task.lastResultSummary.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Last (${task.lastStatus}): ${task.lastResultSummary.take(180)}",
                                color = CosmicColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { viewModel.runScheduledTaskNow(task.id) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = CosmicColors.StarlightCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Run Now", color = CosmicColors.StarlightCyan, fontSize = 12.sp)
                            }
                            IconButton(onClick = { viewModel.deleteScheduledTask(task.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = CosmicColors.AlertCoral, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var prompt by remember { mutableStateOf("") }
        var delayStr by remember { mutableStateOf("60") }
        var freq by remember { mutableStateOf(ScheduleFrequency.DAILY) }
        var useBrowser by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CosmicColors.DeepSpace,
            title = { Text("Schedule Autonomous Work", color = CosmicColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task Name") }, singleLine = true)
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text("What should ${profile.assistantName} do automatically?") },
                        maxLines = 4
                    )
                    OutlinedTextField(
                        value = delayStr,
                        onValueChange = { delayStr = it.filter(Char::isDigit) },
                        label = { Text("First run in (minutes from now)") },
                        singleLine = true
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            ScheduleFrequency.ONCE,
                            ScheduleFrequency.EVERY_30_MIN,
                            ScheduleFrequency.HOURLY,
                            ScheduleFrequency.DAILY,
                            ScheduleFrequency.WEEKLY
                        ).forEach { f ->
                            FilterChip(selected = freq == f, onClick = { freq = f }, label = { Text(f.label, fontSize = 11.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useBrowser, onCheckedChange = { useBrowser = it })
                        Text("Run autonomous browser in background", color = CosmicColors.TextPrimary, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (prompt.isNotBlank()) {
                        viewModel.createScheduledTask(
                            title = title,
                            instructionPrompt = prompt,
                            delayMinutes = delayStr.toLongOrNull() ?: 60L,
                            frequency = freq,
                            useBackgroundBrowser = useBrowser
                        )
                        showAddDialog = false
                    }
                }) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}
