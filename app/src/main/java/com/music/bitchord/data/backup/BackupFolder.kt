package com.music.bitchord.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/** The folder the listener chose, through the grant that came with choosing it. */
internal class BackupFolder(private val context: Context, private val tree: Uri) {

    data class Entry(val id: String, val uri: Uri, val size: Long, val modified: Long)

    private val resolver = context.contentResolver

    val root: String = DocumentsContract.getTreeDocumentId(tree)

    fun name(): String =
        documentName(context, DocumentsContract.buildDocumentUriUsingTree(tree, root)) ?: root.substringAfterLast(':')

    /** What is in the folder [id], by name. Throws when it can't be asked: gone is not the same as empty. */
    fun list(id: String = root): Map<String, Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
        val cursor = resolver.query(children, columns, null, null, null) ?: error("The backup folder can't be opened")
        return cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    val child = it.getString(0)
                    val name = it.getString(1) ?: continue
                    put(name, Entry(child, DocumentsContract.buildDocumentUriUsingTree(tree, child), it.getLong(2), it.getLong(3)))
                }
            }
        }
    }

    fun create(parent: String, name: String, type: String): Uri =
        DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, parent), type, name)
            ?: error("The backup folder can't be written to")

    fun createFolder(name: String): String = DocumentsContract.getDocumentId(create(root, name, Document.MIME_TYPE_DIR))

    fun delete(document: Uri) {
        runCatching { DocumentsContract.deleteDocument(resolver, document) }
    }
}

internal fun documentName(context: Context, document: Uri): String? = runCatching {
    context.contentResolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull()
