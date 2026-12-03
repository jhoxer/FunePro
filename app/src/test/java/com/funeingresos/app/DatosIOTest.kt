package com.funeingresos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DatosIOTest {

    private fun fecha(texto: String): Date =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(texto)!!

    @Test
    fun divideCamposCsvConComasDentroDeComillas() {
        val campos = DatosIO.dividirCsv("\"Juan, Pérez\",\"456\",\"nota\"")
        assertEquals(3, campos.size)
        assertEquals("Juan, Pérez", campos[0])
        assertEquals("456", campos[1])
    }

    @Test
    fun divideCamposCsvConComillasDobladas() {
        val campos = DatosIO.dividirCsv("\"Dice \"\"hola\"\"\"")
        assertEquals(1, campos.size)
        assertEquals("Dice \"hola\"", campos[0])
    }

    @Test
    fun registrosCsvRespetaSaltosDentroDeComillas() {
        val registros = DatosIO.registrosCsv("id,nombre\n1,\"Salto\nde linea\"\n2,Otro")
        assertEquals(3, registros.size)
        assertTrue(registros[1].contains("Salto"))
    }

    @Test
    fun parsearCsvLeeCamposBasicos() {
        val csv = "id,nombre,empresa,tipo,fecha,monto,abonado,notas\n" +
            "7,Maria Perez,Funeraria Sur,Preservacion,2026-01-15,150.50,50.00,Cliente fiel"
        val resultado = DatosIO.parsearCsv(csv, fecha("2026-02-01"))
        assertEquals(1, resultado.size)
        val ingreso = resultado.first()
        assertEquals(7L, ingreso.id)
        assertEquals("Maria Perez", ingreso.nombre)
        assertEquals("Funeraria Sur", ingreso.empresa)
        assertEquals(150.50, ingreso.monto, 0.001)
        assertEquals(50.00, ingreso.abonado, 0.001)
        assertEquals("2026-01-15", ingreso.fecha)
    }

    @Test
    fun parsearCsvDescartaFilasInvalidas() {
        val csv = "nombre,monto\n,10\nSin monto,\nMaria,80\n"
        val resultado = DatosIO.parsearCsv(csv, fecha("2026-02-01"))
        assertEquals(1, resultado.size)
        assertEquals("Maria", resultado.first().nombre)
    }

    @Test
    fun parsearCsvExigeCabeceraValida() {
        assertTrue(DatosIO.parsearCsv("columna\nvalor", fecha("2026-02-01")).isEmpty())
        assertTrue(DatosIO.cabeceraCsvValida("nombre,monto"))
        assertTrue(!DatosIO.cabeceraCsvValida("otra,cosa"))
    }

    @Test
    fun parsearCsvLimitaAbonadoAlMonto() {
        val csv = "nombre,monto,abonado\nMaria,100,500"
        val ingreso = DatosIO.parsearCsv(csv, fecha("2026-02-01")).first()
        assertEquals(100.0, ingreso.abonado, 0.001)
    }

    @Test
    fun construirCsvGeneraCabeceraEsperada() {
        val ingreso = Ingreso(
            id = 3,
            nombre = "Pedro",
            empresa = "Empresa",
            tipo = "Traslado",
            fecha = "2026-02-02",
            monto = 10.0,
            abonado = 0.0
        )
        val csv = DatosIO.construirCsv(listOf(ingreso))
        val lineas = csv.lines()
        assertTrue(lineas.first().startsWith("id,nombre,empresa"))
        assertTrue(csv.contains("\"Pedro\""))
    }

    @Test
    fun validarFechaAceptaSoloFormatoIso() {
        assertEquals("2026-02-02", DatosIO.validarFecha("2026-02-02"))
        assertNull(DatosIO.validarFecha("02/02/2026"))
        assertNull(DatosIO.validarFecha(""))
    }

    @Test
    fun indiceSemanaAgrupaPorBloquesDeSieteDias() {
        val hoy = fecha("2026-02-10")
        assertEquals(3, DatosIO.indiceSemana("2026-02-10", hoy))
        assertEquals(3, DatosIO.indiceSemana("2026-02-04", hoy))
        assertEquals(2, DatosIO.indiceSemana("2026-02-03", hoy))
        assertEquals(1, DatosIO.indiceSemana("2026-01-27", hoy))
        assertEquals(0, DatosIO.indiceSemana("2026-01-20", hoy))
        assertNull(DatosIO.indiceSemana("2025-12-01", hoy))
    }

    @Test
    fun indiceSemanaIgnoraLaHoraDelServicio() {
        val hoy = fecha("2026-02-10")
        assertEquals(3, DatosIO.indiceSemana("2026-02-10", hoy))
    }

    @Test
    fun parsearRespaldoJsonAceptaFechaIso() {
        val json = """{"servicios":[{"nombre":"Ana","monto":50,"fecha":"2026-02-01","empresa":"F"}]}"""
        val resultado = DatosIO.parsearRespaldoJson(json, fecha("2026-02-10"))
        assertEquals(1, resultado.size)
        assertEquals("2026-02-01", resultado.first().fecha)
        assertEquals(50.0, resultado.first().monto, 0.001)
    }

    @Test
    fun parsearRespaldoJsonAceptaArregloDirecto() {
        val json = """[{"cliente":"Luis","monto":75.5,"fecha":1770000000000}]"""
        val resultado = DatosIO.parsearRespaldoJson(json, fecha("2026-02-10"))
        assertEquals(1, resultado.size)
        assertEquals("Luis", resultado.first().nombre)
    }

    @Test
    fun parsearRespaldoJsonNormalizaTipo() {
        val json = """{"servicios":[{"nombre":"Ana","monto":50,"tipo":"traslado"}]}"""
        val resultado = DatosIO.parsearRespaldoJson(json, fecha("2026-02-10"))
        assertEquals("Traslado", resultado.first().tipo)
    }

    @Test
    fun parsearRespaldoJsonIgnoraTextoInvalido() {
        assertTrue(DatosIO.parsearRespaldoJson("no es json", fecha("2026-02-10")).isEmpty())
    }

    @Test
    fun parseMontoAceptaComaDecimal() {
        assertEquals(12.5, DatosIO.parseMonto("12,5"), 0.001)
        assertEquals(12.5, DatosIO.parseMonto(" 12.5 "), 0.001)
        assertEquals(0.0, DatosIO.parseMonto("abc"), 0.001)
    }

    @Test
    fun facturasCsvIdaYVuelta() {
        val facturas = listOf(
            Factura(
                id = 1,
                uri = "content://doc/1",
                nombre = "Factura, \"especial\"",
                tipo = "application/pdf",
                creado = 1000L,
                archivo = "f_1000_123.pdf",
                tamano = 2048L
            ),
            Factura(
                id = 2,
                uri = "content://doc/2",
                nombre = "foto.png",
                tipo = "image/png",
                creado = 2000L,
                archivo = "f_2000_456.png",
                tamano = 4096L
            )
        )
        val csv = DatosIO.construirCsvFacturas(facturas)
        assertTrue(DatosIO.cabeceraFacturasValida(csv))
        assertEquals(facturas, DatosIO.parsearCsvFacturas(csv))
    }

    @Test
    fun cabeceraFacturasNoConfundeConIngresos() {
        assertFalse(
            DatosIO.cabeceraFacturasValida(
                "id,nombre,empresa,tipo,fecha,monto,abonado,notas"
            )
        )
        assertTrue(DatosIO.cabeceraFacturasValida("id,uri,nombre,tipo,creado"))
    }

    @Test
    fun facturasCsvFormatoAnteriorSinArchivo() {
        val csv = "id,uri,nombre,tipo,creado\n" +
            "1,content://doc/1,Foto,image/png,1000\n"
        val facturas = DatosIO.parsearCsvFacturas(csv)
        assertEquals(1, facturas.size)
        assertEquals("", facturas.first().archivo)
        assertEquals(0L, facturas.first().tamano)
    }
}

