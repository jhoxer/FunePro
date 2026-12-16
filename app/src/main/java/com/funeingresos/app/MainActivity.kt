package com.funeingresos.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.annotation.SuppressLint
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.Toolbar
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {

    private lateinit var base: IngresosDb
    private lateinit var contenedor: FrameLayout
    private lateinit var toolbar: Toolbar
    private val facturasHabilitadas = true
    @Volatile private var exportandoZip = false
    @Volatile private var exportandoInstantanea = false
    private var copiandoFactura = false
    private var pantalla = 0
    private var pantallaAnterior = 0
    private var tasasActualizando = false
    private val vistasPantalla = arrayOfNulls<View>(4)
    private var actualizarServicios: (() -> Unit)? = null
    private var actualizarCobros: (() -> Unit)? = null
    private var actualizarFacturas: (() -> Unit)? = null

    private val tipos by lazy { resources.getStringArray(R.array.tipos_servicio) }
    private val tiposFiltro by lazy {
        arrayOf(getString(R.string.filtro_todos), *tipos)
    }
    private val estadosFiltro by lazy {
        arrayOf(
            getString(R.string.filtro_todos),
            getString(R.string.filtro_pagados),
            getString(R.string.filtro_pendientes)
        )
    }
    private val ordenesFiltro by lazy { resources.getStringArray(R.array.ordenes_filtro) }

    private var filtros = Filtros()
    private val preguntasSeguridad by lazy {
        resources.getStringArray(R.array.preguntas_seguridad)
    }
    private var ultimoEliminado: Ingreso? = null
    private var exportarTrasPermiso = false
    private var activarRecordatoriosTrasPermiso = false
    private var desbloqueado = true
    private var dialogoDesbloqueo: AlertDialog? = null
    private val manejador = Handler(Looper.getMainLooper())
    private val temporizadorDeshacer = Runnable { ocultarDeshacer() }
    private val consultaExecutor = Executors.newSingleThreadExecutor()
    private val executorBiometria = Executors.newSingleThreadExecutor()
    private var secuenciaBusqueda = 0
    private var busquedaPendiente: Runnable? = null
    private var paginaServicios = 1
    private val tamanoPagina = 30
    private var webViewReporte: WebView? = null

    private val formatoFecha = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val formatoFechaLarga = SimpleDateFormat(
        "EEEE, d 'de' MMMM",
        Locale.forLanguageTag("es-VE")
    )
    private val formatoFechaCorta = SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("es-VE"))
    private val formatoNumero = DecimalFormat("###,##0.00", DecimalFormatSymbols(Locale.US))

    init {
        formatoFecha.isLenient = false
    }

    override fun attachBaseContext(newBase: Context) {
        TemaApp.migrar(newBase)
        val preferencias = newBase.getSharedPreferences("ajustes_app", Context.MODE_PRIVATE)
        val configuracion = Configuration(newBase.resources.configuration)
        val modo = preferencias.getString("modo_oscuro", "auto") ?: "auto"
        configuracion.uiMode = when (modo) {
            "oscuro" -> (configuracion.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                Configuration.UI_MODE_NIGHT_YES
            "claro" -> (configuracion.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                Configuration.UI_MODE_NIGHT_NO
            else -> configuracion.uiMode
        }
        val tamano = preferencias.getString("tamano_texto", "normal") ?: "normal"
        val escalaSistema = newBase.resources.configuration.fontScale
        configuracion.fontScale = when (tamano) {
            "grande" -> (escalaSistema * 1.15f).coerceAtMost(2.0f)
            "muy_grande" -> (escalaSistema * 1.30f).coerceAtMost(2.0f)
            else -> escalaSistema
        }
        super.attachBaseContext(newBase.createConfigurationContext(configuracion))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(TemaApp.estiloActividad(this))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (!erroresInstalados) {
            val anterior = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { hilo, error ->
                RegistroErrores.registrar(applicationContext, error, "Fatal: ${hilo.name}")
                anterior?.uncaughtException(hilo, error)
            }
            erroresInstalados = true
        }

        base = IngresosDb(this)
        inicializarRespaldo()
        if (Recordatorios.activos(this)) Recordatorios.programar(this)
        toolbar = findViewById(R.id.toolbar)
        contenedor = findViewById(R.id.contenedor)
        aplicarInsets()

        toolbar.title = getString(R.string.app_name)
        toolbar.setTitleTextColor(getColor(R.color.texto))

        AnimacionApp.vincularPulsos(findViewById(android.R.id.content))

        findViewById<ImageButton>(R.id.btn_ajustes).setOnClickListener {
            mostrarAjustes()
        }

        findViewById<Button>(R.id.btn_deshacer).setOnClickListener {
            val ingreso = ultimoEliminado ?: return@setOnClickListener
            prepararRespaldo()
            if (base.insertarConId(ingreso) >= 0) {
                respaldarAutomatico()
                ocultarDeshacer()
                mostrarPantalla(pantalla)
                avisar(getString(R.string.ingreso_restaurado))
            }
        }

        if (savedInstanceState != null) {
            pantalla = savedInstanceState.getInt("pantalla", 0)
            desbloqueado = savedInstanceState.getBoolean("desbloqueado", !pinConfigurado())
            filtros = Filtros(
                estado = savedInstanceState.getString("filtro_estado") ?: "Todos",
                tipo = savedInstanceState.getString("filtro_tipo") ?: "Todos",
                desde = savedInstanceState.getString("filtro_desde") ?: "",
                hasta = savedInstanceState.getString("filtro_hasta") ?: "",
                orden = savedInstanceState.getString("filtro_orden") ?: "Fecha reciente",
                periodo = savedInstanceState.getString("filtro_periodo") ?: "todos",
                empresa = savedInstanceState.getString("filtro_empresa") ?: ""
            )
            paginaServicios = savedInstanceState.getInt("pagina_servicios", 1)
        } else {
            desbloqueado = !pinConfigurado()
            intent?.getIntExtra("pantalla", -1)?.takeIf { it in 0..2 }?.let { pantalla = it }
        }
        if (desbloqueado) {
            mostrarPantalla(pantalla)
            if (savedInstanceState == null) mostrarBienvenida()
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            mostrarDesbloqueo()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent?.getIntExtra("pantalla", -1)?.takeIf { it in 0..2 }?.let { destino ->
            pantalla = destino
            if (desbloqueado) mostrarPantalla(destino)
        }
    }

    override fun onSaveInstanceState(estado: Bundle) {
        super.onSaveInstanceState(estado)
        estado.putInt("pantalla", pantalla)
        estado.putBoolean("desbloqueado", desbloqueado)
        estado.putString("filtro_estado", filtros.estado)
        estado.putString("filtro_tipo", filtros.tipo)
        estado.putString("filtro_desde", filtros.desde)
        estado.putString("filtro_hasta", filtros.hasta)
        estado.putString("filtro_orden", filtros.orden)
        estado.putString("filtro_periodo", filtros.periodo)
        estado.putString("filtro_empresa", filtros.empresa)
        estado.putInt("pagina_servicios", paginaServicios)
    }

    @Suppress("DEPRECATION")
    private fun aplicarInsets() {
        val raiz = findViewById<View>(R.id.raiz)
        raiz.setOnApplyWindowInsetsListener { _, insets ->
            val arriba = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                ).top
            } else {
                insets.systemWindowInsetTop
            }
            val abajo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                insets.systemWindowInsetBottom
            }
            raiz.setPadding(0, arriba, 0, abajo + dp(8))
            insets
        }
    }

    private var xInicial = 0f
    private var anchoPantalla: Int = 0
        get() {
            if (field == 0) {
                field = resources.displayMetrics.widthPixels
            }
            return field
        }

    private fun irPantallaAnterior() {
        when (pantalla) {
            0 -> {} // Ya está en la primera
            1 -> mostrarPantalla(0)
            2 -> mostrarPantalla(1)
            3 -> mostrarPantalla(2)
        }
    }

    private fun irSiguientePantalla() {
        when (pantalla) {
            0 -> mostrarPantalla(1)
            1 -> mostrarPantalla(2)
            2 -> mostrarPantalla(3)
            3 -> {} // Ya está en la última
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val umbral = dp(24).toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                xInicial = event.rawX
            }
            MotionEvent.ACTION_UP -> {
                val deltaX = event.rawX - xInicial
                if (deltaX > umbral && xInicial < anchoPantalla * 0.15f) {
                    // Swipe desde borde izquierdo → pantalla anterior
                    irPantallaAnterior()
                    return true
                } else if (deltaX < -umbral && xInicial > anchoPantalla * 0.85f) {
                    // Swipe desde borde derecho → siguiente pantalla
                    irSiguientePantalla()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onResume() {
        super.onResume()
        if (desbloqueado) mostrarPantalla(pantalla)
    }

    override fun onDestroy() {
        manejador.removeCallbacks(temporizadorDeshacer)
        busquedaPendiente?.let { manejador.removeCallbacks(it) }
        consultaExecutor.shutdown()
        executorBiometria.shutdown()
        dialogoDesbloqueo?.dismiss()
        webViewReporte?.let { vista ->
            vista.stopLoading()
            vista.destroy()
            webViewReporte = null
        }
        // la base no se cierra aquí: los workers en vuelo la seguirían usando y
        // SQLite lanzaría IllegalStateException al consultarla
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, datos: Intent?) {
        super.onActivityResult(requestCode, resultCode, datos)
        if (requestCode == CODIGO_FACTURA) {
            val uri = datos?.data
            if (resultCode == Activity.RESULT_OK && uri != null) {
                adjuntarFactura(uri)
            }
            return
        }
        if (requestCode == CODIGO_IMPORTAR_ZIP) {
            if (resultCode == Activity.RESULT_OK && datos?.data != null) {
                importarZip(datos.data!!)
            }
            return
        }
        if (requestCode != CODIGO_IMPORTAR || resultCode != Activity.RESULT_OK) return
        val uri = datos?.data ?: return
        importarArchivo(uri)
    }

    /**
     * Importa un CSV/JSON. La lectura y el análisis se hacen fuera del hilo principal:
     * leer el archivo entero en el hilo de la interfaz lo congelaba y, con un archivo
     * grande, podía agotar la memoria.
     */
    private fun importarArchivo(uri: Uri) {
        if (isDestroyed || isFinishing) return
        consultaExecutor.execute {
            try {
                if (tamanoDe(uri) > MAX_IMPORT) {
                    runOnUiThread { avisar(getString(R.string.archivo_muy_grande)) }
                    return@execute
                }
                val contenido = leerTextoLimitado(uri, MAX_IMPORT)
                if (contenido == null) {
                    runOnUiThread { avisar(getString(R.string.archivo_muy_grande)) }
                    return@execute
                }
                if (contenido.isBlank()) {
                    runOnUiThread { avisar(getString(R.string.archivo_vacio)) }
                    return@execute
                }
                val texto = contenido.trim()
                val esJson = texto.startsWith("{") || texto.startsWith("[")
                if (!esJson && DatosIO.cabeceraFacturasValida(texto)) {
                    val facturas = DatosIO.parsearCsvFacturas(contenido)
                    runOnUiThread {
                        if (isDestroyed || isFinishing) return@runOnUiThread
                        if (facturas.isEmpty()) {
                            avisar(getString(R.string.formato_no_valido))
                        } else {
                            confirmarReemplazoFacturas(facturas)
                        }
                    }
                    return@execute
                }
                if (!esJson && !cabeceraCsvValida(texto)) {
                    runOnUiThread { avisar(getString(R.string.formato_no_valido)) }
                    return@execute
                }
                val ingresos = if (esJson) parsearRespaldoJson(texto) else parsearCsv(contenido)
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    if (ingresos.isEmpty()) {
                        avisar(getString(R.string.formato_no_valido))
                    } else {
                        confirmarReemplazo(
                            ingresos,
                            if (esJson) {
                                getString(R.string.accion_importar_json)
                            } else {
                                getString(R.string.accion_importar_csv)
                            }
                        )
                    }
                }
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "importarArchivo")
                runOnUiThread { avisar(getString(R.string.error_importar)) }
            }
        }
    }

    /** Tamaño en bytes del archivo, o -1 si el proveedor no lo informa. */
    private fun tamanoDe(uri: Uri): Long {
        return try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                val columna = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (columna >= 0 && cursor.moveToFirst() && !cursor.isNull(columna)) {
                    cursor.getLong(columna)
                } else {
                    -1L
                }
            } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    /** Lee el archivo como texto; devuelve null si supera el límite de bytes. */
    private fun leerTextoLimitado(uri: Uri, limite: Int): String? {
        val entrada = contentResolver.openInputStream(uri) ?: return null
        return entrada.use { flujo ->
            val buffer = ByteArrayOutputStream()
            val trozo = ByteArray(16 * 1024)
            var leidos = 0
            while (true) {
                val cantidad = flujo.read(trozo)
                if (cantidad <= 0) break
                leidos += cantidad
                if (leidos > limite) return null
                buffer.write(trozo, 0, cantidad)
            }
            buffer.toString(Charsets.UTF_8.name())
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permisos: Array<String>,
        resultados: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permisos, resultados)
        if (requestCode == CODIGO_NOTIFICACION) {
            val concedido = resultados.firstOrNull() == PackageManager.PERMISSION_GRANTED
            if (concedido && activarRecordatoriosTrasPermiso) {
                activarRecordatoriosTrasPermiso = false
                activarRecordatorios()
            } else {
                activarRecordatoriosTrasPermiso = false
                avisar(getString(R.string.permiso_notificaciones_no_concedido))
            }
            return
        }
        if (requestCode != CODIGO_PERMISO) return
        if (resultados.firstOrNull() == PackageManager.PERMISSION_GRANTED && exportarTrasPermiso) {
            exportarTrasPermiso = false
            exportarCsv()
        } else {
            exportarTrasPermiso = false
            avisar(getString(R.string.permiso_no_concedido))
        }
    }

    private fun mostrarPantalla(opcion: Int) {
        val anterior = pantalla
        pantallaAnterior = anterior
        pantalla = opcion

        val vista = vistasPantalla[opcion] ?: when (opcion) {
            0 -> layoutInflater.inflate(R.layout.view_home, null).also { vistasPantalla[0] = it }
            1 -> layoutInflater.inflate(R.layout.view_servicios, null).also { vistasPantalla[1] = it }
            2 -> layoutInflater.inflate(R.layout.view_cobros, null).also { vistasPantalla[2] = it }
            else -> layoutInflater.inflate(R.layout.view_facturas, null).also { vistasPantalla[3] = it }
        }
        val nuevo = contenedor.childCount == 0 || contenedor.getChildAt(0) !== vista
        if (nuevo) {
            repeat(contenedor.childCount) { contenedor.getChildAt(it).animate().cancel() }
            contenedor.removeAllViews()
            contenedor.addView(vista)
            vista.alpha = 0f
            vista.translationX = when {
                opcion == anterior -> 0f
                opcion > anterior -> 28f
                else -> -28f
            }
            vista.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(260)
                .setInterpolator(DecelerateInterpolator(1.15f))
                .start()
        }

        toolbar.subtitle = when (opcion) {
            0 -> getString(R.string.subtitulo_inicio)
            1 -> getString(R.string.subtitulo_servicios)
            2 -> getString(R.string.subtitulo_cobros)
            else -> getString(R.string.subtitulo_facturas)
        }

        when (opcion) {
            0 -> configurarInicio(vista)
            1 -> if (nuevo) configurarServicios(vista) else actualizarServicios?.invoke()
            2 -> if (nuevo) configurarCobros(vista) else actualizarCobros?.invoke()
            else -> if (nuevo) configurarFacturas(vista) else actualizarFacturas?.invoke()
        }
        if (opcion != 1) AnimacionApp.vincularPulsos(vista)
        if (nuevo) animarTarjetas(vista)
    }

    private val formatoTasaHome = DecimalFormat(
        "#,##0.00",
        DecimalFormatSymbols(Locale.forLanguageTag("es-VE"))
    )

    private fun configurarCalculadoraHome(vista: View) {
        val contenedor = vista.findViewById<LinearLayout>(R.id.contenedor_calculadora_home)
        if (contenedor.childCount == 0) {
            contenedor.addView(
                layoutInflater.inflate(R.layout.view_calculadora_home, contenedor, false)
            )
        }
        val tarjeta = contenedor.getChildAt(0)
        actualizarVistaTasas(tarjeta)

        tarjeta.findViewById<View>(R.id.home_tarjeta_tasas).setOnClickListener {
            val dialogo = CalculadoraTasaDialog(this)
            dialogo.setOnDismissListener { mostrarPantalla(pantalla) }
            dialogo.show()
        }
        tarjeta.findViewById<Button>(R.id.home_btn_actualizar).setOnClickListener {
            actualizarTasas(tarjeta, manual = true)
        }
        if (!tasasActualizando && TasasServicio.debeActualizarAutomaticamente(this)) {
            actualizarTasas(tarjeta, manual = false)
        }
    }

    private fun actualizarTasas(tarjeta: View, manual: Boolean) {
        if (tasasActualizando) return
        tasasActualizando = true
        actualizarVistaTasas(tarjeta)
        TasasServicio.actualizar(applicationContext, manual) { exito, _ ->
            tasasActualizando = false
            if (!isDestroyed && !isFinishing) {
                if (tarjeta.isAttachedToWindow) {
                    actualizarVistaTasas(tarjeta)
                }
                if (manual) {
                    Toast.makeText(
                        this,
                        if (exito) R.string.tasas_actualizadas else R.string.error_tasas_red,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun actualizarVistaTasas(tarjeta: View) {
        val guardadas = TasasServicio.leer(this)
        val ahora = System.currentTimeMillis()
        val desactualizada = guardadas.dolar > 0 &&
            (guardadas.timestamp <= 0 || ahora - guardadas.timestamp > 24 * 60 * 60 * 1000L)

        val estado = tarjeta.findViewById<TextView>(R.id.home_tasa_actual)
        val progreso = tarjeta.findViewById<ProgressBar>(R.id.home_tasa_progreso)
        val boton = tarjeta.findViewById<Button>(R.id.home_btn_actualizar)

        if (tasasActualizando) {
            estado.text = getString(R.string.actualizando_tasas)
            estado.setTextColor(getColor(R.color.secundario))
            progreso.visibility = View.VISIBLE
            boton.isEnabled = false
            boton.text = getString(R.string.actualizando_tasas)
        } else {
            progreso.visibility = View.GONE
            boton.isEnabled = true
            boton.text = getString(R.string.actualizar_corto)
            val (texto, color) = when {
                guardadas.dolar <= 0 ->
                    getString(R.string.tasas_sin_datos) to R.color.estado_pendiente
                desactualizada ->
                    getString(R.string.tasas_desactualizadas) to R.color.estado_pendiente
                else ->
                    textoTiempoRelativo(guardadas.timestamp) to R.color.secundario
            }
            estado.text = texto
            estado.setTextColor(getColor(color))
        }

        val dolarTexto = if (guardadas.dolar > 0) formatoTasaHome.format(guardadas.dolar) else "--"
        val euroTexto = if (guardadas.euro > 0) formatoTasaHome.format(guardadas.euro) else "--"
        val usdtTexto = if (guardadas.usdt > 0) formatoTasaHome.format(guardadas.usdt) else "--"

        tarjeta.findViewById<TextView>(R.id.home_tasa_dolar).apply {
            text = dolarTexto
            contentDescription = if (guardadas.dolar > 0) {
                getString(
                    R.string.cd_tasa_valor,
                    getString(R.string.etiqueta_dolar_bcv),
                    dolarTexto
                )
            } else {
                getString(R.string.sin_tasa_corta)
            }
        }
        tarjeta.findViewById<TextView>(R.id.home_tasa_euro).apply {
            text = euroTexto
            contentDescription = if (guardadas.euro > 0) {
                getString(
                    R.string.cd_tasa_valor,
                    getString(R.string.etiqueta_euro_bcv),
                    euroTexto
                )
            } else {
                getString(R.string.sin_tasa_corta)
            }
        }
        val etiquetaUsdt = getString(
            if (guardadas.usdtP2p) R.string.etiqueta_usdt_p2p else R.string.etiqueta_usdt_ref
        )
        tarjeta.findViewById<TextView>(R.id.home_etiqueta_usdt).text = etiquetaUsdt
        tarjeta.findViewById<TextView>(R.id.home_tasa_usdt).apply {
            text = usdtTexto
            contentDescription = if (guardadas.usdt > 0) {
                getString(R.string.cd_tasa_valor, etiquetaUsdt, usdtTexto)
            } else {
                getString(R.string.sin_tasa_corta)
            }
        }
        tarjeta.findViewById<TextView>(R.id.home_ultima_actualizacion).text =
            getString(
                R.string.datos_bcv,
                guardadas.actualizacion.ifBlank { getString(R.string.sin_actualizar) }
            )
    }

    private fun textoTiempoRelativo(timestamp: Long): String {
        if (timestamp <= 0) return getString(R.string.sin_actualizar)
        val minutos = ((System.currentTimeMillis() - timestamp) / 60_000L).coerceAtLeast(0L)
        return when {
            minutos < 1L -> getString(R.string.hace_un_momento)
            minutos < 60L -> resources.getQuantityString(
                R.plurals.hace_minutos,
                minutos.toInt(),
                minutos.toInt()
            )
            else -> {
                val horas = (minutos / 60L).toInt().coerceAtLeast(1)
                resources.getQuantityString(R.plurals.hace_horas, horas, horas)
            }
        }
    }

    private fun indiceSemana(fecha: String, hoy: Date): Int? = DatosIO.indiceSemana(fecha, hoy)

    private class VistasInicio(vista: View) {
        val saludo: TextView = vista.findViewById(R.id.txt_saludo)
        val fecha: TextView = vista.findViewById(R.id.txt_fecha)
        val totalMes: TextView = vista.findViewById(R.id.total_mes)
        val totalPendiente: TextView = vista.findViewById(R.id.total_pendiente)
        val cantidadHoy: TextView = vista.findViewById(R.id.cantidad_hoy)
        val facturadoTotal: TextView = vista.findViewById(R.id.txt_facturado_total)
        val cobradoTotal: TextView = vista.findViewById(R.id.txt_cobrado_total)
        val pendienteTotal: TextView = vista.findViewById(R.id.txt_pendiente_total)
        val barras = arrayOf(
            vista.findViewById<View>(R.id.barra_semana_0),
            vista.findViewById<View>(R.id.barra_semana_1),
            vista.findViewById<View>(R.id.barra_semana_2),
            vista.findViewById<View>(R.id.barra_semana_3)
        )
        val barrasPendiente = arrayOf(
            vista.findViewById<View>(R.id.barra_pendiente_0),
            vista.findViewById<View>(R.id.barra_pendiente_1),
            vista.findViewById<View>(R.id.barra_pendiente_2),
            vista.findViewById<View>(R.id.barra_pendiente_3)
        )
        val columnas = arrayOf(
            vista.findViewById<View>(R.id.semana_0),
            vista.findViewById<View>(R.id.semana_1),
            vista.findViewById<View>(R.id.semana_2),
            vista.findViewById<View>(R.id.semana_3)
        )
        val contenedorRecientes: LinearLayout = vista.findViewById(R.id.contenedor_recientes)
    }

    private fun configurarInicio(vista: View) {
        consultaExecutor.execute {
            val todos = try {
                base.todos()
            } catch (e: Exception) {
                RegistroErrores.registrar(applicationContext, e, "configurarInicio")
                emptyList()
            }
            manejador.post {
                if (!isDestroyed && !isFinishing && vista.isAttachedToWindow) {
                    renderInicio(vista, todos)
                }
            }
        }
    }

    private fun renderInicio(vista: View, todos: List<Ingreso>) {
        val holder = (vista.getTag(R.id.vistas_inicio_holder) as? VistasInicio)
            ?: VistasInicio(vista).also { vista.setTag(R.id.vistas_inicio_holder, it) }
        val hoy = formatoFecha.format(Date())
        val mes = hoy.substring(0, 7)
        val hoyDate = Date()
        var cobradoMes = 0.0
        var facturadoMes = 0.0
        var pendienteMes = 0.0
        var cobradoTotal = 0.0
        var facturadoTotal = 0.0
        var pendiente = 0.0
        var cantidadHoy = 0
        val semanas = DoubleArray(4)
        val semanasPendiente = DoubleArray(4)
        todos.forEach { ingreso ->
            if (ingreso.fecha.startsWith(mes)) {
                cobradoMes += ingreso.abonado
                facturadoMes += ingreso.monto
                pendienteMes += ingreso.pendiente()
            }
            pendiente += ingreso.pendiente()
            cobradoTotal += ingreso.abonado
            facturadoTotal += ingreso.monto
            if (ingreso.fecha == hoy) cantidadHoy++
            indiceSemana(ingreso.fecha, hoyDate)?.let { indice ->
                semanas[indice] += ingreso.abonado
                semanasPendiente[indice] += ingreso.pendiente()
            }
        }

        val ahora = Date()
        val hora = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val saludo = when {
            hora < 12 -> R.string.saludo_manana
            hora < 19 -> R.string.saludo_tarde
            else -> R.string.saludo_noche
        }
        holder.saludo.text = getString(saludo)
        holder.fecha.text =
            formatoFechaLarga.format(ahora)
                .replaceFirstChar { it.uppercase(Locale.forLanguageTag("es-VE")) }

        val maxSemana = (0..3).maxOf { semanas[it] + semanasPendiente[it] }
        holder.barras.forEachIndexed { indice, barra ->
            val alto = if (maxSemana > 0) {
                ((semanas[indice] / maxSemana) * 52).toInt().coerceAtLeast(6)
            } else {
                6
            }
            (barra.layoutParams as? LinearLayout.LayoutParams)?.let { parametros ->
                parametros.height = dp(alto)
                barra.layoutParams = parametros
            }
        }
        holder.barrasPendiente.forEachIndexed { indice, barra ->
            val alto = if (maxSemana > 0) {
                ((semanasPendiente[indice] / maxSemana) * 52).toInt()
            } else {
                0
            }
            (barra.layoutParams as? LinearLayout.LayoutParams)?.let { parametros ->
                parametros.height = dp(alto)
                barra.layoutParams = parametros
            }
        }
        holder.facturadoTotal.text =
            formatoNumero.format(facturadoTotal)
        holder.cobradoTotal.text =
            formatoNumero.format(cobradoTotal)
        holder.pendienteTotal.text =
            formatoNumero.format(pendiente)
        holder.columnas.forEachIndexed { indice, columna ->
            val detalle = getString(
                R.string.semana_detalle,
                indice + 1,
                formatoNumero.format(semanas[indice]),
                formatoNumero.format(semanasPendiente[indice])
            )
            columna.contentDescription = detalle
            columna.setOnClickListener { avisar(detalle) }
        }

        holder.totalMes.text = formatoNumero.format(cobradoMes)
        holder.totalPendiente.text = formatoNumero.format(pendiente)
        holder.cantidadHoy.text = cantidadHoy.toString()
        configurarCalculadoraHome(vista)

        val contenedorRecientes = holder.contenedorRecientes
        contenedorRecientes.removeAllViews()
        val delDia = todos.filter { it.fecha == hoy }
        if (delDia.isEmpty()) {
            val vacio = layoutInflater.inflate(
                R.layout.view_vacio,
                contenedorRecientes,
                false
            )
            vacio.findViewById<ImageView>(R.id.icono_vacio)
                .setImageResource(R.drawable.ic_vacio_servicios)
            vacio.findViewById<TextView>(R.id.texto_vacio_titulo)
                .setText(R.string.empty_recientes_titulo)
            vacio.findViewById<TextView>(R.id.texto_vacio)
                .setText(R.string.empty_recientes_texto)
            contenedorRecientes.addView(vacio)
        } else {
            delDia.take(4).forEach { ingreso ->
                val fila = layoutInflater.inflate(
                    R.layout.view_actividad_item,
                    contenedorRecientes,
                    false
                )
                fila.findViewById<TextView>(R.id.actividad_inicial).text =
                    ingreso.nombre.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
                fila.findViewById<TextView>(R.id.actividad_nombre).text = ingreso.nombre
                fila.findViewById<TextView>(R.id.actividad_meta).text =
                    "${ingreso.empresa} · ${ingreso.tipo} · ${formatoNumero.format(ingreso.monto)}"

                val pagado = ingreso.estaPagado()
                val estado = fila.findViewById<TextView>(R.id.actividad_estado)
                estado.text = getString(if (pagado) R.string.pagado else R.string.pendiente)
                estado.setBackgroundResource(
                    if (pagado) R.drawable.bg_pill_exito else R.drawable.bg_pill_peligro
                )
                estado.setTextColor(getColor(if (pagado) R.color.exito else R.color.peligro))

                val botonCobrar = fila.findViewById<Button>(R.id.actividad_cobrar)
                botonCobrar.visibility = if (pagado) View.GONE else View.VISIBLE
                botonCobrar.contentDescription =
                    getString(R.string.cd_cobrar_servicio, ingreso.nombre)
                botonCobrar.setOnClickListener { mostrarDialogoAbono(ingreso) }
                if (contenedorRecientes.childCount > 0) {
                    val separador = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                        )
                        setBackgroundColor(getColor(R.color.borde))
                    }
                    contenedorRecientes.addView(separador)
                }
                contenedorRecientes.addView(fila)
            }
        }

        vista.findViewById<Button>(R.id.btn_nuevo_home).setOnClickListener {
            mostrarDialogoIngreso(null)
        }
    }

    private fun configurarServicios(vista: View) {
        val lista = vista.findViewById<ListView>(R.id.lista_servicios)
        val vacio = vista.findViewById<View>(R.id.vacio_servicios)
        vista.findViewById<ImageView>(R.id.icono_vacio)
            .setImageResource(R.drawable.ic_vacio_servicios)
        vista.findViewById<TextView>(R.id.texto_vacio_titulo)
            .setText(R.string.vacio_servicios_titulo)
        vista.findViewById<TextView>(R.id.texto_vacio)
            .setText(R.string.vacio_servicios_texto)
        val buscador = vista.findViewById<EditText>(R.id.buscar)
        val botonFiltros = vista.findViewById<Button>(R.id.btn_filtros)
        val botonCargarMas = vista.findViewById<Button>(R.id.btn_cargar_mas)
        val adaptador = IngresoAdapter(
            emptyList(),
            Agrupacion.FECHA,
            { ingreso -> mostrarDetalleServicio(ingreso) },
            { ingreso -> mostrarDialogoAbono(ingreso) }
        )
        lista.adapter = adaptador

        var actualizar: () -> Unit = {}
        actualizar = {
            val consulta = buscador.text?.toString().orEmpty()
            val secuencia = ++secuenciaBusqueda
            // los criterios se copian aquí: el worker no debe leer un filtro que la
            // interfaz puede cambiar mientras la consulta corre
            val criterios = filtros
            consultaExecutor.execute {
                val datos = aplicarFiltros(base.buscar(consulta), criterios)
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    if (secuencia != secuenciaBusqueda) return@runOnUiThread
                    val visibles = datos.take(tamanoPagina * paginaServicios)
                    adaptador.actualizar(visibles)
                    val restantes = datos.size - visibles.size
                    botonCargarMas.visibility = if (restantes > 0) View.VISIBLE else View.GONE
                    if (restantes > 0) {
                        botonCargarMas.text = getString(R.string.cargar_mas_restantes, restantes)
                        botonCargarMas.setOnClickListener {
                            paginaServicios++
                            actualizar()
                        }
                    }
                    vacio.visibility = if (datos.isEmpty()) View.VISIBLE else View.GONE
                    if (datos.isEmpty()) {
                        val buscando = consulta.isNotBlank() || cantidadFiltrosActivos() > 0
                        vista.findViewById<TextView>(R.id.texto_vacio_titulo)
                            .setText(
                                if (buscando) R.string.vacio_busqueda_titulo
                                else R.string.vacio_servicios_titulo
                            )
                        vista.findViewById<TextView>(R.id.texto_vacio)
                            .setText(
                                if (buscando) R.string.vacio_busqueda_texto
                                else R.string.vacio_servicios_texto
                            )
                    }
                    val activos = cantidadFiltrosActivos()
                    botonFiltros.text = if (activos == 0) {
                        getString(R.string.filtros)
                    } else {
                        "${getString(R.string.filtros)} ($activos)"
                    }
                }
            }
        }
        val chips = listOf(
            vista.findViewById<Button>(R.id.chip_filtro_todos) to "todos",
            vista.findViewById<Button>(R.id.chip_filtro_pagados) to "pagados",
            vista.findViewById<Button>(R.id.chip_filtro_pendientes) to "pendientes",
            vista.findViewById<Button>(R.id.chip_filtro_mes) to "mes"
        )
        fun estadoChip(): String = when {
            filtros.periodo == "mes" -> "mes"
            filtros.estado == "Pagados" -> "pagados"
            filtros.estado == "Pendientes" -> "pendientes"
            else -> "todos"
        }
        fun pintarChips() {
            val activo = estadoChip()
            chips.forEach { (boton, clave) -> boton.isSelected = clave == activo }
        }
        chips.forEach { (boton, clave) ->
            boton.setOnClickListener {
                filtros = when (clave) {
                    "pagados" -> filtros.copy(estado = "Pagados", periodo = "todos")
                    "pendientes" -> filtros.copy(estado = "Pendientes", periodo = "todos")
                    "mes" -> filtros.copy(estado = "Todos", periodo = "mes")
                    else -> filtros.copy(estado = "Todos", periodo = "todos")
                }
                paginaServicios = 1
                pintarChips()
                actualizar()
            }
        }
        pintarChips()

        actualizarServicios = actualizar
        val temporizador = Runnable { actualizar() }
        busquedaPendiente = temporizador

        buscador.addTextChangedListener(textWatcher {
            paginaServicios = 1
            manejador.removeCallbacks(temporizador)
            manejador.postDelayed(temporizador, 250L)
        })
        botonFiltros.setOnClickListener {
            mostrarDialogoFiltros {
                paginaServicios = 1
                pintarChips()
                actualizar()
            }
        }
        actualizar()
    }

    private fun configurarCobros(vista: View) {
        val lista = vista.findViewById<ListView>(R.id.lista_cobros)
        val vacio = vista.findViewById<View>(R.id.vacio_cobros)
        vista.findViewById<ImageView>(R.id.icono_vacio)
            .setImageResource(R.drawable.ic_vacio_cobros)
        vista.findViewById<TextView>(R.id.texto_vacio_titulo)
            .setText(R.string.vacio_cobros_titulo)
        vista.findViewById<TextView>(R.id.texto_vacio)
            .setText(R.string.vacio_cobros_texto)
        val adaptador = IngresoAdapter(
            emptyList(),
            Agrupacion.ESTADO,
            { ingreso -> mostrarDetalleServicio(ingreso) },
            { ingreso -> mostrarDialogoAbono(ingreso) }
        )
        lista.adapter = adaptador
        val actualizar: () -> Unit = {
            val pendientes = base.pendientes()
            adaptador.actualizar(pendientes)
            vacio.visibility = if (pendientes.isEmpty()) View.VISIBLE else View.GONE
            vista.findViewById<TextView>(R.id.total_cobros_pendientes).text =
                formatoNumero.format(pendientes.sumOf { it.pendiente() })
            vista.findViewById<TextView>(R.id.cantidad_pendientes).text =
                resources.getQuantityString(
                    R.plurals.servicios_pendientes,
                    pendientes.size,
                    pendientes.size
                )
        }
        actualizarCobros = actualizar
        actualizar()
    }

    private fun consecutivoServicio(ingreso: Ingreso): String {
        val numero = base.todos()
            .sortedBy { it.id }
            .indexOfFirst { it.id == ingreso.id }
            .coerceAtLeast(0) + 1
        return String.format(Locale.getDefault(), "%03d", numero)
    }

    private fun configurarFacturas(vista: View) {
        vista.findViewById<Button>(R.id.btn_adjuntar_factura).setOnClickListener {
            abrirSelectorFactura()
        }
        val actualizar: () -> Unit = { renderFacturas(vista) }
        actualizarFacturas = actualizar
        actualizar()
    }

    private fun abrirSelectorFactura() {
        if (copiandoFactura) {
            avisar(getString(R.string.factura_copiando))
            return
        }
        val intencion = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf"))
            addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intencion, CODIGO_FACTURA)
        } catch (_: android.content.ActivityNotFoundException) {
            avisar(getString(R.string.factura_error))
        }
    }

    private fun adjuntarFactura(uri: Uri) {
        if (copiandoFactura) {
            avisar(getString(R.string.factura_copiando))
            return
        }
        val tipo = tipoFactura(uri)
        if (!tipo.startsWith("image/") && tipo != "application/pdf") {
            avisar(getString(R.string.factura_tipo_invalido))
            return
        }
        copiandoFactura = true
        avisar(getString(R.string.factura_copiando))
        consultaExecutor.execute {
            val resultado = copiarFacturaAInterno(uri, tipo)
            runOnUiThread {
                copiandoFactura = false
                if (isFinishing || isDestroyed) {
                    if (resultado is ResultadoCopia.Ok) {
                        File(directorioFacturas(), resultado.archivo).delete()
                    }
                    return@runOnUiThread
                }
                when (resultado) {
                    ResultadoCopia.MuyGrande ->
                        avisar(getString(R.string.factura_muy_grande))
                    ResultadoCopia.Error ->
                        avisar(getString(R.string.factura_error))
                    is ResultadoCopia.Ok -> {
                        val actuales = base.facturas()
                        if (actuales.any {
                                it.nombre == resultado.nombre && it.tamano == resultado.tamano
                            }
                        ) {
                            File(directorioFacturas(), resultado.archivo).delete()
                            avisar(getString(R.string.factura_duplicada))
                            return@runOnUiThread
                        }
                        prepararRespaldo()
                        val idFactura = base.insertarFactura(
                            Factura(
                                uri = uri.toString(),
                                nombre = resultado.nombre,
                                tipo = tipo,
                                creado = System.currentTimeMillis(),
                                archivo = resultado.archivo,
                                tamano = resultado.tamano
                            )
                        )
                        if (idFactura < 0) {
                            File(directorioFacturas(), resultado.archivo).delete()
                            avisar(getString(R.string.error_guardar))
                            return@runOnUiThread
                        }
                        respaldarAutomatico()
                        actualizarFacturas?.invoke()
                        avisar(getString(R.string.factura_agregada))
                    }
                }
            }
        }
    }

    private fun tipoFactura(uri: Uri): String {
        val directo = try {
            contentResolver.getType(uri).orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (directo.startsWith("image/") || directo == "application/pdf") return directo
        return when (nombreOriginal(uri).substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic", "heif" -> "image/heic"
            "pdf" -> "application/pdf"
            else -> directo
        }
    }

    private fun nombreOriginal(uri: Uri): String {
        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nombre = cursor.getString(0)?.trim().orEmpty()
                    if (nombre.isNotBlank()) return nombre
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: getString(R.string.factura_sin_nombre)
    }

    private fun tamanoDeclarado(uri: Uri): Long = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L
        } ?: 0L
    } catch (_: Exception) {
        0L
    }

    private fun extensionFactura(nombre: String, tipo: String): String {
        val extension = nombre.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension.length in 1..8 && extension.all { it.isLetterOrDigit() }) return extension
        return when (tipo) {
            "application/pdf" -> "pdf"
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            "image/heic" -> "heic"
            else -> "bin"
        }
    }

    private fun copiarFacturaAInterno(uri: Uri, tipo: String): ResultadoCopia {
        val nombre = nombreOriginal(uri)
        if (tamanoDeclarado(uri) > MAX_FACTURA) return ResultadoCopia.MuyGrande
        val archivo = "f_${System.currentTimeMillis()}_${(100..999).random()}." +
            extensionFactura(nombre, tipo)
        val destino = File(directorioFacturas(), archivo)
        var total = 0L
        try {
            val entrada = contentResolver.openInputStream(uri) ?: return ResultadoCopia.Error
            entrada.use { flujo ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val leidos = flujo.read(buffer)
                        if (leidos < 0) break
                        total += leidos
                        if (total > MAX_FACTURA) {
                            destino.delete()
                            return ResultadoCopia.MuyGrande
                        }
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
            if (total <= 0L) {
                destino.delete()
                return ResultadoCopia.Error
            }
            return ResultadoCopia.Ok(nombre, archivo, total)
        } catch (_: Exception) {
            destino.delete()
            return ResultadoCopia.Error
        }
    }

    private fun directorioFacturas(): File = File(filesDir, "facturas").apply { mkdirs() }

    private fun archivoInterno(factura: Factura): File? {
        if (factura.archivo.isBlank()) return null
        if (!FacturasProvider.nombreArchivoSeguro(factura.archivo)) return null
        return File(directorioFacturas(), factura.archivo)
    }

    private fun uriFactura(factura: Factura): Uri =
        if (factura.archivo.isNotBlank()) {
            Uri.Builder()
                .scheme("content")
                .authority("$packageName.facturas")
                .appendPath(factura.archivo)
                .build()
        } else {
            Uri.parse(factura.uri)
        }

    private fun migrarFacturasLegacy() {
        val pendientes = base.facturas().filter { it.archivo.isBlank() && it.uri.isNotBlank() }
        if (pendientes.isEmpty()) return
        consultaExecutor.execute {
            var migradas = 0
            pendientes.forEach { factura ->
                val resultado = copiarFacturaAInterno(Uri.parse(factura.uri), factura.tipo)
                if (resultado is ResultadoCopia.Ok) {
                    val filas = base.actualizarFactura(
                        factura.copy(
                            archivo = resultado.archivo,
                            tamano = resultado.tamano,
                            nombre = factura.nombre.ifBlank { resultado.nombre }
                        )
                    )
                    if (filas > 0) migradas++
                }
            }
            if (migradas > 0) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    respaldarAutomatico()
                    actualizarFacturas?.invoke()
                }
            }
        }
    }

    private fun renderFacturas(vista: View) {
        val contenedor = vista.findViewById<LinearLayout>(R.id.contenedor_facturas)
        val vacio = vista.findViewById<LinearLayout>(R.id.vacio_facturas)
        val titulo = vista.findViewById<TextView>(R.id.cantidad_facturas)
        contenedor.removeAllViews()
        val facturas = base.facturas()
        titulo.text = resources.getQuantityString(
            R.plurals.facturas_cantidad,
            facturas.size,
            facturas.size
        )
        if (facturas.isEmpty()) {
            vacio.visibility = View.VISIBLE
            return
        }
        vacio.visibility = View.GONE
        facturas.forEach { factura ->
            val uri = uriFactura(factura)
            val tipo = factura.tipo.ifBlank {
                try {
                    contentResolver.getType(uri).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            }
            val esPdf = tipo == "application/pdf"
            val esImagen = tipo.startsWith("image/")
            val disponible = factura.archivo.isBlank() || archivoInterno(factura)?.isFile == true
            val tarjeta = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(8), dp(10))
                setBackgroundResource(R.drawable.bg_tarjeta_ajuste)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val circuloIcono = android.widget.FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                setBackgroundResource(R.drawable.bg_circulo_suave)
            }
            circuloIcono.addView(ImageView(this).apply {
                setImageResource(
                    when {
                        esPdf -> R.drawable.ic_pdf_24
                        esImagen -> R.drawable.ic_imagen_24
                        else -> R.drawable.ic_baseline_insert_drive_file_24
                    }
                )
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    dp(22),
                    dp(22),
                    android.view.Gravity.CENTER
                )
                setColorFilter(TemaApp.colorPrimarioTexto(this@MainActivity))
            })
            val columna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { marginStart = dp(12) }
            }
            val nombre = TextView(this).apply {
                text = factura.nombre.ifBlank { getString(R.string.factura_sin_nombre) }
                setTextColor(getColor(R.color.texto))
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            }
            val detalleTexto = when {
                !disponible -> getString(R.string.factura_archivo_no_disponible)
                factura.creado > 0L -> getString(
                    R.string.factura_fecha,
                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(Date(factura.creado))
                )
                else -> ""
            }
            val detalle = TextView(this).apply {
                text = detalleTexto
                setTextColor(getColor(if (disponible) R.color.secundario else R.color.peligro))
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                visibility = if (detalleTexto.isBlank()) View.GONE else View.VISIBLE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            }
            columna.addView(nombre)
            columna.addView(detalle)

            fun botonAccion(
                icono: Int,
                descripcion: String,
                color: Int,
                habilitado: Boolean = true,
                accion: () -> Unit
            ): android.widget.ImageButton = android.widget.ImageButton(this).apply {
                setImageResource(icono)
                contentDescription = descripcion
                isEnabled = habilitado
                alpha = if (habilitado) 1f else 0.4f
                setColorFilter(color)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                background = getDrawable(R.drawable.ripple_pildora)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                    .apply { marginStart = dp(4) }
                setOnClickListener { accion() }
            }

            val abrir = botonAccion(
                R.drawable.ic_ver,
                getString(R.string.factura_abrir),
                TemaApp.colorPrimarioTexto(this),
                disponible
            ) {
                try {
                    mostrarVistaPreviaFactura(factura)
                } catch (e: Exception) {
                    avisar(getString(R.string.factura_error))
                }
            }
            val compartir = botonAccion(
                R.drawable.ic_compartir,
                getString(R.string.compartir_factura),
                TemaApp.colorPrimarioTexto(this),
                disponible
            ) {
                compartirFactura(factura, uri, tipo)
            }
            val quitar = botonAccion(
                R.drawable.ic_basura,
                getString(R.string.quitar_factura),
                getColor(R.color.peligro)
            ) {
                prepararRespaldo()
                archivoInterno(factura)?.delete()
                base.eliminarFactura(factura.id)
                respaldarAutomatico()
                if (factura.uri.isNotBlank()) {
                    try {
                        contentResolver.releasePersistableUriPermission(
                            Uri.parse(factura.uri),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Exception) {
                    }
                }
                renderFacturas(vista)
                avisar(getString(R.string.factura_quitada))
            }

            tarjeta.addView(circuloIcono)
            tarjeta.addView(columna)
            tarjeta.addView(abrir)
            tarjeta.addView(compartir)
            tarjeta.addView(quitar)
            tarjeta.alpha = 0f
            tarjeta.animate().alpha(1f).setDuration(150).start()
            contenedor.addView(tarjeta)
        }
    }
    private fun mostrarVistaPreviaFactura(factura: Factura) {
        val uri = uriFactura(factura)
        consultaExecutor.execute {
            val tipo = factura.tipo.ifBlank {
                try {
                    contentResolver.getType(uri).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            }
            val imagen = when {
                tipo.startsWith("image/") -> leerImagenFactura(uri)
                tipo == "application/pdf" -> leerPdfFactura(uri)
                else -> null
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) {
                    imagen?.recycle()
                    return@runOnUiThread
                }
                if (imagen == null) {
                    avisar(getString(R.string.factura_no_visor))
                    return@runOnUiThread
                }
                val vista = android.widget.ImageView(this).apply {
                    setImageBitmap(imagen)
                    adjustViewBounds = true
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    setBackgroundColor(android.graphics.Color.WHITE)
                }
                val marco = android.widget.FrameLayout(this).apply {
                    val interno = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                    addView(vista, interno)
                    val margen = dp(12)
                    setPadding(margen, margen, margen, margen)
                }
                AlertDialog.Builder(this)
                    .setTitle(R.string.factura_vista_previa)
                    .setView(marco)
                    .setNegativeButton(R.string.cerrar, null)
                    .setPositiveButton(R.string.factura_abrir_externo) { _, _ ->
                        try {
                            startActivity(
                                Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, tipo.ifBlank { "*/*" })
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            )
                        } catch (_: android.content.ActivityNotFoundException) {
                            avisar(getString(R.string.factura_no_visor))
                        }
                    }
                    .show()
            }
        }
    }

    private fun compartirFactura(factura: Factura, uri: Uri, tipo: String) {
        val intencion = Intent(Intent.ACTION_SEND).apply {
            type = tipo.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intencion, getString(R.string.compartir_factura)))
        } catch (_: android.content.ActivityNotFoundException) {
            avisar(getString(R.string.factura_error))
        }
    }

    private fun leerImagenFactura(uri: android.net.Uri): android.graphics.Bitmap? {
        return try {
            val limites = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, limites)
            }
            var muestra = 1
            val maximo = resources.displayMetrics.widthPixels
            while (limites.outWidth / muestra > maximo) muestra *= 2
            val opciones = android.graphics.BitmapFactory.Options().apply { inSampleSize = muestra }
            val crudo = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opciones)
            } ?: return null
            val rotacion = leerRotacion(uri)
            if (rotacion == 0) {
                crudo
            } else {
                val matriz = android.graphics.Matrix().apply { postRotate(rotacion.toFloat()) }
                val rotada = android.graphics.Bitmap.createBitmap(
                    crudo, 0, 0, crudo.width, crudo.height, matriz, true
                )
                crudo.recycle()
                rotada
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun leerRotacion(uri: android.net.Uri): Int {
        return try {
            contentResolver.openInputStream(uri)?.use { entrada ->
                val exif = android.media.ExifInterface(entrada)
                when (
                    exif.getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun leerPdfFactura(uri: android.net.Uri): android.graphics.Bitmap? {
        var descriptor: android.os.ParcelFileDescriptor? = null
        var renderizador: android.graphics.pdf.PdfRenderer? = null
        var pagina: android.graphics.pdf.PdfRenderer.Page? = null
        return try {
            descriptor = contentResolver.openFileDescriptor(uri, "r") ?: return null
            renderizador = android.graphics.pdf.PdfRenderer(descriptor)
            pagina = renderizador.openPage(0)
            val ancho = 1200
            val alto = (ancho.toFloat() * pagina.height / pagina.width).toInt().coerceAtLeast(1)
            val bitmap = android.graphics.Bitmap.createBitmap(
                ancho, alto, android.graphics.Bitmap.Config.ARGB_8888
            )
            bitmap.eraseColor(android.graphics.Color.WHITE)
            pagina.render(
                bitmap,
                null,
                null,
                android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
            )
            bitmap
        } catch (_: Exception) {
            null
        } finally {
            runCatching { pagina?.close() }
            runCatching { renderizador?.close() }
            runCatching { descriptor?.close() }
        }
    }

    private fun mostrarDetalleServicio(ingreso: Ingreso) {
        val vista = layoutInflater.inflate(R.layout.dialog_detalle_servicio, null)
        val datos = vista.findViewById<LinearLayout>(R.id.contenedor_datos)
        val textoNotas = vista.findViewById<TextView>(R.id.txt_detalle_notas)

        vista.findViewById<TextView>(R.id.txt_detalle_nombre).text = ingreso.nombre
        vista.findViewById<TextView>(R.id.txt_detalle_id).text =
            getString(R.string.detalle_codigo, consecutivoServicio(ingreso))
        vista.findViewById<TextView>(R.id.txt_detalle_monto).text =
            formatoNumero.format(ingreso.monto)
        val pendiente = ingreso.pendiente()
        val pagado = pendiente <= 0.01
        val textoEstado = vista.findViewById<TextView>(R.id.txt_detalle_estado)
        textoEstado.text = getString(if (pagado) R.string.pagado else R.string.pendiente)
        textoEstado.setBackgroundResource(
            if (pagado) R.drawable.bg_pill_exito else R.drawable.bg_pill_peligro
        )
        textoEstado.setTextColor(getColor(if (pagado) R.color.exito else R.color.peligro))
        val antiguedad = vista.findViewById<TextView>(R.id.txt_detalle_antiguedad)
        val fechaServicio = DatosIO.validarFecha(ingreso.fecha)?.let {
            try {
                formatoFecha.parse(it)
            } catch (_: Exception) {
                null
            }
        }
        val dias = fechaServicio?.let {
            ((System.currentTimeMillis() - it.time) / 86_400_000L).coerceAtLeast(0).toInt()
        } ?: 0
        antiguedad.text = when {
            dias == 0 -> getString(R.string.detalle_hoy)
            pagado -> resources.getQuantityString(R.plurals.detalle_hace_dias, dias, dias)
            else -> resources.getQuantityString(R.plurals.detalle_desde_hace, dias, dias)
        }
        antiguedad.setTextColor(
            getColor(
                if (!pagado && dias > 30) R.color.peligro else R.color.secundario
            )
        )
        val porcentaje = if (ingreso.monto > 0.0) {
            ((ingreso.abonado / ingreso.monto) * 100).toInt().coerceIn(0, 100)
        } else {
            0
        }
        vista.findViewById<TextView>(R.id.txt_detalle_abonado).text =
            getString(R.string.detalle_porcentaje_pagado, porcentaje)
        val barra = vista.findViewById<View>(R.id.barra_progreso)
        val fondoBarra = vista.findViewById<View>(R.id.barra_progreso_fondo)
        fondoBarra.post {
            val ancho = (fondoBarra.width * porcentaje / 100f).toInt()
            (barra.layoutParams as? LinearLayout.LayoutParams)?.let { parametros ->
                parametros.width = ancho
                barra.layoutParams = parametros
            }
        }

        fun agregarDato(etiqueta: String, valor: String) {
            if (datos.childCount > 0) {
                val separador = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                    )
                    setBackgroundColor(getColor(R.color.borde))
                }
                datos.addView(separador)
            }
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val punto = View(this).apply {
                setBackgroundResource(R.drawable.bg_punto_dato)
                layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                    setMargins(0, 0, dp(12), 0)
                }
            }
            val textoEtiqueta = TextView(this).apply {
                text = etiqueta.uppercase(Locale.getDefault())
                setTextColor(getColor(R.color.secundario))
                textSize = 11f
                letterSpacing = 0.08f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val textoValor = TextView(this).apply {
                text = valor
                setTextColor(getColor(R.color.texto))
                textSize = 14f
                gravity = android.view.Gravity.END
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f)
            }
            fila.addView(punto)
            fila.addView(textoEtiqueta)
            fila.addView(textoValor)
            datos.addView(fila)
        }

        agregarDato(getString(R.string.detalle_empresa), ingreso.empresa)
        agregarDato(getString(R.string.detalle_tipo), ingreso.tipo)
        val horaTexto = if (ingreso.horaMin < 0) {
            getString(R.string.sin_hora)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", ingreso.horaMin / 60, ingreso.horaMin % 60)
        }
        val fechaLegible = fechaServicio?.let {
            formatoFechaCorta.format(it)
        } ?: ingreso.fecha
        agregarDato(
            getString(R.string.detalle_fecha),
            if (ingreso.horaMin >= 0) "$fechaLegible · $horaTexto" else fechaLegible
        )
        if (ingreso.telefono.isNotBlank()) {
            agregarDato(getString(R.string.detalle_telefono), ingreso.telefono)
        }
        if (ingreso.pickup.isNotBlank()) {
            agregarDato(getString(R.string.detalle_recogida), ingreso.pickup)
        }
        if (ingreso.destino.isNotBlank()) {
            agregarDato(getString(R.string.detalle_destino), ingreso.destino)
        }
        if (ingreso.tipo.contains("Traslado", true)) {
            if (ingreso.pickup.isNotBlank()) {
                agregarDato(getString(R.string.detalle_pickup), ingreso.pickup)
            }
            if (ingreso.destino.isNotBlank()) {
                agregarDato(getString(R.string.detalle_destino), ingreso.destino)
            }
        } else {
            if (ingreso.preservacion.isNotBlank()) {
                agregarDato(getString(R.string.detalle_nivel), ingreso.preservacion)
            }
            if (ingreso.tanatologo.isNotBlank()) {
                agregarDato(getString(R.string.detalle_tanatologo), ingreso.tanatologo)
            }
            val extras = mutableListOf<String>()
            if (ingreso.reconstruccion) extras.add(getString(R.string.detalle_reconstruccion))
            if (ingreso.protesis) extras.add(getString(R.string.detalle_protesis))
            if (extras.isNotEmpty()) {
                agregarDato(getString(R.string.detalle_extras), extras.joinToString(", "))
            }
        }
        val sinNotas = ingreso.notas.isBlank()
        textoNotas.text = ingreso.notas.ifBlank {
            getString(R.string.detalle_sin_notas)
        }
        textoNotas.setTypeface(
            android.graphics.Typeface.create("sans", android.graphics.Typeface.ITALIC)
        )
        if (sinNotas) textoNotas.setTextColor(getColor(R.color.secundario))

        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.detalle_servicio)
            .setView(vista)
            .setNegativeButton(R.string.cerrar, null)
            .show()
        dialogo.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.94).toInt(),
            (resources.displayMetrics.heightPixels * 0.88).toInt()
        )
        vista.findViewById<Button>(R.id.btn_detalle_editar).setOnClickListener {
            dialogo.dismiss()
            mostrarDialogoIngreso(ingreso)
        }
        val botonCobrar = vista.findViewById<Button>(R.id.btn_detalle_cobrar)
        val botonEditar = vista.findViewById<Button>(R.id.btn_detalle_editar)
        if (pagado) {
            botonCobrar.visibility = View.GONE
            botonEditar.setBackgroundResource(R.drawable.bg_boton_primario)
            botonEditar.setTextColor(getColor(R.color.en_primario))
        } else {
            botonCobrar.setOnClickListener {
                dialogo.dismiss()
                mostrarDialogoAbono(ingreso)
            }
        }
        vista.findViewById<Button>(R.id.btn_detalle_duplicar).setOnClickListener {
            val copia = ingreso.copy(
                id = 0,
                fecha = formatoFecha.format(Date()),
                abonado = 0.0
            )
            prepararRespaldo()
            val id = base.insertar(copia)
            if (id < 0) {
                avisar(getString(R.string.error_guardar))
                return@setOnClickListener
            }
            respaldarAutomatico()
            dialogo.dismiss()
            avisar(getString(R.string.servicio_duplicado))
            mostrarPantalla(pantalla)
        }
        val botonLlamar = vista.findViewById<Button>(R.id.btn_detalle_llamar)
        if (ingreso.telefono.isNotBlank()) {
            botonLlamar.visibility = View.VISIBLE
            botonLlamar.setOnClickListener {
                val intencion = Intent(Intent.ACTION_DIAL).apply {
                    data = android.net.Uri.parse("tel:${ingreso.telefono}")
                }
                startActivity(intencion)
            }
        }
        vista.findViewById<Button>(R.id.btn_detalle_copiar).setOnClickListener {
            val datosCopia = listOfNotNull(
                ingreso.nombre.takeIf { it.isNotBlank() },
                ingreso.empresa.takeIf { it.isNotBlank() },
                ingreso.tipo.takeIf { it.isNotBlank() },
                "${getString(R.string.detalle_fecha)}: ${ingreso.fecha}",
                "${getString(R.string.detalle_monto)}: ${formatoNumero.format(ingreso.monto)}",
                "${getString(R.string.detalle_saldo)}: ${formatoNumero.format(pendiente)}",
                ingreso.notas.takeIf { it.isNotBlank() }
            ).joinToString("\n")
            val gestor = getSystemService(android.content.ClipboardManager::class.java)
            gestor.setPrimaryClip(
                android.content.ClipData.newPlainText(getString(R.string.app_name), datosCopia)
            )
            avisar(getString(R.string.datos_copiados))
        }
        vista.findViewById<Button>(R.id.btn_detalle_compartir).setOnClickListener {
            mostrarOpcionesCompartir(ingreso)
        }
        vista.findViewById<Button>(R.id.btn_detalle_eliminar).setOnClickListener {
            dialogo.dismiss()
            AlertDialog.Builder(this)
                .setTitle(R.string.eliminar_servicio)
                .setMessage(getString(R.string.confirmar_eliminar_servicio, ingreso.nombre))
                .setNegativeButton(R.string.cancelar, null)
                .setPositiveButton(R.string.eliminar) { _, _ ->
                    prepararRespaldo()
                    base.eliminar(ingreso.id)
                    respaldarAutomatico()
                    mostrarDeshacer(ingreso)
                    avisar(getString(R.string.ingreso_eliminado))
                    mostrarPantalla(pantalla)
                }
                .show()
        }
    }

    private fun mostrarOpcionesCompartir(ingreso: Ingreso) {
        val opciones = arrayOf(
            getString(R.string.compartir_opcion_texto),
            getString(R.string.compartir_opcion_pdf)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.compartir_opciones)
            .setItems(opciones) { _, cual ->
                if (cual == 0) compartirServicio(ingreso) else compartirServicioPdf(ingreso)
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
    }

    private fun compartirServicio(ingreso: Ingreso) {
        val texto = getString(
            R.string.recibo_compartir_texto,
            ingreso.nombre,
            formatoNumero.format(ingreso.monto),
            formatoNumero.format(ingreso.pendiente()),
            ingreso.fecha
        )
        val intencion = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, texto)
        }
        startActivity(Intent.createChooser(intencion, getString(R.string.compartir)))
    }

    private fun compartirServicioPdf(ingreso: Ingreso) {
        val pendiente = ingreso.pendiente()
        val fechaServicio = DatosIO.validarFecha(ingreso.fecha)?.let {
            try {
                formatoFecha.parse(it)
            } catch (_: Exception) {
                null
            }
        }
        val fechaLegible = fechaServicio?.let { formatoFechaCorta.format(it) } ?: ingreso.fecha
        val fechaTexto = if (ingreso.horaMin >= 0) {
            val hora = String.format(
                Locale.getDefault(),
                "%02d:%02d",
                ingreso.horaMin / 60,
                ingreso.horaMin % 60
            )
            "$fechaLegible · $hora"
        } else {
            fechaLegible
        }
        val montoTexto = formatoNumero.format(ingreso.monto)
        val abonadoTexto = formatoNumero.format(ingreso.abonado)
        val saldoTexto = formatoNumero.format(pendiente)
        val estadoTexto = getString(if (pendiente <= 0.01) R.string.pagado else R.string.pendiente)
        consultaExecutor.execute {
            val archivo = try {
                Comprobantes.generar(
                    this,
                    ingreso,
                    fechaTexto,
                    montoTexto,
                    abonadoTexto,
                    saldoTexto,
                    estadoTexto
                )
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (archivo == null) {
                    avisar(getString(R.string.pdf_error))
                    return@runOnUiThread
                }
                val uri = Uri.Builder()
                    .scheme("content")
                    .authority("$packageName.facturas")
                    .appendPath(Comprobantes.DIRECTORIO)
                    .appendPath(archivo.name)
                    .build()
                val intencion = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(Intent.createChooser(intencion, getString(R.string.compartir)))
                } catch (_: android.content.ActivityNotFoundException) {
                    avisar(getString(R.string.pdf_error))
                }
            }
        }
    }

    private fun mostrarDialogoIngreso(ingreso: Ingreso?) {
        val vista = layoutInflater.inflate(R.layout.dialog_ingreso, null)
        val nombre = vista.findViewById<EditText>(R.id.campo_nombre)
        val telefono = vista.findViewById<EditText>(R.id.campo_telefono)
        val empresa = vista.findViewById<AutoCompleteTextView>(R.id.campo_empresa)
        val grupoTipo = vista.findViewById<RadioGroup>(R.id.grupo_tipo)
        val detallePreservacion = vista.findViewById<View>(R.id.detalle_preservacion)
        val detalleTraslado = vista.findViewById<View>(R.id.detalle_traslado)
        val preservacion = vista.findViewById<AutoCompleteTextView>(R.id.campo_preservacion)
        val tanatologo = vista.findViewById<EditText>(R.id.campo_tanatologo)
        val reconstruccion = vista.findViewById<CheckBox>(R.id.check_reconstruccion)
        val protesis = vista.findViewById<CheckBox>(R.id.check_protesis)
        val pickup = vista.findViewById<EditText>(R.id.campo_pickup)
        val destino = vista.findViewById<EditText>(R.id.campo_destino)
        val fecha = vista.findViewById<EditText>(R.id.campo_fecha)
        val botonHora = vista.findViewById<Button>(R.id.btn_hora)
        val monto = vista.findViewById<EditText>(R.id.campo_monto)
        val botonPagado = vista.findViewById<Button>(R.id.btn_pagado)
        val botonPendiente = vista.findViewById<Button>(R.id.btn_pendiente)
        val notas = vista.findViewById<EditText>(R.id.campo_notas)
        val contenedorErrores = vista.findViewById<View>(R.id.contenedor_errores)
        val textoErrores = vista.findViewById<TextView>(R.id.txt_error_resumen)
        var horaMin = ingreso?.horaMin ?: -1
        var pagado = ingreso?.estaPagado() ?: false
        var estadoPagoTocado = false
        var tipoTocado = false

        fun actualizarEstadoPago() {
            botonPagado.isSelected = pagado
            botonPendiente.isSelected = !pagado
            botonPagado.setTextColor(
                if (pagado) TemaApp.colorPrimarioTexto(this) else getColor(R.color.secundario)
            )
            botonPendiente.setTextColor(
                if (!pagado) TemaApp.colorPrimarioTexto(this) else getColor(R.color.secundario)
            )
            botonPagado.typeface = android.graphics.Typeface.create(
                "sans",
                if (pagado) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            botonPendiente.typeface = android.graphics.Typeface.create(
                "sans",
                if (!pagado) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
        }
        botonPagado.setOnClickListener {
            pagado = true
            estadoPagoTocado = true
            actualizarEstadoPago()
        }
        botonPendiente.setOnClickListener {
            pagado = false
            estadoPagoTocado = true
            actualizarEstadoPago()
        }
        listOf(nombre, telefono, empresa, monto, notas).forEach { campo ->
            campo.addTextChangedListener(textWatcher {
                campo.error = null
                if (contenedorErrores.visibility == View.VISIBLE) {
                    contenedorErrores.visibility = View.GONE
                }
            })
        }

        empresa.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, base.empresas())
        )
        preservacion.setAdapter(
            ArrayAdapter(
                this,
                android.R.layout.simple_dropdown_item_1line,
                arrayOf(
                    getString(R.string.preservacion_normal),
                    getString(R.string.preservacion_especial)
                )
            )
        )
        fun aplicarTipo() {
            val traslado = grupoTipo.checkedRadioButtonId == R.id.radio_traslado
            detallePreservacion.visibility = if (traslado) View.GONE else View.VISIBLE
            detalleTraslado.visibility = if (traslado) View.VISIBLE else View.GONE
        }
        grupoTipo.setOnCheckedChangeListener { _, _ ->
            tipoTocado = true
            aplicarTipo()
        }
        fun actualizarHora() {
            botonHora.text = if (horaMin < 0) {
                getString(R.string.sin_hora)
            } else {
                String.format(Locale.getDefault(), "%02d:%02d", horaMin / 60, horaMin % 60)
            }
        }
        botonHora.setOnClickListener {
            val inicial = if (horaMin < 0) 9 * 60 else horaMin
            TimePickerDialog(
                this,
                { _, hora, minuto ->
                    horaMin = hora * 60 + minuto
                    actualizarHora()
                },
                inicial / 60,
                inicial % 60,
                true
            ).show()
        }
        botonHora.setOnLongClickListener {
            horaMin = -1
            actualizarHora()
            true
        }
        if (ingreso == null) {
            fecha.setText(formatoFecha.format(Date()))
        } else {
            nombre.setText(ingreso.nombre)
            telefono.setText(ingreso.telefono)
            empresa.setText(ingreso.empresa)
            grupoTipo.check(
                if (ingreso.tipo.contains("Traslado", true)) {
                    R.id.radio_traslado
                } else {
                    R.id.radio_preservacion
                }
            )
            fecha.setText(ingreso.fecha)
            monto.setText(formatoNumero.format(ingreso.monto).replace(",", ""))
            preservacion.setText(ingreso.preservacion, false)
            tanatologo.setText(ingreso.tanatologo)
            reconstruccion.isChecked = ingreso.reconstruccion
            protesis.isChecked = ingreso.protesis
            pickup.setText(ingreso.pickup)
            destino.setText(ingreso.destino)
            notas.setText(ingreso.notas)
        }

        tipoTocado = false

        aplicarTipo()
        actualizarHora()
        actualizarEstadoPago()
        configurarCampoFecha(fecha)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (ingreso == null) getString(R.string.nuevo_servicio) else getString(R.string.editar_servicio))
            .setView(vista)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.guardar, null)

        if (ingreso != null) {
            builder.setNeutralButton(R.string.eliminar) { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle(R.string.eliminar_servicio)
                    .setMessage(getString(R.string.confirmar_eliminar_servicio, ingreso.nombre))
                    .setNegativeButton(R.string.cancelar, null)
                    .setPositiveButton(R.string.eliminar) { _, _ ->
                        prepararRespaldo()
                        base.eliminar(ingreso.id)
                        respaldarAutomatico()
                        mostrarDeshacer(ingreso)
                        avisar(getString(R.string.ingreso_eliminado))
                        mostrarPantalla(pantalla)
                    }
                    .show()
            }
        }

        val dialogo = builder.show()
        dialogo.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.94).toInt(),
            (resources.displayMetrics.heightPixels * 0.9).toInt()
        )
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val textoNombre = nombre.text?.toString().orEmpty().trim()
            val textoMonto = monto.text?.toString().orEmpty()
            val textoFecha = fecha.text?.toString().orEmpty()

            val faltantes = mutableListOf<Pair<EditText, String>>()
            if (textoNombre.isEmpty()) {
                faltantes.add(nombre to getString(R.string.error_nombre_requerido))
            }
            if (parseMonto(textoMonto) <= 0.0) {
                faltantes.add(monto to getString(R.string.error_monto_requerido))
            }
            if (validarFecha(textoFecha) == null) {
                faltantes.add(fecha to getString(R.string.error_fecha_invalida))
            }
            if (empresa.text?.toString().orEmpty().trim().isEmpty()) {
                faltantes.add(empresa to getString(R.string.error_empresa_requerida))
            }
            if (faltantes.isNotEmpty()) {
                faltantes.forEach { (campo, mensaje) -> campo.error = mensaje }
                textoErrores.text = getString(
                    R.string.error_campos_incompletos,
                    faltantes.size
                )
                contenedorErrores.visibility = View.VISIBLE
                contenedorErrores.alpha = 0f
                contenedorErrores.translationY = -8f
                contenedorErrores.animate().alpha(1f).translationY(0f)
                    .setDuration(180).start()
                (contenedorErrores.parent as? ScrollView)?.smoothScrollTo(0, 0)
                faltantes.first().first.requestFocus()
                return@setOnClickListener
            }

            val valorMonto = parseMonto(textoMonto)
            val valorAbonado = if (estadoPagoTocado) {
                if (pagado) valorMonto else 0.0
            } else {
                (ingreso?.abonado ?: 0.0).coerceIn(0.0, valorMonto)
            }
            val esTraslado = grupoTipo.checkedRadioButtonId == R.id.radio_traslado
            val tipoBase = if (esTraslado) "Traslado" else "Preservación"
            val tipoFinal = if (ingreso != null && !tipoTocado &&
                !ingreso.tipo.equals("Preservación", true) &&
                !ingreso.tipo.equals("Traslado", true)
            ) {
                ingreso.tipo
            } else {
                tipoBase
            }
            val nuevo = Ingreso(
                id = ingreso?.id ?: 0,
                nombre = textoNombre,
                empresa = empresa.text?.toString().orEmpty().trim(),
                tipo = tipoFinal,
                fecha = textoFecha,
                monto = valorMonto,
                abonado = valorAbonado,
                notas = notas.text?.toString().orEmpty().trim(),
                horaMin = horaMin,
                telefono = telefono.text?.toString().orEmpty().trim(),
                preservacion = if (esTraslado) {
                    ""
                } else {
                    preservacion.text?.toString().orEmpty().trim()
                },
                tanatologo = if (esTraslado) {
                    ""
                } else {
                    tanatologo.text?.toString().orEmpty().trim()
                },
                pickup = if (esTraslado) pickup.text?.toString().orEmpty().trim() else "",
                destino = if (esTraslado) destino.text?.toString().orEmpty().trim() else "",
                reconstruccion = !esTraslado && reconstruccion.isChecked,
                protesis = !esTraslado && protesis.isChecked,
                costo = ingreso?.costo ?: 0.0,
                fotos = ingreso?.fotos.orEmpty()
            )

            prepararRespaldo()
            val ok = if (ingreso == null) {
                base.insertar(nuevo) >= 0
            } else {
                base.actualizar(nuevo) > 0
            }
            if (!ok) {
                avisar(getString(R.string.error_guardar))
                return@setOnClickListener
            }
            respaldarAutomatico()
            avisar(getString(R.string.servicio_guardado))
            dialogo.dismiss()
            mostrarPantalla(pantalla)
        }
    }

    private fun mostrarDialogoAbono(ingreso: Ingreso) {
        val vista = layoutInflater.inflate(R.layout.dialog_abono, null)
        val pendiente = ingreso.pendiente()
        vista.findViewById<TextView>(R.id.abono_info).text = ingreso.nombre
        vista.findViewById<TextView>(R.id.abono_pendiente).text =
            getString(R.string.abono_pendiente_info, formatoNumero.format(pendiente))
        val campo = vista.findViewById<EditText>(R.id.campo_monto_abono)
        campo.setText(formatoNumero.format(pendiente).replace(",", ""))

        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.abono)
            .setView(vista)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.guardar, null)
            .show()

        dialogo.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            android.view.WindowManager.LayoutParams.WRAP_CONTENT
        )

        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val valor = parseMonto(campo.text?.toString().orEmpty())
            if (valor <= 0.0) {
                campo.error = getString(R.string.error_monto_mayor_cero)
                return@setOnClickListener
            }
            val aplicado = valor.coerceAtMost(pendiente)
            prepararRespaldo()
            base.abonar(ingreso.id, aplicado)
            respaldarAutomatico()
            avisar(getString(R.string.abono_registrado))
            dialogo.dismiss()
            mostrarPantalla(pantalla)
        }
    }

    private fun preferenciasSeguridad(): SharedPreferences =
        getSharedPreferences("seguridad", Context.MODE_PRIVATE)

    private fun pinConfigurado(): Boolean =
        preferenciasSeguridad().getString("pin_hash", null) != null

    private fun nuevoSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hashPin(pin: String, sal: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((sal + pin).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun mostrarBienvenida() {
        val preferencias = getSharedPreferences("ajustes_app", MODE_PRIVATE)
        if (preferencias.getBoolean("onboarding_visto", false)) return
        val vista = layoutInflater.inflate(R.layout.dialog_bienvenida, null)
        val dialogo = AlertDialog.Builder(this)
            .setView(vista)
            .setCancelable(false)
            .create()
        vista.findViewById<Button>(R.id.btn_empezar).setOnClickListener {
            preferencias.edit().putBoolean("onboarding_visto", true).apply()
            dialogo.dismiss()
        }
        dialogo.show()
    }

    private fun mostrarAyuda() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.5.27"
        } catch (_: Exception) {
            "1.5.27"
        }
        val texto = arrayOf(
            getString(R.string.ayuda_inicio),
            getString(R.string.ayuda_servicios),
            getString(R.string.ayuda_cobros),
            getString(R.string.ayuda_ajustes),
            getString(R.string.ayuda_privacidad),
            getString(R.string.ayuda_version, version)
        ).joinToString("\n\n")
        AlertDialog.Builder(this)
            .setTitle(R.string.ayuda)
            .setMessage(texto)
            .setPositiveButton(R.string.entendido, null)
            .show()
    }

    private fun mostrarErrores() {
        val registros = RegistroErrores.leerRegistros(this)
        val mensaje = if (registros.isEmpty()) {
            getString(R.string.sin_errores)
        } else {
            registros.joinToString("\n").take(4000)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.registro_errores)
            .setMessage(mensaje)
            .setPositiveButton(R.string.entendido, null)
            .show()
    }

    private fun mostrarAjustes() {
        AjustesDialog(this) { accion ->
            when (accion) {
                "tema" -> recrearApp()
                "dock" -> avisar(getString(R.string.dock_actual, getString(R.string.dock_pildora)))
                "nuevo" -> mostrarDialogoIngreso(null)
                "seguridad" -> mostrarDialogoSeguridad()
                "recordatorios" -> alternarRecordatorios()
                "hora_recordatorio" -> elegirHoraRecordatorio()
                "respaldar" -> respaldarAhora()
                "ayuda" -> mostrarAyuda()
                "exportar" -> exportarCsv()
                "instantanea" -> guardarInstantaneaManual()
                "importar" -> importarCsv()
                "importar_zip" -> importarZip()
                "restaurar" -> restaurarRespaldo()
                "restaurar_externo" -> restaurarDesdeCopiaExterna()
                "reporte" -> generarReporte()
                "errores" -> mostrarErrores()
            }
        }.show()
    }

    private fun recrearApp() {
        val intencion = Intent(this, javaClass)
        intencion.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intencion)
        finish()
    }

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

    private fun animarTarjetas(vista: View) {
        vista.post {
            if (!vista.isAttachedToWindow) return@post
            val raiz = if (vista is ViewGroup && vista.childCount > 0) vista.getChildAt(0) else vista
            if (raiz !is ViewGroup) return@post
            for (indice in 0 until raiz.childCount) {
                AnimacionApp.entrada(raiz.getChildAt(indice), indice)
            }
        }
    }

    private fun hashRespuesta(texto: String): String {
        val sal = preferenciasSeguridad().getString("respuesta_sal", "").orEmpty()
        return hashPin(texto.trim().lowercase(Locale.ROOT), sal)
    }

    private fun respuestaCorrecta(texto: String): Boolean {
        val guardado = preferenciasSeguridad().getString("respuesta_hash", null) ?: return false
        return hashRespuesta(texto) == guardado
    }

    private fun mostrarDialogoSeguridad() {
        val vista = layoutInflater.inflate(R.layout.dialog_seguridad, null)
        val activo = pinConfigurado()
        vista.findViewById<TextView>(R.id.txt_estado_pin).apply {
            text = getString(if (activo) R.string.pin_actualizado else R.string.pin_desactivado)
            setTextColor(getColor(if (activo) R.color.estado_cobrado else R.color.estado_pendiente))
        }
        vista.findViewById<View>(R.id.punto_estado_pin).backgroundTintList =
            android.content.res.ColorStateList.valueOf(
                getColor(if (activo) R.color.estado_cobrado else R.color.estado_pendiente)
            )
        vista.findViewById<Button>(R.id.btn_pin_activar).apply {
            visibility = if (activo) View.GONE else View.VISIBLE
            setOnClickListener { mostrarDialogoPin() }
        }
        vista.findViewById<Button>(R.id.btn_pin_cambiar).apply {
            visibility = if (activo) View.VISIBLE else View.GONE
            setOnClickListener { mostrarDialogoPin() }
        }
        vista.findViewById<Button>(R.id.btn_pin_recuperar).setOnClickListener {
            mostrarRecuperacionPin()
        }
        vista.findViewById<Button>(R.id.btn_pin_desactivar).apply {
            visibility = if (activo) View.VISIBLE else View.GONE
            setOnClickListener { confirmarDesactivarPin() }
        }
        vista.findViewById<TextView>(R.id.txt_estado_biometria).apply {
            text = getString(
                if (biometriaDisponible() && preferenciasSeguridad().getBoolean("biometria", false))
                    R.string.biometria_activa
                else R.string.biometria_no_disponible
            )
            setTextColor(
                getColor(
                    if (biometriaDisponible() && preferenciasSeguridad().getBoolean("biometria", false))
                        R.color.estado_cobrado else R.color.secundario
                )
            )
        }
        AlertDialog.Builder(this)
            .setView(vista)
            .setNegativeButton(R.string.volver, null)
            .show()
    }

    private fun confirmarDesactivarPin() {
        AlertDialog.Builder(this)
            .setTitle(R.string.desactivar_pin)
            .setMessage(R.string.confirmar_desactivar_pin)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.desactivar) { _, _ ->
                preferenciasSeguridad().edit()
                    .remove("pin_hash")
                    .remove("pin_sal")
                    .remove("biometria")
                    .remove("pregunta")
                    .remove("respuesta_hash")
                    .remove("respuesta_sal")
                    .apply()
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                avisar(getString(R.string.pin_desactivado))
            }
            .show()
    }

    private fun mostrarDialogoPin() {
        val vista = layoutInflater.inflate(R.layout.dialog_pin, null)
        val campo = vista.findViewById<EditText>(R.id.campo_pin)
        val pregunta = vista.findViewById<Spinner>(R.id.pregunta_seguridad)
        val respuesta = vista.findViewById<EditText>(R.id.respuesta_seguridad)
        val biometria = vista.findViewById<CheckBox>(R.id.usar_biometria)
        configurarVerPin(vista, campo)
        vista.findViewById<View>(R.id.btn_olvide_pin).visibility = View.GONE
        pregunta.adapter = adaptadorSimple(preguntasSeguridad)
        val guardada = preferenciasSeguridad().getString("pregunta", null)
        pregunta.setSelection(preguntasSeguridad.indexOf(guardada).coerceAtLeast(0))
        biometria.visibility = if (biometriaDisponible()) View.VISIBLE else View.GONE
        biometria.isChecked = preferenciasSeguridad().getBoolean("biometria", false)

        val dialogo = AlertDialog.Builder(this)
            .setTitle(
                if (pinConfigurado()) R.string.cambiar_pin else R.string.activar_pin
            )
            .setView(vista)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.guardar, null)
            .show()

        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pin = campo.text?.toString().orEmpty()
            val textoRespuesta = respuesta.text?.toString().orEmpty().trim()
            when {
                pin.length !in 4..8 -> {
                    campo.error = getString(R.string.error_pin_longitud)
                    return@setOnClickListener
                }
                textoRespuesta.isEmpty() -> {
                    respuesta.error = getString(R.string.error_requerido)
                    return@setOnClickListener
                }
            }
            val sal = nuevoSalt()
            val salRespuesta = nuevoSalt()
            preferenciasSeguridad().edit()
                .putString("pin_hash", hashPin(pin, sal))
                .putString("pin_sal", sal)
                .putString("pregunta", pregunta.selectedItem.toString())
                .putString("respuesta_hash", hashPin(textoRespuesta.lowercase(Locale.ROOT), salRespuesta))
                .putString("respuesta_sal", salRespuesta)
                .putBoolean("biometria", biometria.isChecked && biometriaDisponible())
                .apply()
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialogo.dismiss()
            avisar(getString(R.string.pin_actualizado))
            if (!desbloqueado) mostrarDesbloqueo()
        }
    }

    private fun configurarVerPin(vista: View, campo: EditText) {
        val boton = vista.findViewById<ImageButton>(R.id.btn_ver_pin) ?: return
        var visible = false
        boton.setOnClickListener {
            visible = !visible
            campo.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                if (visible) 0 else android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            campo.setSelection(campo.text?.length ?: 0)
        }
    }

    private fun mostrarDesbloqueo() {
        val vista = layoutInflater.inflate(R.layout.dialog_pin, null)
        vista.findViewById<View>(R.id.etiqueta_pregunta).visibility = View.GONE
        vista.findViewById<View>(R.id.pregunta_seguridad).visibility = View.GONE
        vista.findViewById<View>(R.id.respuesta_seguridad).visibility = View.GONE
        vista.findViewById<View>(R.id.usar_biometria).visibility = View.GONE
        val campo = vista.findViewById<EditText>(R.id.campo_pin)
        configurarVerPin(vista, campo)
        val olvide = vista.findViewById<Button>(R.id.btn_olvide_pin)
        olvide.visibility = View.VISIBLE
        olvide.setOnClickListener {
            dialogoDesbloqueo?.dismiss()
            mostrarRecuperacionPin()
        }
        val usarBiometria = preferenciasSeguridad().getBoolean("biometria", false) &&
            biometriaDisponible()
        val constructor = AlertDialog.Builder(this)
            .setTitle(R.string.desbloquear)
            .setView(vista)
            .setCancelable(false)
            .setPositiveButton(R.string.entrar, null)
        if (usarBiometria) {
            constructor.setNeutralButton(R.string.biometria) { _, _ ->
                autenticarBiometria {
                    dialogoDesbloqueo?.dismiss()
                    desbloquear()
                }
            }
        }
        val dialogo = constructor.show()
        dialogoDesbloqueo = dialogo
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pin = campo.text?.toString().orEmpty()
            val sal = preferenciasSeguridad().getString("pin_sal", "").orEmpty()
            if (hashPin(pin, sal) == preferenciasSeguridad().getString("pin_hash", null)) {
                dialogo.dismiss()
                desbloquear()
            } else {
                campo.error = getString(R.string.error_pin_incorrecto)
            }
        }
    }

    private fun mostrarRecuperacionPin() {
        val preguntaGuardada = preferenciasSeguridad().getString("pregunta", null)
        if (preguntaGuardada == null) {
            avisar(getString(R.string.sin_pregunta_seguridad))
            mostrarDesbloqueo()
            return
        }
        val vista = layoutInflater.inflate(R.layout.dialog_recuperacion, null)
        vista.findViewById<TextView>(R.id.pregunta_recuperacion).text = preguntaGuardada
        val respuesta = vista.findViewById<EditText>(R.id.respuesta_recuperacion)
        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.recuperar_pin)
            .setView(vista)
            .setCancelable(false)
            .setNegativeButton(R.string.volver) { _, _ -> mostrarDesbloqueo() }
            .setPositiveButton(R.string.verificar, null)
            .show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val texto = respuesta.text?.toString().orEmpty()
            if (texto.isBlank()) {
                respuesta.error = getString(R.string.error_requerido)
                return@setOnClickListener
            }
            if (respuestaCorrecta(texto)) {
                dialogo.dismiss()
                mostrarDialogoPin()
            } else {
                respuesta.error = getString(R.string.error_respuesta_incorrecta)
            }
        }
    }

    private fun desbloquear() {
        desbloqueado = true
        dialogoDesbloqueo = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        mostrarPantalla(pantalla)
        mostrarBienvenida()
    }

    @SuppressLint("NewApi")
    private fun biometriaDisponible(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val manejador = getSystemService(BiometricManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manejador.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            manejador.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        }
    }

    @SuppressLint("NewApi")
    private fun autenticarBiometria(alExito: () -> Unit) {
        val prompt = BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.app_name))
            .setSubtitle(getString(R.string.confirma_tu_identidad))
            .setNegativeButton(
                getString(R.string.usar_pin),
                executorBiometria
            ) { _: DialogInterface, _: Int -> }
            .build()
        prompt.authenticate(
            CancellationSignal(),
            executorBiometria,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    resultado: BiometricPrompt.AuthenticationResult
                ) {
                    runOnUiThread {
                        if (isDestroyed || isFinishing) return@runOnUiThread
                        alExito()
                    }
                }
            }
        )
    }

    private fun configurarCampoFecha(campo: EditText) {
        campo.setOnClickListener {
            val partes = formatoFecha.runCatching { parse(campo.text?.toString().orEmpty()) }
                .getOrNull()
            val calendario = Calendar.getInstance()
            if (partes != null) calendario.time = partes
            DatePickerDialog(
                this,
                { _, anio, mes, dia ->
                    campo.setText(
                        String.format(Locale.getDefault(), "%04d-%02d-%02d", anio, mes + 1, dia)
                    )
                },
                calendario.get(Calendar.YEAR),
                calendario.get(Calendar.MONTH),
                calendario.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
    }

    private fun mostrarDialogoFiltros(alAplicar: () -> Unit) {
        val vista = layoutInflater.inflate(R.layout.dialog_filtros, null)
        val estado = vista.findViewById<Spinner>(R.id.filtro_estado)
        val tipo = vista.findViewById<Spinner>(R.id.filtro_tipo)
        val desde = vista.findViewById<EditText>(R.id.filtro_desde)
        val hasta = vista.findViewById<EditText>(R.id.filtro_hasta)
        val orden = vista.findViewById<Spinner>(R.id.filtro_orden)
        val empresaFiltro = vista.findViewById<Spinner>(R.id.filtro_empresa)

        estado.adapter = adaptadorSimple(estadosFiltro)
        tipo.adapter = adaptadorSimple(tiposFiltro)
        orden.adapter = adaptadorSimple(ordenesFiltro)
        val empresas = listOf(getString(R.string.filtro_todos)) + base.empresas().distinct()
        empresaFiltro.adapter = adaptadorSimple(empresas.toTypedArray())
        empresaFiltro.setSelection(empresas.indexOf(filtros.empresa).coerceAtLeast(0))
        estado.setSelection(estadosFiltro.indexOf(filtros.estado).coerceAtLeast(0))
        tipo.setSelection(tiposFiltro.indexOf(filtros.tipo).coerceAtLeast(0))
        orden.setSelection(ordenesFiltro.indexOf(filtros.orden).coerceAtLeast(0))
        desde.setText(filtros.desde)
        hasta.setText(filtros.hasta)
        configurarCampoFecha(desde)
        configurarCampoFecha(hasta)

        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.filtros)
            .setView(vista)
            .setNegativeButton(R.string.cancelar, null)
            .setNeutralButton(R.string.limpiar, null)
            .setPositiveButton(R.string.aplicar, null)
            .show()

        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val textoDesde = desde.text?.toString().orEmpty().trim()
            val textoHasta = hasta.text?.toString().orEmpty().trim()
            when {
                textoDesde.isNotBlank() && validarFecha(textoDesde) == null -> {
                    desde.error = getString(R.string.error_formato_fecha)
                    return@setOnClickListener
                }
                textoHasta.isNotBlank() && validarFecha(textoHasta) == null -> {
                    hasta.error = getString(R.string.error_formato_fecha)
                    return@setOnClickListener
                }
                textoDesde.isNotBlank() && textoHasta.isNotBlank() && textoDesde > textoHasta -> {
                    hasta.error = getString(R.string.error_fecha_hasta)
                    return@setOnClickListener
                }
            }
            val empresaSeleccionada = empresaFiltro.selectedItem?.toString().orEmpty()
            filtros = Filtros(
                estado = estado.selectedItem.toString(),
                tipo = tipo.selectedItem.toString(),
                desde = textoDesde,
                hasta = textoHasta,
                orden = orden.selectedItem.toString(),
                periodo = "todos",
                empresa = if (empresaSeleccionada == getString(R.string.filtro_todos)) {
                    ""
                } else {
                    empresaSeleccionada
                }
            )
            dialogo.dismiss()
            alAplicar()
        }
        dialogo.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            filtros = Filtros()
            dialogo.dismiss()
            alAplicar()
        }
    }

    private fun <T> adaptadorSimple(elementos: Array<T>): ArrayAdapter<T> {
        val adaptador = ArrayAdapter(this, android.R.layout.simple_spinner_item, elementos)
        adaptador.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return adaptador
    }

    private fun cantidadFiltrosActivos(): Int = listOf(
        filtros.estado != "Todos",
        filtros.tipo != "Todos",
        filtros.desde.isNotBlank(),
        filtros.hasta.isNotBlank(),
        filtros.orden != "Fecha reciente",
        filtros.periodo != "todos",
        filtros.empresa.isNotBlank()
    ).count { it }

    private fun aplicarFiltros(datos: List<Ingreso>, criterios: Filtros): List<Ingreso> {
        var resultado = datos
        if (criterios.estado == "Pagados") resultado = resultado.filter { it.estaPagado() }
        if (criterios.estado == "Pendientes") resultado = resultado.filter { !it.estaPagado() }
        if (criterios.tipo != "Todos") resultado = resultado.filter { it.tipo == criterios.tipo }
        if (criterios.desde.isNotBlank()) resultado = resultado.filter { it.fecha >= criterios.desde }
        if (criterios.hasta.isNotBlank()) resultado = resultado.filter { it.fecha <= criterios.hasta }
        if (criterios.empresa.isNotBlank()) {
            resultado = resultado.filter { it.empresa == criterios.empresa }
        }
        if (criterios.periodo == "mes") {
            val mes = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
            resultado = resultado.filter { it.fecha.startsWith(mes) }
        }
        return when (criterios.orden) {
            "Fecha antigua" -> resultado.sortedBy { it.fecha }
            "Monto mayor" -> resultado.sortedByDescending { it.monto }
            "Monto menor" -> resultado.sortedBy { it.monto }
            "Saldo mayor" -> resultado.sortedByDescending { it.pendiente() }
            else -> resultado.sortedWith(compareByDescending<Ingreso> { it.fecha }.thenByDescending { it.id })
        }
    }

    private fun elegirHoraRecordatorio() {
        val actual = Recordatorios.hora(this)
        TimePickerDialog(
            this,
            { _, hora, _ ->
                Recordatorios.fijarHora(this, hora)
                avisar(getString(R.string.recordatorios_hora, Recordatorios.resumen(this)))
            },
            actual,
            0,
            true
        ).show()
    }

    private fun alternarRecordatorios() {
        if (Recordatorios.activos(this)) {
            Recordatorios.activar(this, false)
            avisar(getString(R.string.recordatorios_desactivados))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            activarRecordatoriosTrasPermiso = true
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                CODIGO_NOTIFICACION
            )
            return
        }
        activarRecordatorios()
    }

    private fun activarRecordatorios() {
        Recordatorios.activar(this, true)
        avisar(getString(R.string.recordatorios_activados))
    }

    private fun generarReporte() {
        val mes = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        val datos = base.todos().filter { it.fecha.startsWith(mes) }
        val cobrado = datos.sumOf { it.abonado }
        val pendiente = datos.sumOf { it.pendiente() }
        val filas = datos.joinToString("") { ingreso ->
            """
            <tr>
                <td>${escaparHtml(ingreso.fecha)}</td>
                <td>${escaparHtml(ingreso.nombre)}</td>
                <td>${escaparHtml(ingreso.empresa)}</td>
                <td>${escaparHtml(ingreso.tipo)}</td>
                <td style="text-align:right">${formatoNumero.format(ingreso.monto)}</td>
                <td style="text-align:right">${formatoNumero.format(ingreso.abonado)}</td>
                <td style="text-align:right">${formatoNumero.format(ingreso.pendiente())}</td>
            </tr>
            """.trimIndent()
        }
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <style>
                    body { font-family: Arial, sans-serif; color: #1D1B20; margin: 24px; }
                    h1 { color: #8B0002; font-size: 22px; margin-bottom: 4px; }
                    h2 { font-size: 15px; margin-top: 20px; }
                    p { color: #625F66; font-size: 12px; }
                    table { border-collapse: collapse; width: 100%; font-size: 11px; margin-top: 12px; }
                    th { background: #8B0002; color: #FFFFFF; text-align: left; padding: 8px; }
                    td { border-bottom: 1px solid #E7E0E8; padding: 7px 8px; }
                    .totales { font-weight: bold; color: #8B0002; }
                </style>
            </head>
            <body>
                <h1>${getString(R.string.app_name)}</h1>
                <p>${getString(R.string.reporte_encabezado, mes, formatoFecha.format(Date()))}</p>
                <h2 class="totales">${getString(R.string.reporte_totales, formatoNumero.format(cobrado), formatoNumero.format(pendiente), datos.size)}</h2>
                <table>
                    <thead>
                        <tr>
                            <th>Fecha</th><th>Nombre</th><th>Empresa</th><th>Tipo</th>
                            <th style="text-align:right">Monto</th>
                            <th style="text-align:right">Abonado</th>
                            <th style="text-align:right">Pendiente</th>
                        </tr>
                    </thead>
                    <tbody>$filas</tbody>
                </table>
            </body>
            </html>
        """.trimIndent()
        val vista = webViewReporte ?: WebView(applicationContext).also { webViewReporte = it }
        vista.webViewClient = object : WebViewClient() {
            override fun onPageFinished(vistaWeb: WebView?, url: String?) {
                val adaptador = vista.createPrintDocumentAdapter(
                    getString(R.string.reporte_documento, mes)
                )
                val impresion = getSystemService(PrintManager::class.java)
                impresion.print(
                    "IngresosFunerarios-$mes",
                    adaptador,
                    PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
                )
            }
        }
        vista.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    private fun escaparHtml(texto: String): String = texto
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun avisar(texto: String) {
        runOnUiThread { Toast.makeText(this, texto, Toast.LENGTH_SHORT).show() }
    }

    /**
     * Tarea de arranque: lee la base, escribe los respaldos internos y publica las
     * copias de Descargas. Va fuera del hilo principal porque hacía E/S pesada al
     * abrir la app.
     */
    private fun inicializarRespaldo() {
        if (isDestroyed || isFinishing) return
        consultaExecutor.execute {
            try {
                limpiarRespaldosPendientes()
                respaldarAutomatico()
                // la copia anterior solo se crea si no existe: guarda el estado previo a la
                // última edición y debe sobrevivir al reinicio de la app
                if (!File(filesDir, Respaldos.ANTERIOR).exists()) {
                    copiarRespaldoSiExiste(Respaldos.ARCHIVO, Respaldos.ANTERIOR)
                }
                val facturas = File(filesDir, Respaldos.FACTURAS)
                if (!File(filesDir, Respaldos.FACTURAS_ANTERIOR).exists() && facturas.exists()) {
                    copiarRespaldoSiExiste(Respaldos.FACTURAS, Respaldos.FACTURAS_ANTERIOR)
                }
                if (!facturas.exists() ||
                    !facturas.readText(Charsets.UTF_8).lineSequence().firstOrNull()
                        .orEmpty().contains("archivo")
                ) {
                    respaldarAutomatico()
                }
                migrarFacturasLegacy()
                exportarRespaldoExterno()
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "inicializarRespaldo")
            }
        }
    }

    private fun respaldarAhora() {
        if (isDestroyed || isFinishing) return
        consultaExecutor.execute {
            try {
                val datos = base.todos()
                if (datos.isEmpty()) {
                    runOnUiThread { avisar(getString(R.string.sin_datos_para_copiar)) }
                    return@execute
                }
                respaldarAutomatico()
                val csvOk = exportarArchivoExternoSync(Respaldos.ARCHIVO, Respaldos.EXTERNO_CSV)
                val zipOk = exportarZipCompletoSync(Respaldos.EXTERNO_ZIP)
                val publicado = csvOk && zipOk
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    avisar(
                        getString(
                            if (publicado) {
                                R.string.respaldo_realizado
                            } else {
                                R.string.no_se_pudo_actualizar_respaldo
                            },
                            datos.size
                        )
                    )
                }
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "respaldarAhora")
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    avisar(getString(R.string.no_se_pudo_actualizar_respaldo))
                }
            }
        }
    }

    private fun exportarArchivoExternoSync(archivo: String, nombre: String): Boolean {
        return try {
            val origen = File(filesDir, archivo)
            if (!origen.exists()) return false
            val contenido = origen.readText(Charsets.UTF_8)
            val registros = contenido.lineSequence().count { it.isNotBlank() } - 1
            if (registros <= 0) return false
            publicarArchivo(origen, nombre, mimeDeNombre(nombre))
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "exportarArchivoExternoSync")
            false
        }
    }

    private fun exportarZipCompletoSync(copiaEstable: String): Boolean {
        if (exportandoZip) return false
        exportandoZip = true
        var temporal: File? = null
        try {
            val datos = base.todos()
            if (datos.isEmpty()) return false
            temporal = construirZipCompleto()
            if (temporal == null) return false
            return publicarArchivo(temporal, copiaEstable, "application/zip")
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "exportarZipCompletoSync")
            return false
        } finally {
            temporal?.delete()
            exportandoZip = false
        }
    }

    private fun versionActual(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    } catch (_: Exception) {
        getString(R.string.respaldo_version_desconocida)
    }

    /**
     * Guarda la copia anterior antes de mutar la base. Si el copiado falla (disco lleno,
     * permisos) no se interrumpe la edición: se registra el fallo y se sigue.
     */
    private fun prepararRespaldo() {
        copiarRespaldoSiExiste(Respaldos.ARCHIVO, Respaldos.ANTERIOR)
        copiarRespaldoSiExiste(Respaldos.META, Respaldos.META_ANTERIOR)
        copiarRespaldoSiExiste(Respaldos.FACTURAS, Respaldos.FACTURAS_ANTERIOR)
        respaldarAutomatico()
    }

    private fun copiarRespaldoSiExiste(origen: String, destino: String) {
        val archivo = File(filesDir, origen)
        if (!archivo.exists()) return
        try {
            archivo.copyTo(File(filesDir, destino), overwrite = true)
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "copiarRespaldo $origen")
        }
    }

    private fun respaldarAutomatico() {
        try {
            val datos = base.todos()
            val facturas = base.facturas()
            File(filesDir, Respaldos.ARCHIVO).writeText(construirCsv(datos), Charsets.UTF_8)
            File(filesDir, Respaldos.FACTURAS).writeText(
                DatosIO.construirCsvFacturas(facturas),
                Charsets.UTF_8
            )
            val meta = JSONObject().apply {
                put("version", 1)
                put("app_version", versionActual())
                put("registros", datos.size)
                put("fecha", System.currentTimeMillis())
            }
            File(filesDir, Respaldos.META).writeText(meta.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "respaldarAutomatico")
            avisar(getString(R.string.no_se_pudo_actualizar_respaldo))
        }
    }

    private fun exportarRespaldoExterno() {
        exportarArchivoExterno(Respaldos.ARCHIVO, Respaldos.EXTERNO_CSV)
        exportarZipCompleto(Respaldos.EXTERNO_ZIP)
    }

    private fun exportarZipCompleto(copiaEstable: String) {
        if (exportandoZip) return
        exportandoZip = true
        consultaExecutor.execute {
            var temporal: File? = null
            try {
                val datos = base.todos()
                if (datos.isEmpty()) return@execute
                temporal = construirZipCompleto()
                if (temporal == null) return@execute
                publicarArchivo(temporal, copiaEstable, "application/zip")
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "exportarZipCompleto")
            } finally {
                temporal?.delete()
                exportandoZip = false
            }
        }
    }

    private fun construirZipCompleto(): File? {
        val csvServicios = File(filesDir, Respaldos.ARCHIVO)
        if (!csvServicios.isFile) return null
        val csvFacturas = File(filesDir, Respaldos.FACTURAS)
        val meta = File(filesDir, Respaldos.META)
        val temporal = File(cacheDir, "respaldo_completo.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(temporal))).use { zip ->
            fun agregar(ruta: String, archivo: File) {
                if (!archivo.isFile) return
                zip.putNextEntry(ZipEntry(ruta))
                archivo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            agregar("servicios.csv", csvServicios)
            agregar("facturas.csv", csvFacturas)
            agregar("meta.json", meta)
            base.facturas().forEach { factura ->
                val archivo = archivoInterno(factura) ?: return@forEach
                if (archivo.isFile) agregar("facturas/${archivo.name}", archivo)
            }
        }
        return temporal
    }

    /** Copia instantánea con fecha y hora: solo se crea cuando el usuario la pide. */
    private fun guardarInstantaneaManual() {
        if (exportandoInstantanea) return
        exportandoInstantanea = true
        respaldarAutomatico()
        consultaExecutor.execute {
            var temporal: File? = null
            try {
                val datos = base.todos()
                if (datos.isEmpty()) {
                    runOnUiThread { avisar(getString(R.string.sin_datos_para_copiar)) }
                    return@execute
                }
                val marca = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                var guardada = false
                val csv = File(filesDir, Respaldos.ARCHIVO)
                if (csv.isFile) {
                    guardada = publicarArchivo(csv, "FunePro-respaldo-$marca.csv", "text/csv")
                }
                temporal = construirZipCompleto()
                if (temporal != null) {
                    guardada = publicarArchivo(
                        temporal,
                        "FunePro-completo-$marca.zip",
                        "application/zip"
                    ) || guardada
                }
                runOnUiThread {
                    avisar(
                        getString(
                            if (guardada) R.string.instantanea_guardada
                            else R.string.instantanea_fallida
                        )
                    )
                }
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "guardarInstantaneaManual")
                runOnUiThread { avisar(getString(R.string.instantanea_fallida)) }
            } finally {
                temporal?.delete()
                exportandoInstantanea = false
            }
        }
    }

    private fun escribirEnMediaStore(
        destino: Uri,
        insertado: Boolean,
        escribir: (OutputStream) -> Unit
    ) {
        try {
            val salida = contentResolver.openOutputStream(destino, "wt")
                ?: throw IOException("No se pudo abrir el archivo en MediaStore")
            salida.use { escribir(it) }
            if (insertado) {
                contentResolver.update(
                    destino,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null
                )
            }
        } catch (e: Exception) {
            if (insertado) {
                try {
                    contentResolver.delete(destino, null, null)
                } catch (_: Exception) {
                    // la fila pendiente queda huérfana; se limpia al siguiente arranque
                }
            }
            throw e
        }
    }

    private fun limpiarRespaldosPendientes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val coleccion = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val limite = System.currentTimeMillis() / 1000L - 3600L
            val ids = mutableListOf<Long>()
            contentResolver.query(
                coleccion,
                arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Files.FileColumns.DATE_MODIFIED
                ),
                "${MediaStore.Downloads.IS_PENDING} = 1 AND (" +
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? OR " +
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?)",
                arrayOf("FunePro-%", ".pending-%"),
                null
            )?.use { cursor ->
                val columnaId = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val columnaFecha =
                    cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    val fecha = cursor.getLong(columnaFecha)
                    if (fecha <= 0L || fecha <= limite) {
                        ids.add(cursor.getLong(columnaId))
                    }
                }
            }
            ids.forEach { id ->
                contentResolver.delete(ContentUris.withAppendedId(coleccion, id), null, null)
            }
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "limpiarRespaldosPendientes")
        }
    }

    private fun buscarEnDescargas(coleccion: Uri, nombre: String): Pair<Uri, Boolean>? {
        return contentResolver.query(
            coleccion,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.IS_PENDING),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(nombre),
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID))
            val pendiente = cursor.getInt(
                cursor.getColumnIndexOrThrow(MediaStore.Downloads.IS_PENDING)
            ) == 1
            ContentUris.withAppendedId(coleccion, id) to pendiente
        }
    }

    /** Uri donde escribir: la fila existente con ese nombre o una nueva pendiente. */
    private fun destinoEnDescargas(
        coleccion: Uri,
        nombre: String,
        mimeType: String
    ): Pair<Uri, Boolean>? {
        var encontrado = buscarEnDescargas(coleccion, nombre)
        if (encontrado == null) {
            // variantes que MIUI dejó ("archivo (1).csv"), nunca otras extensiones
            val extension = nombre.substringAfterLast('.', "")
            val baseNombre = nombre.substringBeforeLast('.', "")
            encontrado = contentResolver.query(
                coleccion,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.IS_PENDING),
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                arrayOf("$baseNombre%.$extension"),
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID))
                val pendiente = cursor.getInt(
                    cursor.getColumnIndexOrThrow(MediaStore.Downloads.IS_PENDING)
                ) == 1
                ContentUris.withAppendedId(coleccion, id) to pendiente
            }
        }
        val destino = encontrado?.first ?: contentResolver.insert(
            coleccion,
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nombre)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        ) ?: return null
        return destino to (encontrado?.second ?: true)
    }

    /**
     * Publica un archivo en Descargas. Si ya existe con ese nombre se reescribe encima;
     * nunca se crea un archivo nuevo por cada copia.
     */
    private fun publicarArchivo(origen: File, nombre: String, mimeType: String): Boolean {
        return try {
            // el origen se lee completo antes de abrir el destino: si la lectura falla,
            // la copia anterior de Descargas no queda truncada
            publicarBytes(nombre, origen.readBytes(), mimeType)
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "publicarArchivo $nombre")
            false
        }
    }

    /** Igual que [publicarArchivo] pero con el contenido ya en memoria. */
    private fun publicarBytes(nombre: String, bytes: ByteArray, mimeType: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val destino = destinoEnDescargas(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    nombre,
                    mimeType
                ) ?: return false
                escribirEnMediaStore(destino.first, destino.second) { salida ->
                    salida.write(bytes)
                }
            } else {
                val directorio = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                directorio.mkdirs()
                val destino = File(directorio, nombre)
                destino.writeBytes(bytes)
                MediaScannerConnection.scanFile(
                    this,
                    arrayOf(destino.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
            true
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "publicarBytes $nombre")
            false
        }
    }

    private fun mimeDeNombre(nombre: String): String =
        if (nombre.endsWith(".csv", true)) "text/csv" else "application/zip"

    /** Publica la copia de nombre fijo: se reescribe encima, nunca crea un archivo nuevo. */
    private fun exportarArchivoExterno(archivo: String, nombre: String) {
        try {
            val origen = File(filesDir, archivo)
            if (!origen.exists()) return
            val contenido = origen.readText(Charsets.UTF_8)
            val registros = contenido.lineSequence().count { it.isNotBlank() } - 1
            if (registros <= 0) return
            publicarArchivo(origen, nombre, mimeDeNombre(nombre))
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "exportarArchivoExterno")
        }
    }

    private fun construirCsv(datos: List<Ingreso>): String {
        val lineas = mutableListOf(
            "id,nombre,empresa,tipo,fecha,monto,abonado,notas,hora_min,telefono,preservacion,tanatologo,pickup,destino,reconstruccion,protesis,costo,fotos"
        )
        datos.forEach { ingreso ->
            lineas.add(
                listOf(
                    ingreso.id.toString(),
                    ingreso.nombre,
                    ingreso.empresa,
                    ingreso.tipo,
                    ingreso.fecha,
                    ingreso.monto.toString(),
                    ingreso.abonado.toString(),
                    ingreso.notas,
                    ingreso.horaMin.toString(),
                    ingreso.telefono,
                    ingreso.preservacion,
                    ingreso.tanatologo,
                    ingreso.pickup,
                    ingreso.destino,
                    if (ingreso.reconstruccion) "1" else "0",
                    if (ingreso.protesis) "1" else "0",
                    ingreso.costo.toString(),
                    ingreso.fotos
                ).joinToString(",") { citarCsv(it) }
            )
        }
        return "\uFEFF" + lineas.joinToString("\n")
    }

    private fun citarCsv(valor: String): String = "\"${valor.replace("\"", "\"\"")}\""

    private fun booleanoCsv(valor: String): Boolean = DatosIO.booleanoCsv(valor)

    private fun cabeceraCsvValida(texto: String): Boolean = DatosIO.cabeceraCsvValida(texto)

    /** Exporta el CSV sobre la copia de nombre fijo: se reescribe, no crea un archivo nuevo. */
    private fun exportarCsv() {
        try {
            val datos = base.todos()
            if (datos.isEmpty()) {
                avisar(getString(R.string.sin_datos_para_copiar))
                return
            }
            val contenido = construirCsv(datos)
            if (!cabeceraCsvValida(contenido)) {
                RegistroErrores.registrar(
                    this,
                    IllegalStateException("CSV generado sin cabecera válida"),
                    "exportarCsv"
                )
                avisar(getString(R.string.formato_no_valido))
                return
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                exportarTrasPermiso = true
                requestPermissions(
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    CODIGO_PERMISO
                )
                return
            }
            val publicado = publicarBytes(
                Respaldos.EXTERNO_CSV,
                contenido.toByteArray(Charsets.UTF_8),
                "text/csv"
            )
            avisar(
                getString(
                    if (publicado) R.string.csv_exportado
                    else R.string.no_se_pudo_escribir_archivo
                )
            )
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "exportarCsv")
            avisar(getString(R.string.error_exportar))
        }
    }

    private fun importarCsv() {
        val intencion = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "text/csv",
                    "text/comma-separated-values",
                    "text/plain",
                    "application/csv",
                    "application/vnd.ms-excel",
                    "application/json"
                )
            )
            putExtra(
                "android.provider.extra.INITIAL_URI",
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download"
                )
            )
        }
        startActivityForResult(intencion, CODIGO_IMPORTAR)
    }

    private fun importarZip() {
        val intencion = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/octet-stream"
                )
            )
            putExtra(
                "android.provider.extra.INITIAL_URI",
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download"
                )
            )
        }
        try {
            startActivityForResult(intencion, CODIGO_IMPORTAR_ZIP)
        } catch (_: Exception) {
            avisar(getString(R.string.error_importar))
        }
    }

    private fun importarZip(uri: Uri) {
        consultaExecutor.execute {
            val extraido = File(cacheDir, "zip_extraido")
            val temporal = File(cacheDir, "importar.zip")
            val resultado = try {
                extraido.deleteRecursively()
                copiarArchivoLimitado(uri, temporal, MAX_ZIP)
                val (servicios, facturas) = extraerZip(temporal, extraido)
                if (servicios.isEmpty()) null else RespaldoZip(servicios, facturas, extraido)
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "importarZip")
                null
            } finally {
                temporal.delete()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    extraido.deleteRecursively()
                    return@runOnUiThread
                }
                if (resultado == null) {
                    extraido.deleteRecursively()
                    avisar(getString(R.string.zip_invalido))
                } else {
                    confirmarImportacionZip(resultado)
                }
            }
        }
    }

    private fun restaurarDesdeCopiaExterna() {
        consultaExecutor.execute {
            val origen = Respaldos.abrirCopiaExterna(this, Respaldos.EXTERNO_ZIP, MAX_ZIP)
            if (origen == null) {
                runOnUiThread { avisar(getString(R.string.copia_externa_inexistente)) }
                return@execute
            }
            val extraido = File(cacheDir, "zip_extraido")
            val resultado = try {
                extraido.deleteRecursively()
                val (servicios, facturas) = extraerZip(origen, extraido)
                if (servicios.isEmpty()) null else RespaldoZip(servicios, facturas, extraido)
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "restaurarDesdeCopiaExterna")
                null
            } finally {
                origen.delete()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    extraido.deleteRecursively()
                    return@runOnUiThread
                }
                if (resultado == null) {
                    extraido.deleteRecursively()
                    avisar(getString(R.string.zip_invalido))
                } else {
                    confirmarImportacionZip(resultado)
                }
            }
        }
    }

    private fun copiarArchivoLimitado(uri: Uri, destino: File, limite: Long) {
        val entrada = contentResolver.openInputStream(uri)
            ?: throw IOException("Sin entrada para el ZIP")
        entrada.use { flujo ->
            destino.outputStream().use { salida ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val leidos = flujo.read(buffer)
                    if (leidos < 0) break
                    total += leidos
                    if (total > limite) throw IOException("ZIP demasiado grande")
                    salida.write(buffer, 0, leidos)
                }
                if (total <= 0L) throw IOException("ZIP vacio")
            }
        }
    }

    private fun extraerZip(origen: File, destino: File): Pair<List<Ingreso>, List<Factura>> {
        var total = 0L
        var entradas = 0
        ZipInputStream(BufferedInputStream(FileInputStream(origen))).use { zip ->
            while (true) {
                val entrada = zip.nextEntry ?: break
                entradas++
                if (entradas > 2000) throw IOException("Demasiadas entradas")
                if (entrada.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val nombre = entrada.name.replace('\\', '/')
                if (nombre.startsWith("/") || nombre.split('/').any { it == ".." }) {
                    throw IOException("Ruta insegura")
                }
                val esFactura = nombre.startsWith("facturas/") &&
                    !nombre.removePrefix("facturas/").contains('/')
                if (nombre != "servicios.csv" && nombre != "facturas.csv" &&
                    nombre != "meta.json" && !esFactura
                ) {
                    throw IOException("Entrada no esperada")
                }
                val archivo = File(destino, nombre)
                archivo.parentFile?.mkdirs()
                archivo.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val leidos = zip.read(buffer)
                        if (leidos < 0) break
                        total += leidos
                        if (total > MAX_ZIP) throw IOException("ZIP demasiado grande")
                        salida.write(buffer, 0, leidos)
                    }
                }
                zip.closeEntry()
            }
        }
        val csvServicios = File(destino, "servicios.csv")
        if (!csvServicios.isFile) throw IOException("Sin servicios.csv")
        if (csvServicios.length() > MAX_IMPORT.toLong()) {
            throw IOException("servicios.csv supera el límite de 10 MB")
        }
        val textoServicios = csvServicios.readText(Charsets.UTF_8)
        if (!DatosIO.cabeceraCsvValida(textoServicios)) {
            throw IOException("Cabecera de servicios no valida")
        }
        val servicios = parsearCsv(textoServicios)
        if (servicios.isEmpty()) throw IOException("Servicios vacios")
        val csvFacturas = File(destino, "facturas.csv")
        val facturas = if (csvFacturas.isFile) {
            if (csvFacturas.length() > MAX_IMPORT.toLong()) {
                throw IOException("facturas.csv supera el límite de 10 MB")
            }
            val textoFacturas = csvFacturas.readText(Charsets.UTF_8)
            if (!DatosIO.cabeceraFacturasValida(textoFacturas)) {
                throw IOException("Cabecera de facturas no valida")
            }
            DatosIO.parsearCsvFacturas(textoFacturas)
        } else {
            emptyList()
        }
        return servicios to facturas
    }

    private fun confirmarImportacionZip(respaldo: RespaldoZip) {
        val faltantes = respaldo.facturas.count { factura ->
            factura.archivo.isNotBlank() &&
                !File(File(respaldo.extraido, "facturas"), factura.archivo).isFile
        }
        val mensaje = buildString {
            append(
                getString(
                    R.string.confirmar_reemplazo_zip,
                    respaldo.servicios.size,
                    respaldo.facturas.size
                )
            )
            if (faltantes > 0) {
                append("\n\n")
                append(getString(R.string.zip_facturas_faltantes, faltantes))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(
                getString(
                    R.string.confirmar_reemplazo,
                    getString(R.string.accion_importar_zip)
                )
            )
            .setMessage(mensaje)
            .setNegativeButton(R.string.cancelar) { _, _ ->
                respaldo.extraido.deleteRecursively()
            }
            .setPositiveButton(R.string.reemplazar) { _, _ ->
                aplicarRespaldoZip(respaldo)
            }
            .setOnCancelListener { respaldo.extraido.deleteRecursively() }
            .show()
    }

    private fun aplicarRespaldoZip(respaldo: RespaldoZip) {
        if (isDestroyed || isFinishing) return
        consultaExecutor.execute {
            val destinoDir = directorioFacturas()
            val origenDir = File(respaldo.extraido, "facturas")
            val stagingDir = File(cacheDir, "staging_facturas_${System.currentTimeMillis()}")
            stagingDir.mkdirs()
            try {
                val facturasConArchivo = mutableListOf<Pair<Factura, File>>()
                respaldo.facturas.forEach { factura ->
                    if (factura.archivo.isBlank() ||
                        !FacturasProvider.nombreArchivoSeguro(factura.archivo)
                    ) return@forEach
                    val origen = File(origenDir, factura.archivo)
                    if (origen.isFile) {
                        val staging = File(stagingDir, factura.archivo)
                        origen.copyTo(staging, overwrite = true)
                        facturasConArchivo.add(factura to staging)
                    }
                }
                val serviciosConId = respaldo.servicios.mapIndexed { indice, ingreso ->
                    ingreso.copy(id = indice + 1L)
                }
                prepararRespaldo()
                base.reemplazarTodoYFacturas(serviciosConId, respaldo.facturas)
                facturasConArchivo.forEach { (factura, staging) ->
                    val destino = File(destinoDir, factura.archivo)
                    staging.copyTo(destino, overwrite = true)
                }
                limpiarFacturasHuerfanas(respaldo.facturas)
                respaldarAutomatico()
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    actualizarFacturas?.invoke()
                    mostrarPantalla(pantalla)
                    avisar(getString(R.string.respaldo_zip_importado))
                }
            } catch (e: Exception) {
                RegistroErrores.registrar(this, e, "aplicarRespaldoZip")
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    avisar(getString(R.string.error_importar))
                }
            } finally {
                stagingDir.deleteRecursively()
                respaldo.extraido.deleteRecursively()
            }
        }
    }

    private fun limpiarFacturasHuerfanas(facturas: List<Factura>) {
        val referenciados = facturas
            .mapNotNull { it.archivo.takeIf { nombre -> nombre.isNotBlank() } }
            .toSet()
        directorioFacturas().listFiles()?.forEach { archivo ->
            if (archivo.name !in referenciados) archivo.delete()
        }
    }

    private fun confirmarReemplazoFacturas(facturas: List<Factura>) {
        AlertDialog.Builder(this)
            .setTitle(
                getString(
                    R.string.confirmar_reemplazo,
                    getString(R.string.accion_importar_facturas)
                )
            )
            .setMessage(getString(R.string.confirmar_reemplazo_facturas, facturas.size))
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.reemplazar) { _, _ ->
                if (isDestroyed || isFinishing) return@setPositiveButton
                consultaExecutor.execute {
                    try {
                        prepararRespaldo()
                        val actuales = base.todos()
                        base.reemplazarTodoYFacturas(actuales, facturas)
                        respaldarAutomatico()
                        runOnUiThread {
                            if (isDestroyed || isFinishing) return@runOnUiThread
                            actualizarFacturas?.invoke()
                            avisar(getString(R.string.facturas_importadas))
                        }
                    } catch (e: Exception) {
                        RegistroErrores.registrar(this, e, "confirmarReemplazoFacturas")
                        runOnUiThread {
                            if (isDestroyed || isFinishing) return@runOnUiThread
                            avisar(getString(R.string.error_importar))
                        }
                    }
                }
            }
            .show()
    }

    private fun confirmarReemplazo(
        ingresos: List<Ingreso>,
        accion: String,
        detalle: String? = null,
        restaurarFacturas: Boolean = false
    ) {
        val preparados = ingresos.mapIndexed { indice, ingreso ->
            ingreso.copy(id = indice + 1L)
        }
        val etiqueta = if (preparados.size == 1) {
            getString(R.string.registro_singular)
        } else {
            getString(R.string.registro_plural)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.confirmar_reemplazo, accion))
            .setMessage(
                if (detalle.isNullOrBlank()) {
                    getString(R.string.confirmar_reemplazo_mensaje, preparados.size, etiqueta)
                } else {
                    "$detalle\n\n" + getString(
                        R.string.confirmar_reemplazo_mensaje,
                        preparados.size,
                        etiqueta
                    )
                }
            )
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.reemplazar) { _, _ ->
                if (isDestroyed || isFinishing) return@setPositiveButton
                consultaExecutor.execute {
                    try {
                        val facturasRespaldo = if (restaurarFacturas) {
                            val archivoFacturas = File(filesDir, Respaldos.FACTURAS_ANTERIOR)
                            if (archivoFacturas.exists()) {
                                val contenidoFacturas = archivoFacturas.readText(Charsets.UTF_8)
                                if (DatosIO.cabeceraFacturasValida(contenidoFacturas)) {
                                    DatosIO.parsearCsvFacturas(contenidoFacturas).filter { factura ->
                                        factura.archivo.isBlank() ||
                                            archivoInterno(factura)?.isFile == true
                                    }
                                } else {
                                    null
                                }
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        prepararRespaldo()
                        base.reemplazarTodoYFacturas(preparados, facturasRespaldo ?: emptyList())
                        respaldarAutomatico()
                        runOnUiThread {
                            if (isDestroyed || isFinishing) return@runOnUiThread
                            mostrarPantalla(pantalla)
                            avisar(getString(R.string.datos_reemplazados))
                        }
                    } catch (e: Exception) {
                        RegistroErrores.registrar(this, e, "confirmarReemplazo")
                        runOnUiThread {
                            if (isDestroyed || isFinishing) return@runOnUiThread
                            avisar(getString(R.string.error_importar))
                        }
                    }
                }
            }
            .show()
    }

    private fun restaurarRespaldo() {
        try {
            val archivo = File(filesDir, Respaldos.ANTERIOR)
            if (!archivo.exists()) {
                avisar(getString(R.string.no_hay_copia))
                return
            }
            val contenido = archivo.readText(Charsets.UTF_8)
            if (!cabeceraCsvValida(contenido)) {
                avisar(getString(R.string.formato_no_valido))
                return
            }
            val ingresos = parsearCsv(contenido)
            if (ingresos.isEmpty()) {
                avisar(getString(R.string.copia_vacia))
                return
            }
            val metaArchivo = File(filesDir, Respaldos.META_ANTERIOR)
            val detalle = if (metaArchivo.exists()) {
                try {
                    val meta = JSONObject(metaArchivo.readText(Charsets.UTF_8))
                    val fechaCopia = meta.optLong("fecha", 0L)
                    val textoFecha = if (fechaCopia > 0L) {
                        SimpleDateFormat(
                            "dd/MM/yyyy HH:mm",
                            Locale.getDefault()
                        ).format(Date(fechaCopia))
                    } else {
                        getString(R.string.fecha_inicial)
                    }
                    getString(
                        R.string.confirmar_restaurar_version,
                        textoFecha,
                        meta.optString(
                            "app_version",
                            getString(R.string.respaldo_version_desconocida)
                        ),
                        meta.optInt("registros", ingresos.size)
                    )
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            confirmarReemplazo(
                ingresos,
                getString(R.string.accion_restaurar_copia),
                detalle,
                restaurarFacturas = true
            )
        } catch (e: Exception) {
            RegistroErrores.registrar(this, e, "restaurarRespaldo")
            avisar(getString(R.string.error_importar))
        }
    }

    private fun registrosCsv(texto: String): List<String> = DatosIO.registrosCsv(texto)

    private fun parsearCsv(texto: String): List<Ingreso> = DatosIO.parsearCsv(texto)

    private fun dividirCsv(linea: String): List<String> = DatosIO.dividirCsv(linea)

    private fun parsearRespaldoJson(texto: String): List<Ingreso> {
        val resultado = DatosIO.parsearRespaldoJson(texto)
        if (resultado.isEmpty() && texto.isNotBlank()) {
            avisar(getString(R.string.respaldo_json_invalido))
        }
        return resultado
    }

    private fun textoJson(servicio: JSONObject, clave: String): String =
        servicio.optString(clave).takeIf { it.isNotBlank() && it != "null" }.orEmpty()

    private fun normalizarTipo(servicio: JSONObject): String {
        val tipo = textoJson(servicio, "tipo").lowercase(Locale.ROOT).replace('_', ' ')
        val preservacion = textoJson(servicio, "preservacion")
        return when {
            tipo.contains("preserv") || preservacion.isNotBlank() -> "Preservación"
            tipo.contains("velorio") || tipo.contains("velac") -> "Velación"
            tipo.contains("traslad") -> "Traslado"
            tipo.contains("cremac") -> "Cremación"
            tipo.contains("inhum") -> "Inhumación"
            tipo.contains("completo") -> "Servicio completo"
            tipo.isBlank() -> "Otros"
            else -> textoJson(servicio, "tipo").replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }

    private fun mostrarDeshacer(ingreso: Ingreso) {
        ultimoEliminado = ingreso
        val boton = findViewById<Button>(R.id.btn_deshacer)
        boton.visibility = View.VISIBLE
        manejador.removeCallbacks(temporizadorDeshacer)
        manejador.postDelayed(temporizadorDeshacer, 12000)
    }

    private fun ocultarDeshacer() {
        manejador.removeCallbacks(temporizadorDeshacer)
        ultimoEliminado = null
        findViewById<Button>(R.id.btn_deshacer).visibility = View.GONE
    }

    private fun parseMonto(texto: String): Double = DatosIO.parseMonto(texto)

    private fun validarFecha(texto: String): String? = DatosIO.validarFecha(texto)

    private fun textWatcher(onChanged: () -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChanged()
        override fun afterTextChanged(s: Editable?) = Unit
    }

    private data class Filtros(
        val estado: String = "Todos",
        val tipo: String = "Todos",
        val desde: String = "",
        val hasta: String = "",
        val orden: String = "Fecha reciente",
        val periodo: String = "todos",
        val empresa: String = ""
    )

    private sealed class ResultadoCopia {
        data class Ok(val nombre: String, val archivo: String, val tamano: Long) : ResultadoCopia()
        object MuyGrande : ResultadoCopia()
        object Error : ResultadoCopia()
    }

    private data class RespaldoZip(
        val servicios: List<Ingreso>,
        val facturas: List<Factura>,
        val extraido: File
    )

    companion object {
        private const val CODIGO_IMPORTAR = 41
        private const val CODIGO_PERMISO = 42
        private const val CODIGO_NOTIFICACION = 43
        private const val CODIGO_FACTURA = 44
        private const val CODIGO_IMPORTAR_ZIP = 45
        private const val MAX_IMPORT = 10 * 1024 * 1024
        private const val MAX_FACTURA = 25L * 1024 * 1024
        private const val MAX_ZIP = 300L * 1024 * 1024
        private var erroresInstalados = false
    }

    private sealed class FilaLista {
        data class Encabezado(val texto: String) : FilaLista()
        data class Ingreso(val dato: com.funeingresos.app.Ingreso) : FilaLista()
    }

    private enum class Agrupacion { FECHA, ESTADO }

    private inner class IngresoAdapter(
        private var datos: List<Ingreso>,
        private val agrupacion: Agrupacion,
        private val alEditar: (Ingreso) -> Unit,
        private val alCobrar: (Ingreso) -> Unit
    ) : BaseAdapter() {

        private val inflador = LayoutInflater.from(this@MainActivity)
        private var filas: List<FilaLista> = construir(datos)

        private fun construir(nuevos: List<Ingreso>): List<FilaLista> {
            val resultado = mutableListOf<FilaLista>()
            var anterior = ""
            nuevos.forEach { ingreso ->
                val clave = when (agrupacion) {
                    Agrupacion.FECHA -> getString(R.string.grupo_fecha, ingreso.fecha)
                    Agrupacion.ESTADO -> if (ingreso.estaPagado()) {
                        getString(R.string.pagado)
                    } else {
                        getString(R.string.pendiente)
                    }
                }
                if (clave != anterior) {
                    resultado.add(FilaLista.Encabezado(clave))
                    anterior = clave
                }
                resultado.add(FilaLista.Ingreso(ingreso))
            }
            return resultado
        }

        fun actualizar(nuevos: List<Ingreso>) {
            datos = nuevos
            filas = construir(nuevos)
            notifyDataSetChanged()
        }

        override fun getCount(): Int = filas.size

        override fun getItem(position: Int): Any = when (val fila = filas[position]) {
            is FilaLista.Encabezado -> fila.texto
            is FilaLista.Ingreso -> fila.dato
        }

        override fun getItemId(position: Int): Long = when (val fila = filas[position]) {
            is FilaLista.Encabezado -> -(position + 1).toLong()
            is FilaLista.Ingreso -> fila.dato.id
        }

        override fun hasStableIds(): Boolean = true

        override fun getViewTypeCount(): Int = 2

        override fun getItemViewType(position: Int): Int =
            if (filas[position] is FilaLista.Encabezado) 0 else 1

        override fun getView(position: Int, convertir: View?, parent: ViewGroup?): View {
            val fila = filas[position]
            if (fila is FilaLista.Encabezado) {
                val vista = convertir ?: inflador.inflate(R.layout.item_encabezado, parent, false)
                vista.isClickable = false
                vista.isFocusable = false
                vista.findViewById<TextView>(R.id.texto_encabezado).text = fila.texto
                return vista
            }

            val vista = convertir ?: inflador.inflate(R.layout.item_ingreso, parent, false)
            val titular = vista.tag as? VistaIngreso ?: VistaIngreso(
                vista,
                { item -> item?.let(alEditar) },
                { item -> item?.let(alCobrar) }
            ).also { vista.tag = it }
            val ingreso = (fila as FilaLista.Ingreso).dato
            titular.ingreso = ingreso

            titular.nombre.text = ingreso.nombre
            titular.meta.text = listOf(ingreso.empresa, ingreso.tipo, ingreso.fecha)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            titular.monto.text = formatoNumero.format(ingreso.monto)

            val pendiente = ingreso.pendiente()
            val pagado = pendiente <= 0.01
            titular.estado.text = if (pagado) {
                getString(R.string.pagado)
            } else {
                getString(R.string.pendiente_monto, formatoNumero.format(pendiente))
            }
            if (titular.pagado != pagado) {
                titular.pagado = pagado
                if (pagado) {
                    titular.estado.setBackgroundResource(R.drawable.bg_pill_exito)
                    titular.estado.setTextColor(getColor(R.color.exito))
                } else {
                    titular.estado.setBackgroundResource(R.drawable.bg_pill_peligro)
                    titular.estado.setTextColor(getColor(R.color.peligro))
                }
            }
            titular.boton.visibility = if (pagado) View.GONE else View.VISIBLE

            return vista
        }
    }
}

private class VistaIngreso(
    vista: View,
    alEditar: (Ingreso?) -> Unit,
    alCobrar: (Ingreso?) -> Unit
) {
    val nombre: TextView = vista.findViewById(R.id.texto_nombre)
    val meta: TextView = vista.findViewById(R.id.texto_meta)
    val monto: TextView = vista.findViewById(R.id.texto_monto)
    val estado: TextView = vista.findViewById(R.id.texto_estado)
    val boton: Button = vista.findViewById(R.id.btn_cobrar)
    var ingreso: Ingreso? = null
    var pagado: Boolean? = null

    init {
        vista.setOnClickListener { alEditar(ingreso) }
        boton.setOnClickListener { alCobrar(ingreso) }
    }
}


