package com.aether.ai.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.ai.data.db.ScheduleFrequency
import com.aether.ai.ui.AetherViewModel
import com.aether.ai.ui.theme.CosmicColors
import com.aether.ai.ui.theme.refinedCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(viewModel: AetherViewModel) {
    val tasks by viewModel.scheduledTasks.collectAsState()
    val profile by viewModel.profile.collectAsState()
    var showAddSheet by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Automations", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Runs automatically and messages you", color = CosmicColors.TextSecondary, fontSize = 12.5.sp)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CosmicColors.Pearl)
                    .clickable { showAddSheet = true }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New Task", tint = CosmicColors.Obsidian, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Clean quick preset strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        ) {
            MinimalPill("+ Morning Briefing", false) {
                viewModel.createScheduledTask(
                    title = "Morning Briefing",
                    instructionPrompt = "Check unread Gmail, GitHub notifications, and today's calendar events, then send a concise morning summary.",
                    delayMinutes = 720,
                    frequency = ScheduleFrequency.DAILY,
                    useBackgroundBrowser = false
                )
            }
            MinimalPill("+ Web Watcher", false) {
                viewModel.createScheduledTask(
                    title = "Web Monitor",
                    instructionPrompt = "Open my tracked web page in the background browser, inspect it visually with browser_see_page, and message me any key updates.",
                    delayMinutes = 60,
                    frequency = ScheduleFrequency.HOURLY,
                    useBackgroundBrowser = true
                )
            }
            MinimalPill("Check-in Now", false) {
                viewModel.triggerProactiveCheckInNow()
            }
        }

        Spacer(Modifier.height(12.dp))

        if (tasks.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp)
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = CosmicColors.TextMuted, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(10.dp))
                Text("No scheduled automations", color = CosmicColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tap + or ask ${profile.assistantName} in chat to schedule recurring tasks.",
                    color = CosmicColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(tasks, key = { it.id }) { task ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .refinedCard(cornerRadius = 16.dp)
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(
                                    "${task.frequency.lowercase().replaceFirstChar(Char::uppercase)} • Next ${dateFmt.format(Date(task.nextRunAt))}",
                                    color = CosmicColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Switch(checked = task.enabled, onCheckedChange = { viewModel.toggleScheduledTask(task, it) })
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(task.instructionPrompt, color = CosmicColors.TextSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)

                        if (task.lastResultSummary.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Last (${task.lastStatus}): ${task.lastResultSummary.take(140)}",
                                color = CosmicColors.TextMuted,
                                fontSize = 11.5.sp
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (task.createdByAi) "Scheduled by ${profile.assistantName}" else "Scheduled by you",
                                color = CosmicColors.TextMuted,
                                fontSize = 11.sp
                            )
                            Row {
                                IconButton(onClick = { viewModel.runScheduledTaskNow(task.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Run now", tint = CosmicColors.TextPrimary, modifier = Modifier.size(19.dp))
                                }
                                IconButton(onClick = { viewModel.deleteScheduledTask(task.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = CosmicColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        var title by remember { mutableStateOf("") }
        var prompt by remember { mutableStateOf("") }
        var delayStr by remember { mutableStateOf("60") }
        var freq by remember { mutableStateOf(ScheduleFrequency.DAILY) }
        var useBrowser by remember { mutableStateOf(false) }

        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            containerColor = CosmicColors.DeepSpace
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("New Automation", color = CosmicColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Instructions") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CosmicColors.Pearl,
                        unfocusedBorderColor = CosmicColors.GlassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = delayStr,
                    onValueChange = { delayStr = it.filter(Char::isDigit) },
                    label = { Text("First run in (minutes)") },
                    singleLine = true,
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
                        ScheduleFrequency.ONCE,
                        ScheduleFrequency.EVERY_30_MIN,
                        ScheduleFrequency.HOURLY,
                        ScheduleFrequency.DAILY,
                        ScheduleFrequency.WEEKLY
                    ).forEach { f ->
                        MinimalPill(f.label, freq == f) { freq = f }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useBrowser, onCheckedChange = { useBrowser = it })
                    Text("Use background browser", color = CosmicColors.TextPrimary, fontSize = 13.5.sp)
                }
                Button(
                    onClick = {
                        if (prompt.isNotBlank()) {
                            viewModel.createScheduledTask(
                                title = title,
                                instructionPrompt = prompt,
                                delayMinutes = delayStr.toLongOrNull() ?: 60L,
                                frequency = freq,
                                useBackgroundBrowser = useBrowser
                            )
                            showAddSheet = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicColors.Pearl, contentColor = CosmicColors.Obsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Schedule Task", fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}
