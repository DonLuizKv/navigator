package com.luizk.navigator.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** Abre un archivo con la app que el usuario elija, mediante un URI content:// de solo lectura. */
class FileOpener(private val context: Context) {

    /** @return false si ninguna app puede abrirlo. */
    fun open(path: String): Boolean {
        val file = File(path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", file)
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase())
            ?: "*/*"
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(Intent.createChooser(view, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
