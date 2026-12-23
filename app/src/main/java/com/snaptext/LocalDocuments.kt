package com.snaptext

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream

// The system's file screens, limited to files on the phone: cloud drives are not offered.

class OpenLocalDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

/** The user picks the folder and the name; the app can write to that one file only. */
class CreateLocalDocument(mimeType: String) : ActivityResultContracts.CreateDocument(mimeType) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

object LocalDocuments {
    /** Fills the file the user just created. Returns its name, or null when it failed (nothing is left behind). */
    fun write(context: Context, uri: Uri, block: (OutputStream) -> Unit): String? {
        val resolver = context.contentResolver
        val ok = runCatching { resolver.openOutputStream(uri, "wt")?.use(block) != null }.getOrDefault(false)
        if (!ok) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            return null
        }
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
    }
}
