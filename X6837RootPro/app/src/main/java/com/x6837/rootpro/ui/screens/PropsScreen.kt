package com.x6837.rootpro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.MainViewModel
import com.x6837.rootpro.data.PropItem
import com.x6837.rootpro.data.SystemSnapshot
import com.x6837.rootpro.ui.components.*
import com.x6837.rootpro.ui.theme.*

@Composable
fun PropsScreen(
    snap: SystemSnapshot,
    toolboxLog: String,
    toolboxFiles: List<String>,
    allProps: List<PropItem>,
    vm: MainViewModel
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=service.log, 1=quick props, 2=all props
    var propQuery by remember { mutableStateOf("") }
    var editingProp by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showAddProp by remember { mutableStateOf(false) }
    var confirmClearLog by remember { mutableStateOf(false) }

    if (confirmClearLog) {
        ConfirmActionDialog(
            title = "تفريغ service.log",
            message = "سيتم حفظ نسخة احتياطية في /data/adb/x6837_rootpro/service.log.bak قبل التفريغ. هل تريد المتابعة؟",
            confirmLabel = "تفريغ",
            isDanger = true,
            onConfirm = { vm.clearToolboxLog() },
            onDismiss = { confirmClearLog = false }
        )
    }

    editingProp?.let { (key, initial) ->
        EditPropDialog(
            key = key,
            initialValue = initial,
            isNew = false,
            onSave = { k, v -> vm.setProp(k, v) },
            onDelete = { vm.deleteProp(key) },
            onDismiss = { editingProp = null }
        )
    }

    if (showAddProp) {
        EditPropDialog(
            key = "",
            initialValue = "",
            isNew = true,
            onSave = { k, v -> vm.setProp(k, v) },
            onDelete = null,
            onDismiss = { showAddProp = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionChip("سجل Toolbox", Icons.Rounded.Article, selected = subTab == 0) { subTab = 0 }
            QuickActionChip("خصائص سريعة", Icons.Rounded.Tune, selected = subTab == 1) { subTab = 1 }
            QuickActionChip("كل الخصائص", Icons.Rounded.ListAlt, selected = subTab == 2) {
                subTab = 2
                if (allProps.isEmpty()) vm.refreshAllProps()
            }
        }
        Spacer(Modifier.height(10.dp))

        when (subTab) {
            0 -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        SectionCard(
                            title = "service.log",
                            icon = Icons.Rounded.Description,
                            iconTint = EmeraldPrimary,
                            trailing = {
                                Row {
                                    IconButton(onClick = { vm.refreshToolboxLog() }) {
                                        Icon(Icons.Rounded.Refresh, null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { vm.copyToClipboard("service.log", toolboxLog) }) {
                                        Icon(Icons.Rounded.ContentCopy, null, tint = EmeraldBright, modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { confirmClearLog = true }) {
                                        Icon(Icons.Rounded.DeleteOutline, null, tint = RedDanger, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        ) {
                            Surface(
                                color = BgObsidian,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp, max = 380.dp)
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = toolboxLog.ifBlank { "اضغط تحديث لقراءة /data/adb/x6837_toolbox/service.log" },
                                        color = EmeraldBright,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (toolboxFiles.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "ملفات مجلد x6837_toolbox",
                                icon = Icons.Rounded.Folder,
                                iconTint = AmberWarn
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    toolboxFiles.forEach { file ->
                                        Surface(
                                            color = BgSurfaceElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { vm.viewToolboxFile(file) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                LtrText(file, fontSize = 12, color = TextPrimary)
                                                Icon(Icons.Rounded.Visibility, null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        SectionCard(
                            title = "تعديل سريع (resetprop)",
                            icon = Icons.Rounded.EditAttributes,
                            iconTint = CyanAccent,
                            trailing = {
                                QuickActionChip("إضافة خاصية", Icons.Rounded.Add, accent = EmeraldPrimary) {
                                    showAddProp = true
                                }
                            }
                        ) {
                            Text(
                                "اضغط على أي خاصية لتعديلها عبر resetprop. تذكّر أن بعض التطبيقات تستخدم فحصاً عتادياً (TEE) لا يتأثر بتغيير الخصائص وحده.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    val presets = listOf(
                        "ro.boot.verifiedbootstate" to snap.bootProps.verifiedBootState,
                        "ro.boot.vbmeta.device_state" to snap.bootProps.vbmetaDeviceState,
                        "ro.boot.flash.locked" to snap.bootProps.flashLocked,
                        "ro.warranty_bit" to snap.bootProps.warrantyBit,
                        "ro.product.model" to snap.bootProps.productModel,
                        "ro.debuggable" to snap.bootProps.debuggable,
                        "persist.logd.logpersistd" to snap.logStatus.logPersist,
                        "log.tag.CamAp_TZServiceProxy" to snap.logStatus.camApTag,
                        "log.tag.aegean_SchedCapHIDL" to snap.logStatus.aegeanTag,
                        "log.tag.libPowerHal" to snap.logStatus.powerHalTag
                    )
                    items(presets) { (k, v) ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingProp = k to v }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    LtrText(k, color = CyanAccent, fontSize = 12, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(3.dp))
                                    LtrText(v.ifBlank { "(فارغ)" }, color = TextPrimary, fontSize = 12)
                                }
                                Icon(Icons.Rounded.Edit, null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            2 -> {
                OutlinedTextField(
                    value = propQuery,
                    onValueChange = { propQuery = it },
                    placeholder = { Text("ابحث عن اسم أو قيمة خاصية...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TextSecondary) },
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showAddProp = true }) {
                                Icon(Icons.Rounded.Add, null, tint = EmeraldBright)
                            }
                            IconButton(onClick = { vm.refreshAllProps() }) {
                                Icon(Icons.Rounded.Refresh, null, tint = CyanAccent)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                val filtered = remember(allProps, propQuery) {
                    if (propQuery.isBlank()) allProps.take(150)
                    else allProps.filter {
                        it.key.contains(propQuery, true) || it.value.contains(propQuery, true)
                    }.take(200)
                }
                Text("النتائج المعروضة: ${filtered.size} من ${allProps.size}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { it.key }) { item ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingProp = item.key to item.value }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                LtrText(item.key, color = CyanAccent, fontSize = 11, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                LtrText(item.value.ifBlank { "(فارغ)" }, color = TextPrimary, fontSize = 11, maxLines = 2)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditPropDialog(
    key: String,
    initialValue: String,
    isNew: Boolean,
    onSave: (String, String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var propKey by remember { mutableStateOf(key) }
    var propVal by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgSurface,
        title = {
            Text(if (isNew) "إضافة خاصية جديدة" else "تعديل الخاصية", style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = propKey,
                        onValueChange = { propKey = it },
                        enabled = isNew,
                        label = { Text("اسم الخاصية") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = propVal,
                        onValueChange = { propVal = it },
                        label = { Text("القيمة") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (propKey.isNotBlank()) {
                        onSave(propKey.trim(), propVal.trim())
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = BgObsidian)
            ) {
                Text("حفظ", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = {
                        onDelete()
                        onDismiss()
                    }) {
                        Text("حذف", color = RedDanger)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("إلغاء", color = TextSecondary)
                }
            }
        }
    )
}
