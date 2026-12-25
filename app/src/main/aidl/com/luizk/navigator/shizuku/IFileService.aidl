package com.luizk.navigator.shizuku;

import android.os.ParcelFileDescriptor;

/**
 * Servicio que corre con la identidad de Shizuku (shell o root). Lista Android/data y obb, y
 * mueve o borra solo dentro de ellas o de la papelera de Navigator (RemotePathPolicy).
 */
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

    /** Renombra sin sobrescribir ni copiar. Devuelve OpStatus (0 = bien). */
    int move(String from, String to) = 3;

    /** Borra definitivamente, sin seguir enlaces. Devuelve OpStatus (0 = bien). */
    int deleteTree(String path) = 4;
}
