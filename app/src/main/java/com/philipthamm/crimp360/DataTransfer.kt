package com.philipthamm.crimp360

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val OPEN_JSON = 61
private const val CREATE_JSON = 62

@Suppress("DEPRECATION")
internal fun MainActivity.openImport() {
    val request = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        addCategory(Intent.CATEGORY_OPENABLE)
    }
    runCatching { startActivityForResult(request, OPEN_JSON) }
        .onFailure { toast("No file picker is available.") }
}

internal fun MainActivity.export(plan: Plan?) {
    val snapshot = library
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val json = if (plan == null) TrainingJson.encodeBackup(snapshot) else TrainingJson.encodePlan(plan)
                require(json.toByteArray().size <= TrainingJson.MAX_BYTES)
                val directory = File(cacheDir, "exports").apply { mkdirs() }
                val expires = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L
                directory.listFiles()?.filter { it.lastModified() < expires }?.forEach { it.delete() }
                val prefix = if (plan == null) "Crimp360-backup" else "Crimp360-plan"
                File(directory, "$prefix-${newId()}.json").apply { writeText(json) }
            }
        }
        val file = result.getOrElse {
            toast("The JSON export could not be created.")
            return@launch
        }
        val dialog = AppDialog(this@export, "Export JSON", R.drawable.ic_export)
        dialog.action("Save file", R.drawable.ic_save) {
            saveExport(file, if (plan == null) "Crimp360-backup.json" else "Crimp360-plan.json")
        }
        dialog.action("Share file", R.drawable.ic_share) { shareExport(file) }
        dialog.closeButton("Cancel")
        dialog.show()
    }
}

@Suppress("DEPRECATION")
private fun MainActivity.saveExport(file: File, displayName: String) {
    pendingExport = file.name
    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        type = "application/json"
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_TITLE, displayName)
    }
    runCatching { startActivityForResult(intent, CREATE_JSON) }.onFailure {
        pendingExport = null
        toast("No file picker is available.")
    }
}

private fun MainActivity.shareExport(file: File) {
    val uri = Uri.Builder().scheme("content").authority("$packageName.exports").appendPath(file.name).build()
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { startActivity(Intent.createChooser(share, "Share JSON")) }
        .onFailure { toast("No app can share this file.") }
}

internal fun MainActivity.handleDocumentResult(requestCode: Int, resultCode: Int, uri: Uri?) {
    if (requestCode == CREATE_JSON) {
        val name = pendingExport
        pendingExport = null
        if (resultCode != Activity.RESULT_OK || uri == null || name == null) return
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(File(cacheDir, "exports"), name)
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }
            }
            toast(if (result.isSuccess) "JSON saved." else "The file could not be saved.")
        }
    }
    if (requestCode == OPEN_JSON && resultCode == Activity.RESULT_OK && uri != null && failure == null) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(contentResolver.openInputStream(uri)).use {
                        TrainingJson.decodeBackup(it.readJsonFile())
                    }
                }
            }
            result.onSuccess { confirmImport(it) }.onFailure {
                toast(when (it.message) {
                    "Unsupported file version.", "The file exceeds 16 MB." -> requireNotNull(it.message)
                    else -> "This file is not a valid Crimp360 export."
                })
            }
        }
    }
}

private fun MainActivity.confirmImport(backup: Backup) {
    val preview = mergeBackup(library, backup, replace = false)
    if (preview.conflicting == 0 && preview.added == 0) {
        toast("These records are already saved.")
        return
    }
    fun apply(replace: Boolean) {
        val result = mergeBackup(library, backup, replace)
        if (save(result.library)) {
            toast(if (result.added == 0) "These records are already saved." else "Imported ${result.added} records.")
            showPlans()
        }
    }
    val title = when {
        preview.conflicting > 0 -> "Matching records differ"
        backup.single -> "Import plan?"
        else -> "Import backup?"
    }
    val dialog = AppDialog(this, title, R.drawable.ic_import)
    if (preview.conflicting == 0) {
        dialog.message("${backup.plans.size} plans · ${backup.history.size} workouts")
        dialog.action("Import", R.drawable.ic_check) { apply(false) }
    } else {
        dialog.message("Keep both versions or replace matching records with the imported versions.")
        dialog.action("Keep both", R.drawable.ic_copy) { apply(false) }
        dialog.action("Replace", R.drawable.ic_import, destructive = true) { apply(true) }
    }
    dialog.closeButton("Cancel")
    dialog.show()
}
