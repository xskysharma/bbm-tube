package com.streamtube.app.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException

/**
 * A folder the user picked for downloads, on the phone, an SD card or a USB drive.
 * Android's own picker hands it over, so the app needs no storage permission and sees nothing else.
 */
object Folders {
    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Keeps the permission for [folder] after a restart, and gives up the one for [previous]. */
    fun keep(context: Context, folder: Uri, previous: String) {
        context.contentResolver.takePersistableUriPermission(folder, ACCESS)
        if (previous.isNotEmpty() && previous != folder.toString()) release(context, previous)
    }

    // Reading stays allowed, so files already saved there still play.
    private fun release(context: Context, folder: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(folder), Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }

    fun usable(context: Context, folder: String): Boolean =
        folder.isNotEmpty() && context.contentResolver.persistedUriPermissions.any { it.isWritePermission && it.uri.toString() == folder }

    /** "Phone storage › Movies" or "SD card › Videos", from ids like "primary:Movies" and "1A2B-3C4D:Videos". */
    fun name(context: Context, folder: String): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(folder)) }.getOrNull() ?: return "Chosen folder"
        if (':' !in id) return id.substringAfterLast('/').ifBlank { "Chosen folder" }
        val volume = id.substringBefore(':')
        return describe(if (volume == "primary") "Phone storage" else volumeName(context, volume) ?: "SD card", id.substringAfter(':'))
    }

    internal fun describe(volume: String, path: String) = (listOf(volume) + path.split('/').filter { it.isNotBlank() }).joinToString(" › ")

    private fun volumeName(context: Context, uuid: String): String? =
        context.getSystemService(StorageManager::class.java).storageVolumes.firstOrNull { it.uuid.equals(uuid, true) }?.getDescription(context)

    /** Free bytes where files will go, or null when Android doesn't say. */
    fun freeSpace(context: Context, folder: String): Long? = runCatching {
        val volume = if (folder.isEmpty()) "primary" else DocumentsContract.getTreeDocumentId(Uri.parse(folder)).substringBefore(':')
        val root = if (volume == "primary") Environment.getExternalStorageDirectory() else
            context.getExternalFilesDirs(null).filterNotNull().first { it.path.contains("/$volume/", true) }
        StatFs(root.path).availableBytes
    }.getOrNull()

    /** Copies [file] into [folder] as [name] and returns its address there. Nothing half-written stays behind. */
    fun save(context: Context, folder: String, file: File, name: String, mime: String): Uri {
        val resolver = context.contentResolver
        val tree = Uri.parse(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val made = DocumentsContract.createDocument(resolver, parent, mime, name) ?: throw IOException("Couldn't make a file in the chosen folder")
        try {
            (resolver.openOutputStream(made) ?: throw IOException("Couldn't write to the chosen folder")).use { out -> file.inputStream().use { it.copyTo(out, 256 * 1024) } }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, made) }
            throw e
        }
        return made
    }

    /** Deletes a finished download, whichever way it was saved. */
    fun delete(context: Context, uri: Uri) {
        if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(context.contentResolver, uri)
        else context.contentResolver.delete(uri, null, null)
    }
}
