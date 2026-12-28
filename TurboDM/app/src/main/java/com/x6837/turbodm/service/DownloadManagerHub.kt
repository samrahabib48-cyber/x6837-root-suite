package com.x6837.turbodm.service

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.x6837.turbodm.core.MultiSegmentDownloader
import com.x6837.turbodm.core.PublicExporter
import com.x6837.turbodm.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object DownloadManagerHub {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val _settings = MutableStateFlow(DmSettings())
    val settings: StateFlow<DmSettings> = _settings.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var lastPersistMs: Long = 0L

    fun init(context: Context) {
        if (appCtx != null) return
        val ctx = context.applicationContext
        appCtx = ctx
        _settings.value = DownloadStore.loadSettings(ctx)
        _tasks.value = DownloadStore.loadTasks(ctx)
    }

    fun clearToast() { _toast.value = null }
    fun postToast(msg: String) { _toast.value = msg }

    fun updateSettings(s: DmSettings) {
        val ctx = appCtx ?: return
        _settings.value = s
        DownloadStore.saveSettings(ctx, s)
        pumpQueue()
    }

    fun enqueue(
        url: String,
        customName: String = "",
        threads: Int? = null,
        referer: String = "",
        userAgent: String = "",
        cookies: String = "",
        mimeType: String = ""
    ) {
        val ctx = appCtx ?: return
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            _toast.value = "الرابط يجب أن يبدأ بـ http:// أو https://"
            return
        }
        val isHls = FormatUtils.isHlsUrl(cleanUrl, mimeType)
        val name = FormatUtils.sanitizeFileName(
            customName.ifBlank { FormatUtils.guessFileName(cleanUrl) }.let {
                if (isHls && !it.endsWith(".ts", true)) "${it.removeSuffix(".m3u8")}.ts" else it
            }
        )
        val cat = if (isHls) DownloadCategory.VIDEO else FormatUtils.detectCategory(name, mimeType)
        val workDir = File(ctx.getExternalFilesDir("Downloads"), cat.folderName).apply { mkdirs() }
        val localFile = File(workDir, name)

        val task = DownloadTask(
            url = cleanUrl,
            fileName = name,
            localPath = localFile.absolutePath,
            category = cat,
            mimeType = mimeType,
            threads = (threads ?: _settings.value.defaultThreads).coerceIn(1, 16),
            isHls = isHls,
            referer = referer,
            userAgent = userAgent.ifBlank { _settings.value.userAgent },
            cookies = cookies,
            status = DownloadStatus.QUEUED
        )

        _tasks.value = listOf(task) + _tasks.value
        persistNow()
        _toast.value = "أُضيف إلى التحميلات: $name"
        pumpQueue()
    }

    fun pause(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) {
            if (it.status in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED, DownloadStatus.MERGING)) {
                it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L)
            } else it
        }
        persistNow()
        stopServiceIfIdle()
    }

    fun resume(taskId: String) {
        val t = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (t.status == DownloadStatus.COMPLETED) return
        updateTask(taskId) { it.copy(status = DownloadStatus.QUEUED, errorMessage = "") }
        persistNow()
        pumpQueue()
    }

    fun pauseAll() {
        activeJobs.keys.toList().forEach { pause(it) }
        _tasks.value = _tasks.value.map {
            if (it.status == DownloadStatus.QUEUED) it.copy(status = DownloadStatus.PAUSED) else it
        }
        persistNow()
    }

    fun resumeAll() {
        _tasks.value = _tasks.value.map {
            if (it.status in setOf(DownloadStatus.PAUSED, DownloadStatus.FAILED)) it.copy(status = DownloadStatus.QUEUED, errorMessage = "")
            else it
        }
        persistNow()
        pumpQueue()
    }

    fun remove(taskId: String, deleteFile: Boolean) {
        activeJobs.remove(taskId)?.cancel()
        val task = _tasks.value.firstOrNull { it.id == taskId }
        if (deleteFile && task != null) {
            runCatching { File(task.localPath).delete() }
            runCatching { File(File(task.localPath).parentFile, ".hls_${task.id}").deleteRecursively() }
        }
        _tasks.value = _tasks.value.filterNot { it.id == taskId }
        persistNow()
        stopServiceIfIdle()
    }

    fun computeSha256(taskId: String) {
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        scope.launch {
            val hash = MultiSegmentDownloader.computeSha256(task.localPath)
            updateTask(taskId) { it.copy(sha256 = hash) }
            persistNow()
            _toast.value = "تم حساب SHA-256"
        }
    }

    fun activeCount(): Int = activeJobs.size
    fun totalSpeed(): Long = _tasks.value.filter { it.status == DownloadStatus.DOWNLOADING }.sumOf { it.speedBytesPerSec }

    private fun pumpQueue() {
        val ctx = appCtx ?: return
        if (_settings.value.wifiOnly && !isWifiConnected(ctx)) {
            _toast.value = "التحميل عبر Wi-Fi فقط مفعّل."
            return
        }
        val maxConc = _settings.value.maxConcurrent.coerceIn(1, 6)
        while (activeJobs.size < maxConc) {
            val next = _tasks.value.lastOrNull { it.status == DownloadStatus.QUEUED && !activeJobs.containsKey(it.id) }
                ?: break
            startTask(next)
        }
        if (activeJobs.isNotEmpty()) ensureServiceRunning(ctx)
    }

    private fun startTask(task: DownloadTask) {
        val ctx = appCtx ?: return
        val job = scope.launch {
            try {
                val finalTask = MultiSegmentDownloader.downloadTask(task) { updated ->
                    updateTask(updated.id) { updated }
                    maybePersist()
                }
                if (finalTask.status == DownloadStatus.COMPLETED && _settings.value.autoExportPublicDownloads) {
                    val exportedPath = PublicExporter.exportToPublicDownloads(ctx, finalTask)
                    updateTask(finalTask.id) { it.copy(localPath = exportedPath) }
                    _toast.value = "اكتمل التحميل: ${finalTask.fileName}"
                }
            } finally {
                activeJobs.remove(task.id)
                persistNow()
                pumpQueue()
                stopServiceIfIdle()
            }
        }
        activeJobs[task.id] = job
        ensureServiceRunning(ctx)
    }

    private fun updateTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) transform(it) else it }
    }

    private fun maybePersist() {
        val now = System.currentTimeMillis()
        if (now - lastPersistMs > 2_000L) {
            lastPersistMs = now
            appCtx?.let { DownloadStore.saveTasks(it, _tasks.value) }
        }
    }

    private fun persistNow() {
        lastPersistMs = System.currentTimeMillis()
        appCtx?.let { DownloadStore.saveTasks(it, _tasks.value) }
    }

    private fun ensureServiceRunning(ctx: Context) {
        try {
            val intent = Intent(ctx, DownloadService::class.java)
            ContextCompat.startForegroundService(ctx, intent)
        } catch (_: Exception) {
        }
    }

    private fun stopServiceIfIdle() {
        val ctx = appCtx ?: return
        if (activeJobs.isEmpty()) {
            try {
                ctx.stopService(Intent(ctx, DownloadService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private fun isWifiConnected(ctx: Context): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
