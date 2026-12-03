package com.funeingresos.app

data class Ingreso(
    val id: Long = 0,
    val nombre: String,
    val empresa: String,
    val tipo: String,
    val fecha: String,
    val monto: Double,
    val abonado: Double = 0.0,
    val notas: String = "",
    val horaMin: Int = -1,
    val telefono: String = "",
    val preservacion: String = "",
    val tanatologo: String = "",
    val pickup: String = "",
    val destino: String = "",
    val reconstruccion: Boolean = false,
    val protesis: Boolean = false,
    val costo: Double = 0.0,
    val fotos: String = ""
) {
    fun pendiente(): Double = (monto - abonado).coerceAtLeast(0.0)

    fun estaPagado(): Boolean = pendiente() <= 0.01
}


