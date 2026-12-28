package com.x6837.turbodm.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.x6837.turbodm.data.DownloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

object PublicExporter {

    suspend fun exportToPublicDownloads(ctx: Context, task: DownloadTask): String = withContext(Dispatchers.IO) {
        val src = File(task.localPath)
        if (!src.exists()) return@withContext task.localPath

        val mime = resolveMime(task.fileName, task.mimeType)
        val subFolder = "TurboDM/${task.category.folderName}"

        return@withContext try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, task.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$subFolder")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(src).use { it.copyTo(out, 64 * 1024) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    src.delete()
                    "${Environment.DIRECTORY_DOWNLOADS}/$subFolder/${task.fileName}"
                } else task.localPath
            } else {
                val pubDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), subFolder)
                pubDir.mkdirs()
                val dst = File(pubDir, task.fileName)
                src.copyTo(dst, overwrite = true)
                src.delete()
                dst.absolutePath
            }
        } catch (_: Exception) {
            task.localPath
        }
    }

    fun openFile(ctx: Context, task: DownloadTask): Boolean {
        return try {
            val uri = getShareableUri(ctx, task) ?: return false
            val mime = resolveMime(task.fileName, task.mimeType)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "فتح الملف"))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(ctx: Context, task: DownloadTask): Boolean {
        return try {
            val uri = getShareableUri(ctx, task) ?: return false
            val mime = resolveMime(task.fileName, task.mimeType)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "مشاركة الملف").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun getShareableUri(ctx: Context, task: DownloadTask): Uri? {
        val f = File(task.localPath)
        if (f.exists()) {
            return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        }
        val pubFile = File(Environment.getExternalStorageDirectory(), task.localPath)
        if (pubFile.exists()) {
            return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", pubFile)
        }
        // Fallback: query MediaStore by display name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val proj = arrayOf(MediaStore.Downloads._ID)
            val sel = "${MediaStore.Downloads.DISPLAY_NAME}=?"
            ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, arrayOf(task.fileName), null)?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    return Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString())
                }
            }
        }
        return null
    }

    fun resolveMime(fileName: String, hint: String): String {
        if (hint.isNotBlank() && hint != "application/octet-stream") return hint
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext == "ts") return "video/mp2t"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }
}
