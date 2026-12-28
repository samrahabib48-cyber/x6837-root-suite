package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.agent.*
import com.x6837.aiagent.ui.theme.*

@Composable
fun SettingsScreen(
    config: AgentConfig,
    testing: Boolean,
    testResult: Pair<Boolean, String>?,
    vm: MainViewModel
) {
    var presetId by remember(config) { mutableStateOf(config.presetId) }
    var providerType by remember(config) { mutableStateOf(config.providerType) }
    var baseUrl by remember(config) { mutableStateOf(config.baseUrl) }
    var model by remember(config) { mutableStateOf(config.model) }
    var apiKey by remember(config) { mutableStateOf(config.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var approvalMode by remember(config) { mutableStateOf(config.approvalMode) }
    var maxSteps by remember(config) { mutableFloatStateOf(config.maxSteps.toFloat()) }
    var systemPrompt by remember(config) { mutableStateOf(config.systemPrompt) }

    val currentPreset = PROVIDER_PRESETS.firstOrNull { it.id == presetId }

    fun buildCandidate() = AgentConfig(
        providerType = providerType,
        presetId = presetId,
        baseUrl = baseUrl.trim(),
        model = model.trim(),
        apiKey = apiKey.trim(),
        approvalMode = approvalMode,
        maxSteps = maxSteps.toInt().coerceIn(2, 20),
        systemPrompt = systemPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsCard("مزوّد الذكاء الاصطناعي (API)", Icons.Rounded.Hub) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PROVIDER_PRESETS.forEach { p ->
                        val selected = presetId == p.id
                        Surface(
                            color = if (selected) CyanSoft else BgElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                            modifier = Modifier.clickable {
                                presetId = p.id
                                providerType = p.type
                                if (p.baseUrl.isNotBlank()) baseUrl = p.baseUrl
                                if (p.defaultModel.isNotBlank()) model = p.defaultModel
                                vm.clearTestResult()
                            }
                        ) {
                            Text(
                                p.labelAr,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) CyanPrimary else TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                if (currentPreset != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(currentPreset.noteAr, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(10.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("اسم النموذج (Model)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (currentPreset != null && currentPreset.suggestedModels.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        currentPreset.suggestedModels.forEach { m ->
                            Surface(
                                color = if (model == m) EmeraldSoft else BgElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (model == m) EmeraldBright else BorderSubtle),
                                modifier = Modifier.clickable { model = m }
                            ) {
                                Text(m, fontSize = 10.5.sp, color = if (model == m) EmeraldBright else TextSecondary, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key (مشفّر محلياً)") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = TextSecondary)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.saveConfig(buildCandidate()) },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = BgObsidian),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("حفظ الإعدادات", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { vm.testApiConnection(buildCandidate()) },
                        enabled = !testing,
                        border = BorderStroke(1.dp, CyanPrimary),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (testing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanPrimary)
                        else Icon(Icons.Rounded.NetworkCheck, null, tint = CyanPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("اختبار الاتصال", color = CyanPrimary, fontWeight = FontWeight.Bold)
                    }
                }

                testResult?.let { (ok, msg) ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = (if (ok) EmeraldAccent else RedDanger).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, (if (ok) EmeraldAccent else RedDanger).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, fontSize = 12.sp, color = if (ok) EmeraldBright else RedDanger, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }

        item {
            SettingsCard("صلاحيات التنفيذ والأمان", Icons.Rounded.Security) {
                ApprovalMode.entries.forEach { mode ->
                    val selected = approvalMode == mode
                    Surface(
                        color = if (selected) (if (mode == ApprovalMode.SAFE) CyanSoft else AmberWarn.copy(alpha = 0.15f)) else BgElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) (if (mode == ApprovalMode.SAFE) CyanPrimary else AmberWarn) else BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { approvalMode = mode }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { approvalMode = mode },
                                colors = RadioButtonDefaults.colors(selectedColor = if (mode == ApprovalMode.SAFE) CyanPrimary else AmberWarn)
                            )
                            Column {
                                Text(mode.labelAr, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                Text(mode.descAr, fontSize = 11.5.sp, color = TextSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("الحد الأقصى للخطوات الذكية المتتالية: ${maxSteps.toInt()}", fontSize = 12.5.sp, color = TextPrimary)
                Slider(
                    value = maxSteps,
                    onValueChange = { maxSteps = it },
                    valueRange = 3f..16f,
                    steps = 12,
                    colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary)
                )
                Text(
                    "ملاحظة: الأوامر الكارثية (مثل مسح /data أو الكتابة في /dev/block أو إعادة التشغيل) تطلب تأكيداً يدوياً دائماً لحماية جهازك.",
                    fontSize = 11.sp,
                    color = AmberWarn
                )
            }
        }

        item {
            SettingsCard("تعليمات الوكيل (System Prompt)", Icons.Rounded.Psychology) {
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { systemPrompt = DEFAULT_SYSTEM_PROMPT }) {
                        Text("استعادة الافتراضي", color = CyanPrimary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.saveConfig(buildCandidate()) }) {
                        Text("حفظ التعليمات", color = EmeraldBright, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = BgSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
