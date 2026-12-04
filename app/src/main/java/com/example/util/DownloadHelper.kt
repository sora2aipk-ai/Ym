package com.example.util

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.net.toUri

enum class DownloadStatus {
    PENDING,
    RUNNING,
    PAUSED,
    SUCCESSFUL,
    FAILED
}

data class DownloadItem(
    val id: Long,
    val title: String,
    val description: String,
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val mimeType: String,
    val localUri: String?,
    val lastModifiedMillis: Long
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object DownloadHelper {

    data class EnqueueResult(
        val downloadId: Long,
        val fileName: String
    )

    fun enqueueDownload(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ): Result<EnqueueResult> {
        return runCatching {
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
                ?: MimeTypeMap.getFileExtensionFromUrl(url)
                    ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase()) }
                ?: "application/octet-stream"

            val guessedFileName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
                .ifBlank { "younis_portal_file_${System.currentTimeMillis()}" }

            val request = DownloadManager.Request(url.toUri()).apply {
                setMimeType(resolvedMime)
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                setTitle(guessedFileName)
                setDescription("Downloading from Younis Mobile Portal")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedFileName)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }

            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            EnqueueResult(downloadId = id, fileName = guessedFileName)
        }
    }

    fun queryDownloads(context: Context, trackedIds: Set<Long>): List<DownloadItem> {
        if (trackedIds.isEmpty()) return emptyList()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(*trackedIds.toLongArray())
        val items = mutableListOf<DownloadItem>()
        var cursor: Cursor? = null
        try {
            cursor = manager.query(query)
            if (cursor != null) {
                val idIdx = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
                val titleIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val descIdx = cursor.getColumnIndex(DownloadManager.COLUMN_DESCRIPTION)
                val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val bytesIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val mimeIdx = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
                val localUriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val modifiedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val rawStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_PENDING
                    val status = when (rawStatus) {
                        DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                        DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                        DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.SUCCESSFUL
                        DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                        else -> DownloadStatus.PENDING
                    }
                    items += DownloadItem(
                        id = id,
                        title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "Download #$id",
                        description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else "",
                        status = status,
                        bytesDownloaded = if (bytesIdx >= 0) cursor.getLong(bytesIdx) else 0L,
                        totalBytes = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L,
                        mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else "*/*",
                        localUri = if (localUriIdx >= 0) cursor.getString(localUriIdx) else null,
                        lastModifiedMillis = if (modifiedIdx >= 0) cursor.getLong(modifiedIdx) else 0L
                    )
                }
            }
        } catch (_: Exception) {
            // Ignore transient DownloadManager query exceptions
        } finally {
            cursor?.close()
        }
        return items.sortedByDescending { it.lastModifiedMillis }
    }

    fun removeDownload(context: Context, downloadId: Long) {
        runCatching {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.remove(downloadId)
        }
    }

    fun openDownloadedFile(context: Context, item: DownloadItem): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri: Uri = manager.getUriForDownloadedFile(item.id) ?: return false
        val mime = item.mimeType.ifBlank { "*/*" }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(viewIntent, item.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun shareDownloadedFile(context: Context, item: DownloadItem): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri: Uri = manager.getUriForDownloadedFile(item.id) ?: return false
        val mime = item.mimeType.ifBlank { "*/*" }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(shareIntent, "Share ${item.title}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }

    fun openSystemDownloads(context: Context): Boolean {
        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.2f MB", mb)
    }
}
