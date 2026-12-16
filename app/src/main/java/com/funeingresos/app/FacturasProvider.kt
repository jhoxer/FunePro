package com.funeingresos.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale

class FacturasProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val archivo = archivoDe(uri) ?: return null
        return ParcelFileDescriptor.open(archivo, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val archivo = archivoDe(uri) ?: return null
        val columnas = projection
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(columnas)
        val fila = cursor.newRow()
        columnas.forEach { columna ->
            when (columna) {
                OpenableColumns.DISPLAY_NAME -> fila.add(archivo.name)
                OpenableColumns.SIZE -> fila.add(archivo.length())
                else -> fila.add(null)
            }
        }
        return cursor
    }

    override fun getType(uri: Uri): String? {
        val nombre = uri.lastPathSegment ?: return null
        return when (nombre.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic", "heif" -> "image/heic"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private fun archivoDe(uri: Uri): File? {
        val segmentos = uri.pathSegments ?: return null
        val (carpeta, nombre) = when (segmentos.size) {
            1 -> "facturas" to segmentos[0]
            2 -> segmentos[0] to segmentos[1]
            else -> return null
        }
        if (carpeta != "facturas" && carpeta != Comprobantes.DIRECTORIO) return null
        if (!nombreArchivoSeguro(nombre)) return null
        val base = context?.filesDir ?: return null
        val archivo = File(File(base, carpeta), nombre)
        return archivo.takeIf { it.isFile }
    }

    companion object {
        fun nombreArchivoSeguro(nombre: String): Boolean =
            nombre.isNotBlank() &&
                !nombre.contains('/') &&
                !nombre.contains('\\') &&
                !nombre.contains("..")
    }
}
