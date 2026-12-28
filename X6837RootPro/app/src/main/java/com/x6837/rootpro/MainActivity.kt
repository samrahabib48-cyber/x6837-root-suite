package com.x6837.rootpro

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.data.AppTab
import com.x6837.rootpro.ui.components.OutputModalDialog
import com.x6837.rootpro.ui.components.PowerMenuDialog
import com.x6837.rootpro.ui.screens.*
import com.x6837.rootpro.ui.theme.*

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RootProTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    RootProApp(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RootProApp(vm: MainViewModel) {
    val rootInfo by vm.rootInfo.collectAsState()
    val snapshot by vm.snapshot.collectAsState()
    val isLoading by vm.isLoading.collectAsState()
    val isBusy by vm.isBusy.collectAsState()
    val message by vm.message.collectAsState()
    val toolboxLog by vm.toolboxLog.collectAsState()
    val toolboxFiles by vm.toolboxFiles.collectAsState()
    val allProps by vm.allProps.collectAsState()
    val modules by vm.modules.collectAsState()
    val apps by vm.apps.collectAsState()
    val appsLoaded by vm.appsLoaded.collectAsState()
    val terminalOutput by vm.terminalOutput.collectAsState()
    val outputModal by vm.outputModal.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showPowerMenu by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            vm.clearMessage()
        }
    }

    outputModal?.let { modal ->
        OutputModalDialog(
            state = modal,
            onCopy = { vm.copyToClipboard(modal.title, modal.content) },
            onDismiss = { vm.dismissModal() }
        )
    }

    if (showPowerMenu) {
        PowerMenuDialog(
            onAction = { vm.powerAction(it) },
            onDismiss = { showPowerMenu = false }
        )
    }

    Scaffold(
        containerColor = BgObsidian,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = BgSurfaceElevated,
                    contentColor = TextPrimary
                )
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BgObsidian,
                    titleContentColor = TextPrimary
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                "مدير الروت الاحترافي",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                currentTab.titleAr,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                },
                actions = {
                    if (isBusy || isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(20.dp)
                                .padding(end = 4.dp),
                            strokeWidth = 2.dp,
                            color = EmeraldPrimary
                        )
                    }
                    IconButton(onClick = { vm.refreshSnapshot() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = CyanAccent)
                    }
                    IconButton(onClick = { showPowerMenu = true }) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "طاقة", tint = AmberWarn)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = BgNavBar,
                tonalElevation = 0.dp
            ) {
                val items: List<Triple<AppTab, ImageVector, String>> = listOf(
                    Triple(AppTab.DASHBOARD, Icons.Rounded.Dashboard, AppTab.DASHBOARD.titleAr),
                    Triple(AppTab.KERNEL, Icons.Rounded.Memory, AppTab.KERNEL.titleAr),
                    Triple(AppTab.PROPS, Icons.Rounded.Description, AppTab.PROPS.titleAr),
                    Triple(AppTab.MODULES, Icons.Rounded.Extension, AppTab.MODULES.titleAr),
                    Triple(AppTab.TOOLS, Icons.Rounded.Build, AppTab.TOOLS.titleAr)
                )
                items.forEach { (tab, icon, label) ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            currentTab = tab
                            vm.setCurrentTab(tab)
                        },
                        icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = EmeraldBright,
                            selectedTextColor = EmeraldBright,
                            indicatorColor = EmeraldSoft,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isLoading && !rootInfo.hasRoot && rootInfo.manager == "جاري الفحص...") {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = EmeraldPrimary)
                    Text("جاري فحص صلاحيات الروت...", color = TextSecondary)
                }
            } else {
                when (currentTab) {
                    AppTab.DASHBOARD -> DashboardScreen(rootInfo, snapshot, modules.size, vm)
                    AppTab.KERNEL -> KernelScreen(snapshot, vm)
                    AppTab.PROPS -> PropsScreen(snapshot, toolboxLog, toolboxFiles, allProps, vm)
                    AppTab.MODULES -> ModulesScreen(modules, apps, appsLoaded, vm)
                    AppTab.TOOLS -> ToolsScreen(snapshot, terminalOutput, vm) { showPowerMenu = true }
                }
            }
        }
    }
}
