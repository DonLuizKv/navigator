package com.luizk.navigator.shizuku;

import android.os.ParcelFileDescriptor;

/** Servicio de solo lectura que corre con la identidad de Shizuku (shell o root). */
interface IFileService {
    /** Reservado por Shizuku para detener el servicio. */
    void destroy() = 16777114;

    /**
     * Escribe en [sink] el listado de [path] (formato EntryCodec) y lo cierra.
     * Es oneway para que el cliente pueda leer el pipe mientras el servicio escribe.
     */
    oneway void list(String path, in ParcelFileDescriptor sink) = 1;

    /** UID del proceso: 2000 con ADB, 0 con root. */
    int uid() = 2;
}
