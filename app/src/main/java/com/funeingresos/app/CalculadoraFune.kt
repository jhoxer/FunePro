package com.funeingresos.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class CalculadoraFune(
    private val raiz: View,
    private val contexto: Context,
    private val alCambiar: (Double) -> Unit = {},
    private val alCopiar: (String, String) -> Unit = { _, _ -> }
) {

    val campoMoneda: CampoTasaFune = raiz.findViewById(R.id.calc_campo_moneda)
    val campoBs: CampoTasaFune = raiz.findViewById(R.id.calc_campo_bs)
    val cabecera: View = raiz.findViewById(R.id.calc_cabecera)
    val cuerpo: View = raiz.findViewById(R.id.calc_cuerpo)
    val botonPlegar: View = raiz.findViewById(R.id.calc_btn_plegar)
    val titulo: TextView = raiz.findViewById(R.id.calc_titulo)

    private val subtitulo: TextView = raiz.findViewById(R.id.calc_subtitulo)
    private val chips = arrayOf(
        raiz.findViewById<TextView>(R.id.calc_chip_dolar),
        raiz.findViewById<TextView>(R.id.calc_chip_euro),
        raiz.findViewById<TextView>(R.id.calc_chip_usdt)
    )
    private val copiarMoneda: View = raiz.findViewById(R.id.calc_copiar_moneda)
    private val copiarBs: View = raiz.findViewById(R.id.calc_copiar_bs)
    private val iconoCopiarMoneda: ImageView = raiz.findViewById(R.id.calc_icono_copiar_moneda)
    private val iconoCopiarBs: ImageView = raiz.findViewById(R.id.calc_icono_copiar_bs)
    private val textoCopiarMoneda: TextView = raiz.findViewById(R.id.calc_txt_copiar_moneda)
    private val textoCopiarBs: TextView = raiz.findViewById(R.id.calc_txt_copiar_bs)

    private val formato = DecimalFormat(
        "#,##0.00",
        DecimalFormatSymbols(Locale.forLanguageTag("es-VE"))
    )
    private var posicion = 0
    private var tasas = doubleArrayOf(0.0, 0.0, 0.0)
    private var sincronizando = false
    private var abierta = true

    private val simbolos = arrayOf("US$", "€", "USDT")
    private val etiquetas = arrayOf(
        contexto.getString(R.string.campo_dolares),
        contexto.getString(R.string.campo_euros),
        contexto.getString(R.string.campo_usdt)
    )

    fun conectar() {
        chips.forEachIndexed { indice, chip ->
            chip.setOnClickListener {
                chip.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                seleccionar(indice)
            }
        }

        campoMoneda.entrada().addTextChangedListener(observer {
            if (sincronizando) return@observer
            val monto = parsear(campoMoneda.getValor())
            val tasa = tasaActual()
            if (monto <= 0.0 || tasa <= 0.0) {
                sincronizando = true
                campoBs.setValor("")
                sincronizando = false
            } else {
                sincronizando = true
                campoBs.setValor(formato.format(monto * tasa))
                sincronizando = false
            }
            notificar()
        })

        campoBs.entrada().addTextChangedListener(observer {
            if (sincronizando) return@observer
            val monto = parsear(campoBs.getValor())
            val tasa = tasaActual()
            if (monto <= 0.0 || tasa <= 0.0) {
                sincronizando = true
                campoMoneda.setValor("")
                sincronizando = false
            } else {
                sincronizando = true
                campoMoneda.setValor(formato.format(monto / tasa))
                sincronizando = false
            }
            notificar()
        })

        copiarMoneda.setOnClickListener {
            copiarMoneda.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            copiar(campoMoneda.getValor(), simbolos[posicion])
        }
        copiarBs.setOnClickListener {
            copiarBs.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            copiar(campoBs.getValor(), "Bs")
        }

        seleccionar(0)
    }

    fun setTasas(dolar: Double, euro: Double, usdt: Double) {
        tasas = doubleArrayOf(dolar, euro, usdt)
        actualizarSubtitulo()
    }

    fun tasaActual(): Double = when (posicion) {
        0 -> tasas[0]
        1 -> tasas[1]
        else -> tasas[2]
    }

    fun posicionActual(): Int = posicion

    fun valorEnBs(): Double {
        val tasa = tasaActual()
        if (tasa <= 0.0) return 0.0
        val monto = parsear(campoMoneda.getValor())
        return if (monto > 0.0) monto * tasa else parsear(campoBs.getValor())
    }

    fun valorEnMoneda(): Double {
        val tasa = tasaActual()
        if (tasa <= 0.0) return 0.0
        val monto = parsear(campoBs.getValor())
        return if (monto > 0.0) monto / tasa else parsear(campoMoneda.getValor())
    }

    fun limpiar() {
        sincronizando = true
        campoMoneda.limpiar()
        campoBs.limpiar()
        sincronizando = false
        notificar()
    }

    fun estaAbierta(): Boolean = abierta

    fun setAbierta(valor: Boolean, animar: Boolean = true) {
        abierta = valor
        botonPlegar.contentDescription = contexto.getString(
            if (valor) R.string.cd_cerrar_calculadora else R.string.cd_abrir_calculadora
        )
        botonPlegar.animate().cancel()
        if (!animar || AnimacionApp.reducido(raiz)) {
            raiz.visibility = if (valor) View.VISIBLE else View.GONE
            botonPlegar.rotation = if (valor) 0f else 180f
            raiz.alpha = 1f
            raiz.translationY = 0f
            return
        }
        if (valor) {
            raiz.visibility = View.VISIBLE
            raiz.alpha = 0f
            raiz.translationY = -8f * resourcesDisplayDensity()
            raiz.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start()
            botonPlegar.animate().rotation(0f).setDuration(220L).start()
        } else {
            raiz.animate()
                .alpha(0f)
                .translationY(-8f * resourcesDisplayDensity())
                .setDuration(180L)
                .withEndAction {
                    raiz.visibility = View.GONE
                    raiz.alpha = 1f
                    raiz.translationY = 0f
                }
                .start()
            botonPlegar.animate().rotation(180f).setDuration(220L).start()
        }
    }

    private fun resourcesDisplayDensity(): Float = contexto.resources.displayMetrics.density

    private fun seleccionar(indice: Int) {
        posicion = indice.coerceIn(0, 2)
        chips.forEachIndexed { i, chip ->
            val seleccionado = i == posicion
            chip.isSelected = seleccionado
            chip.setTextColor(contexto.getColor(R.color.texto))
            chip.setTypeface(
                android.graphics.Typeface.create(
                    "sans",
                    if (seleccionado) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
                )
            )
        }
        campoMoneda.setEtiqueta(etiquetas[posicion])
        actualizarSubtitulo()
        val monto = parsear(campoMoneda.getValor())
        val tasa = tasaActual()
        if (monto > 0.0 && tasa > 0.0) {
            sincronizando = true
            campoBs.setValor(formato.format(monto * tasa))
            sincronizando = false
        }
        notificar()
    }

    private fun actualizarSubtitulo() {
        val tasa = tasaActual()
        subtitulo.text = if (tasa > 0.0) {
            contexto.getString(
                R.string.subtitulo_tasa,
                simbolos[posicion],
                formato.format(tasa)
            )
        } else {
            contexto.getString(R.string.sin_tasa)
        }
    }

    private fun notificar() {
        actualizarEstadoCopia()
        alCambiar(valorEnBs())
    }

    private fun actualizarEstadoCopia() {
        val hayMoneda = !campoMoneda.getValor().isBlank()
        val hayBs = !campoBs.getValor().isBlank()
        pintarCopia(iconoCopiarMoneda, textoCopiarMoneda, hayMoneda)
        pintarCopia(iconoCopiarBs, textoCopiarBs, hayBs)
    }

    private fun pintarCopia(icono: ImageView, texto: TextView, activo: Boolean) {
        val color = if (activo) {
            contexto.getColor(R.color.texto)
        } else {
            contexto.getColor(R.color.calculo_copia_inactiva)
        }
        icono.setColorFilter(color)
        texto.setTextColor(color)
        texto.alpha = if (activo) 1f else 0.75f
        icono.alpha = if (activo) 1f else 0.75f
    }

    private fun copiar(valor: String, etiqueta: String) {
        if (valor.isBlank()) {
            android.widget.Toast.makeText(
                contexto,
                R.string.sin_resultado_calculadora,
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        val portapapeles = contexto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        portapapeles.setPrimaryClip(
            ClipData.newPlainText(contexto.getString(R.string.etiqueta_portapapeles_tasa), valor)
        )
        alCopiar(valor, etiqueta)
    }

    private fun parsear(texto: String): Double {
        val limpio = texto.trim().replace(" ", "")
        if (limpio.isEmpty()) return 0.0
        if (limpio.contains(",")) {
            return limpio.replace(".", "").replace(",", ".").toDoubleOrNull() ?: 0.0
        }
        val normalizado = if (limpio.matches(Regex("\\d{1,3}(\\.\\d{3})+"))) {
            limpio.replace(".", "")
        } else {
            limpio
        }
        return normalizado.toDoubleOrNull() ?: 0.0
    }

    private fun observer(accion: () -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = accion()
    }
}

