package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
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
    fetchedModels: List<String>,
    fetchingModels: Boolean,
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
    var temperature by remember(config) { mutableFloatStateOf(config.temperature) }
    var maxTokens by remember(config) { mutableFloatStateOf(config.maxTokens.toFloat()) }
    var streamingEnabled by remember(config) { mutableStateOf(config.streamingEnabled) }
    var reasoningEffort by remember(config) { mutableStateOf(config.reasoningEffort) }
    var searchProvider by remember(config) { mutableStateOf(config.searchProvider) }
    var searchApiKey by remember(config) { mutableStateOf(config.searchApiKey) }
    var showSearchKey by remember { mutableStateOf(false) }
    var autoVerifyScripts by remember(config) { mutableStateOf(config.autoVerifyScripts) }
    var keepAwake by remember(config) { mutableStateOf(config.keepAwakeInBackground) }
    var systemPrompt by remember(config) { mutableStateOf(config.systemPrompt) }
    var showModelPicker by remember { mutableStateOf(false) }
    var modelFilter by remember { mutableStateOf("") }

    val currentPreset = PROVIDER_PRESETS.firstOrNull { it.id == presetId }

    fun buildCandidate(): AgentConfig {
        val updatedKeys = config.providerKeys.toMutableMap()
        if (apiKey.isNotBlank()) updatedKeys[presetId] = apiKey.trim()
        return AgentConfig(
            providerType = providerType,
            presetId = presetId,
            baseUrl = baseUrl.trim(),
            model = model.trim(),
            apiKey = apiKey.trim(),
            providerKeys = updatedKeys,
            approvalMode = approvalMode,
            maxSteps = maxSteps.toInt().coerceIn(3, 35),
            temperature = temperature.coerceIn(0f, 1.5f),
            maxTokens = maxTokens.toInt().coerceIn(512, 32768),
            streamingEnabled = streamingEnabled,
            reasoningEffort = reasoningEffort,
            searchProvider = searchProvider,
            searchApiKey = searchApiKey.trim(),
            autoVerifyScripts = autoVerifyScripts,
            keepAwakeInBackground = keepAwake,
            systemPrompt = systemPrompt.ifBlank { DEFAULT_SYSTEM_PROMPT }
        )
    }

    if (showModelPicker) {
        val pool = (fetchedModels + currentPreset?.suggestedModels.orEmpty()).distinct()
        val filtered = remember(pool, modelFilter) {
            if (modelFilter.isBlank()) pool else pool.filter { it.contains(modelFilter, true) }
        }
        AlertDialog(
            onDismissRequest = { showModelPicker = false },
            containerColor = BgSurface,
            title = { Text("اختيار نموذج (${filtered.size})", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = modelFilter,
                            onValueChange = { modelFilter = it },
                            placeholder = { Text("Filter models...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered) { m ->
                            Surface(
                                color = if (m == model) CyanSoft else BgElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    model = m
                                    showModelPicker = false
                                }
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        m,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (m == model) CyanBright else TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPicker = false }) { Text("إغلاق", color = CyanPrimary) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Provider & API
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
                                apiKey = config.providerKeys[p.id] ?: if (p.id == config.presetId) config.apiKey else ""
                                vm.clearTestResult()
                            }
                        ) {
                            Text(
                                p.labelAr,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) CyanBright else TextPrimary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                currentPreset?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it.noteAr, style = MaterialTheme.typography.bodySmall)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("Model ID") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (fetchedModels.isNotEmpty()) {
                                    showModelPicker = true
                                } else {
                                    vm.fetchAvailableModels(buildCandidate())
                                }
                            },
                            enabled = !fetchingModels,
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (fetchingModels) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CyanPrimary)
                            else Icon(Icons.Rounded.CloudDownload, "جلب النماذج", tint = CyanPrimary)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (fetchedModels.isNotEmpty()) "تم جلب ${fetchedModels.size} نموذجاً من المزوّد" else "اضغط أيقونة السحابة لجلب كل نماذج المزوّد",
                        fontSize = 10.5.sp,
                        color = TextMuted
                    )
                    if (fetchedModels.isNotEmpty()) {
                        Text(
                            "عرض القائمة",
                            fontSize = 11.sp,
                            color = CyanBright,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { showModelPicker = true }
                        )
                    }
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
                                Text(m, fontSize = 10.sp, color = if (model == m) EmeraldBright else TextSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key (مشفّر AES-256 لكل مزوّد)") },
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
                        Icon(Icons.Rounded.Save, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("حفظ", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { vm.testApiConnection(buildCandidate()) },
                        enabled = !testing,
                        border = BorderStroke(1.dp, CyanPrimary),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (testing) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = CyanPrimary)
                        else Icon(Icons.Rounded.NetworkCheck, null, tint = CyanPrimary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("اختبار الاتصال", color = CyanPrimary, fontWeight = FontWeight.Bold)
                    }
                }

                testResult?.let { (ok, msg) ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = (if (ok) EmeraldAccent else RedStrong).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, (if (ok) EmeraldAccent else RedStrong).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, fontSize = 11.5.sp, color = if (ok) EmeraldBright else RedDanger, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }

        // 2. Intelligence & Streaming
        item {
            SettingsCard("الذكاء والبث الحي (Streaming)", Icons.Rounded.AutoAwesome) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("بث الإجابة والتفكير مباشرةً (SSE)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text("يعرض النص وتفكير الوكيل لحظة بلحظة مثل Antigravity.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = streamingEnabled, onCheckedChange = { streamingEnabled = it })
                }

                Spacer(Modifier.height(10.dp))
                Text("مستوى التفكير العميق (Reasoning Effort)", fontSize = 12.5.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ReasoningEffort.entries.forEach { eff ->
                        val selected = reasoningEffort == eff
                        Surface(
                            color = if (selected) VioletSoft else BgElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) VioletPrimary else BorderSubtle),
                            modifier = Modifier.weight(1f).clickable { reasoningEffort = eff }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(eff.labelAr, fontSize = 11.5.sp, color = if (selected) VioletPrimary else TextSecondary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("الحد الأقصى للخطوات الذكية: ${maxSteps.toInt()}", fontSize = 12.sp, color = TextPrimary)
                Slider(value = maxSteps, onValueChange = { maxSteps = it }, valueRange = 4f..32f, steps = 27)

                Text("الدقة / الإبداع (Temperature): ${String.format("%.2f", temperature)}", fontSize = 12.sp, color = TextPrimary)
                Slider(value = temperature, onValueChange = { temperature = it }, valueRange = 0f..1.2f)

                Text("أقصى طول للرد (Max Tokens): ${maxTokens.toInt()}", fontSize = 12.sp, color = TextPrimary)
                Slider(value = maxTokens, onValueChange = { maxTokens = it }, valueRange = 1024f..16384f)
            }
        }

        // 3. Web Search Engine
        item {
            SettingsCard("محرك البحث على الويب", Icons.Rounded.TravelExplore) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    SearchProvider.entries.forEach { sp ->
                        val selected = searchProvider == sp
                        Surface(
                            color = if (selected) CyanSoft else BgElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                            modifier = Modifier.clickable { searchProvider = sp }
                        ) {
                            Text(sp.labelAr, fontSize = 11.5.sp, color = if (selected) CyanBright else TextSecondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                        }
                    }
                }
                if (searchProvider != SearchProvider.AUTO) {
                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = searchApiKey,
                            onValueChange = { searchApiKey = it },
                            label = { Text("${searchProvider.labelAr} Key") },
                            singleLine = true,
                            visualTransformation = if (showSearchKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showSearchKey = !showSearchKey }) {
                                    Icon(if (showSearchKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = TextSecondary)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 4. Safety, Background & Auto-Verify
        item {
            SettingsCard("الصلاحيات والأمان والعمل بالخلفية", Icons.Rounded.Security) {
                ApprovalMode.entries.forEach { mode ->
                    val selected = approvalMode == mode
                    val accent = when (mode) {
                        ApprovalMode.SAFE -> CyanPrimary
                        ApprovalMode.AUTO -> AmberWarn
                        ApprovalMode.TURBO -> VioletPrimary
                    }
                    Surface(
                        color = if (selected) accent.copy(alpha = 0.14f) else BgElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (selected) accent else BorderSubtle),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { approvalMode = mode }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RadioButton(selected = selected, onClick = { approvalMode = mode }, colors = RadioButtonDefaults.colors(selectedColor = accent))
                            Column {
                                Text(mode.labelAr, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = TextPrimary)
                                Text(mode.descAr, fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("التحقق التلقائي من سكربتات .sh (sh -n)", fontSize = 12.5.sp, color = TextPrimary)
                        Text("يفحص الصياغة فوراً بعد كل كتابة أو تعديل.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = autoVerifyScripts, onCheckedChange = { autoVerifyScripts = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("استمرار المهام في الخلفية (WakeLock)", fontSize = 12.5.sp, color = TextPrimary)
                        Text("يُبقي الوكيل عاملاً مع إشعار حي حتى عند إطفاء الشاشة.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = keepAwake, onCheckedChange = { keepAwake = it })
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "ملاحظة أمان: الأوامر الكارثية (مسح /data، الكتابة على /dev/block، إعادة التشغيل) تطلب تأكيداً يدوياً دائماً في جميع الأوضاع.",
                    fontSize = 10.5.sp,
                    color = AmberWarn
                )
            }
        }

        // 5. System Prompt
        item {
            SettingsCard("تعليمات الوكيل (System Prompt)", Icons.Rounded.Psychology) {
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    minLines = 5,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { systemPrompt = DEFAULT_SYSTEM_PROMPT }) {
                        Text("استعادة الافتراضي الاحترافي", color = CyanPrimary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { vm.saveConfig(buildCandidate()) },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = BgObsidian),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("حفظ كل الإعدادات", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
