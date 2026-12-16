package com.funeingresos.app

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Respaldos {
    const val ARCHIVO = "respaldo_automatico.csv"
    const val ANTERIOR = "respaldo_anterior.csv"
    const val META = "respaldo_meta.json"
    const val META_ANTERIOR = "respaldo_meta_anterior.json"
    const val FACTURAS = "respaldo_facturas.csv"
    const val FACTURAS_ANTERIOR = "respaldo_facturas_anterior.csv"

    /** Copias de nombre estable en Descargas: se sobrescriben y nunca se borran. */
    const val EXTERNO_CSV = "FunePro-actual-respaldo.csv"
    const val EXTERNO_ZIP = "FunePro-actual-completo.zip"

    fun resumen(context: Context): String {
        val meta = File(context.filesDir, META)
        if (!meta.exists()) return context.getString(R.string.ultimo_respaldo_nunca)
        return try {
            val datos = JSONObject(meta.readText(Charsets.UTF_8))
            val fecha = datos.optLong("fecha", 0L)
            val texto = if (fecha > 0L) {
                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(fecha))
            } else {
                context.getString(R.string.fecha_inicial)
            }
            context.getString(
                R.string.ultimo_respaldo,
                texto,
                datos.optInt("registros", 0)
            )
        } catch (_: Exception) {
            context.getString(R.string.ultimo_respaldo_nunca)
        }
    }

    fun resumenExterno(context: Context): String {
        val copias = listOf(EXTERNO_ZIP, EXTERNO_CSV)
            .mapNotNull { buscarCopiaExterna(context, it) }
        if (copias.isEmpty()) return context.getString(R.string.copia_externa_inexistente)
        val fecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        return copias.joinToString("\n") { copia ->
            context.getString(
                R.string.copia_externa_resumen,
                copia.nombre,
                fecha.format(Date(copia.fecha)),
                formatearTamano(copia.tamano)
            )
        }
    }

    @SuppressLint("NewApi")
    fun abrirCopiaExterna(context: Context, nombre: String, limite: Long = Long.MAX_VALUE): File? {
        val destino = File(context.cacheDir, "copia_externa.tmp")
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = uriCopiaExterna(context, nombre) ?: return null
                // Consultar tamaño antes de copiar
                val tamano = obtenerTamanoUri(context, uri)
                if (tamano > limite) {
                    return null
                }
                copiarUriLimitado(context, uri, destino, limite)
            } else {
                val origen = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    nombre
                )
                if (!origen.isFile) return null
                if (origen.length() > limite) return null
                origen.copyTo(destino, overwrite = true)
            }
            if (destino.isFile) destino else null
        } catch (_: Exception) {
            destino.delete()
            null
        }
    }

    private fun obtenerTamanoUri(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun copiarUriLimitado(context: Context, uri: Uri, destino: File, limite: Long) {
        val entrada = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Sin entrada para el archivo")
        entrada.use { flujo ->
            destino.outputStream().use { salida ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val leidos = flujo.read(buffer)
                    if (leidos < 0) break
                    total += leidos
                    if (total > limite) throw IOException("Archivo demasiado grande")
                    salida.write(buffer, 0, leidos)
                }
                if (total <= 0L) throw IOException("Archivo vacío")
            }
        }
    }

    @SuppressLint("NewApi")
    private fun buscarCopiaExterna(context: Context, nombre: String): CopiaExterna? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        MediaStore.Files.FileColumns.DATE_MODIFIED,
                        MediaStore.Downloads.SIZE
                    ),
                    "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                    arrayOf(nombre),
                    null
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) null
                    else CopiaExterna(nombre, cursor.getLong(0) * 1000L, cursor.getLong(1))
                }
            } else {
                val archivo = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    nombre
                )
                if (archivo.isFile) {
                    CopiaExterna(nombre, archivo.lastModified(), archivo.length())
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("NewApi")
    private fun uriCopiaExterna(context: Context, nombre: String): Uri? {
        val coleccion = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val id = context.contentResolver.query(
            coleccion,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(nombre),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        } ?: return null
        return ContentUris.withAppendedId(coleccion, id)
    }

    private fun formatearTamano(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(
            Locale.getDefault(),
            "%.1f MB",
            bytes / 1024.0 / 1024.0
        )
        bytes >= 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

private data class CopiaExterna(val nombre: String, val fecha: Long, val tamano: Long)
