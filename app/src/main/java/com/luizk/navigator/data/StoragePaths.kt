package com.luizk.navigator.data

import android.os.Environment

object StoragePaths {
    /** Raíz del almacenamiento compartido principal (/storage/emulated/0). */
    val primaryRoot: String get() = Environment.getExternalStorageDirectory().absolutePath

    /** Carpeta de la papelera de Navigator, en la raíz del almacenamiento. */
    const val TRASH_DIR = ".navigator_trash"

    val trashPath: String get() = "$primaryRoot/$TRASH_DIR"
}
