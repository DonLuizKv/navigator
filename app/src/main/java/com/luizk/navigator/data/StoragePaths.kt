package com.luizk.navigator.data

import android.os.Environment

object StoragePaths {
    /** Raíz del almacenamiento compartido principal (/storage/emulated/0). */
    val primaryRoot: String get() = Environment.getExternalStorageDirectory().absolutePath

    /** Carpeta de la papelera de Navigator, en la raíz del almacenamiento. */
    const val TRASH_DIR = ".navigator_trash"

    val trashPath: String get() = "$primaryRoot/$TRASH_DIR"

    private val restrictedSuffixes = listOf("/Android/data", "/Android/obb")

    /**
     * Desde Android 11, Android/data y Android/obb no son legibles ni con acceso a todos
     * los archivos: el listado sale vacío o parcial. Se marcan como restringidas para no
     * reportar 0 bytes como si fuera un dato real. En la fase 4 se leerán con Shizuku.
     */
    fun isRestricted(path: String): Boolean {
        val root = primaryRoot
        return restrictedSuffixes.any { path.equals(root + it, ignoreCase = true) }
    }
}
