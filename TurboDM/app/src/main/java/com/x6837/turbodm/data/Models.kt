package com.x6837.turbodm.data

import java.util.Locale
import java.util.UUID

enum class DownloadStatus(val labelAr: String) {
    QUEUED("في الانتظار"),
    PROBING("جاري الفحص..."),
    DOWNLOADING("جاري التحميل"),
    MERGING("جاري الدمج..."),
    PAUSED("متوقف مؤقتاً"),
    COMPLETED("مكتمل"),
    FAILED("فشل")
}

enum class DownloadCategory(val labelAr: String, val folderName: String) {
    VIDEO("فيديو", "Video"),
    AUDIO("صوتيات", "Audio"),
    ARCHIVE("أرشيف", "Archives"),
    APPS("تطبيقات", "Apps"),
    DOCS("مستندات", "Documents"),
    OTHER("أخرى", "Other")
}

data class SegmentState(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long = 0L
) {
    val totalBytes: Long get() = (endByte - startByte + 1L).coerceAtLeast(1L)
    val isComplete: Boolean get() = downloadedBytes >= (endByte - startByte + 1L)
    val progress: Float get() = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

data class DownloadTask(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val fileName: String,
    val localPath: String,
    val category: DownloadCategory,
    val mimeType: String = "",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val threads: Int = 8,
    val supportsRange: Boolean = false,
    val isHls: Boolean = false,
    val hlsDoneSegments: Int = 0,
    val hlsTotalSegments: Int = 0,
    val segments: List<SegmentState> = emptyList(),
    val referer: String = "",
    val userAgent: String = "",
    val cookies: String = "",
    val errorMessage: String = "",
    val sha256: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long = 0L
) {
    val progress: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            isHls && hlsTotalSegments > 0 -> (hlsDoneSegments.toFloat() / hlsTotalSegments.toFloat()).coerceIn(0f, 1f)
            totalBytes > 0 -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class SniffedMedia(
    val url: String,
    val fileName: String,
    val mimeType: String,
    val category: DownloadCategory,
    val isHls: Boolean,
    val referer: String,
    val userAgent: String,
    val cookies: String,
    val sizeBytes: Long = -1L
)

data class DmSettings(
    val defaultThreads: Int = 8,
    val maxConcurrent: Int = 3,
    val wifiOnly: Boolean = false,
    val autoDetectClipboard: Boolean = true,
    val userAgent: String = DEFAULT_UA,
    val autoExportPublicDownloads: Boolean = true
)

const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

enum class DmTab(val titleAr: String) {
    DOWNLOADS("التحميلات"),
    BROWSER("المتصفح"),
    FILES("الملفات"),
    SETTINGS("الإعدادات")
}

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "غير معروف"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 KB/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0) return "-"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}س ${m}د"
            m > 0 -> "${m}د ${s}ث"
            else -> "${s}ث"
        }
    }

    fun detectCategory(fileName: String, mimeType: String = ""): DownloadCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mime = mimeType.lowercase()
        return when {
            ext in setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "3gp", "ts", "m3u8", "wmv") || mime.startsWith("video/") -> DownloadCategory.VIDEO
            ext in setOf("mp3", "m4a", "flac", "aac", "wav", "ogg", "opus", "wma", "amr") || mime.startsWith("audio/") -> DownloadCategory.AUDIO
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "img") || mime.contains("zip") || mime.contains("rar") || mime.contains("7z") || mime.contains("tar") -> DownloadCategory.ARCHIVE
            ext in setOf("apk", "xapk", "apks", "aab", "exe", "msi", "deb") || mime.contains("android.package-archive") -> DownloadCategory.APPS
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv", "json") || mime.contains("pdf") || mime.startsWith("text/") -> DownloadCategory.DOCS
            else -> DownloadCategory.OTHER
        }
    }

    fun guessFileName(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val last = clean.substringAfterLast('/').trim()
        return if (last.isNotBlank() && last.length <= 140) sanitizeFileName(last)
        else "download_${System.currentTimeMillis()}"
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_").trim().trim('.')
        return cleaned.ifBlank { "file_${System.currentTimeMillis()}" }.take(140)
    }

    fun isHlsUrl(url: String, mimeType: String = ""): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val mime = mimeType.lowercase()
        return path.endsWith(".m3u8") || mime.contains("mpegurl")
    }
}
