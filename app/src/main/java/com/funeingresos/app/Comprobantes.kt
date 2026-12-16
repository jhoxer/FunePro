package com.funeingresos.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Comprobantes {

    const val DIRECTORIO = "compartidos"

    private const val ANCHO = 595
    private const val ALTO = 842
    private const val MARGEN = 48f
    private const val COLUMNA_VALOR = 155f
    private const val LIMITE_INFERIOR = 760f

    fun directorio(context: Context): File = File(context.filesDir, DIRECTORIO).apply { mkdirs() }

    fun nombreArchivo(ingreso: Ingreso): String {
        val limpio = ingreso.nombre.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(30)
        return "comprobante-${ingreso.id}-$limpio.pdf"
    }

    fun generar(
        context: Context,
        ingreso: Ingreso,
        fechaTexto: String,
        montoTexto: String,
        abonadoTexto: String,
        saldoTexto: String,
        estadoTexto: String
    ): File {
        val documento = PdfDocument()
        try {
            val pagina = documento.startPage(PdfDocument.PageInfo.Builder(ANCHO, ALTO, 1).create())
            val lienzo = pagina.canvas

            val pinturaTitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 22f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                color = 0xFF1A1A1A.toInt()
            }
            val pinturaSubtitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11f
                color = 0xFF6B6B6B.toInt()
            }
            val pinturaEtiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 10.5f
                color = 0xFF6B6B6B.toInt()
            }
            val pinturaValor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 12f
                color = 0xFF1A1A1A.toInt()
            }
            val pinturaValorFuerte = Paint(pinturaValor).apply {
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val pinturaSeparador = Paint().apply { color = 0xFFD8D8D8.toInt() }

            var y = MARGEN + 22f
            lienzo.drawText(context.getString(R.string.pdf_titulo), MARGEN, y, pinturaTitulo)
            y += 18f
            val emitido = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            lienzo.drawText(
                "${context.getString(R.string.app_name)} · $emitido",
                MARGEN,
                y,
                pinturaSubtitulo
            )
            y += 12f
            lienzo.drawRect(MARGEN, y, ANCHO - MARGEN, y + 1f, pinturaSeparador)
            y += 28f

            fun fila(rotulo: String, contenido: String, pintura: Paint = pinturaValor) {
                if (y > LIMITE_INFERIOR) return
                lienzo.drawText(rotulo.uppercase(Locale.getDefault()), MARGEN, y, pinturaEtiqueta)
                y = dibujarMultilinea(
                    lienzo,
                    contenido,
                    pintura,
                    MARGEN + COLUMNA_VALOR,
                    y,
                    ANCHO - MARGEN - COLUMNA_VALOR - MARGEN
                ) + 4f
            }

            fila(context.getString(R.string.pdf_codigo), ingreso.id.toString())
            fila(context.getString(R.string.pdf_servicio), ingreso.nombre, pinturaValorFuerte)
            if (ingreso.empresa.isNotBlank()) {
                fila(context.getString(R.string.detalle_empresa), ingreso.empresa)
            }
            if (ingreso.tipo.isNotBlank()) {
                fila(context.getString(R.string.detalle_tipo), ingreso.tipo)
            }
            fila(context.getString(R.string.detalle_fecha), fechaTexto)
            if (ingreso.telefono.isNotBlank()) {
                fila(context.getString(R.string.detalle_telefono), ingreso.telefono)
            }
            fila(context.getString(R.string.estado_pago), estadoTexto)
            fila(context.getString(R.string.detalle_monto), montoTexto)
            fila(context.getString(R.string.detalle_abonado), abonadoTexto)
            fila(context.getString(R.string.pdf_saldo), saldoTexto, pinturaValorFuerte)

            if (ingreso.notas.isNotBlank() && y <= LIMITE_INFERIOR) {
                lienzo.drawText(
                    context.getString(R.string.seccion_notas).uppercase(Locale.getDefault()),
                    MARGEN,
                    y,
                    pinturaEtiqueta
                )
                y += 18f
                dibujarMultilinea(
                    lienzo,
                    ingreso.notas,
                    pinturaValor,
                    MARGEN,
                    y,
                    ANCHO - MARGEN * 2
                )
            }

            lienzo.drawRect(MARGEN, LIMITE_INFERIOR + 30f, ANCHO - MARGEN, LIMITE_INFERIOR + 31f, pinturaSeparador)
            lienzo.drawText(
                context.getString(R.string.pdf_pie, context.getString(R.string.app_name)),
                MARGEN,
                LIMITE_INFERIOR + 48f,
                pinturaSubtitulo
            )

            documento.finishPage(pagina)
            val destino = File(directorio(context), nombreArchivo(ingreso))
            FileOutputStream(destino).use { documento.writeTo(it) }
            return destino
        } finally {
            documento.close()
        }
    }

    private fun dibujarMultilinea(
        lienzo: Canvas,
        texto: String,
        pintura: Paint,
        x: Float,
        y: Float,
        anchoMax: Float
    ): Float {
        val interlinea = pintura.textSize * 1.35f
        var cursor = y
        texto.split("\n").forEach { parrafo ->
            var linea = StringBuilder()
            parrafo.split(" ").filter { it.isNotBlank() }.forEach { palabra ->
                val candidata = if (linea.isEmpty()) palabra else "$linea $palabra"
                if (linea.isNotEmpty() && pintura.measureText(candidata) > anchoMax) {
                    lienzo.drawText(linea.toString(), x, cursor, pintura)
                    cursor += interlinea
                    linea = StringBuilder(palabra)
                } else {
                    linea = StringBuilder(candidata)
                }
            }
            if (linea.isNotEmpty()) {
                lienzo.drawText(linea.toString(), x, cursor, pintura)
                cursor += interlinea
            }
        }
        return cursor
    }
}
