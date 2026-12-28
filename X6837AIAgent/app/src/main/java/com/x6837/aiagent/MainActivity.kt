package com.x6837.aiagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.agent.AgentScreenTab
import com.x6837.aiagent.ui.screens.*
import com.x6837.aiagent.ui.theme.*

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AgentTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AgentApp(vm)
                }
            }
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
    val isRunning by vm.isRunning.collectAsState()
    val statusText by vm.statusText.collectAsState()
    val toast by vm.toast.collectAsState()
    val testing by vm.testing.collectAsState()
    val testResult by vm.testResult.collectAsState()

    var currentTab by remember { mutableStateOf(AgentScreenTab.CHAT) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Short)
            vm.clearToast()
        }
    }

    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()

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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = CyanPrimary, modifier = Modifier.size(22.dp))
                        Column {
                            Text("الوكيل الذكي", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(
                                "${config.model.ifBlank { "غير مضبوط" }} • ${if (rootStatus.first) rootStatus.second else "بدون روت"}",
                                fontSize = 10.5.sp,
                                color = TextSecondary,
                                maxLines = 1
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
                    Triple(AgentScreenTab.SESSIONS, Icons.Rounded.Forum, AgentScreenTab.SESSIONS.titleAr),
                    Triple(AgentScreenTab.AUDIT, Icons.Rounded.History, AgentScreenTab.AUDIT.titleAr),
                    Triple(AgentScreenTab.SETTINGS, Icons.Rounded.Settings, AgentScreenTab.SETTINGS.titleAr)
                )
                items.forEach { (tab, icon, label) ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = { Icon(icon, label, modifier = Modifier.size(22.dp)) },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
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
                        vm = vm,
                        onOpenSettings = { currentTab = AgentScreenTab.SETTINGS }
                    )
                }
                AgentScreenTab.SESSIONS -> SessionsScreen(
                    sessions = sessions,
                    activeSessionId = activeSessionId,
                    memories = memories,
                    vm = vm,
                    onOpenChat = { currentTab = AgentScreenTab.CHAT }
                )
                AgentScreenTab.AUDIT -> AuditScreen(auditLogs, vm)
                AgentScreenTab.SETTINGS -> SettingsScreen(config, testing, testResult, vm)
            }
        }
    }
}
