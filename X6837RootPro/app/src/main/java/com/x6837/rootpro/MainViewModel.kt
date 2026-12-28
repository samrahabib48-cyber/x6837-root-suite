package com.x6837.rootpro

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.x6837.rootpro.core.RootInfo
import com.x6837.rootpro.core.RootShell
import com.x6837.rootpro.core.ShellResult
import com.x6837.rootpro.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class OutputModalState(
    val title: String,
    val content: String,
    val isError: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx: Context get() = getApplication<Application>().applicationContext

    private val _rootInfo = MutableStateFlow(
        RootInfo(false, "جاري الفحص...", "-", "-", "-", null)
    )
    val rootInfo: StateFlow<RootInfo> = _rootInfo.asStateFlow()

    private val _snapshot = MutableStateFlow(SystemSnapshot())
    val snapshot: StateFlow<SystemSnapshot> = _snapshot.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _toolboxLog = MutableStateFlow("")
    val toolboxLog: StateFlow<String> = _toolboxLog.asStateFlow()

    private val _toolboxFiles = MutableStateFlow<List<String>>(emptyList())
    val toolboxFiles: StateFlow<List<String>> = _toolboxFiles.asStateFlow()

    private val _allProps = MutableStateFlow<List<PropItem>>(emptyList())
    val allProps: StateFlow<List<PropItem>> = _allProps.asStateFlow()

    private val _modules = MutableStateFlow<List<MagiskModule>>(emptyList())
    val modules: StateFlow<List<MagiskModule>> = _modules.asStateFlow()

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _appsLoaded = MutableStateFlow(false)
    val appsLoaded: StateFlow<Boolean> = _appsLoaded.asStateFlow()

    private val _terminalOutput = MutableStateFlow("جاهز لتنفيذ أوامر الروت...\n")
    val terminalOutput: StateFlow<String> = _terminalOutput.asStateFlow()

    private val _outputModal = MutableStateFlow<OutputModalState?>(null)
    val outputModal: StateFlow<OutputModalState?> = _outputModal.asStateFlow()

    private var activeTab: AppTab = AppTab.DASHBOARD

    init {
        initialize()
        startLivePolling()
    }

    fun setCurrentTab(tab: AppTab) {
        activeTab = tab
        if (_rootInfo.value.hasRoot) {
            when (tab) {
                AppTab.PROPS -> {
                    if (_toolboxLog.value.isBlank()) refreshToolboxLog()
                    if (_allProps.value.isEmpty()) refreshAllProps()
                }
                AppTab.MODULES -> {
                    if (_modules.value.isEmpty()) refreshModules()
                }
                else -> Unit
            }
        }
    }

    fun initialize() {
        viewModelScope.launch {
            _isLoading.value = true
            val info = RootShell.detectRoot()
            _rootInfo.value = info
            if (info.hasRoot) {
                val snap = DeviceInspector.collectSnapshot(ctx)
                _snapshot.value = snap
                _modules.value = ToolboxManager.listMagiskModules()
                _toolboxLog.value = ToolboxManager.readToolboxLog()
                _toolboxFiles.value = ToolboxManager.listToolboxFiles()
            }
            _isLoading.value = false
        }
    }

    private fun startLivePolling() {
        viewModelScope.launch {
            while (true) {
                delay(4_500L)
                if (_rootInfo.value.hasRoot && !_isBusy.value && (activeTab == AppTab.DASHBOARD || activeTab == AppTab.KERNEL)) {
                    _snapshot.value = DeviceInspector.collectSnapshot(ctx)
                }
            }
        }
    }

    fun refreshSnapshot() {
        if (!_rootInfo.value.hasRoot) {
            initialize()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _snapshot.value = DeviceInspector.collectSnapshot(ctx)
            _isBusy.value = false
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun dismissModal() {
        _outputModal.value = null
    }

    private fun runAction(
        successMsg: String,
        refreshSnap: Boolean = true,
        showModalOnOutput: Boolean = false,
        modalTitle: String = "النتيجة",
        block: suspend () -> ShellResult
    ) {
        if (!_rootInfo.value.hasRoot) {
            _message.value = "صلاحية الروت غير متاحة."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = block()
            if (showModalOnOutput) {
                _outputModal.value = OutputModalState(
                    title = modalTitle,
                    content = res.combinedOutput.ifBlank { if (res.isSuccess) successMsg else "فشل التنفيذ." },
                    isError = !res.isSuccess
                )
            } else {
                _message.value = if (res.isSuccess) successMsg
                else "فشل: ${res.stderr.ifBlank { res.stdout.ifBlank { "خطأ غير معروف" } }}"
            }
            if (refreshSnap) {
                _snapshot.value = DeviceInspector.collectSnapshot(ctx)
            }
            _isBusy.value = false
        }
    }

    // Kernel & Profiles
    fun applyProfile(profile: String, labelAr: String) = runAction("تم تفعيل وضع: $labelAr") {
        ToolboxManager.applyProfile(profile, _snapshot.value)
    }

    fun setCpuGovernor(cluster: CpuCluster, gov: String) = runAction("تم ضبط ${cluster.id} على $gov") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setCpuGovernor(cluster, gov)
    }

    fun setCpuMinFreq(cluster: CpuCluster, freqKhz: Long) = runAction("تم ضبط أقل تردد لـ ${cluster.id}") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setCpuMinFreq(cluster, freqKhz)
    }

    fun setCpuMaxFreq(cluster: CpuCluster, freqKhz: Long) = runAction("تم ضبط أعلى تردد لـ ${cluster.id}") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setCpuMaxFreq(cluster, freqKhz)
    }

    fun setGpuGovernor(gov: String) = runAction("تم ضبط حاكم الرسوميات على $gov") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setGpuGovernor(_snapshot.value.gpu, gov)
    }

    fun setIoScheduler(sch: String) = runAction("تم ضبط المُجدوِل على $sch") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setIoScheduler(_snapshot.value.io, sch)
    }

    fun setReadAhead(kb: Int) = runAction("تم ضبط read_ahead على ${kb}KB") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setReadAhead(_snapshot.value.io, kb)
    }

    fun setVmParam(name: String, value: Int, labelAr: String) = runAction("تم ضبط $labelAr على $value") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setVmParam(name, value)
    }

    fun setTcpAlgorithm(algo: String) = runAction("تم ضبط TCP على $algo") {
        ToolboxManager.ensureBackup(_snapshot.value)
        ToolboxManager.setTcpAlgorithm(algo)
    }

    fun setBypassCharging(enable: Boolean) = runAction(
        if (enable) "تم تفعيل الشحن المباشر — لا تنسَ إطفاءه قبل فصل الكابل" else "تم إيقاف الشحن المباشر"
    ) {
        ToolboxManager.setBypassCharging(_snapshot.value.battery, enable)
    }

    fun setThermalDisabled(disable: Boolean) = runAction(
        if (disable) "تم إيقاف التحكم الحراري مؤقتاً (راقب الحرارة!)" else "تم إعادة تفعيل التحكم الحراري"
    ) {
        ToolboxManager.setThermalThrottlingDisabled(_snapshot.value.thermal, disable)
    }

    fun controlLaya(action: String) = runAction("تم إرسال أمر Laya", showModalOnOutput = true, modalTitle = "Laya Battery Monitor") {
        ToolboxManager.controlLaya(action)
    }

    fun toggleBootScript(enable: Boolean) = runAction(
        if (enable) "تم حفظ سكربت الإقلاع مع حماية ضد Bootloop" else "تمت إزالة سكربت الإقلاع"
    ) {
        if (enable) ToolboxManager.installBootScript(_snapshot.value)
        else ToolboxManager.removeBootScript()
    }

    fun viewBootScript() {
        viewModelScope.launch {
            val content = RootShell.readFile(ToolboxManager.BOOT_SCRIPT) ?: "لا يوجد سكربت إقلاع مثبّت حالياً."
            val log = RootShell.readFile(ToolboxManager.BOOT_LOG)
            val full = if (!log.isNullOrBlank()) "$content\n\n=== سجل الإقلاع (boot.log) ===\n$log" else content
            _outputModal.value = OutputModalState("سكربت الإقلاع المحمي", full)
        }
    }

    // Toolbox & Props
    fun refreshToolboxLog() {
        viewModelScope.launch {
            _toolboxLog.value = ToolboxManager.readToolboxLog()
            _toolboxFiles.value = ToolboxManager.listToolboxFiles()
        }
    }

    fun clearToolboxLog() = runAction("تم تفريغ service.log") {
        val r = ToolboxManager.clearToolboxLog()
        _toolboxLog.value = ToolboxManager.readToolboxLog()
        r
    }

    fun viewToolboxFile(fileName: String) {
        viewModelScope.launch {
            val content = RootShell.readFile("${ToolboxManager.TOOLBOX_DIR}/$fileName")
                ?: "تعذّرت قراءة الملف."
            _outputModal.value = OutputModalState(fileName, content)
        }
    }

    fun refreshAllProps() {
        viewModelScope.launch {
            _isBusy.value = true
            _allProps.value = ToolboxManager.readAllProps()
            _isBusy.value = false
        }
    }

    fun setProp(key: String, value: String) = runAction("تم تحديث الخاصية $key") {
        val r = RootShell.setProp(key, value, useResetprop = true)
        if (r.isSuccess) _allProps.value = ToolboxManager.readAllProps()
        r
    }

    fun deleteProp(key: String) = runAction("تم حذف الخاصية $key") {
        val r = RootShell.deleteProp(key)
        if (r.isSuccess) _allProps.value = ToolboxManager.readAllProps()
        r
    }

    // Modules
    fun refreshModules() {
        viewModelScope.launch {
            _isBusy.value = true
            _modules.value = ToolboxManager.listMagiskModules()
            _isBusy.value = false
        }
    }

    fun toggleModuleEnabled(mod: MagiskModule) = runAction(
        if (mod.enabled) "تم تعطيل ${mod.name} (أعد التشغيل للتطبيق)" else "تم تفعيل ${mod.name} (أعد التشغيل للتطبيق)",
        refreshSnap = false
    ) {
        val r = ToolboxManager.toggleModuleEnabled(mod)
        _modules.value = ToolboxManager.listMagiskModules()
        r
    }

    fun toggleModuleRemove(mod: MagiskModule) = runAction(
        if (mod.markedRemove) "تم إلغاء حذف ${mod.name}" else "تم تحديد ${mod.name} للحذف عند إعادة التشغيل",
        refreshSnap = false
    ) {
        val r = ToolboxManager.toggleModuleRemove(mod)
        _modules.value = ToolboxManager.listMagiskModules()
        r
    }

    fun runModuleAction(mod: MagiskModule) = runAction(
        "اكتمل action.sh",
        refreshSnap = false,
        showModalOnOutput = true,
        modalTitle = "action.sh — ${mod.name}"
    ) {
        ToolboxManager.runModuleAction(mod)
    }

    fun viewModuleScript(mod: MagiskModule, fileName: String) {
        viewModelScope.launch {
            val content = RootShell.readFile("${mod.path}/$fileName") ?: "الملف غير موجود."
            _outputModal.value = OutputModalState("${mod.name} / $fileName", content)
        }
    }

    // Apps Freezer
    fun loadAppsIfNeeded(force: Boolean = false) {
        if (_appsLoaded.value && !force) return
        viewModelScope.launch {
            _isBusy.value = true
            _apps.value = ToolboxManager.listInstalledApps(ctx)
            _appsLoaded.value = true
            _isBusy.value = false
        }
    }

    fun setAppEnabled(app: AppEntry, enable: Boolean) = runAction(
        if (enable) "تم فك تجميد ${app.label}" else "تم تجميد ${app.label}",
        refreshSnap = false
    ) {
        val r = ToolboxManager.setAppEnabled(app.packageName, enable)
        if (r.isSuccess) _apps.value = ToolboxManager.listInstalledApps(ctx)
        r
    }

    fun forceStopApp(app: AppEntry) = runAction("تم إيقاف ${app.label} إجبارياً", refreshSnap = false) {
        ToolboxManager.forceStopApp(app.packageName)
    }

    fun clearAppCache(app: AppEntry) = runAction("تم تنظيف كاش ${app.label}", refreshSnap = false) {
        ToolboxManager.clearAppCache(app.packageName)
    }

    // Tools
    fun silenceMtkLogs(bufferSize: String) = runAction("تم تقليل السجلات وضبط الحجم", showModalOnOutput = true, modalTitle = "ضبط السجلات") {
        ToolboxManager.silenceMtkLogs(bufferSize)
    }

    fun setLogcatBuffer(size: String) = runAction("تم ضبط حجم السجل على $size") {
        ToolboxManager.setLogcatBuffer(size)
    }

    fun runCleanup() = runAction("اكتمل التنظيف", showModalOnOutput = true, modalTitle = "نتيجة التنظيف") {
        ToolboxManager.runCleanup()
    }

    fun runFstrim() = runAction("اكتمل تحسين الذاكرة (fstrim)", showModalOnOutput = true, modalTitle = "نتيجة fstrim") {
        ToolboxManager.runFstrim()
    }

    fun setPrivateDns(mode: String, host: String = "", labelAr: String) = runAction("تم ضبط DNS: $labelAr") {
        ToolboxManager.setPrivateDns(mode, host)
    }

    fun setAnimationScale(scale: String) = runAction("تم ضبط سرعة الحركات على ${scale}x") {
        ToolboxManager.setAnimationScale(scale)
    }

    fun powerAction(mode: String) {
        viewModelScope.launch {
            ToolboxManager.powerAction(mode)
        }
    }

    fun runTerminalCommand(cmd: String) {
        val clean = cmd.trim()
        if (clean.isBlank()) return
        if (!_rootInfo.value.hasRoot) {
            _message.value = "صلاحية الروت غير متاحة."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _terminalOutput.value = _terminalOutput.value.trimEnd() + "\n# $clean\n"
            val r = RootShell.exec(clean, timeoutMs = 20_000L)
            val body = r.combinedOutput.ifBlank { if (r.isSuccess) "(تم بدون مخرجات)" else "(رمز الخروج: ${r.exitCode})" }
            _terminalOutput.value += "$body\n"
            _isBusy.value = false
        }
    }

    fun clearTerminal() {
        _terminalOutput.value = "جاهز لتنفيذ أوامر الروت...\n"
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        _message.value = "تم النسخ إلى الحافظة."
    }

    fun exportDiagnosticReport() {
        viewModelScope.launch {
            _isBusy.value = true
            val report = ToolboxManager.buildDiagnosticReport(_rootInfo.value, _snapshot.value, _modules.value)
            _isBusy.value = false
            shareTextFile("x6837_diagnostic_report.txt", report, "تقرير تشخيص الجهاز")
        }
    }

    fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun shareTextFile(fileName: String, content: String, chooserTitle: String) {
        try {
            val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, fileName).apply { writeText(content) }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            shareText(chooserTitle, content)
        }
    }
}
