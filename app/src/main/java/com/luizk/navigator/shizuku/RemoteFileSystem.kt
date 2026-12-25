package com.luizk.navigator.shizuku

import android.os.ParcelFileDescriptor
import android.os.RemoteException
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import com.luizk.navigator.core.remote.EntryCodec
import java.io.BufferedInputStream
import java.io.DataInputStream

/** Lista directorios a través de [FileService]. Si el servicio muere, el listado falla con IO_ERROR. */
class RemoteFileSystem(private val service: IFileService) : FileSystemGateway {

    override fun list(dirPath: String): List<FsEntry> {
        val (read, write) = ParcelFileDescriptor.createPipe()
        try {
            service.list(dirPath, write)
        } catch (e: RemoteException) {
            read.close()
            throw ListingException(dirPath, ListingFailure.IO_ERROR, e)
        } finally {
            // Cerrar nuestra copia del extremo de escritura: así el EOF llega cuando el servicio cierra la suya.
            write.close()
        }
        return ParcelFileDescriptor.AutoCloseInputStream(read).use { input ->
            EntryCodec.read(DataInputStream(BufferedInputStream(input, 64 * 1024)), dirPath)
        }
    }
}
