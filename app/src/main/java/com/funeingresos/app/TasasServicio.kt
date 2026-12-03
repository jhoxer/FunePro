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
import org.json.JSONObject

object TasasServicio {

    data class Tasas(
        val dolar: Double,
        val euro: Double,
        val usdt: Double,
        val detalleUsdt: String,
        val fuente: String,
        val actualizacion: String
    )

    private val formato = DecimalFormat(
        "#,##0.00",
        DecimalFormatSymbols(Locale.forLanguageTag("es-VE"))
    )
    private const val TTL_MS = 10 * 60 * 1000L
    private val formateoFecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    private var cacheTasas: Tasas? = null
    private var cacheTimestamp = 0L

    fun actualizar(contexto: Context, alTerminar: (Boolean, String) -> Unit) {
        Thread {
            try {
                val cache = cacheTasas
                val tasas = if (cache != null &&
                    System.currentTimeMillis() - cacheTimestamp < TTL_MS
                ) {
                    cache
                } else {
                    val consultada = consultar()
                    cacheTasas = consultada
                    cacheTimestamp = System.currentTimeMillis()
                    consultada
                }
                guardar(contexto, tasas)
                Handler(Looper.getMainLooper()).post { alTerminar(true, tasas.actualizacion) }
            } catch (e: Exception) {
                RegistroErrores.registrar(contexto, e, "actualizarTasas")
                val guardadas = contexto.getSharedPreferences("tasas_funerarios", Context.MODE_PRIVATE)
                    .getString("ultima_actualizacion", "").orEmpty()
                val detalle = if (guardadas.isNotBlank()) {
                    "Mostrando último dato guardado ($guardadas). ${e.message.orEmpty()}"
                } else {
                    e.message.orEmpty()
                }
                Handler(Looper.getMainLooper()).post { alTerminar(false, detalle) }
            }
        }.start()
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
        conexion.requestMethod = "POST"
        conexion.connectTimeout = 10000
        conexion.readTimeout = 10000
        conexion.doOutput = true
        conexion.setRequestProperty("Content-Type", "application/json")
        conexion.setRequestProperty("Accept", "application/json")

        val respuesta: String
        conexion.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
        conexion.inputStream.bufferedReader().use { respuesta = it.readText() }
        conexion.disconnect()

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

        val datos = raiz.getJSONObject("data")
        val promedio = datos.optJSONObject("getPromedio")

        var dolar = promedio?.optDouble("bcvRate", 0.0) ?: 0.0
        if (dolar <= 0) dolar = buscarTasaOficial(datos, "USD")

        val euro = buscarTasaOficial(datos, "EUR")
        val venta = promedio?.optDouble("usdtSellAverage", 0.0) ?: 0.0
        val medio = promedio?.optDouble("usdtMidRate", 0.0) ?: 0.0

        if (dolar <= 0) throw Exception("El API no devolvió la tasa del dólar BCV")
        if (euro <= 0) throw Exception("El API no devolvió la tasa del euro BCV")

        val usdt = when {
            venta > 0 -> venta
            medio > 0 -> medio
            else -> dolar
        }
        val detalleUsdt = if (venta > 0 || medio > 0) {
            "USDT P2P Binance: venta ${formato.format(venta)} / promedio ${formato.format(medio)}. No oficial."
        } else {
            "USDT: se usa dólar BCV como referencia temporal."
        }

        val fechaApi = promedio?.optLong("bcvRateDate", 0L) ?: 0L
        val fecha = synchronized(formateoFecha) {
            formateoFecha.format(
                Date(if (fechaApi > 0) fechaApi else System.currentTimeMillis())
            )
        }

        return Tasas(
            dolar = dolar,
            euro = euro,
            usdt = usdt,
            detalleUsdt = detalleUsdt,
            fuente = "Al Cambio (api.alcambio.app) + BCV + Binance P2P",
            actualizacion = fecha
        )
    }

    private fun buscarTasaOficial(datos: JSONObject, codigo: String): Double {
        val conversiones = datos.optJSONObject("getCountryConversions") ?: return 0.0
        val tasas = conversiones.optJSONArray("conversionRates") ?: return 0.0
        var mejor = 0.0
        for (i in 0 until tasas.length()) {
            val item = tasas.getJSONObject(i)
            val moneda = item.optJSONObject("rateCurrency")?.optString("code", "").orEmpty()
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
        contexto.getSharedPreferences("tasas_funerarios", Context.MODE_PRIVATE).edit()
            .putFloat("tasa_dolar", tasas.dolar.toFloat())
            .putFloat("tasa_euro", tasas.euro.toFloat())
            .putFloat("tasa_usdt", tasas.usdt.toFloat())
            .putString("ultima_actualizacion", tasas.actualizacion)
            .putString("fuente_tasas", tasas.fuente)
            .putString("detalle_usdt", tasas.detalleUsdt)
            .putLong("timestamp", System.currentTimeMillis())
            .putLong("ultimo_intento_tasas", System.currentTimeMillis())
            .apply()
    }
}

