package com.funeingresos.app

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView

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
        val botonesPaleta = arrayOf(
            vista.findViewById<Button>(R.id.btn_paleta_burdeos),
            vista.findViewById<Button>(R.id.btn_paleta_azul),
            vista.findViewById<Button>(R.id.btn_paleta_verde),
            vista.findViewById<Button>(R.id.btn_paleta_naranja),
            vista.findViewById<Button>(R.id.btn_paleta_morado),
            vista.findViewById<Button>(R.id.btn_paleta_rojo),
            vista.findViewById<Button>(R.id.btn_paleta_rosa),
            vista.findViewById<Button>(R.id.btn_paleta_turquesa),
            vista.findViewById<Button>(R.id.btn_paleta_lima),
            vista.findViewById<Button>(R.id.btn_paleta_dorado),
            vista.findViewById<Button>(R.id.btn_paleta_grafito)
        )
        val clavesPaleta = arrayOf(
            "burdeos", "azul", "verde", "naranja", "morado",
            "rojo", "rosa", "turquesa", "lima", "dorado", "grafito"
        )
        val nombresPaleta = arrayOf(
            context.getString(R.string.paleta_burdeos),
            context.getString(R.string.paleta_azul),
            context.getString(R.string.paleta_verde),
            context.getString(R.string.paleta_naranja),
            context.getString(R.string.paleta_morado),
            context.getString(R.string.paleta_rojo),
            context.getString(R.string.paleta_rosa),
            context.getString(R.string.paleta_turquesa),
            context.getString(R.string.paleta_lima),
            context.getString(R.string.paleta_dorado),
            context.getString(R.string.paleta_grafito)
        )
        vista.findViewById<Button>(R.id.btn_volver_apariencia).setOnClickListener {
            mostrarPrincipal()
        }

        fun actualizar() {
            val indicePaleta = clavesPaleta.indexOf(
                preferencias.getString("paleta_color", "burdeos") ?: "burdeos"
            ).coerceAtLeast(0)
            resaltar(botonesPaleta, indicePaleta, true)
        }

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

        actualizar()
        botonesPaleta.forEachIndexed { indice, boton ->
            boton.setOnClickListener {
                preferencias.edit().putString("paleta_color", clavesPaleta[indice]).apply()
                actualizar()
                aplicarTema()
            }
        }
        modos.forEach { (boton, clave) ->
            boton.setOnClickListener {
                preferencias.edit().putString("modo_oscuro", clave).apply()
                aplicarTema()
            }
        }
        tamanos.forEach { (boton, clave) ->
            boton.setOnClickListener {
                preferencias.edit().putString("tamano_texto", clave).apply()
                aplicarTema()
            }
        }
        marcarSegmento(
            modos,
            preferencias.getString("modo_oscuro", "auto") ?: "auto"
        )
        marcarSegmento(
            tamanos,
            preferencias.getString("tamano_texto", "normal") ?: "normal"
        )
        mostrar(vista)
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
        val acciones = arrayOf(
            R.id.btn_ajuste_respaldar to "respaldar",
            R.id.btn_ajuste_exportar to "exportar",
            R.id.btn_ajuste_importar to "importar",
            R.id.btn_ajuste_importar_json to "importar_json",
            R.id.btn_ajuste_importar_zip to "importar_zip",
            R.id.btn_ajuste_restaurar to "restaurar",
            R.id.btn_ajuste_reporte to "reporte",
            R.id.btn_ajuste_errores to "errores"
        )
        acciones.forEach { (id, accion) ->
            vista.findViewById<Button>(id).setOnClickListener { ejecutar(accion) }
        }
        mostrar(vista)
    }

    private fun resaltar(botones: Array<Button>, seleccion: Int, circulos: Boolean = false) {
        botones.forEachIndexed { indice, boton ->
            val activo = indice == seleccion
            if (circulos) {
                boton.isSelected = activo
            } else {
                boton.setBackgroundResource(
                    if (activo) R.drawable.bg_pill_seleccionado else R.drawable.bg_pill
                )
                boton.setTextColor(
                    if (activo) context.getColor(R.color.en_primario) else TemaApp.colorPrimarioTexto(context)
                )
                val check = if (activo) context.getDrawable(R.drawable.ic_check) else null
                boton.setCompoundDrawablesWithIntrinsicBounds(
                    boton.compoundDrawables[0],
                    boton.compoundDrawables[1],
                    check,
                    boton.compoundDrawables[3]
                )
            }
        }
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

    fun migrar(context: Context) {
        val preferencias = context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
        val editor = preferencias.edit()
        if (!preferencias.contains(PALETA)) editor.putString(PALETA, "burdeos")
        editor.remove("modo_apariencia")
            .remove("tema_manual")
            .remove("apariencia")
            .commit()
    }

    private fun paleta(context: Context): String =
        context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
            .getString(PALETA, "burdeos") ?: "burdeos"

    fun estiloActividad(context: Context): Int = when (paleta(context)) {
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

    fun estiloDialogo(context: Context): Int = when (paleta(context)) {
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

