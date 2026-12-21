package com.neoxr.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Documents
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.util.Locale

internal object SubtitleFiles {
    const val MAX_BYTES = 8 * 1024 * 1024

    data class FileEntry(val uri: Uri, val name: String)
    data class Folder(val videoName: String, val subtitles: List<FileEntry>)

    private fun storageId(context: Context, uri: Uri): String? {
        val primaryRoot = android.os.Environment.getExternalStorageDirectory().path
        return when {
            uri.authority == "com.android.externalstorage.documents" && Documents.isDocumentUri(context, uri) ->
                Documents.getDocumentId(uri)
            uri.scheme == "file" -> uri.path?.takeIf { it.startsWith("$primaryRoot/") }
                ?.removePrefix("$primaryRoot/")?.let { "primary:$it" }
            Build.VERSION.SDK_INT >= 29 && uri.authority == MediaStore.AUTHORITY -> runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use null
                        val path = cursor.getString(0)?.trim('/') ?: return@use null
                        val volume = cursor.getString(1) ?: return@use null
                        val id = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume
                        "$id:" + if (path.isEmpty()) cursor.getString(2) else "$path/" + cursor.getString(2)
                    }
            }.getOrNull()
            else -> null
        }
    }

    fun identity(context: Context, uri: Uri): String = when {
        Smb.isSmb(uri.toString()) -> "smb:" + uri.host + ":" + uri.port + uri.path
        else -> storageId(context, uri)?.let { "storage:$it" }
            ?: if (Documents.isDocumentUri(context, uri)) uri.authority + "/" + Documents.getDocumentId(uri)
            else uri.toString()
    }

    fun isSubtitle(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("srt", "smi", "sami")

    fun rank(videoName: String, subtitleName: String): Int? {
        if (!isSubtitle(subtitleName)) return null
        val video = videoName.substringBeforeLast('.').lowercase(Locale.ROOT)
        val sub = subtitleName.substringBeforeLast('.').lowercase(Locale.ROOT)
        if (sub == video) return 1
        if (!sub.startsWith("$video.")) return null
        val tag = sub.removePrefix("$video.").replace('_', '-')
        return if (tag in setOf("ko", "kor", "korean", "ko-kr", "kor-kr", "한국어", "한글")) 0 else 2
    }

    fun matching(folder: Folder): List<FileEntry> = folder.subtitles
        .mapNotNull { entry -> rank(folder.videoName, entry.name)?.let { it to entry } }
        .sortedWith(compareBy({ it.first }, { it.second.name.lowercase(Locale.ROOT) }))
        .map { it.second }

    fun read(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            require(out.size() + size <= MAX_BYTES) { "Subtitle file is too large" }
            out.write(buffer, 0, size)
        }
        return out.toByteArray()
    }

    fun local(context: Context, video: Uri, videoName: String, selectedTree: Uri?): Folder? {
        if (video.scheme == "file" && selectedTree == null) {
            val dir = video.path?.let { File(it).parentFile }
            val entries = dir?.listFiles { file -> file.isFile && isSubtitle(file.name) }
            if (!entries.isNullOrEmpty()) return Folder(videoName, entries.map { FileEntry(Uri.fromFile(it), it.name) })
        }

        val resolver = context.contentResolver
        val documentId = if (Documents.isDocumentUri(context, video)) Documents.getDocumentId(video) else null
        val folderId = storageId(context, video)?.let { id ->
            id.substringBeforeLast('/', id.substringBefore(':') + ":")
        }

        val trees = if (selectedTree != null) listOf(selectedTree) else resolver.persistedUriPermissions
            .filter { it.isReadPermission && Documents.isTreeUri(it.uri) }.map { it.uri }

        for (tree in trees) {
            val rootId = Documents.getTreeDocumentId(tree)
            val prefix = if (rootId.endsWith(':')) rootId else "$rootId/"
            val target = if (folderId != null && tree.authority == "com.android.externalstorage.documents" &&
                (folderId.equals(rootId, true) || folderId.startsWith(prefix, true))) folderId
                else rootId
            val entries = runCatching { children(context, tree, target) }.getOrNull() ?: continue
            val exactId = documentId != null && video.authority == tree.authority &&
                entries.any { Documents.getDocumentId(it.uri) == documentId }
            val exactFolder = folderId != null && tree.authority == "com.android.externalstorage.documents" &&
                target.equals(folderId, true)
            val userSelected = selectedTree != null && folderId == null && entries.any { it.name == videoName }
            if (exactId || exactFolder || userSelected) return Folder(videoName, entries.filter { isSubtitle(it.name) })
        }
        return null
    }

    private fun children(context: Context, tree: Uri, folderId: String): List<FileEntry> {
        val uri = Documents.buildChildDocumentsUriUsingTree(tree, folderId)
        val entries = mutableListOf<FileEntry>()
        context.contentResolver.query(uri, arrayOf(Documents.Document.COLUMN_DOCUMENT_ID,
            Documents.Document.COLUMN_DISPLAY_NAME, Documents.Document.COLUMN_MIME_TYPE), null, null, null)
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(2) != Documents.Document.MIME_TYPE_DIR)
                        entries += FileEntry(Documents.buildDocumentUriUsingTree(tree, cursor.getString(0)),
                            cursor.getString(1))
                }
            }
        return entries
    }
}
