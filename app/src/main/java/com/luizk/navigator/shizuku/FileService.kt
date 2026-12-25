package com.luizk.navigator.shizuku

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.annotation.Keep
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import com.luizk.navigator.core.fs.LocalFileSystem
import com.luizk.navigator.core.fs.LocalMover
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.fs.OpStatus
import java.nio.file.Paths
import com.luizk.navigator.core.remote.EntryCodec
import com.luizk.navigator.core.remote.RemotePathPolicy
import com.luizk.navigator.data.AndroidLstat
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import kotlin.system.exitProcess

/**
 * UserService de Shizuku. Se ejecuta en un proceso aparte con UID de shell (o root), que sí
 * puede leer Android/data y Android/obb. Lista, y mueve o borra solo donde RemotePathPolicy lo permite.
 */
class FileService() : IFileService.Stub() {

    /** Shizuku v13+ prefiere este constructor. */
    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    private val fs = LocalFileSystem(AndroidLstat)

    override fun destroy() {
        exitProcess(0)
    }

    override fun uid(): Int = Os.getuid()

    override fun move(from: String, to: String): Int {
        if (!RemotePathPolicy.canMove(from) || !RemotePathPolicy.canMove(to)) return OpStatus.encode(OpFailureReason.DENIED)
        return OpStatus.encode(LocalMover.move(Paths.get(from), Paths.get(to)))
    }

    override fun deleteTree(path: String): Int {
        if (!RemotePathPolicy.canDelete(path)) return OpStatus.encode(OpFailureReason.DENIED)
        return OpStatus.encode(LocalMover.deleteTree(Paths.get(path)))
    }
    override fun list(path: String, sink: ParcelFileDescriptor) {
        ParcelFileDescriptor.AutoCloseOutputStream(sink).use { raw ->
            val data = DataOutputStream(BufferedOutputStream(raw, 64 * 1024))
            try {
                if (!RemotePathPolicy.isAllowed(path)) {
                    EntryCodec.writeFailure(data, ListingFailure.DENIED)
                } else {
                    EntryCodec.writeSuccess(data, fs.list(path))
                }
            } catch (e: ListingException) {
                EntryCodec.writeFailure(data, e.failure)
            } catch (_: Exception) {
                // El cliente pudo cerrar el pipe; no hay a quién avisar.
            }
        }
    }
}
