package com.funeingresos.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RegistroErrores {
    private fun directorio(context: Context): File = File(context.filesDir, "errores")

    fun registrar(context: Context, throwable: Throwable, origen: String = "") {
        try {
            val archivo = File(directorio(context), "${fechaActual()}.txt")
            archivo.parentFile?.mkdirs()
            val linea = StringBuilder()
            linea.append("[").append(horaActual()).append("] ").append(origen).append("\n")
            linea.append(throwable.javaClass.name).append(": ").append(throwable.message.orEmpty()).append("\n")
            throwable.stackTrace.forEach { elemento ->
                linea.append("   at ").append(elemento).append("\n")
            }
            throwable.cause?.let { causa ->
                linea.append("   Causa: ").append(causa.message).append("\n")
                causa.stackTrace.forEach { elemento ->
                    linea.append("      at ").append(elemento).append("\n")
                }
            }
            archivo.appendText(linea.toString())
        } catch (_: Exception) {
        }
    }

    fun leerRegistros(context: Context): List<String> {
        val directorio = directorio(context)
        if (!directorio.exists()) return emptyList()
        return directorio.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.take(10)
            ?.flatMap { it.readLines() }
            ?.take(500) ?: emptyList()
    }

    private fun fechaActual(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())

    private fun horaActual(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
}

