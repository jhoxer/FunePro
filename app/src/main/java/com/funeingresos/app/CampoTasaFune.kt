package com.funeingresos.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout

class CampoTasaFune @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val pinturaBorde = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val pinturaEtiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(16f)
        typeface = Typeface.create("sans", Typeface.NORMAL)
    }
    private val entrada = EditText(context)
    private var etiqueta = ""
    private var flotante = false
    private var progreso = 0f
    private var animador: ValueAnimator? = null

    private val espacioSuperior = dp(16f)
    private val margenEtiqueta = dp(16f)
    private val radioBorde = dp(4f)
    private val desfaseEntrada = dp(8f)

    private val colorPrimario: Int by lazy { TemaApp.colorPrimarioTexto(context) }
    private val colorBorde: Int by lazy { context.getColor(R.color.calculo_borde_campo) }
    private val colorTexto: Int by lazy { context.getColor(R.color.texto) }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        val atributos = context.obtainStyledAttributes(attrs, R.styleable.CampoTasaFune)
        etiqueta = atributos.getString(R.styleable.CampoTasaFune_etiqueta).orEmpty()
        atributos.recycle()

        entrada.background = null
        entrada.gravity = Gravity.CENTER_VERTICAL
        entrada.setPadding(margenEtiqueta.toInt(), 0, margenEtiqueta.toInt(), 0)
        entrada.setTextColor(colorTexto)
        entrada.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        entrada.isSingleLine = true
        entrada.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        entrada.imeOptions = EditorInfo.IME_ACTION_DONE
        entrada.contentDescription = etiqueta
        addView(
            entrada,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        entrada.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                actualizarEstadoFlotante()
            }
        })
        entrada.setOnFocusChangeListener { _, _ -> actualizarEstadoFlotante() }
    }

    fun setEtiqueta(texto: String) {
        etiqueta = texto
        entrada.contentDescription = texto
        invalidate()
    }

    fun getEtiqueta(): String = etiqueta

    fun setValor(texto: String) {
        if (entrada.text.toString() == texto) return
        entrada.setText(texto)
        entrada.setSelection(entrada.text?.length ?: 0)
    }

    fun getValor(): String = entrada.text.toString()

    fun entrada(): EditText = entrada

    fun limpiar() {
        entrada.setText("")
    }

    private fun actualizarEstadoFlotante() {
        val nuevo = entrada.hasFocus() || !entrada.text.isNullOrBlank()
        if (nuevo == flotante) return
        flotante = nuevo
        animarProgreso(if (nuevo) 1f else 0f)
    }

    private fun animarProgreso(destino: Float) {
        animador?.cancel()
        if (AnimacionApp.reducido(this)) {
            progreso = destino
            aplicarProgreso()
            return
        }
        animador = ValueAnimator.ofFloat(progreso, destino).apply {
            duration = 180L
            addUpdateListener {
                progreso = it.animatedValue as Float
                aplicarProgreso()
            }
            start()
        }
    }

    private fun aplicarProgreso() {
        entrada.translationY = desfaseEntrada + desfaseEntrada * progreso
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ancho = width.toFloat()
        val alto = height.toFloat()
        if (ancho <= 0f || alto <= 0f) return

        val altoCaja = alto - espacioSuperior
        val metrics = pinturaEtiqueta.fontMetrics
        val baseCentrada = espacioSuperior + altoCaja / 2f - (metrics.ascent + metrics.descent) / 2f
        val baseFlotante = espacioSuperior - dp(2f)
        val base = baseCentrada + (baseFlotante - baseCentrada) * progreso

        val anchoEtiqueta = pinturaEtiqueta.measureText(etiqueta)
        val inicioHueco = margenEtiqueta
        val finHueco = margenEtiqueta + anchoEtiqueta
        val hueco = if (progreso > 0f) {
            val centro = (inicioHueco + finHueco) / 2f
            val medio = (finHueco - inicioHueco) / 2f + dp(3f)
            val apertura = medio * progreso
            centro - apertura to centro + apertura
        } else {
            margenEtiqueta to margenEtiqueta
        }

        pinturaBorde.color = if (progreso > 0f) {
            mezcla(colorBorde, colorPrimario, progreso)
        } else {
            colorBorde
        }
        canvas.drawPath(
            trazoBorde(ancho, alto, radioBorde, hueco.first, hueco.second),
            pinturaBorde
        )

        pinturaEtiqueta.color = if (progreso > 0f) {
            mezcla(colorTexto, colorPrimario, progreso)
        } else {
            colorTexto
        }
        canvas.drawText(etiqueta, inicioHueco, base, pinturaEtiqueta)
    }

    private fun trazoBorde(
        ancho: Float,
        alto: Float,
        radio: Float,
        inicioHueco: Float,
        finHueco: Float
    ): Path {
        val camino = Path()
        val superior = espacioSuperior
        val inferior = alto
        val limite = (ancho - radio).coerceAtLeast(radio)
        camino.moveTo(radio, superior)
        camino.lineTo(inicioHueco.coerceIn(radio, limite), superior)
        camino.moveTo(finHueco.coerceIn(radio, limite), superior)
        camino.lineTo(limite, superior)
        camino.quadTo(ancho, superior, ancho, superior + radio)
        camino.lineTo(ancho, inferior - radio)
        camino.quadTo(ancho, inferior, ancho - radio, inferior)
        camino.lineTo(radio, inferior)
        camino.quadTo(0f, inferior, 0f, inferior - radio)
        camino.lineTo(0f, superior + radio)
        camino.quadTo(0f, superior, radio, superior)
        return camino
    }

    private fun mezcla(colorBase: Int, colorDestino: Int, factor: Float): Int {
        val progreso = factor.coerceIn(0f, 1f)
        val rojo = (Color.red(colorBase) + (Color.red(colorDestino) - Color.red(colorBase)) * progreso).toInt()
        val verde = (Color.green(colorBase) + (Color.green(colorDestino) - Color.green(colorBase)) * progreso).toInt()
        val azul = (Color.blue(colorBase) + (Color.blue(colorDestino) - Color.blue(colorBase)) * progreso).toInt()
        return Color.rgb(rojo, verde, azul)
    }

    private fun dp(valor: Float): Float = valor * resources.displayMetrics.density

    private fun sp(valor: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        valor,
        resources.displayMetrics
    )

    override fun onDetachedFromWindow() {
        animador?.cancel()
        animador = null
        super.onDetachedFromWindow()
    }
}

