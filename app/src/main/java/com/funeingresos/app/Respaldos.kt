package com.funeingresos.app

import android.content.Context
import org.json.JSONObject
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

    fun resumen(context: Context): String {
        val meta = java.io.File(context.filesDir, META)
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
}

