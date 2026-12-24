package com.luizk.navigator.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Paquetes instalados con su nombre visible (necesita QUERY_ALL_PACKAGES). Se carga una vez
 * y se refresca bajo demanda; la primera lectura conviene hacerla fuera del hilo principal.
 */
class InstalledAppsResolver(private val context: Context) {

    @Volatile
    private var cache: Map<String, String>? = null

    fun labels(): Map<String, String> = cache ?: load().also { cache = it }

    fun invalidate() {
        cache = null
    }

    private fun load(): Map<String, String> {
        val pm = context.packageManager
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
        return apps.associate { it.packageName to pm.getApplicationLabel(it).toString() }
    }
}
