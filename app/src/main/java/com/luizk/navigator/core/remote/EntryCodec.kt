package com.luizk.navigator.core.remote

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Formato binario con el que el servicio de Shizuku envía un listado por un pipe. Se usa un
 * pipe y no el valor de retorno de Binder porque las transacciones Binder tienen un límite
 * de ~1 MB y una carpeta de caché puede tener decenas de miles de archivos.
 *
 * ```
 * int   versión (1)
 * byte  estado: 0 ok, 1 sin permiso, 2 no existe, 3 error de E/S
 * si ok, por cada entrada:
 *   bool  true
 *   UTF   nombre
 *   byte  tipo (ordinal de EntryType)
 *   long  tamaño lógico, long  bytes en disco, long  fecha de modificación
 * bool  false (fin)
 * ```
 */
object EntryCodec {
    private const val VERSION = 1
    private const val OK = 0
    private val failures = ListingFailure.entries

    fun writeSuccess(out: DataOutputStream, entries: List<FsEntry>) {
        out.writeInt(VERSION)
        out.writeByte(OK)
        for (e in entries) {
            out.writeBoolean(true)
            out.writeUTF(e.name)
            out.writeByte(e.type.ordinal)
            out.writeLong(e.size)
            out.writeLong(e.allocated)
            out.writeLong(e.lastModified)
        }
        out.writeBoolean(false)
        out.flush()
    }

    fun writeFailure(out: DataOutputStream, failure: ListingFailure) {
        out.writeInt(VERSION)
        out.writeByte(failures.indexOf(failure) + 1)
        out.flush()
    }

    /**
     * Lee un listado de [dirPath]. Las rutas de las entradas se reconstruyen en el cliente.
     * @throws ListingException si el servicio informó un fallo o el flujo está corrupto.
     */
    fun read(input: DataInputStream, dirPath: String): List<FsEntry> {
        try {
            if (input.readInt() != VERSION) throw ListingException(dirPath, ListingFailure.IO_ERROR)
            val status = input.readUnsignedByte()
            if (status != OK) {
                throw ListingException(dirPath, failures.getOrElse(status - 1) { ListingFailure.IO_ERROR })
            }
            val base = dirPath.trimEnd('/')
            val types = EntryType.entries
            val out = ArrayList<FsEntry>()
            while (input.readBoolean()) {
                val name = input.readUTF()
                val type = types.getOrElse(input.readUnsignedByte()) { EntryType.OTHER }
                out += FsEntry(
                    path = "$base/$name",
                    name = name,
                    type = type,
                    size = input.readLong(),
                    allocated = input.readLong(),
                    lastModified = input.readLong(),
                )
            }
            return out
        } catch (e: IOException) {
            throw ListingException(dirPath, ListingFailure.IO_ERROR, e)
        }
    }
}
