package com.x6837.rootpro.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.MainViewModel
import com.x6837.rootpro.data.AppEntry
import com.x6837.rootpro.data.MagiskModule
import com.x6837.rootpro.ui.components.*
import com.x6837.rootpro.ui.theme.*

@Composable
fun ModulesScreen(
    modules: List<MagiskModule>,
    apps: List<AppEntry>,
    appsLoaded: Boolean,
    vm: MainViewModel
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Magisk modules, 1=App freezer
    var appQuery by remember { mutableStateOf("") }
    var appFilter by remember { mutableIntStateOf(0) } // 0=all, 1=user, 2=system, 3=frozen
    var pendingFreeze by remember { mutableStateOf<AppEntry?>(null) }

    pendingFreeze?.let { target ->
        val actionLabel = if (target.isEnabled) "تجميد" else "فك تجميد"
        ConfirmActionDialog(
            title = "$actionLabel التطبيق",
            message = "هل تريد $actionLabel \"${target.label}\" (${target.packageName})؟\n${if (target.isSystem && target.isEnabled) "تحذير: هذا تطبيق نظام، تأكد قبل تجميده." else ""}",
            confirmLabel = actionLabel,
            isDanger = target.isSystem && target.isEnabled,
            onConfirm = { vm.setAppEnabled(target, !target.isEnabled) },
            onDismiss = { pendingFreeze = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickActionChip("وحدات Magisk (${modules.size})", Icons.Rounded.Extension, selected = subTab == 0) {
                subTab = 0
            }
            QuickActionChip("مجمّد التطبيقات", Icons.Rounded.AcUnit, selected = subTab == 1) {
                subTab = 1
                vm.loadAppsIfNeeded()
            }
        }
        Spacer(Modifier.height(10.dp))

        if (subTab == 0) {
            if (modules.isEmpty()) {
                SectionCard("لا توجد وحدات", icon = Icons.Rounded.Extension, iconTint = AmberWarn) {
                    Text("لم يُعثر على وحدات في /data/adb/modules أو أن الروت غير متوفر.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    QuickActionChip("تحديث", Icons.Rounded.Refresh, accent = CyanAccent) { vm.refreshModules() }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "أعد تشغيل الجهاز بعد تغيير حالة الوحدات.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            IconButton(onClick = { vm.refreshModules() }) {
                                Icon(Icons.Rounded.Refresh, null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    items(modules, key = { it.id }) { mod ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    mod.markedRemove -> RedDanger.copy(alpha = 0.5f)
                                    mod.enabled -> EmeraldPrimary.copy(alpha = 0.3f)
                                    else -> BorderSubtle
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mod.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(Modifier.height(2.dp))
                                        LtrText("${mod.version} • ${mod.author}", color = TextMuted, fontSize = 11)
                                    }
                                    Switch(
                                        checked = mod.enabled && !mod.markedRemove,
                                        enabled = !mod.markedRemove,
                                        onCheckedChange = { vm.toggleModuleEnabled(mod) },
                                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                                    )
                                }
                                if (mod.description.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        mod.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (mod.hasAction) {
                                        QuickActionChip("تشغيل Action", Icons.Rounded.PlayArrow, accent = EmeraldPrimary) {
                                            vm.runModuleAction(mod)
                                        }
                                    }
                                    if (mod.hasService) {
                                        QuickActionChip("service.sh", Icons.Rounded.Code, accent = CyanAccent) {
                                            vm.viewModuleScript(mod, "service.sh")
                                        }
                                    }
                                    if (mod.hasPostFsData) {
                                        QuickActionChip("post-fs", Icons.Rounded.Code, accent = AmberWarn) {
                                            vm.viewModuleScript(mod, "post-fs-data.sh")
                                        }
                                    }
                                    QuickActionChip(
                                        if (mod.markedRemove) "تراجع حذف" else "حذف",
                                        Icons.Rounded.DeleteOutline,
                                        accent = RedDanger
                                    ) {
                                        vm.toggleModuleRemove(mod)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = appQuery,
                onValueChange = { appQuery = it },
                placeholder = { Text("ابحث باسم التطبيق أو الحزمة...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TextSecondary) },
                trailingIcon = {
                    IconButton(onClick = { vm.loadAppsIfNeeded(force = true) }) {
                        Icon(Icons.Rounded.Refresh, null, tint = CyanAccent)
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickActionChip("الكل", selected = appFilter == 0) { appFilter = 0 }
                QuickActionChip("المستخدم", selected = appFilter == 1) { appFilter = 1 }
                QuickActionChip("النظام", selected = appFilter == 2) { appFilter = 2 }
                QuickActionChip("المجمّدة", selected = appFilter == 3, accent = AmberWarn) { appFilter = 3 }
            }
            Spacer(Modifier.height(8.dp))

            if (!appsLoaded) {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EmeraldPrimary)
                }
            } else {
                val filtered = remember(apps, appQuery, appFilter) {
                    apps.filter { app ->
                        val matchFilter = when (appFilter) {
                            1 -> !app.isSystem
                            2 -> app.isSystem
                            3 -> !app.isEnabled
                            else -> true
                        }
                        val matchQuery = appQuery.isBlank() ||
                            app.label.contains(appQuery, true) ||
                            app.packageName.contains(appQuery, true)
                        matchFilter && matchQuery
                    }
                }
                Text("العدد: ${filtered.size}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (!app.isEnabled) AmberWarn.copy(alpha = 0.45f) else BorderSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        LtrText(app.packageName, color = TextMuted, fontSize = 11)
                                    }
                                    StatusPill(
                                        label = when {
                                            !app.isEnabled -> "مجمّد"
                                            app.isSystem -> "نظام"
                                            else -> "مستخدم"
                                        },
                                        color = when {
                                            !app.isEnabled -> AmberWarn
                                            app.isSystem -> CyanAccent
                                            else -> EmeraldBright
                                        }
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    QuickActionChip(
                                        if (app.isEnabled) "تجميد" else "تفعيل",
                                        if (app.isEnabled) Icons.Rounded.AcUnit else Icons.Rounded.CheckCircle,
                                        accent = if (app.isEnabled) AmberWarn else EmeraldPrimary
                                    ) { pendingFreeze = app }
                                    QuickActionChip("إيقاف", Icons.Rounded.Stop, accent = RedDanger) {
                                        vm.forceStopApp(app)
                                    }
                                    QuickActionChip("مسح كاش", Icons.Rounded.CleaningServices, accent = CyanAccent) {
                                        vm.clearAppCache(app)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
