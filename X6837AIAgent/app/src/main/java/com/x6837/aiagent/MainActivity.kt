package com.x6837.aiagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.x6837.aiagent.agent.*
import com.x6837.aiagent.ui.screens.*
import com.x6837.aiagent.ui.theme.*

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleShareIntent(intent)
        setContent {
            AgentTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AgentApp(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        if (type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
                vm.handleIncomingShareText("حلّل هذا المحتوى:\n\n$it")
            }
        } else if (type.startsWith("image/")) {
            @Suppress("DEPRECATION")
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            uri?.let { vm.addAttachmentFromUri(it) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentApp(vm: MainViewModel) {
    val config by vm.config.collectAsState()
    val rootStatus by vm.rootStatus.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val activeSessionId by vm.activeSessionId.collectAsState()
    val auditLogs by vm.auditLogs.collectAsState()
    val memories by vm.memories.collectAsState()
    val customSkills by vm.customSkills.collectAsState()
    val backups by vm.backups.collectAsState()
    val pendingAttachments by vm.pendingAttachments.collectAsState()
    val terminalHistory by vm.terminalHistory.collectAsState()
    val terminalRunning by vm.terminalRunning.collectAsState()
    val isRunning by vm.isRunning.collectAsState()
    val statusText by vm.statusText.collectAsState()
    val toast by vm.toast.collectAsState()
    val testing by vm.testing.collectAsState()
    val testResult by vm.testResult.collectAsState()
    val fetchedModels by vm.fetchedModels.collectAsState()
    val fetchingModels by vm.fetchingModels.collectAsState()
    val sharedPrompt by vm.sharedPrompt.collectAsState()

    var currentTab by remember { mutableStateOf(AgentScreenTab.CHAT) }
    var showQuickSwitch by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Short)
            vm.clearToast()
        }
    }

    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()

    if (showQuickSwitch) {
        val currentPreset = PROVIDER_PRESETS.firstOrNull { it.id == config.presetId }
        val models = (fetchedModels + currentPreset?.suggestedModels.orEmpty()).distinct()
        AlertDialog(
            onDismissRequest = { showQuickSwitch = false },
            containerColor = BgSurface,
            title = { Text("تبديل سريع للنموذج والوضع", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 380.dp)) {
                    Text("وضع الصلاحيات:", fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        ApprovalMode.entries.forEach { mode ->
                            val selected = config.approvalMode == mode
                            val label = when (mode) {
                                ApprovalMode.SAFE -> "آمن"
                                ApprovalMode.AUTO -> "شبه تلقائي"
                                ApprovalMode.TURBO -> "سريع"
                            }
                            Surface(
                                color = if (selected) CyanSoft else BgElevated,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                                modifier = Modifier.weight(1f).clickable { vm.quickSwitchApproval(mode) }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
                                    Text(label, fontSize = 11.sp, color = if (selected) CyanBright else TextSecondary, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Text("النموذج النشط:", fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(models.take(40)) { m ->
                            val selected = m == config.model
                            Surface(
                                color = if (selected) EmeraldSoft else BgElevated,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    vm.quickSwitchModel(m)
                                    showQuickSwitch = false
                                }
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        m,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (selected) EmeraldBright else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showQuickSwitch = false
                    currentTab = AgentScreenTab.SETTINGS
                }) { Text("كل الإعدادات", color = CyanPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { showQuickSwitch = false }) { Text("إغلاق", color = TextSecondary) }
            }
        )
    }

    Scaffold(
        containerColor = BgObsidian,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, containerColor = BgElevated, contentColor = TextPrimary)
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgObsidian),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.clickable { showQuickSwitch = true }
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = CyanPrimary, modifier = Modifier.size(22.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("الوكيل الذكي", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Surface(color = VioletSoft, shape = RoundedCornerShape(4.dp)) {
                                    Text("PRO", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = VioletPrimary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                }
                            }
                            Text(
                                "${config.model.substringAfterLast('/').ifBlank { "غير مضبوط" }} ▾ • ${if (rootStatus.first) rootStatus.second else "بدون روت"}",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (currentTab == AgentScreenTab.CHAT) {
                        IconButton(onClick = { vm.newSession() }) {
                            Icon(Icons.Rounded.AddComment, "محادثة جديدة", tint = EmeraldBright)
                        }
                    }
                    IconButton(onClick = { vm.refreshRoot() }) {
                        Icon(Icons.Rounded.Security, "فحص الروت", tint = if (rootStatus.first) EmeraldBright else AmberWarn)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = BgNavBar, tonalElevation = 0.dp) {
                val items = listOf(
                    Triple(AgentScreenTab.CHAT, Icons.Rounded.AutoAwesome, AgentScreenTab.CHAT.titleAr),
                    Triple(AgentScreenTab.SKILLS, Icons.Rounded.AutoFixHigh, AgentScreenTab.SKILLS.titleAr),
                    Triple(AgentScreenTab.TERMINAL, Icons.Rounded.Terminal, AgentScreenTab.TERMINAL.titleAr),
                    Triple(AgentScreenTab.SESSIONS, Icons.Rounded.Forum, AgentScreenTab.SESSIONS.titleAr),
                    Triple(AgentScreenTab.SETTINGS, Icons.Rounded.Settings, AgentScreenTab.SETTINGS.titleAr)
                )
                items.forEach { (tab, icon, label) ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = { Icon(icon, label, modifier = Modifier.size(21.dp)) },
                        label = { Text(label, fontSize = 10.5.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanPrimary,
                            selectedTextColor = CyanPrimary,
                            indicatorColor = CyanSoft,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (currentTab) {
                AgentScreenTab.CHAT -> activeSession?.let {
                    ChatScreen(
                        session = it,
                        config = config,
                        isRunning = isRunning,
                        statusText = statusText,
                        rootStatus = rootStatus,
                        pendingAttachments = pendingAttachments,
                        sharedPrompt = sharedPrompt,
                        vm = vm,
                        onOpenSettings = { currentTab = AgentScreenTab.SETTINGS },
                        onOpenSkills = { currentTab = AgentScreenTab.SKILLS }
                    )
                }
                AgentScreenTab.SKILLS -> SkillsScreen(
                    customSkills = customSkills,
                    vm = vm,
                    onLaunchSkill = { prompt ->
                        currentTab = AgentScreenTab.CHAT
                        vm.sendUserMessage(prompt, clearPendingAttachments = false)
                    }
                )
                AgentScreenTab.TERMINAL -> TerminalScreen(
                    history = terminalHistory,
                    isRunning = terminalRunning,
                    vm = vm,
                    onAskAgent = { prompt ->
                        currentTab = AgentScreenTab.CHAT
                        vm.sendUserMessage(prompt, clearPendingAttachments = false)
                    }
                )
                AgentScreenTab.SESSIONS -> SessionsScreen(
                    sessions = sessions,
                    activeSessionId = activeSessionId,
                    memories = memories,
                    backups = backups,
                    auditLogs = auditLogs,
                    vm = vm,
                    onOpenChat = { currentTab = AgentScreenTab.CHAT }
                )
                AgentScreenTab.SETTINGS -> SettingsScreen(
                    config = config,
                    testing = testing,
                    testResult = testResult,
                    fetchedModels = fetchedModels,
                    fetchingModels = fetchingModels,
                    vm = vm
                )
            }
        }
    }
}
