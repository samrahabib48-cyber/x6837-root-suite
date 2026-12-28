package com.x6837.turbodm.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object DownloadStore {
    private const val PREFS = "turbodm_store"
    private const val K_TASKS = "tasks_json"
    private const val K_SETTINGS = "settings_json"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadSettings(ctx: Context): DmSettings {
        val raw = prefs(ctx).getString(K_SETTINGS, null) ?: return DmSettings()
        return try {
            val o = JSONObject(raw)
            DmSettings(
                defaultThreads = o.optInt("defaultThreads", 8).coerceIn(1, 16),
                maxConcurrent = o.optInt("maxConcurrent", 3).coerceIn(1, 6),
                wifiOnly = o.optBoolean("wifiOnly", false),
                autoDetectClipboard = o.optBoolean("autoDetectClipboard", true),
                userAgent = o.optString("userAgent", DEFAULT_UA).ifBlank { DEFAULT_UA },
                autoExportPublicDownloads = o.optBoolean("autoExportPublicDownloads", true)
            )
        } catch (_: Exception) {
            DmSettings()
        }
    }

    fun saveSettings(ctx: Context, s: DmSettings) {
        val o = JSONObject().apply {
            put("defaultThreads", s.defaultThreads)
            put("maxConcurrent", s.maxConcurrent)
            put("wifiOnly", s.wifiOnly)
            put("autoDetectClipboard", s.autoDetectClipboard)
            put("userAgent", s.userAgent)
            put("autoExportPublicDownloads", s.autoExportPublicDownloads)
        }
        prefs(ctx).edit().putString(K_SETTINGS, o.toString()).apply()
    }

    fun loadTasks(ctx: Context): List<DownloadTask> {
        val raw = prefs(ctx).getString(K_TASKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val segArr = o.optJSONArray("segments") ?: JSONArray()
                val segs = List(segArr.length()) { j ->
                    val s = segArr.getJSONObject(j)
                    SegmentState(
                        index = s.optInt("i"),
                        startByte = s.optLong("s"),
                        endByte = s.optLong("e"),
                        downloadedBytes = s.optLong("d")
                    )
                }
                val loadedStatus = DownloadStatus.entries.firstOrNull { it.name == o.optString("status") }
                    ?: DownloadStatus.PAUSED
                // Reset in-flight statuses to PAUSED after process restart so user can resume cleanly
                val safeStatus = if (loadedStatus in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.MERGING, DownloadStatus.QUEUED)) {
                    DownloadStatus.PAUSED
                } else loadedStatus

                DownloadTask(
                    id = o.optString("id"),
                    url = o.optString("url"),
                    fileName = o.optString("fileName"),
                    localPath = o.optString("localPath"),
                    category = DownloadCategory.entries.firstOrNull { it.name == o.optString("category") }
                        ?: DownloadCategory.OTHER,
                    mimeType = o.optString("mimeType"),
                    totalBytes = o.optLong("totalBytes", -1L),
                    downloadedBytes = o.optLong("downloadedBytes", 0L),
                    status = safeStatus,
                    threads = o.optInt("threads", 8),
                    supportsRange = o.optBoolean("supportsRange", false),
                    isHls = o.optBoolean("isHls", false),
                    hlsDoneSegments = o.optInt("hlsDone", 0),
                    hlsTotalSegments = o.optInt("hlsTotal", 0),
                    segments = segs,
                    referer = o.optString("referer"),
                    userAgent = o.optString("userAgent"),
                    cookies = o.optString("cookies"),
                    errorMessage = o.optString("error"),
                    sha256 = o.optString("sha256"),
                    createdAt = o.optLong("createdAt"),
                    completedAt = o.optLong("completedAt")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTasks(ctx: Context, tasks: List<DownloadTask>) {
        val arr = JSONArray()
        tasks.take(200).forEach { t ->
            val segArr = JSONArray()
            t.segments.forEach { s ->
                segArr.put(
                    JSONObject()
                        .put("i", s.index)
                        .put("s", s.startByte)
                        .put("e", s.endByte)
                        .put("d", s.downloadedBytes)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("url", t.url)
                    .put("fileName", t.fileName)
                    .put("localPath", t.localPath)
                    .put("category", t.category.name)
                    .put("mimeType", t.mimeType)
                    .put("totalBytes", t.totalBytes)
                    .put("downloadedBytes", t.downloadedBytes)
                    .put("status", t.status.name)
                    .put("threads", t.threads)
                    .put("supportsRange", t.supportsRange)
                    .put("isHls", t.isHls)
                    .put("hlsDone", t.hlsDoneSegments)
                    .put("hlsTotal", t.hlsTotalSegments)
                    .put("segments", segArr)
                    .put("referer", t.referer)
                    .put("userAgent", t.userAgent)
                    .put("cookies", t.cookies)
                    .put("error", t.errorMessage)
                    .put("sha256", t.sha256)
                    .put("createdAt", t.createdAt)
                    .put("completedAt", t.completedAt)
            )
        }
        prefs(ctx).edit().putString(K_TASKS, arr.toString()).apply()
    }
}
