package de.sununtouch.smartsunrise.backup

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import java.io.IOException

/** Folders and files by their address, as [AutoExporter] needs them. Any of it may throw if the provider refuses. */
interface ExportFolders {
    /** Keeps the access to [folder] beyond a restart of the app and of the device. */
    fun keepAccess(folder: String)

    /** Gives up what [keepAccess] kept. */
    fun releaseAccess(folder: String)

    /** The name to show for [folder], or an empty text if there is none. */
    fun nameOf(folder: String): String

    /** Whether [file] was written into [folder]. */
    fun isIn(folder: String, file: String): Boolean

    /** Writes a new file and gives its address. If it fails, no incomplete file stays behind as far as possible. */
    fun write(folder: String, name: String, bytes: ByteArray): String

    fun delete(file: String)
}

/** The folders of the folder picker of Android, which can also be those of a cloud app. */
class DocumentFolders(private val resolver: ContentResolver) : ExportFolders {

    override fun keepAccess(folder: String) = resolver.takePersistableUriPermission(folder.toUri(), ACCESS)

    override fun releaseAccess(folder: String) {
        val uri = folder.toUri()
        // Releasing an access that is already gone throws.
        if (resolver.persistedUriPermissions.any { it.uri == uri }) resolver.releasePersistableUriPermission(uri, ACCESS)
    }

    override fun nameOf(folder: String): String = try {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        resolver.query(documentOf(folder), columns, null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            .orEmpty()
    } catch (_: RuntimeException) {
        // Only the name is missing then.
        ""
    }

    /** The picker gives the address of a tree, and that of a file in it starts with the one of the tree. */
    override fun isIn(folder: String, file: String): Boolean = file.startsWith("$folder/")

    override fun write(folder: String, name: String, bytes: ByteArray): String {
        val file = DocumentsContract.createDocument(resolver, documentOf(folder), MIME_TYPE, name)
            ?: throw IOException("The provider created no file")
        var isComplete = false
        try {
            val output = resolver.openOutputStream(file, "wt") ?: throw IOException("The provider opened no file")
            output.use { it.write(bytes) }
            isComplete = true
        } finally {
            if (!isComplete) deleteIncomplete(file)
        }
        return file.toString()
    }

    override fun delete(file: String) {
        if (!DocumentsContract.deleteDocument(resolver, file.toUri())) throw IOException("The provider deleted no file")
    }

    private fun deleteIncomplete(file: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, file)
        } catch (_: IOException) {
            // The failure that led here is the one to report.
        } catch (_: RuntimeException) {
            // As above.
        }
    }

    private fun documentOf(folder: String): Uri {
        val tree = folder.toUri()
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }

    private companion object {
        const val MIME_TYPE = "application/json"
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
