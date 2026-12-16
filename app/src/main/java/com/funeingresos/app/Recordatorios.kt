package com.funeingresos.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale

object Recordatorios {
    private const val PREFS = "ajustes"
    private const val CLAVE_ACTIVOS = "recordatorios_activos"
    private const val CLAVE_HORA = "recordatorios_hora"
    const val ACCION = "com.funeingresos.app.RECORDATORIO"
    const val CANAL = "pendientes"
    const val ID_NOTIFICACION = 7
    const val HORA_POR_DEFECTO = 9
    const val MAX_COBROS_LISTADOS = 5

    fun hora(context: Context): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getInt(CLAVE_HORA, HORA_POR_DEFECTO)
        .coerceIn(0, 23)

    fun fijarHora(context: Context, hora: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(CLAVE_HORA, hora.coerceIn(0, 23))
            .apply()
        if (activos(context)) programar(context)
    }

    fun resumen(context: Context): String {
        val hora = hora(context)
        return String.format(Locale.getDefault(), "%02d:00", hora)
    }

    fun activos(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(CLAVE_ACTIVOS, false)

    fun activar(context: Context, activo: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CLAVE_ACTIVOS, activo)
            .apply()
        if (activo) programar(context) else cancelar(context)
    }

    fun programar(context: Context) {
        if (!activos(context)) return
        val intencion = Intent(context, RecordatorioReceiver::class.java).setAction(ACCION)
        val pendiente = PendingIntent.getBroadcast(
            context,
            1,
            intencion,
            indicadores(context)
        )
        val calendario = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hora(context))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val alarma = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarma.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            calendario.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendiente
        )
    }

    fun cancelar(context: Context) {
        val intencion = Intent(context, RecordatorioReceiver::class.java).setAction(ACCION)
        val pendiente = PendingIntent.getBroadcast(
            context,
            1,
            intencion,
            indicadores(context)
        )
        val alarma = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarma.cancel(pendiente)
    }

    private fun indicadores(context: Context): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    } else {
        PendingIntent.FLAG_UPDATE_CURRENT
    }
}

class RecordatorioReceiver : BroadcastReceiver() {

    override fun onReceive(contexto: Context, intencion: Intent) {
        if (intencion.action == Intent.ACTION_BOOT_COMPLETED) {
            Recordatorios.programar(contexto)
            return
        }
        val async = goAsync()
        try {
            val base = IngresosDb(contexto)
            val pendientes = try {
                base.pendientes()
            } finally {
                base.close()
            }
            if (pendientes.isEmpty()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val canal = NotificationChannel(
                    Recordatorios.CANAL,
                    contexto.getString(R.string.canal_recordatorios),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                val manejador = contexto.getSystemService(NotificationManager::class.java)
                manejador.createNotificationChannel(canal)
            }

            val abrir = PendingIntent.getActivity(
                contexto,
                2,
                Intent(contexto, MainActivity::class.java).putExtra("pantalla", 2),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
            )
            val numero = DecimalFormat("###,##0.00", DecimalFormatSymbols(Locale.US))
            val total = numero.format(pendientes.sumOf { it.pendiente() })
            val masAntiguo = pendientes.minByOrNull { it.fecha }
            val detalle = if (masAntiguo == null) {
                ""
            } else {
                contexto.getString(
                    R.string.notificacion_detalle,
                    masAntiguo.nombre,
                    numero.format(masAntiguo.pendiente())
                )
            }
            val constructor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.Notification.Builder(contexto, Recordatorios.CANAL)
            } else {
                @Suppress("DEPRECATION")
                android.app.Notification.Builder(contexto)
            }
            val lineas = pendientes.take(Recordatorios.MAX_COBROS_LISTADOS).joinToString("\n") { ingreso ->
                contexto.getString(
                    R.string.notificacion_linea,
                    ingreso.nombre,
                    numero.format(ingreso.pendiente())
                )
            }
            val restantes = pendientes.size - Recordatorios.MAX_COBROS_LISTADOS
            val detalleCompleto = if (restantes > 0) {
                lineas + "\n" + contexto.getString(R.string.notificacion_mas, restantes)
            } else {
                lineas
            }
            val cuerpo = contexto.getString(R.string.notificacion_texto, pendientes.size, total) +
                "\n" + detalle +
                "\n" + detalleCompleto
            val notificacion = constructor
                .setSmallIcon(R.drawable.ic_cobro)
                .setContentTitle(
                    contexto.getString(R.string.notificacion_titulo, total)
                )
                .setContentText(
                    contexto.getString(R.string.notificacion_texto, pendientes.size, total)
                )
                .setStyle(
                    android.app.Notification.BigTextStyle().bigText(cuerpo)
                )
                .setNumber(pendientes.size)
                .setSubText(detalle)
                .setContentIntent(abrir)
                .setAutoCancel(true)
                .build()
            val manejador = contexto.getSystemService(NotificationManager::class.java)
            manejador.notify(Recordatorios.ID_NOTIFICACION, notificacion)
        } catch (e: Exception) {
            RegistroErrores.registrar(contexto, e, "RecordatorioReceiver")
        } finally {
            async.finish()
        }
    }
}


