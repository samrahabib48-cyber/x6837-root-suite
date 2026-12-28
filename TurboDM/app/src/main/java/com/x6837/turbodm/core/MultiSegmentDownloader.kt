package com.x6837.turbodm.core

import com.x6837.turbodm.data.*
import kotlinx.coroutines.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

data class ProbeResult(
    val finalUrl: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val isHls: Boolean
)

object MultiSegmentDownloader {

    private fun openConn(urlStr: String, task: DownloadTask, range: String? = null, method: String = "GET"): HttpURLConnection {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 18_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", task.userAgent.ifBlank { DEFAULT_UA })
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Encoding", "identity")
            if (task.referer.isNotBlank()) setRequestProperty("Referer", task.referer)
            if (task.cookies.isNotBlank()) setRequestProperty("Cookie", task.cookies)
            if (range != null) setRequestProperty("Range", range)
        }
        return conn
    }

    suspend fun probe(task: DownloadTask): ProbeResult = withContext(Dispatchers.IO) {
        var finalUrl = task.url
        var mime = task.mimeType
        var disp = ""
        var total = -1L
        var supportsRange = false

        // First try HEAD
        try {
            val head = openConn(task.url, task, method = "HEAD")
            head.connect()
            finalUrl = head.url.toString()
            mime = head.contentType.orEmpty().substringBefore(';').trim()
            disp = head.getHeaderField("Content-Disposition").orEmpty()
            val cl = head.contentLengthLong
            if (cl > 0) total = cl
            if (head.getHeaderField("Accept-Ranges").orEmpty().contains("bytes", true)) {
                supportsRange = true
            }
            head.disconnect()
        } catch (_: Exception) {
        }

        val hls = FormatUtils.isHlsUrl(finalUrl, mime) || FormatUtils.isHlsUrl(task.url, task.mimeType)
        if (hls) {
            val baseName = extractFileName(disp, finalUrl, task.fileName)
            val tsName = if (baseName.lowercase().endsWith(".m3u8")) {
                baseName.dropLast(5) + ".ts"
            } else if (!baseName.contains('.')) {
                "$baseName.ts"
            } else baseName
            return@withContext ProbeResult(finalUrl, tsName, "video/mp2t", -1L, false, true)
        }

        // Verify Range support definitively with bytes=0-0 if needed
        if (total <= 0 || !supportsRange) {
            try {
                val r = openConn(finalUrl, task, range = "bytes=0-0", method = "GET")
                r.connect()
                finalUrl = r.url.toString()
                if (mime.isBlank()) mime = r.contentType.orEmpty().substringBefore(';').trim()
                if (disp.isBlank()) disp = r.getHeaderField("Content-Disposition").orEmpty()
                if (r.responseCode == HttpURLConnection.HTTP_PARTIAL) {
                    supportsRange = true
                    val cr = r.getHeaderField("Content-Range").orEmpty()
                    val parsedTotal = cr.substringAfter('/', "").trim().toLongOrNull()
                    if (parsedTotal != null && parsedTotal > 0) total = parsedTotal
                } else if (total <= 0 && r.contentLengthLong > 0) {
                    total = r.contentLengthLong
                }
                r.disconnect()
            } catch (_: Exception) {
            }
        }

        val fileName = extractFileName(disp, finalUrl, task.fileName)
        ProbeResult(finalUrl, fileName, mime, total, supportsRange && total > 0, false)
    }

    private fun extractFileName(contentDisposition: String, url: String, fallback: String): String {
        val utf8Match = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(contentDisposition)
        if (utf8Match != null) {
            val decoded = try { URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8") } catch (_: Exception) { utf8Match.groupValues[1] }
            return FormatUtils.sanitizeFileName(decoded)
        }
        val plainMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(contentDisposition)
        if (plainMatch != null) {
            return FormatUtils.sanitizeFileName(plainMatch.groupValues[1].trim())
        }
        if (fallback.isNotBlank() && !fallback.startsWith("download_")) return FormatUtils.sanitizeFileName(fallback)
        return FormatUtils.guessFileName(url)
    }

    suspend fun downloadTask(
        initialTask: DownloadTask,
        onUpdate: (DownloadTask) -> Unit
    ): DownloadTask = withContext(Dispatchers.IO) {
        if (initialTask.isHls || FormatUtils.isHlsUrl(initialTask.url, initialTask.mimeType)) {
            return@withContext downloadHls(initialTask, onUpdate)
        }

        var task = initialTask.copy(status = DownloadStatus.PROBING, errorMessage = "")
        onUpdate(task)

        // Probe only if we don't already have saved segments for resume
        val resuming = task.segments.isNotEmpty() && task.totalBytes > 0 && File(task.localPath).exists()
        val effectiveUrl: String
        if (!resuming) {
            val probe = probe(task)
            if (probe.isHls) {
                val hlsTask = task.copy(
                    url = probe.finalUrl,
                    fileName = probe.fileName,
                    mimeType = probe.mimeType,
                    category = DownloadCategory.VIDEO,
                    isHls = true
                )
                return@withContext downloadHls(hlsTask, onUpdate)
            }
            effectiveUrl = probe.finalUrl
            val newCat = FormatUtils.detectCategory(probe.fileName, probe.mimeType)
            val destFile = resolveUniqueFile(File(task.localPath).parentFile!!, probe.fileName)
            val threads = if (probe.supportsRange && probe.totalBytes > 512 * 1024L) task.threads.coerceIn(1, 16) else 1
            val segments = if (probe.supportsRange && probe.totalBytes > 0) buildSegments(probe.totalBytes, threads) else emptyList()
            task = task.copy(
                fileName = destFile.name,
                localPath = destFile.absolutePath,
                category = newCat,
                mimeType = probe.mimeType,
                totalBytes = probe.totalBytes,
                supportsRange = probe.supportsRange,
                segments = segments,
                downloadedBytes = 0L,
                status = DownloadStatus.DOWNLOADING
            )
            onUpdate(task)
        } else {
            effectiveUrl = task.url
            task = task.copy(status = DownloadStatus.DOWNLOADING, errorMessage = "")
            onUpdate(task)
        }

        val outFile = File(task.localPath)
        outFile.parentFile?.mkdirs()

        if (!task.supportsRange || task.segments.isEmpty()) {
            return@withContext downloadSingleStream(effectiveUrl, task, outFile, onUpdate)
        }

        // Pre-allocate file size for fast parallel random-access writes
        RandomAccessFile(outFile, "rw").use { raf ->
            if (raf.length() != task.totalBytes) raf.setLength(task.totalBytes)
        }

        val liveSegs = task.segments.toMutableList()
        val totalDownloaded = AtomicLong(liveSegs.sumOf { it.downloadedBytes })
        val lastBytesSample = AtomicLong(totalDownloaded.get())
        val lastTimeSample = AtomicLong(System.currentTimeMillis())

        val parentJob = currentCoroutineContext()[Job]

        // Periodic UI updater coroutine
        val ticker = launch {
            while (isActive) {
                delay(450L)
                val now = System.currentTimeMillis()
                val cur = totalDownloaded.get()
                val dt = (now - lastTimeSample.getAndSet(now)).coerceAtLeast(1L)
                val db = (cur - lastBytesSample.getAndSet(cur)).coerceAtLeast(0L)
                val speed = (db * 1000L) / dt
                val rem = (task.totalBytes - cur).coerceAtLeast(0L)
                val eta = if (speed > 0) rem / speed else -1L
                val snap = synchronized(liveSegs) { liveSegs.toList() }
                task = task.copy(
                    downloadedBytes = cur,
                    speedBytesPerSec = speed,
                    etaSeconds = eta,
                    segments = snap,
                    status = DownloadStatus.DOWNLOADING
                )
                onUpdate(task)
            }
        }

        var fatalError: String? = null
        try {
            coroutineScope {
                liveSegs.indices.map { idx ->
                    async(Dispatchers.IO) {
                        var attempt = 0
                        while (isActive) {
                            val seg = synchronized(liveSegs) { liveSegs[idx] }
                            if (seg.isComplete) break
                            val rangeStart = seg.startByte + seg.downloadedBytes
                            if (rangeStart > seg.endByte) break
                            try {
                                val conn = openConn(effectiveUrl, task, range = "bytes=$rangeStart-${seg.endByte}")
                                val code = conn.responseCode
                                if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                                    conn.disconnect()
                                    throw IOException("HTTP $code")
                                }
                                conn.inputStream.use { input ->
                                    RandomAccessFile(outFile, "rw").use { raf ->
                                        raf.seek(rangeStart)
                                        val buf = ByteArray(64 * 1024)
                                        var written = seg.downloadedBytes
                                        while (isActive) {
                                            val n = input.read(buf)
                                            if (n <= 0) break
                                            val maxAllowed = (seg.endByte - seg.startByte + 1L) - written
                                            val toWrite = min(n.toLong(), maxAllowed).toInt()
                                            if (toWrite <= 0) break
                                            raf.write(buf, 0, toWrite)
                                            written += toWrite
                                            totalDownloaded.addAndGet(toWrite.toLong())
                                            synchronized(liveSegs) {
                                                liveSegs[idx] = seg.copy(downloadedBytes = written)
                                            }
                                        }
                                    }
                                }
                                conn.disconnect()
                                break
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                attempt++
                                if (attempt >= 5) {
                                    fatalError = "خطأ في الجزء ${idx + 1}: ${e.message}"
                                    throw e
                                }
                                delay(attempt * 1200L)
                            }
                        }
                    }
                }.awaitAll()
            }
        } catch (ce: CancellationException) {
            ticker.cancel()
            val snap = synchronized(liveSegs) { liveSegs.toList() }
            val paused = task.copy(
                downloadedBytes = totalDownloaded.get(),
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                segments = snap,
                status = DownloadStatus.PAUSED
            )
            onUpdate(paused)
            throw ce
        } catch (e: Exception) {
            ticker.cancel()
            val snap = synchronized(liveSegs) { liveSegs.toList() }
            val failed = task.copy(
                downloadedBytes = totalDownloaded.get(),
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                segments = snap,
                status = DownloadStatus.FAILED,
                errorMessage = fatalError ?: (e.message ?: "فشل التحميل")
            )
            onUpdate(failed)
            return@withContext failed
        } finally {
            ticker.cancel()
        }

        if (parentJob?.isCancelled == true) {
            val paused = task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
            onUpdate(paused)
            return@withContext paused
        }

        val finalSegs = synchronized(liveSegs) { liveSegs.toList() }
        val completed = task.copy(
            downloadedBytes = task.totalBytes,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            segments = finalSegs,
            status = DownloadStatus.COMPLETED,
            completedAt = System.currentTimeMillis()
        )
        onUpdate(completed)
        completed
    }

    private suspend fun downloadSingleStream(
        urlStr: String,
        initial: DownloadTask,
        outFile: File,
        onUpdate: (DownloadTask) -> Unit
    ): DownloadTask = withContext(Dispatchers.IO) {
        var task = initial.copy(status = DownloadStatus.DOWNLOADING)
        val totalDownloaded = AtomicLong(0L)
        val lastSample = AtomicLong(0L)
        val lastTime = AtomicLong(System.currentTimeMillis())

        val ticker = launch {
            while (isActive) {
                delay(450L)
                val now = System.currentTimeMillis()
                val cur = totalDownloaded.get()
                val dt = (now - lastTime.getAndSet(now)).coerceAtLeast(1L)
                val db = (cur - lastSample.getAndSet(cur)).coerceAtLeast(0L)
                val speed = (db * 1000L) / dt
                val eta = if (task.totalBytes > 0 && speed > 0) (task.totalBytes - cur).coerceAtLeast(0L) / speed else -1L
                task = task.copy(downloadedBytes = cur, speedBytesPerSec = speed, etaSeconds = eta)
                onUpdate(task)
            }
        }

        try {
            val conn = openConn(urlStr, task)
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException("HTTP $code")
            }
            if (task.totalBytes <= 0 && conn.contentLengthLong > 0) {
                task = task.copy(totalBytes = conn.contentLengthLong)
            }
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (isActive) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        totalDownloaded.addAndGet(n.toLong())
                    }
                }
            }
            conn.disconnect()
            ticker.cancel()
            val done = task.copy(
                downloadedBytes = totalDownloaded.get(),
                totalBytes = if (task.totalBytes > 0) task.totalBytes else totalDownloaded.get(),
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                status = DownloadStatus.COMPLETED,
                completedAt = System.currentTimeMillis()
            )
            onUpdate(done)
            done
        } catch (ce: CancellationException) {
            ticker.cancel()
            val paused = task.copy(downloadedBytes = totalDownloaded.get(), speedBytesPerSec = 0L, status = DownloadStatus.PAUSED)
            onUpdate(paused)
            throw ce
        } catch (e: Exception) {
            ticker.cancel()
            val failed = task.copy(
                downloadedBytes = totalDownloaded.get(),
                speedBytesPerSec = 0L,
                status = DownloadStatus.FAILED,
                errorMessage = e.message ?: "فشل التحميل"
            )
            onUpdate(failed)
            failed
        }
    }

    private suspend fun downloadHls(
        initial: DownloadTask,
        onUpdate: (DownloadTask) -> Unit
    ): DownloadTask = withContext(Dispatchers.IO) {
        var task = initial.copy(status = DownloadStatus.PROBING, isHls = true, errorMessage = "")
        onUpdate(task)

        try {
            var playlistUrl = task.url
            var playlist = fetchText(playlistUrl, task)

            // If Master playlist, pick highest BANDWIDTH variant
            if (playlist.contains("#EXT-X-STREAM-INF")) {
                val lines = playlist.lines().map { it.trim() }
                var bestBw = -1L
                var bestUri = ""
                for (i in lines.indices) {
                    if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                        val bw = Regex("""BANDWIDTH=(\d+)""").find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                        val nextUri = lines.getOrNull(i + 1).orEmpty()
                        if (nextUri.isNotBlank() && !nextUri.startsWith("#") && bw >= bestBw) {
                            bestBw = bw
                            bestUri = nextUri
                        }
                    }
                }
                if (bestUri.isNotBlank()) {
                    playlistUrl = resolveUrl(playlistUrl, bestUri)
                    playlist = fetchText(playlistUrl, task)
                }
            }

            if (playlist.contains("#EXT-X-KEY") && !playlist.contains("METHOD=NONE")) {
                throw IOException("هذا البث مشفّر (HLS AES/DRM) ولا يدعم التحميل المباشر.")
            }

            val segUrls = playlist.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .map { resolveUrl(playlistUrl, it) }

            if (segUrls.isEmpty()) throw IOException("لم يُعثر على مقاطع فيديو داخل قائمة m3u8.")

            val tempDir = File(File(task.localPath).parentFile, ".hls_${task.id}").apply { mkdirs() }
            val doneCount = AtomicInteger(0)
            val totalBytes = AtomicLong(0L)
            val lastBytes = AtomicLong(0L)
            val lastTime = AtomicLong(System.currentTimeMillis())

            task = task.copy(
                status = DownloadStatus.DOWNLOADING,
                hlsTotalSegments = segUrls.size,
                hlsDoneSegments = 0
            )
            onUpdate(task)

            val ticker = launch {
                while (isActive) {
                    delay(500L)
                    val now = System.currentTimeMillis()
                    val cur = totalBytes.get()
                    val dt = (now - lastTime.getAndSet(now)).coerceAtLeast(1L)
                    val db = (cur - lastBytes.getAndSet(cur)).coerceAtLeast(0L)
                    val speed = (db * 1000L) / dt
                    task = task.copy(
                        hlsDoneSegments = doneCount.get(),
                        downloadedBytes = cur,
                        speedBytesPerSec = speed
                    )
                    onUpdate(task)
                }
            }

            val workers = task.threads.coerceIn(2, 8)
            val segFiles = Array<File?>(segUrls.size) { null }
            val indexQueue = AtomicInteger(0)

            try {
                coroutineScope {
                    List(workers) {
                        async(Dispatchers.IO) {
                            while (isActive) {
                                val i = indexQueue.getAndIncrement()
                                if (i >= segUrls.size) break
                                val f = File(tempDir, String.format("%05d.ts", i))
                                if (f.exists() && f.length() > 0) {
                                    segFiles[i] = f
                                    doneCount.incrementAndGet()
                                    totalBytes.addAndGet(f.length())
                                    continue
                                }
                                var attempt = 0
                                while (isActive) {
                                    try {
                                        val conn = openConn(segUrls[i], task)
                                        conn.inputStream.use { inp ->
                                            FileOutputStream(f).use { out ->
                                                val copied = inp.copyTo(out, 32 * 1024)
                                                totalBytes.addAndGet(copied)
                                            }
                                        }
                                        conn.disconnect()
                                        segFiles[i] = f
                                        doneCount.incrementAndGet()
                                        break
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (e: Exception) {
                                        attempt++
                                        if (attempt >= 4) throw e
                                        delay(900L * attempt)
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                ticker.cancel()
            }

            // Merge segments into final .ts video
            task = task.copy(status = DownloadStatus.MERGING, speedBytesPerSec = 0L)
            onUpdate(task)

            val outFile = File(task.localPath)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { out ->
                for (f in segFiles) {
                    if (f != null && f.exists()) {
                        FileInputStream(f).use { it.copyTo(out, 64 * 1024) }
                    }
                }
            }
            tempDir.deleteRecursively()

            val done = task.copy(
                downloadedBytes = outFile.length(),
                totalBytes = outFile.length(),
                hlsDoneSegments = segUrls.size,
                status = DownloadStatus.COMPLETED,
                speedBytesPerSec = 0L,
                completedAt = System.currentTimeMillis()
            )
            onUpdate(done)
            done
        } catch (ce: CancellationException) {
            val paused = task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
            onUpdate(paused)
            throw ce
        } catch (e: Exception) {
            val failed = task.copy(
                status = DownloadStatus.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = e.message ?: "فشل تحميل بث HLS"
            )
            onUpdate(failed)
            failed
        }
    }

    private fun fetchText(urlStr: String, task: DownloadTask): String {
        val conn = openConn(urlStr, task)
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun resolveUrl(base: String, relative: String): String {
        return try { URL(URL(base), relative).toString() } catch (_: Exception) { relative }
    }

    private fun buildSegments(totalBytes: Long, count: Int): List<SegmentState> {
        val safeCount = count.coerceIn(1, 16)
        val partSize = totalBytes / safeCount
        return List(safeCount) { i ->
            val start = i * partSize
            val end = if (i == safeCount - 1) totalBytes - 1 else (start + partSize - 1)
            SegmentState(index = i, startByte = start, endByte = end, downloadedBytes = 0L)
        }
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        dir.mkdirs()
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var n = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_($n)$ext")
            n++
        }
        return candidate
    }

    suspend fun computeSha256(path: String): String = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!f.exists()) return@withContext "الملف غير موجود"
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }
}
