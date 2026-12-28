package com.x6837.turbodm.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.x6837.turbodm.data.*
import com.x6837.turbodm.service.DownloadManagerHub
import com.x6837.turbodm.ui.theme.*

private val MEDIA_EXTENSIONS = setOf(
    "mp4", "mkv", "webm", "m3u8", "mov", "avi", "flv", "ts",
    "mp3", "m4a", "flac", "aac", "wav", "ogg", "opus",
    "zip", "rar", "7z", "tar", "gz", "iso", "apk", "xapk", "pdf"
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    settings: DmSettings,
    onMediaQueued: () -> Unit
) {
    var address by remember { mutableStateOf("https://www.google.com") }
    var currentUrl by remember { mutableStateOf("https://www.google.com") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val sniffed = remember { mutableStateListOf<SniffedMedia>() }
    var showMediaSheet by remember { mutableStateOf(false) }

    fun navigate(raw: String) {
        val t = raw.trim()
        val dest = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> "https://www.google.com/search?q=${java.net.URLEncoder.encode(t, "UTF-8")}"
        }
        address = dest
        webViewRef?.loadUrl(dest)
    }

    fun recordMedia(url: String, mimeHint: String = "", referer: String = currentUrl) {
        if (url.isBlank() || sniffed.any { it.url == url }) return
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val ext = path.substringAfterLast('.', "")
        val isHls = FormatUtils.isHlsUrl(url, mimeHint)
        val isMatch = isHls || ext in MEDIA_EXTENSIONS ||
            mimeHint.startsWith("video/") || mimeHint.startsWith("audio/") ||
            mimeHint.contains("zip") || mimeHint.contains("android.package-archive")
        if (!isMatch) return

        val ua = settings.userAgent
        val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        val name = FormatUtils.guessFileName(url).let {
            if (isHls && !it.endsWith(".ts", true)) "${it.removeSuffix(".m3u8")}.ts" else it
        }
        val cat = if (isHls) DownloadCategory.VIDEO else FormatUtils.detectCategory(name, mimeHint)
        sniffed.add(0, SniffedMedia(url, name, mimeHint, cat, isHls, referer, ua, cookies))
    }

    if (showMediaSheet) {
        AlertDialog(
            onDismissRequest = { showMediaSheet = false },
            containerColor = BgSurface,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("الوسائط والملفات المكتشفة (${sniffed.size})", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { sniffed.clear() }) { Text("مسح", color = RedDanger, fontSize = 12.sp) }
                }
            },
            text = {
                if (sniffed.isEmpty()) {
                    Text("لم يُلتقط أي فيديو أو ملف بعد. شغّل الفيديو أو اضغط زر التحميل داخل الصفحة.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sniffed, key = { it.url }) { m ->
                            Surface(
                                color = BgElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        DownloadManagerHub.enqueue(
                                            url = m.url,
                                            customName = m.fileName,
                                            referer = m.referer,
                                            userAgent = m.userAgent,
                                            cookies = m.cookies,
                                            mimeType = m.mimeType
                                        )
                                        showMediaSheet = false
                                        onMediaQueued()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        when (m.category) {
                                            DownloadCategory.VIDEO -> Icons.Rounded.Movie
                                            DownloadCategory.AUDIO -> Icons.Rounded.AudioFile
                                            DownloadCategory.ARCHIVE -> Icons.Rounded.FolderZip
                                            DownloadCategory.APPS -> Icons.Rounded.Android
                                            else -> Icons.Rounded.InsertDriveFile
                                        },
                                        null,
                                        tint = if (m.isHls) CyanAccent else TurboOrange
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(m.fileName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(
                                            if (m.isHls) "بث فيديو HLS (m3u8)" else m.category.labelAr,
                                            fontSize = 10.5.sp,
                                            color = if (m.isHls) CyanAccent else EmeraldBright
                                        )
                                    }
                                    Icon(Icons.Rounded.Download, null, tint = EmeraldBright)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMediaSheet = false }) { Text("إغلاق", color = TurboOrange) }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Address bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgNavBar)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = { webViewRef?.goBack() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.ArrowForward, "رجوع", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        singleLine = true,
                        placeholder = { Text("أدخل رابط موقع أو ابحث...", fontSize = 12.sp) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigate(address) }),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                    )
                }
                IconButton(onClick = { navigate(address) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Search, "انتقال", tint = TurboOrange, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Refresh, "تحديث", tint = CyanAccent, modifier = Modifier.size(20.dp))
                }
            }

            if (pageProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { pageProgress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    color = TurboOrange,
                    trackColor = BgElevated
                )
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        this.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            userAgentString = settings.userAgent
                            mediaPlaybackRequiresUserGesture = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                pageProgress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                url?.let {
                                    currentUrl = it
                                    address = it
                                }
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val u = request?.url?.toString().orEmpty()
                                val ref = request?.requestHeaders?.get("Referer") ?: currentUrl
                                if (u.isNotBlank()) {
                                    post { recordMedia(u, "", ref) }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }
                        }
                        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                            val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                            val fileMatch = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(contentDisposition.orEmpty())
                            val name = fileMatch?.groupValues?.get(1) ?: FormatUtils.guessFileName(url)
                            DownloadManagerHub.enqueue(
                                url = url,
                                customName = name,
                                referer = currentUrl,
                                userAgent = userAgent.ifBlank { settings.userAgent },
                                cookies = cookies,
                                mimeType = mimetype.orEmpty()
                            )
                            onMediaQueued()
                        }
                        loadUrl(currentUrl)
                    }
                }
            )
        }

        // Floating sniffer button
        ExtendedFloatingActionButton(
            onClick = { showMediaSheet = true },
            containerColor = if (sniffed.isNotEmpty()) TurboOrange else BgElevated,
            contentColor = if (sniffed.isNotEmpty()) Color.White else TextSecondary,
            icon = { Icon(Icons.Rounded.Radar, null) },
            text = { Text(if (sniffed.isNotEmpty()) "ملتقط (${sniffed.size})" else "كاشف الوسائط", fontWeight = FontWeight.Bold, fontSize = 12.sp) },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
        )
    }
}
