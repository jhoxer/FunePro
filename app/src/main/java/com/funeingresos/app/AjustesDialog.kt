package com.funeingresos.app

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class AjustesDialog(
    context: Context,
    private val alEjecutar: (String) -> Unit
) : Dialog(context, TemaApp.estiloDialogo(context)) {

    private val preferencias by lazy {
        context.getSharedPreferences("ajustes_app", Context.MODE_PRIVATE)
    }
    private val inflador by lazy { LayoutInflater.from(context) }
    private lateinit var contenedor: FrameLayout
    private var accionPendiente: String? = null

    private val paletas = listOf(
        "burdeos" to R.string.paleta_burdeos,
        "azul" to R.string.paleta_azul,
        "verde" to R.string.paleta_verde,
        "naranja" to R.string.paleta_naranja,
        "morado" to R.string.paleta_morado,
        "rojo" to R.string.paleta_rojo,
        "rosa" to R.string.paleta_rosa,
        "turquesa" to R.string.paleta_turquesa,
        "lima" to R.string.paleta_lima,
        "dorado" to R.string.paleta_dorado,
        "grafito" to R.string.paleta_grafito
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_ajustes)
        AnimacionApp.vincularPulsos(findViewById(android.R.id.content))
        TemaApp.migrar(context)

        window?.let { ventana ->
            ventana.setLayout(
                (context.resources.displayMetrics.widthPixels * 0.92).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            ventana.setGravity(Gravity.CENTER)
            ventana.setDimAmount(0.55f)
        }
        setCanceledOnTouchOutside(true)

        contenedor = findViewById(R.id.contenedor_ajustes)
        mostrarPrincipal()
    }

    private fun mostrar(vista: View) {
        repeat(contenedor.childCount) { contenedor.getChildAt(it).animate().cancel() }
        contenedor.removeAllViews()
        vista.alpha = 0f
        vista.translationY = 12f
        contenedor.addView(vista)
        vista.animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    private fun mostrarPrincipal() {
        val vista = inflador.inflate(R.layout.view_ajustes_principal, null)
        vista.findViewById<Button>(R.id.btn_seccion_apariencia).setOnClickListener {
            mostrarApariencia()
        }
        vista.findViewById<Button>(R.id.btn_seccion_general).setOnClickListener {
            mostrarGeneral()
        }
        vista.findViewById<Button>(R.id.btn_seccion_datos).setOnClickListener {
            mostrarDatos()
        }
        vista.findViewById<TextView>(R.id.txt_version_ajustes).text = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${context.getString(R.string.app_name)} · v${info.versionName}"
        } catch (_: Exception) {
            context.getString(R.string.app_name)
        }
        mostrar(vista)
    }

    private fun mostrarApariencia() {
        val vista = inflador.inflate(R.layout.view_ajustes_apariencia, null)
        vista.findViewById<Button>(R.id.btn_volver_apariencia).setOnClickListener {
            mostrarPrincipal()
        }

        val paletaAplicada = preferencias.getString("paleta_color", "grafito") ?: "grafito"
        val modoAplicado = preferencias.getString("modo_oscuro", "auto") ?: "auto"
        val tamanoAplicado = preferencias.getString("tamano_texto", "normal") ?: "normal"

        var paleta = paletaAplicada
        var modo = modoAplicado
        var tamano = tamanoAplicado

        val contenedorPreview = vista.findViewById<FrameLayout>(R.id.contenedor_preview_apariencia)
        val txtResumen = vista.findViewById<TextView>(R.id.txt_resumen_apariencia)
        val txtEstado = vista.findViewById<TextView>(R.id.txt_estado_apariencia)
        val btnAplicar = vista.findViewById<Button>(R.id.btn_aplicar_apariencia)
        val btnRestablecer = vista.findViewById<Button>(R.id.btn_restablecer_apariencia)

        val modos = arrayOf(
            vista.findViewById<Button>(R.id.btn_modo_auto) to "auto",
            vista.findViewById<Button>(R.id.btn_modo_claro) to "claro",
            vista.findViewById<Button>(R.id.btn_modo_oscuro) to "oscuro"
        )
        val tamanos = arrayOf(
            vista.findViewById<Button>(R.id.btn_texto_normal) to "normal",
            vista.findViewById<Button>(R.id.btn_texto_grande) to "grande",
            vista.findViewById<Button>(R.id.btn_texto_muy_grande) to "muy_grande"
        )

        fun marcarSegmento(botones: Array<Pair<Button, String>>, seleccion: String) {
            botones.forEach { (boton, clave) -> boton.isSelected = clave == seleccion }
        }

        val botonesPaleta = ArrayList<Button>(paletas.size)
        fun refrescar() {
            botonesPaleta.forEachIndexed { indice, boton ->
                boton.isSelected = paletas[indice].first == paleta
            }
            marcarSegmento(modos, modo)
            marcarSegmento(tamanos, tamano)

            contenedorPreview.removeAllViews()
            val contextoPrevia = contextoVistaPrevia(paleta, modo, tamano)
            val infladorPrevia = LayoutInflater.from(contextoPrevia).cloneInContext(contextoPrevia)
            val previa = infladorPrevia.inflate(
                R.layout.view_preview_apariencia,
                contenedorPreview,
                false
            )
            contenedorPreview.addView(previa)

            txtResumen.text = context.getString(
                R.string.apariencia_resumen,
                context.getString(nombrePaleta(paleta)),
                context.getString(nombreModo(modo)),
                context.getString(nombreTamano(tamano))
            )
            val hayCambios = paleta != paletaAplicada || modo != modoAplicado ||
                tamano != tamanoAplicado
            txtEstado.text = context.getString(
                if (hayCambios) R.string.apariencia_cambios_pendientes
                else R.string.apariencia_sin_cambios
            )
            btnAplicar.isEnabled = hayCambios
        }

        val rejilla = vista.findViewById<GridLayout>(R.id.grid_paletas)
        paletas.forEachIndexed { indice, (clave, idNombre) ->
            val celda = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = GridLayout.LayoutParams(
                    GridLayout.spec(indice / 4),
                    GridLayout.spec(indice % 4, 1, GridLayout.FILL, 1f)
                ).apply { width = 0 }
            }
            val boton = Button(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                background = context.getDrawable(drawableCirculo(clave))
                backgroundTintList = null
                minWidth = 0
                minHeight = 0
                stateListAnimator = null
                contentDescription = context.getString(idNombre)
                setOnClickListener {
                    paleta = clave
                    refrescar()
                }
            }
            val etiqueta = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
                text = context.getString(idNombre)
                gravity = Gravity.CENTER
                setTextColor(context.getColor(R.color.secundario))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            celda.addView(boton)
            celda.addView(etiqueta)
            rejilla.addView(celda)
            botonesPaleta.add(boton)
        }

        modos.forEach { (boton, clave) ->
            boton.setOnClickListener {
                modo = clave
                refrescar()
            }
        }
        tamanos.forEach { (boton, clave) ->
            boton.setOnClickListener {
                tamano = clave
                refrescar()
            }
        }
        btnRestablecer.setOnClickListener {
            paleta = "grafito"
            modo = "auto"
            tamano = "normal"
            refrescar()
        }
        btnAplicar.setOnClickListener {
            preferencias.edit()
                .putString("paleta_color", paleta)
                .putString("modo_oscuro", modo)
                .putString("tamano_texto", tamano)
                .apply()
            aplicarTema()
        }

        refrescar()
        mostrar(vista)
    }

    private fun contextoVistaPrevia(paleta: String, modo: String, tamano: String): Context {
        val configuracion = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or modoNoche(modo)
            fontScale = escalaTexto(tamano)
        }
        val contexto = context.createConfigurationContext(configuracion)
        return ContextThemeWrapper(contexto, TemaApp.estiloDialogoDe(paleta))
    }

    private fun modoNoche(modo: String): Int {
        val mascara = Configuration.UI_MODE_NIGHT_MASK
        val sistema = context.applicationContext.resources.configuration.uiMode and mascara
        return when (modo) {
            "oscuro" -> Configuration.UI_MODE_NIGHT_YES
            "claro" -> Configuration.UI_MODE_NIGHT_NO
            else -> sistema
        }
    }

    private fun escalaTexto(tamano: String): Float {
        val escalaSistema = context.applicationContext.resources.configuration.fontScale
        return when (tamano) {
            "grande" -> (escalaSistema * 1.15f).coerceAtMost(2.0f)
            "muy_grande" -> (escalaSistema * 1.30f).coerceAtMost(2.0f)
            else -> escalaSistema
        }
    }

    private fun dp(valor: Int): Int =
        (valor * context.resources.displayMetrics.density).roundToInt()

    private fun nombrePaleta(clave: String): Int =
        paletas.firstOrNull { it.first == clave }?.second ?: R.string.paleta_grafito

    private fun nombreModo(clave: String): Int = when (clave) {
        "claro" -> R.string.modo_claro
        "oscuro" -> R.string.modo_oscuro
        else -> R.string.modo_auto
    }

    private fun nombreTamano(clave: String): Int = when (clave) {
        "grande" -> R.string.tamano_grande
        "muy_grande" -> R.string.tamano_muy_grande
        else -> R.string.tamano_normal
    }

    private fun drawableCirculo(clave: String): Int = when (clave) {
        "burdeos" -> R.drawable.bg_circulo_burdeos
        "azul" -> R.drawable.bg_circulo_azul
        "verde" -> R.drawable.bg_circulo_verde
        "naranja" -> R.drawable.bg_circulo_naranja
        "morado" -> R.drawable.bg_circulo_morado
        "rojo" -> R.drawable.bg_circulo_rojo
        "rosa" -> R.drawable.bg_circulo_rosa
        "turquesa" -> R.drawable.bg_circulo_turquesa
        "lima" -> R.drawable.bg_circulo_lima
        "dorado" -> R.drawable.bg_circulo_dorado
        else -> R.drawable.bg_circulo_grafito
    }

    private fun mostrarGeneral() {
        val vista = inflador.inflate(R.layout.view_ajustes_general, null)
        vista.findViewById<Button>(R.id.btn_volver_general).setOnClickListener {
            mostrarPrincipal()
        }
        vista.findViewById<Button>(R.id.btn_ajuste_hora_recordatorio).text = context.getString(
            R.string.recordatorios_hora,
            Recordatorios.resumen(context)
        )
        val acciones = arrayOf(
            R.id.btn_ajuste_nuevo to "nuevo",
            R.id.btn_ajuste_seguridad to "seguridad",
            R.id.btn_ajuste_recordatorios to "recordatorios",
            R.id.btn_ajuste_ayuda to "ayuda"
        )
        acciones.forEach { (id, accion) ->
            vista.findViewById<Button>(id).setOnClickListener { ejecutar(accion) }
        }
        vista.findViewById<Button>(R.id.btn_ajuste_hora_recordatorio).setOnClickListener {
            ejecutar("hora_recordatorio")
        }
        mostrar(vista)
    }

    private fun mostrarDatos() {
        val vista = inflador.inflate(R.layout.view_ajustes_datos, null)
        vista.findViewById<Button>(R.id.btn_volver_datos).setOnClickListener {
            mostrarPrincipal()
        }
        vista.findViewById<TextView>(R.id.txt_ultimo_respaldo).text = Respaldos.resumen(context)
        vista.findViewById<TextView>(R.id.txt_copia_externa).text = Respaldos.resumenExterno(context)
        val acciones = arrayOf(
            R.id.btn_ajuste_respaldar to "respaldar",
            R.id.btn_ajuste_exportar to "exportar",
            R.id.btn_ajuste_instantanea to "instantanea",
            R.id.btn_ajuste_importar to "importar",
            R.id.btn_ajuste_importar_zip to "importar_zip",
            R.id.btn_ajuste_restaurar to "restaurar",
            R.id.btn_ajuste_restaurar_externo to "restaurar_externo",
            R.id.btn_ajuste_reporte to "reporte",
            R.id.btn_ajuste_errores to "errores"
        )
        acciones.forEach { (id, accion) ->
            vista.findViewById<Button>(id).setOnClickListener { ejecutar(accion) }
        }
        mostrar(vista)
    }

    private fun aplicarTema() {
        cerrarConAccion("tema")
    }

    private fun ejecutar(accion: String) {
        cerrarConAccion(accion)
    }

    private fun cerrarConAccion(accion: String) {
        accionPendiente = accion
        dismiss()
    }

    override fun dismiss() {
        val accion = accionPendiente
        accionPendiente = null
        super.dismiss()
        if (accion != null) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { alEjecutar(accion) },
                170L
            )
        }
    }
}

object TemaApp {
    private const val PREFERENCIAS = "ajustes_app"
    private const val PALETA = "paleta_color"
    private const val PALETA_POR_DEFECTO = "grafito"
    private const val MIGRACION_PALETA = "paleta_grafito_migrada"

    fun migrar(context: Context) {
        val preferencias = context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
        val editor = preferencias.edit()
        if (!preferencias.contains(PALETA)) editor.putString(PALETA, PALETA_POR_DEFECTO)
        editor.remove("modo_apariencia")
            .remove("tema_manual")
            .remove("apariencia")
        if (!preferencias.getBoolean(MIGRACION_PALETA, false)) {
            // "burdeos" era la clave que se guardaba por omisión sin que existiera la paleta;
            // se pasa a Grafito para no alterar el aspecto que el usuario ya tenía.
            if (preferencias.getString(PALETA, null) == "burdeos") {
                editor.putString(PALETA, PALETA_POR_DEFECTO)
            }
            editor.putBoolean(MIGRACION_PALETA, true)
        }
        editor.commit()
    }

    private fun paleta(context: Context): String =
        context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
            .getString(PALETA, PALETA_POR_DEFECTO) ?: PALETA_POR_DEFECTO

    fun estiloActividad(context: Context): Int = when (paleta(context)) {
        "burdeos" -> R.style.Theme_IngresosFunerarios_Burdeos
        "azul" -> R.style.Theme_IngresosFunerarios_Azul
        "verde" -> R.style.Theme_IngresosFunerarios_Verde
        "naranja" -> R.style.Theme_IngresosFunerarios_Naranja
        "morado" -> R.style.Theme_IngresosFunerarios_Morado
        "rojo" -> R.style.Theme_IngresosFunerarios_Rojo
        "rosa" -> R.style.Theme_IngresosFunerarios_Rosa
        "turquesa" -> R.style.Theme_IngresosFunerarios_Turquesa
        "lima" -> R.style.Theme_IngresosFunerarios_Lima
        "dorado" -> R.style.Theme_IngresosFunerarios_Dorado
        "grafito" -> R.style.Theme_IngresosFunerarios_Grafito
        else -> R.style.Theme_IngresosFunerarios
    }

    fun estiloDialogo(context: Context): Int = estiloDialogoDe(paleta(context))

    fun estiloDialogoDe(nombrePaleta: String): Int = when (nombrePaleta) {
        "burdeos" -> R.style.Theme_DialogoFunerarios_Burdeos
        "azul" -> R.style.Theme_DialogoFunerarios_Azul
        "verde" -> R.style.Theme_DialogoFunerarios_Verde
        "naranja" -> R.style.Theme_DialogoFunerarios_Naranja
        "morado" -> R.style.Theme_DialogoFunerarios_Morado
        "rojo" -> R.style.Theme_DialogoFunerarios_Rojo
        "rosa" -> R.style.Theme_DialogoFunerarios_Rosa
        "turquesa" -> R.style.Theme_DialogoFunerarios_Turquesa
        "lima" -> R.style.Theme_DialogoFunerarios_Lima
        "dorado" -> R.style.Theme_DialogoFunerarios_Dorado
        "grafito" -> R.style.Theme_DialogoFunerarios_Grafito
        else -> R.style.Theme_DialogoFunerarios
    }

    fun colorPrimario(context: Context): Int {
        val atributos = context.obtainStyledAttributes(intArrayOf(R.attr.colorPrimario))
        val color = atributos.getColor(0, context.getColor(R.color.primario))
        atributos.recycle()
        return color
    }

    fun colorPrimarioTexto(context: Context): Int {
        val atributos = context.obtainStyledAttributes(intArrayOf(R.attr.colorPrimarioTexto))
        val color = atributos.getColor(0, context.getColor(R.color.primario_texto))
        atributos.recycle()
        return color
    }
}

