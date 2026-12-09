package com.philipthamm.crimp360

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

internal fun InputStream.readJsonFile(): String {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        require(result.size() + read <= TrainingJson.MAX_BYTES) { "The file exceeds 16 MB." }
        result.write(buffer, 0, read)
    }
    return result.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

internal class LibraryStore(directory: File) {
    private val file = AtomicFile(File(directory, "library.json"))
    private val journal = AtomicFile(File(directory, "workout.json"))

    fun load(): Library = read(file) ?: Library(plans = listOf(Plan.example())).also(::save)
    fun interrupted(): Session? = read(journal)?.ongoing

    fun save(library: Library) = write(file, library.copy(ongoing = null))

    fun checkpoint(session: Session) = write(journal, Library(plans = emptyList(), ongoing = session))

    fun clearCheckpoint() = journal.delete()

    private fun read(target: AtomicFile): Library? {
        val input = try { target.openRead() } catch (failure: FileNotFoundException) {
            if (target.baseFile.exists()) throw failure
            return null
        }
        return input.use { TrainingJson.decodeLibrary(it.readJsonFile()) }
    }

    private fun write(target: AtomicFile, library: Library) {
        val bytes = TrainingJson.encodeLibrary(library).toByteArray()
        require(bytes.size <= TrainingJson.MAX_BYTES) { "Local storage exceeds 16 MB." }
        val output = target.startWrite()
        try {
            output.write(bytes)
            target.finishWrite(output)
        } catch (failure: Exception) {
            target.failWrite(output)
            throw failure
        }
    }
}

class ExportProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/json"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(export(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri, projection: Array<String>?, selection: String?,
        selectionArgs: Array<String>?, sortOrder: String?,
    ): MatrixCursor {
        val file = export(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            addRow(columns.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> file.name
                    OpenableColumns.SIZE -> file.length()
                    else -> null
                }
            })
        }
    }

    private fun export(uri: Uri): File {
        val path = uri.pathSegments.singleOrNull()
        if (path == null || !Regex("Crimp360-[a-zA-Z0-9-]+[.]json").matches(path)) throw FileNotFoundException()
        val file = File(File(requireNotNull(context).cacheDir, "exports"), path)
        if (!file.isFile) throw FileNotFoundException()
        return file
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int = throw UnsupportedOperationException()
}
