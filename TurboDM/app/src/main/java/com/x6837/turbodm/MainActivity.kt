package com.x6837.turbodm

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.ContextCompat
import com.x6837.turbodm.data.DmTab
import com.x6837.turbodm.service.DownloadManagerHub
import com.x6837.turbodm.ui.screens.*
import com.x6837.turbodm.ui.theme.*

class MainActivity : ComponentActivity() {

    private var pendingSharedUrl by mutableStateOf<String?>(null)
    private var clipboardDetectedUrl by mutableStateOf<String?>(null)

    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadManagerHub.init(applicationContext)
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            TurboDmTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TurboDmApp(
                        initialUrlFromShare = pendingSharedUrl,
                        onConsumeShareUrl = { pendingSharedUrl = null },
                        clipboardUrl = clipboardDetectedUrl,
                        onDismissClipboard = { clipboardDetectedUrl = null },
                        onCopy = { text ->
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("TurboDM", text))
                            DownloadManagerHub.postToast("تم النسخ إلى الحافظة.")
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (DownloadManagerHub.settings.value.autoDetectClipboard) {
            checkClipboardForUrl()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val extracted = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        val url = Regex("""https?://\S+""").find(extracted)?.value?.trimEnd('.', ',', ')')
        if (!url.isNullOrBlank()) {
            pendingSharedUrl = url
        }
    }

    private fun checkClipboardForUrl() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val txt = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
        if (txt.startsWith("http://") || txt.startsWith("https://")) {
            val alreadyAdded = DownloadManagerHub.tasks.value.any { it.url == txt }
            if (!alreadyAdded) clipboardDetectedUrl = txt
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TurboDmApp(
    initialUrlFromShare: String?,
    onConsumeShareUrl: () -> Unit,
    clipboardUrl: String?,
    onDismissClipboard: () -> Unit,
    onCopy: (String) -> Unit
) {
    val tasks by DownloadManagerHub.tasks.collectAsState()
    val settings by DownloadManagerHub.settings.collectAsState()
    val toast by DownloadManagerHub.toast.collectAsState()

    var currentTab by remember { mutableStateOf(DmTab.DOWNLOADS) }
    var showAddDialog by remember { mutableStateOf(false) }
    var dialogInitialUrl by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        toast?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Short)
            DownloadManagerHub.clearToast()
        }
    }

    LaunchedEffect(initialUrlFromShare) {
        if (!initialUrlFromShare.isNullOrBlank()) {
            dialogInitialUrl = initialUrlFromShare
            showAddDialog = true
            currentTab = DmTab.DOWNLOADS
            onConsumeShareUrl()
        }
    }

    if (showAddDialog) {
        AddDownloadDialog(
            initialUrl = dialogInitialUrl,
            defaultThreads = settings.defaultThreads,
            onAdd = { url, name, threads, ref, cookies ->
                DownloadManagerHub.enqueue(url, name, threads, ref, cookies = cookies)
                currentTab = DmTab.DOWNLOADS
            },
            onDismiss = {
                showAddDialog = false
                dialogInitialUrl = ""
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Bolt, null, tint = TurboOrange, modifier = Modifier.size(24.dp))
                        Column {
                            Text("تربو داونلود", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(currentTab.titleAr, fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        dialogInitialUrl = clipboardUrl.orEmpty()
                        showAddDialog = true
                    }) {
                        Icon(Icons.Rounded.AddLink, "إضافة رابط", tint = TurboAmber)
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentTab == DmTab.DOWNLOADS) {
                FloatingActionButton(
                    onClick = {
                        dialogInitialUrl = ""
                        showAddDialog = true
                    },
                    containerColor = TurboOrange,
                    contentColor = BgObsidian
                ) {
                    Icon(Icons.Rounded.Add, "إضافة تحميل")
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = BgNavBar, tonalElevation = 0.dp) {
                val items = listOf(
                    Triple(DmTab.DOWNLOADS, Icons.Rounded.Download, DmTab.DOWNLOADS.titleAr),
                    Triple(DmTab.BROWSER, Icons.Rounded.Language, DmTab.BROWSER.titleAr),
                    Triple(DmTab.FILES, Icons.Rounded.Folder, DmTab.FILES.titleAr),
                    Triple(DmTab.SETTINGS, Icons.Rounded.Settings, DmTab.SETTINGS.titleAr)
                )
                items.forEach { (tab, icon, label) ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = { Icon(icon, label, modifier = Modifier.size(22.dp)) },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TurboOrange,
                            selectedTextColor = TurboOrange,
                            indicatorColor = TurboSoft,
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
                DmTab.DOWNLOADS -> DownloadsScreen(
                    tasks = tasks,
                    settings = settings,
                    clipboardUrl = clipboardUrl,
                    onDismissClipboard = onDismissClipboard,
                    onAddUrlClick = { u ->
                        dialogInitialUrl = u
                        showAddDialog = true
                    },
                    onCopy = onCopy
                )
                DmTab.BROWSER -> BrowserScreen(settings) {
                    currentTab = DmTab.DOWNLOADS
                }
                DmTab.FILES -> FilesScreen(tasks)
                DmTab.SETTINGS -> SettingsScreen(settings, onCopy)
            }
        }
    }
}
