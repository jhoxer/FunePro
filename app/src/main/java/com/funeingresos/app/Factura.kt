package com.funeingresos.app

data class Factura(
    val id: Long = 0,
    val uri: String,
    val nombre: String,
    val tipo: String,
    val creado: Long,
    val archivo: String = "",
    val tamano: Long = 0
)
