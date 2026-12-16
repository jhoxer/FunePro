package com.funeingresos.app

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DatosIO {

    private fun formatoFecha(): SimpleDateFormat =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).apply { isLenient = false }

    fun parseMonto(texto: String): Double {
        val valor = texto.trim().replace(",", ".").replace(" ", "").toDoubleOrNull() ?: 0.0
        return if (valor.isFinite()) valor else 0.0
    }

    fun validarFecha(texto: String): String? = try {
        if (formatoFecha().parse(texto) != null) texto else null
    } catch (_: Exception) {
        null
    }

    fun booleanoCsv(valor: String): Boolean =
        valor == "1" || valor.equals("true", ignoreCase = true)

    fun cabeceraCsvValida(texto: String): Boolean {
        val cabecera = texto.lineSequence()
            .firstOrNull()
            ?.removePrefix("\uFEFF")
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        return cabecera.contains("nombre") && cabecera.contains("monto")
    }

    fun registrosCsv(texto: String): List<String> {
        val registros = mutableListOf<String>()
        val actual = StringBuilder()
        var entreComillas = false
        for (caracter in texto) {
            when {
                caracter == '"' -> {
                    entreComillas = !entreComillas
                    actual.append(caracter)
                }
                caracter == '\n' && !entreComillas -> {
                    registros.add(actual.toString())
                    actual.clear()
                }
                caracter == '\r' && !entreComillas -> {
                }
                else -> actual.append(caracter)
            }
        }
        if (actual.isNotBlank() || registros.isNotEmpty()) registros.add(actual.toString())
        return registros
    }

    fun dividirCsv(linea: String): List<String> {
        val campos = mutableListOf<String>()
        val actual = StringBuilder()
        var entreComillas = false
        var indice = 0
        while (indice < linea.length) {
            val caracter = linea[indice]
            when {
                caracter == '"' -> {
                    if (entreComillas && indice + 1 < linea.length && linea[indice + 1] == '"') {
                        actual.append('"')
                        indice++
                    } else {
                        entreComillas = !entreComillas
                    }
                }
                caracter == ',' && !entreComillas -> {
                    campos.add(actual.toString())
                    actual.clear()
                }
                else -> actual.append(caracter)
            }
            indice++
        }
        campos.add(actual.toString())
        return campos
    }

    fun parsearCsv(texto: String, hoy: Date = Date()): List<Ingreso> {
        val lineas = registrosCsv(texto).filter { it.isNotBlank() }
        if (lineas.isEmpty()) return emptyList()
        val cabecera = dividirCsv(lineas.first().removePrefix("\uFEFF"))
            .map { it.trim().lowercase(Locale.ROOT) }
        fun indice(nombre: String): Int = cabecera.indexOf(nombre.lowercase(Locale.ROOT))
        if (indice("nombre") < 0 || indice("monto") < 0) return emptyList()
        fun campo(campos: List<String>, nombre: String): String {
            val posicion = indice(nombre)
            return if (posicion >= 0) campos.getOrNull(posicion).orEmpty().trim() else ""
        }
        val formato = formatoFecha()
        return lineas.drop(1).mapNotNull { linea ->
            val campos = dividirCsv(linea)
            val nombre = campo(campos, "nombre")
            val monto = campo(campos, "monto").replace(",", ".").toDoubleOrNull()
                ?.takeIf { it.isFinite() } ?: return@mapNotNull null
            if (nombre.isEmpty() || monto <= 0.0) return@mapNotNull null
            val fechaTexto = campo(campos, "fecha")
            Ingreso(
                id = campo(campos, "id").toLongOrNull() ?: 0,
                nombre = nombre,
                empresa = campo(campos, "empresa"),
                tipo = campo(campos, "tipo").ifEmpty { "Otros" },
                fecha = validarFecha(fechaTexto) ?: formato.format(hoy),
                monto = monto,
                abonado = campo(campos, "abonado").replace(",", ".")
                    .toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, monto) ?: 0.0,
                notas = campo(campos, "notas"),
                horaMin = campo(campos, "hora_min").toIntOrNull() ?: -1,
                telefono = campo(campos, "telefono"),
                preservacion = campo(campos, "preservacion"),
                tanatologo = campo(campos, "tanatologo"),
                pickup = campo(campos, "pickup"),
                destino = campo(campos, "destino"),
                reconstruccion = booleanoCsv(campo(campos, "reconstruccion")),
                protesis = booleanoCsv(campo(campos, "protesis")),
                costo = campo(campos, "costo").replace(",", ".")
                    .toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0,
                fotos = campo(campos, "fotos")
            )
        }
    }

    fun construirCsv(datos: List<Ingreso>): String {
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
                    formatoNumero(ingreso.monto),
                    formatoNumero(ingreso.abonado),
                    ingreso.notas,
                    ingreso.horaMin.toString(),
                    ingreso.telefono,
                    ingreso.preservacion,
                    ingreso.tanatologo,
                    ingreso.pickup,
                    ingreso.destino,
                    if (ingreso.reconstruccion) "1" else "0",
                    if (ingreso.protesis) "1" else "0",
                    formatoNumero(ingreso.costo),
                    ingreso.fotos
                ).joinToString(",") { citarCsv(it) }
            )
        }
        return lineas.joinToString("\n")
    }

    fun cabeceraFacturasValida(texto: String): Boolean {
        val cabecera = texto.lineSequence()
            .firstOrNull()
            ?.removePrefix("\uFEFF")
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        return cabecera.contains("uri") && cabecera.contains("nombre")
    }

    fun construirCsvFacturas(facturas: List<Factura>): String {
        val lineas = mutableListOf("id,uri,nombre,tipo,creado,archivo,tamano")
        facturas.forEach { factura ->
            lineas.add(
                listOf(
                    factura.id.toString(),
                    factura.uri,
                    factura.nombre,
                    factura.tipo,
                    factura.creado.toString(),
                    factura.archivo,
                    factura.tamano.toString()
                ).joinToString(",") { citarCsv(it) }
            )
        }
        return lineas.joinToString("\n")
    }

    fun parsearCsvFacturas(texto: String): List<Factura> {
        val registros = registrosCsv(texto)
        if (registros.isEmpty()) return emptyList()
        val cabecera = dividirCsv(registros.first().removePrefix("\uFEFF"))
            .map { it.trim().lowercase(Locale.ROOT) }
        val indiceId = cabecera.indexOf("id")
        val indiceUri = cabecera.indexOf("uri")
        val indiceNombre = cabecera.indexOf("nombre")
        val indiceTipo = cabecera.indexOf("tipo")
        val indiceCreado = cabecera.indexOf("creado")
        val indiceArchivo = cabecera.indexOf("archivo")
        val indiceTamano = cabecera.indexOf("tamano")
        if (indiceUri < 0) return emptyList()
        val facturas = mutableListOf<Factura>()
        registros.drop(1).forEach { linea ->
            if (linea.isBlank()) return@forEach
            val campos = dividirCsv(linea)
            fun campo(indice: Int): String =
                if (indice >= 0 && indice < campos.size) campos[indice] else ""
            val uri = campo(indiceUri)
            val archivo = campo(indiceArchivo)
            if (uri.isBlank() && archivo.isBlank()) return@forEach
            facturas.add(
                Factura(
                    id = campo(indiceId).toLongOrNull() ?: 0L,
                    uri = uri,
                    nombre = campo(indiceNombre),
                    tipo = campo(indiceTipo),
                    creado = campo(indiceCreado).toLongOrNull() ?: 0L,
                    archivo = archivo,
                    tamano = campo(indiceTamano).toLongOrNull() ?: 0L
                )
            )
        }
        return facturas
    }

    private fun formatoNumero(valor: Double): String {
        val texto = String.format(Locale.US, "%.2f", valor)
        return texto.trimEnd('0').trimEnd('.').ifEmpty { "0" }
    }

    private fun citarCsv(valor: String): String = "\"${valor.replace("\"", "\"\"")}\""

    fun indiceSemana(fecha: String, hoy: Date = Date()): Int? {
        val fechaServicio = try {
            formatoFecha().parse(fecha)
        } catch (_: Exception) {
            null
        } ?: return null
        val hoyMedianoche = Calendar.getInstance().apply {
            time = hoy
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        val servicioMedianoche = Calendar.getInstance().apply {
            time = fechaServicio
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        val dias = (hoyMedianoche.time - servicioMedianoche.time) / 86_400_000L
        val indice = 3 - (dias / 7).toInt()
        return if (indice in 0..3) indice else null
    }

    fun parsearRespaldoJson(texto: String, hoy: Date = Date()): List<Ingreso> {
        val raiz = try {
            leerJson(texto) as? Map<*, *>
        } catch (_: Exception) {
            return emptyList()
        } ?: return emptyList()
        val servicios = (raiz["servicios"] as? List<*>) ?: (raiz["ingresos"] as? List<*>)
            ?: return emptyList()
        val formato = formatoFecha()
        val resultados = mutableListOf<Ingreso>()
        for (elemento in servicios) {
            val servicio = elemento as? Map<*, *> ?: continue
            val nombre = texto(servicio, "nombre")
                .ifBlank { texto(servicio, "cliente") }
                .ifBlank { "N/A" }
            val monto = numero(servicio, "monto")
            if (monto <= 0.0) continue
            val epoch = numeroLong(servicio, "fecha")
            val fechaTexto = texto(servicio, "fecha")
            val fecha = when {
                epoch > 0L -> formato.format(Date(epoch))
                fechaTexto.isNotBlank() -> validarFecha(fechaTexto) ?: formato.format(hoy)
                else -> formato.format(hoy)
            }
            resultados.add(
                Ingreso(
                    id = numeroLong(servicio, "id"),
                    nombre = nombre,
                    empresa = texto(servicio, "funeraria").ifBlank { texto(servicio, "empresa") },
                    tipo = normalizarTipo(servicio),
                    fecha = fecha,
                    monto = monto,
                    abonado = numero(servicio, "abonado").coerceIn(0.0, monto),
                    notas = texto(servicio, "notas"),
                    horaMin = numeroInt(servicio, "hora", numeroInt(servicio, "horaMin", -1)),
                    telefono = texto(servicio, "telefono"),
                    preservacion = texto(servicio, "preservacion"),
                    tanatologo = texto(servicio, "tanatologo"),
                    pickup = texto(servicio, "pickup").ifBlank { texto(servicio, "recogida") },
                    destino = texto(servicio, "destino"),
                    reconstruccion = booleano(servicio, "reconstruccion"),
                    protesis = booleano(servicio, "protesis"),
                    costo = numero(servicio, "costo"),
                    fotos = texto(servicio, "fotos")
                )
            )
        }
        return resultados
    }

    private fun texto(mapa: Map<*, *>, clave: String): String {
        val valor = mapa[clave] ?: return ""
        return when (valor) {
            is String -> valor.takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            is Double -> if (valor == valor.toLong().toDouble()) valor.toLong().toString() else valor.toString()
            is Boolean -> valor.toString()
            else -> ""
        }
    }

    private fun numero(mapa: Map<*, *>, clave: String): Double {
        val valor = when (val bruto = mapa[clave]) {
            is Double -> bruto
            is String -> bruto.replace(",", ".").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        return if (valor.isFinite()) valor else 0.0
    }

    private fun numeroLong(mapa: Map<*, *>, clave: String): Long = when (val valor = mapa[clave]) {
        is Double -> valor.toLong()
        is String -> valor.toLongOrNull() ?: 0L
        else -> 0L
    }

    private fun numeroInt(mapa: Map<*, *>, clave: String, porDefecto: Int): Int = when (val valor = mapa[clave]) {
        is Double -> valor.toInt()
        is String -> valor.toIntOrNull() ?: porDefecto
        else -> porDefecto
    }

    private fun booleano(mapa: Map<*, *>, clave: String): Boolean = when (val valor = mapa[clave]) {
        is Boolean -> valor
        is Double -> valor != 0.0
        is String -> valor.equals("true", ignoreCase = true) || valor == "1"
        else -> false
    }

    private fun normalizarTipo(servicio: Map<*, *>): String {
        val tipoOriginal = texto(servicio, "tipo")
        val tipo = tipoOriginal.lowercase(Locale.ROOT).replace('_', ' ')
        val preservacion = texto(servicio, "preservacion")
        return when {
            tipo.contains("preserv") || preservacion.isNotBlank() -> "Preservación"
            tipo.contains("velorio") || tipo.contains("velac") -> "Velación"
            tipo.contains("traslad") -> "Traslado"
            tipo.contains("cremac") -> "Cremación"
            tipo.contains("inhum") -> "Inhumación"
            tipo.contains("completo") -> "Servicio completo"
            tipo.isBlank() -> "Otros"
            else -> tipoOriginal.replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }

    fun leerJson(texto: String): Any? {
        val limpio = texto.trim()
        val envuelto = if (limpio.startsWith("[")) "{\"servicios\":$limpio}" else limpio
        return LectorJson(envuelto).leer()
    }

    private class LectorJson(private val texto: String) {
        private var indice = 0

        fun leer(): Any? {
            val valor = valor()
            saltarEspacios()
            if (indice < texto.length) {
                throw IllegalArgumentException("Residuo inesperado después del JSON en posición $indice")
            }
            return valor
        }

        private fun saltarEspacios() {
            while (indice < texto.length && texto[indice].isWhitespace()) indice++
        }

        private fun valor(): Any? {
            saltarEspacios()
            if (indice >= texto.length) return null
            return when (texto[indice]) {
                '{' -> objeto()
                '[' -> arreglo()
                '"' -> cadena()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> numero()
            }
        }

        private fun literal(textoEsperado: String, valor: Any?): Any? {
            if (texto.startsWith(textoEsperado, indice)) {
                indice += textoEsperado.length
                return valor
            }
            return null
        }

        private fun objeto(): Map<String, Any?> {
            val resultado = mutableMapOf<String, Any?>()
            indice++
            saltarEspacios()
            if (indice < texto.length && texto[indice] == '}') {
                indice++
                saltarEspacios()
                return resultado
            }
            while (indice < texto.length) {
                saltarEspacios()
                if (indice >= texto.length || texto[indice] != '"') {
                    throw IllegalArgumentException("Se esperaba clave de objeto en posición $indice")
                }
                val clave = cadena()
                saltarEspacios()
                if (indice >= texto.length || texto[indice] != ':') {
                    throw IllegalArgumentException("Se esperaba ':' después de la clave '$clave' en posición $indice")
                }
                indice++
                resultado[clave] = valor()
                saltarEspacios()
                if (indice < texto.length && texto[indice] == ',') {
                    indice++
                    continue
                }
                if (indice < texto.length && texto[indice] == '}') {
                    indice++
                    saltarEspacios()
                    return resultado
                }
                throw IllegalArgumentException("Se esperaba ',' o '}' en posición $indice")
            }
            throw IllegalArgumentException("Objeto sin cerrar (falta '}')")
        }

        private fun arreglo(): List<Any?> {
            val resultado = mutableListOf<Any?>()
            indice++
            saltarEspacios()
            if (indice < texto.length && texto[indice] == ']') {
                indice++
                saltarEspacios()
                return resultado
            }
            while (indice < texto.length) {
                resultado.add(valor())
                saltarEspacios()
                if (indice < texto.length && texto[indice] == ',') {
                    indice++
                    continue
                }
                if (indice < texto.length && texto[indice] == ']') {
                    indice++
                    saltarEspacios()
                    return resultado
                }
                throw IllegalArgumentException("Se esperaba ',' o ']' en posición $indice")
            }
            throw IllegalArgumentException("Array sin cerrar (falta ']')")
        }

        private fun cadena(): String {
            val actual = StringBuilder()
            indice++
            while (indice < texto.length) {
                val caracter = texto[indice]
                when {
                    caracter == '\\' -> {
                        indice++
                        if (indice < texto.length) {
                            when (val escapado = texto[indice]) {
                                'n' -> actual.append('\n')
                                't' -> actual.append('\t')
                                'r' -> actual.append('\r')
                                'b' -> actual.append('\b')
                                'f' -> actual.append('')
                                'u' -> {
                                    val hex = texto.substring(indice + 1, minOf(indice + 5, texto.length))
                                    actual.append(
                                        hex.toIntOrNull(16)?.toChar() ?: escapado
                                    )
                                    indice += 4
                                }
                                else -> actual.append(escapado)
                            }
                            indice++
                        }
                    }
                    caracter == '"' -> {
                        indice++
                        break
                    }
                    else -> {
                        actual.append(caracter)
                        indice++
                    }
                }
            }
            return actual.toString()
        }

        private fun numero(): Double {
            val inicio = indice
            while (indice < texto.length && (texto[indice].isDigit() || texto[indice] in "-+.eE")) {
                indice++
            }
            return texto.substring(inicio, indice).toDoubleOrNull() ?: 0.0
        }
    }
}

