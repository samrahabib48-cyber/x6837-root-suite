package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.agent.AgentSkill
import com.x6837.aiagent.agent.BUILT_IN_SKILLS
import com.x6837.aiagent.ui.theme.*

@Composable
fun SkillsScreen(
    customSkills: List<AgentSkill>,
    vm: MainViewModel,
    onLaunchSkill: (String) -> Unit
) {
    val allSkills = remember(customSkills) { BUILT_IN_SKILLS + customSkills }
    var selectedCat by remember { mutableStateOf("الكل") }
    var showCreate by remember { mutableStateOf(false) }

    val categories = remember(allSkills) {
        listOf("الكل") + allSkills.map { it.category }.distinct()
    }
    val filtered = remember(allSkills, selectedCat) {
        if (selectedCat == "الكل") allSkills else allSkills.filter { it.category == selectedCat }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("مخصص") }
        var prompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = BgSurface,
            title = { Text("إنشاء مهارة مخصّصة", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("اسم المهارة") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("وصف مختصر") }, singleLine = true)
                    OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text("التصنيف") }, singleLine = true)
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("الأمر / التعليمات للوكيل") }, minLines = 3, maxLines = 6)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank() && prompt.isNotBlank()) {
                            vm.saveCustomSkill(
                                AgentSkill(
                                    title = title.trim(),
                                    description = desc.trim().ifBlank { "مهارة مخصّصة" },
                                    category = cat.trim().ifBlank { "مخصص" },
                                    prompt = prompt.trim()
                                )
                            )
                            showCreate = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = BgObsidian)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("إلغاء", color = TextSecondary) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("المهارات وسير العمل", style = MaterialTheme.typography.titleLarge)
                    Text("اضغط لتشغيل مهمة احترافية متكاملة بضغطة واحدة", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { showCreate = true },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = BgObsidian),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("جديدة", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { cat ->
                    val selected = cat == selectedCat
                    Surface(
                        color = if (selected) CyanSoft else BgSurface,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                        modifier = Modifier.clickable { selectedCat = cat }
                    ) {
                        Text(
                            cat,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) CyanPrimary else TextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { skill ->
            val accent = when (skill.category) {
                "تشخيص" -> CyanPrimary
                "أداء" -> EmeraldBright
                "روت" -> VioletPrimary
                "بحث" -> AmberWarn
                "تطوير" -> CyanBright
                "شبكة" -> EmeraldAccent
                else -> CyanPrimary
            }
            Surface(
                color = BgSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onLaunchSkill(skill.prompt) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (skill.iconKey) {
                                "health" -> Icons.Rounded.MonitorHeart
                                "bug" -> Icons.Rounded.BugReport
                                "battery" -> Icons.Rounded.BatteryChargingFull
                                "extension" -> Icons.Rounded.Extension
                                "search" -> Icons.Rounded.TravelExplore
                                "code" -> Icons.Rounded.Code
                                "apps" -> Icons.Rounded.Apps
                                "network" -> Icons.Rounded.WifiFind
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(skill.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = TextPrimary)
                            Surface(
                                color = accent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    skill.category,
                                    color = accent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(skill.description, fontSize = 11.5.sp, color = TextSecondary, lineHeight = 16.sp)
                    }
                    if (!skill.isBuiltIn) {
                        IconButton(onClick = { vm.deleteCustomSkill(skill.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, "حذف", tint = RedDanger, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Icon(Icons.Rounded.PlayArrow, "تشغيل", tint = accent, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}
