package com.luizk.navigator.shizuku

import android.os.RemoteException
import com.luizk.navigator.core.fs.Mover
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.fs.OpStatus
import java.nio.file.Path

/** Mueve y borra a través de [FileService]. Si el servicio muere, la operación falla con IO_ERROR. */
class RemoteMover(private val service: IFileService) : Mover {

    override fun move(src: Path, dst: Path): OpFailureReason? = call { service.move(src.toString(), dst.toString()) }

    override fun deleteTree(path: Path): OpFailureReason? = call { service.deleteTree(path.toString()) }

    private inline fun call(block: () -> Int): OpFailureReason? = try {
        OpStatus.decode(block())
    } catch (_: RemoteException) {
        OpFailureReason.IO_ERROR
    }
}
