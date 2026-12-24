package com.luizk.navigator.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.Lstat
import com.luizk.navigator.core.fs.RawStat
import java.io.IOException
import java.nio.file.Path

/**
 * lstat nativo: una sola llamada al sistema por entrada y bloques reales en disco
 * (st_blocks × 512), que es lo que de verdad ocupa cada archivo.
 */
object AndroidLstat : Lstat {
    override fun lstat(path: Path): RawStat {
        val st = try {
            Os.lstat(path.toString())
        } catch (e: ErrnoException) {
            throw IOException(e)
        }
        val type = when {
            OsConstants.S_ISLNK(st.st_mode) -> EntryType.SYMLINK
            OsConstants.S_ISDIR(st.st_mode) -> EntryType.DIRECTORY
            OsConstants.S_ISREG(st.st_mode) -> EntryType.FILE
            else -> EntryType.OTHER
        }
        return RawStat(
            type = type,
            size = st.st_size,
            allocated = st.st_blocks * 512L,
            lastModified = st.st_mtime * 1000L,
        )
    }
}
