package com.funeingresos.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONObject

object TasasServicio {

    data class Tasas(
        val dolar: Double,
        val euro: Double,
        val usdt: Double,
        val usdtP2p: Boolean,
        val detalleUsdt: String,
        val fuente: String,
        val actualizacion: String
    )

    data class Guardadas(
        val dolar: Double,
        val euro: Double,
        val usdt: Double,
        val usdtP2p: Boolean,
        val detalleUsdt: String,
        val fuente: String,
        val actualizacion: String,
        val timestamp: Long
    )

    private const val PREFS = "tasas_funerarios"
    private const val TTL_MS = 15 * 60 * 1000L
    private const val REINTENTO_MS = 5 * 60 * 1000L
    private const val TASA_MAXIMA = 10_000_000.0

    private val ejecutor = Executors.newSingleThreadExecutor { tarea ->
        Thread(tarea, "tasas-servicio").apply { isDaemon = true }
    }
    private val candado = Any()
    private val pendientes = mutableListOf<(Boolean, String) -> Unit>()
    private var enCurso = false

    @Volatile private var cacheTasas: Tasas? = null
    @Volatile private var cacheTimestamp = 0L

    fun actualizar(
        contexto: Context,
        forzar: Boolean = false,
        alTerminar: (Boolean, String) -> Unit
    ) {
        val app = contexto.applicationContext
        var cacheParaEntregar: Tasas? = null
        var callbacksCache: List<(Boolean, String) -> Unit>? = null
        var iniciar = false

        synchronized(candado) {
            pendientes.add(alTerminar)
            if (!enCurso) {
                val cache = cacheTasas
                if (!forzar && cache != null &&
                    System.currentTimeMillis() - cacheTimestamp < TTL_MS
                ) {
                    cacheParaEntregar = cache
                    callbacksCache = pendientes.toList()
                    pendientes.clear()
                } else {
                    enCurso = true
                    iniciar = true
                }
            }
        }

        val cache = cacheParaEntregar
        val callbacks = callbacksCache
        if (cache != null && callbacks != null) {
            Handler(Looper.getMainLooper()).post {
                callbacks.forEach { it(true, cache.actualizacion) }
            }
            return
        }
        if (!iniciar) return

        ejecutor.execute {
            var exito = false
            var detalle = ""
            try {
                val tasas = consultar()
                cacheTasas = tasas
                cacheTimestamp = System.currentTimeMillis()
                guardar(app, tasas)
                exito = true
                detalle = tasas.actualizacion
            } catch (e: Exception) {
                RegistroErrores.registrar(app, e, "actualizarTasas")
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("ultimo_intento_tasas", System.currentTimeMillis())
                    .apply()
                detalle = e.message.orEmpty()
            } finally {
                val oyentes = synchronized(candado) {
                    enCurso = false
                    val copia = pendientes.toList()
                    pendientes.clear()
                    copia
                }
                Handler(Looper.getMainLooper()).post {
                    oyentes.forEach { it(exito, detalle) }
                }
            }
        }
    }

    /** Evita pedir a la red si el dato es reciente o si el último intento acaba de fallar. */
    fun debeActualizarAutomaticamente(contexto: Context): Boolean {
        val ocupado = synchronized(candado) { enCurso }
        if (ocupado) return false
        val ahora = System.currentTimeMillis()
        val prefs = contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val timestamp = prefs.getLong("timestamp", 0L)
        val ultimoIntento = prefs.getLong("ultimo_intento_tasas", 0L)
        if (timestamp > 0 && ahora - timestamp < TTL_MS) return false
        return ahora - ultimoIntento >= REINTENTO_MS
    }

    fun leer(contexto: Context): Guardadas {
        val prefs = contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val detalle = prefs.getString("detalle_usdt", "").orEmpty()
        return Guardadas(
            dolar = valor(prefs, "tasa_dolar_str", "tasa_dolar"),
            euro = valor(prefs, "tasa_euro_str", "tasa_euro"),
            usdt = valor(prefs, "tasa_usdt_str", "tasa_usdt"),
            usdtP2p = prefs.getBoolean(
                "usdt_p2p",
                detalle.contains("P2P", ignoreCase = true) ||
                    detalle.contains("Binance", ignoreCase = true)
            ),
            detalleUsdt = detalle,
            fuente = prefs.getString("fuente_tasas", "").orEmpty(),
            actualizacion = prefs.getString("ultima_actualizacion", "").orEmpty(),
            timestamp = prefs.getLong("timestamp", 0L)
        )
    }

    private fun valor(
        prefs: android.content.SharedPreferences,
        clave: String,
        claveLegada: String
    ): Double {
        val texto = prefs.getString(clave, null)?.toDoubleOrNull()
        val numero = texto ?: prefs.getFloat(claveLegada, 0f).toDouble()
        return if (numero.isFinite() && numero > 0) numero else 0.0
    }

    private fun consultar(): Tasas {
        val query = """
            query TasasMovil {
              getCountryConversions(payload: { countryCode: "VE" }) {
                dateBcv
                dateBcvFees
                conversionRates {
                  baseValue
                  official
                  rateValue
                  usesRateValue
                  rateCurrency { code }
                }
              }
              getPromedio {
                bcvRate
                usdtSellAverage
                usdtBuyAverage
                usdtMidRate
                bcvRateDate
              }
            }
        """.trimIndent()
        val cuerpo = JSONObject().put("query", query).toString()

        val conexion = URL("https://api.alcambio.app/graphql").openConnection() as HttpURLConnection
        try {
            conexion.requestMethod = "POST"
            conexion.connectTimeout = 10_000
            conexion.readTimeout = 10_000
            conexion.doInput = true
            conexion.doOutput = true
            conexion.useCaches = false
            conexion.instanceFollowRedirects = true
            conexion.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conexion.setRequestProperty("Accept", "application/json")
            conexion.setRequestProperty("Accept-Language", "es-VE")
            conexion.setRequestProperty("User-Agent", "FunePro/Android")

            conexion.outputStream.use { salida ->
                salida.write(cuerpo.toByteArray(Charsets.UTF_8))
            }

            val codigo = conexion.responseCode
            if (codigo !in 200..299) {
                val error = conexion.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                throw Exception(
                    if (error.isBlank()) "HTTP $codigo" else "HTTP $codigo: ${error.take(160)}"
                )
            }

            val respuesta = conexion.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            val raiz = JSONObject(respuesta)
            if (raiz.has("errors")) {
                val errores = raiz.getJSONArray("errors")
                val mensaje = if (errores.length() > 0) {
                    errores.getJSONObject(0).optString("message", "Error GraphQL")
                } else {
                    "Error GraphQL"
                }
                throw Exception(mensaje)
            }

            val datos = raiz.optJSONObject("data") ?: throw Exception("Respuesta sin datos")
            val promedio = datos.optJSONObject("getPromedio")

            var dolar = promedio?.optDouble("bcvRate", 0.0) ?: 0.0
            if (dolar <= 0) dolar = buscarTasaOficial(datos, "USD")

            val euro = buscarTasaOficial(datos, "EUR")
            val venta = promedio?.optDouble("usdtSellAverage", 0.0) ?: 0.0
            val medio = promedio?.optDouble("usdtMidRate", 0.0) ?: 0.0

            val dolarValido = validarTasa("dólar BCV", dolar)
            val euroValido = validarTasa("euro BCV", euro)

            val esP2p = (venta.isFinite() && venta > 0) || (medio.isFinite() && medio > 0)
            val usdtBruto = when {
                venta.isFinite() && venta > 0 -> venta
                medio.isFinite() && medio > 0 -> medio
                else -> dolarValido
            }
            val usdtValido = validarTasa("USDT", usdtBruto)

            val formato = DecimalFormat(
                "#,##0.00",
                DecimalFormatSymbols(Locale.forLanguageTag("es-VE"))
            )
            val detalleUsdt = if (esP2p) {
                buildString {
                    append("USDT P2P Binance: venta ")
                    append(formato.format(venta))
                    if (medio.isFinite() && medio > 0) {
                        append(" / promedio ")
                        append(formato.format(medio))
                    }
                    append(". No oficial.")
                }
            } else {
                "USDT sin dato P2P: se usa el dólar BCV como referencia."
            }

            val fechaApi = promedio?.optLong("bcvRateDate", 0L) ?: 0L
            val fecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(
                Date(if (fechaApi > 0) fechaApi else System.currentTimeMillis())
            )

            return Tasas(
                dolar = dolarValido,
                euro = euroValido,
                usdt = usdtValido,
                usdtP2p = esP2p,
                detalleUsdt = detalleUsdt,
                fuente = "BCV + Binance P2P (Al Cambio)",
                actualizacion = fecha
            )
        } finally {
            conexion.disconnect()
        }
    }

    private fun validarTasa(nombre: String, valor: Double): Double {
        if (!valor.isFinite() || valor <= 0.0 || valor > TASA_MAXIMA) {
            throw Exception("El API no devolvió una tasa válida de $nombre")
        }
        return valor
    }

    private fun buscarTasaOficial(datos: JSONObject, codigo: String): Double {
        val conversiones = datos.optJSONObject("getCountryConversions") ?: return 0.0
        val tasas = conversiones.optJSONArray("conversionRates") ?: return 0.0
        var mejor = 0.0
        for (i in 0 until tasas.length()) {
            val item = tasas.optJSONObject(i) ?: continue
            val moneda = item.optJSONObject("rateCurrency")
                ?.optString("code", "")
                .orEmpty()
            if (!moneda.equals(codigo, ignoreCase = true)) continue
            if (!item.optBoolean("official", false)) continue
            val valor = if (item.optBoolean("usesRateValue", false)) {
                item.optDouble("rateValue", 0.0)
            } else {
                item.optDouble("baseValue", 0.0)
            }
            if (valor > mejor) mejor = valor
        }
        return mejor
    }

    private fun guardar(contexto: Context, tasas: Tasas) {
        val ahora = System.currentTimeMillis()
        contexto.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("tasa_dolar_str", tasas.dolar.toString())
            .putString("tasa_euro_str", tasas.euro.toString())
            .putString("tasa_usdt_str", tasas.usdt.toString())
            .putFloat("tasa_dolar", tasas.dolar.toFloat())
            .putFloat("tasa_euro", tasas.euro.toFloat())
            .putFloat("tasa_usdt", tasas.usdt.toFloat())
            .putBoolean("usdt_p2p", tasas.usdtP2p)
            .putString("ultima_actualizacion", tasas.actualizacion)
            .putString("fuente_tasas", tasas.fuente)
            .putString("detalle_usdt", tasas.detalleUsdt)
            .putLong("timestamp", ahora)
            .putLong("ultimo_intento_tasas", ahora)
            .apply()
    }
}
