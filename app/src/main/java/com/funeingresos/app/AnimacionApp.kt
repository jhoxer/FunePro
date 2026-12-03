package com.funeingresos.app

import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton

object AnimacionApp {
    private const val PULSO_MS = 180L
    private const val RETORNO_MS = 160L
    private const val ENTRADA_MS = 260L
    private const val ENTRADA_PASO_MS = 55L
    private const val TOGGLE_MS = 300L
    private const val DOCK_MS = 240L
    private const val PULSO_ESCALA = 0.94f
    private const val TOGGLE_ESCALA = 0.88f
    private const val ENTRADA_DESPLAZAMIENTO = 16f
    private const val SOMBRA_PULSADA = 1f

    fun pulso(vista: View, escala: Float = PULSO_ESCALA) {
        vista.animate().cancel()
        if (reducido(vista)) {
            reiniciar(vista)
            return
        }
        vista.alpha = 1f
        vista.translationY = 0f
        vista.scaleX = escala
        vista.scaleY = escala
        vista.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(PULSO_MS + 40L)
            .setInterpolator(OvershootInterpolator(1.25f))
            .withLayer()
            .start()
    }

    fun vincularPulsos(raiz: View, escala: Float = 0.95f) {
        val etiqueta = R.id.animacion_pulsos_vinculada
        recorrer(raiz) { vista ->
            if (vista.getTag(etiqueta) == true) return@recorrer
            if (vista !is EditText && (vista is Button || vista is ImageButton || vista.isClickable)) {
                pulsoAlTocar(vista, escala)
                vista.setTag(etiqueta, true)
            }
        }
    }

    private fun recorrer(vista: View, accion: (View) -> Unit) {
        accion(vista)
        if (vista is ViewGroup) {
            for (i in 0 until vista.childCount) recorrer(vista.getChildAt(i), accion)
        }
    }

    private fun pulsoAlTocar(vista: View, escala: Float) {
        val elevacionReposo = vista.elevation
        val sombraReposoDp = elevacionReposo / vista.resources.displayMetrics.density
        vista.setOnTouchListener { objetivo, evento ->
            when (evento.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (vista.isEnabled && !reducido(vista)) {
                        objetivo.animate().cancel()
                        objetivo.alpha = 1f
                        objetivo.scaleX = escala
                        objetivo.scaleY = escala
                        sombra(objetivo, (sombraReposoDp - 3f).coerceAtLeast(0f))
                        objetivo.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(140L)
                            .setInterpolator(DecelerateInterpolator(1.4f))
                            .withLayer()
                            .start()
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dentro = evento.x >= 0f && evento.y >= 0f &&
                        evento.x <= objetivo.width && evento.y <= objetivo.height
                    if (!dentro && objetivo.scaleX != 1f) retornoSuave(objetivo, elevacionReposo)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    retornoSuave(objetivo, elevacionReposo)
            }
            false
        }
    }

    private fun retornoSuave(vista: View, elevacionReposo: Float) {
        if (reducido(vista)) {
            reiniciar(vista)
            return
        }
        vista.animate().cancel()
        vista.elevation = elevacionReposo
        vista.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .withLayer()
            .start()
    }

    private fun sombra(vista: View, dp: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            vista.elevation = dp * vista.resources.displayMetrics.density
        }
    }

    fun retorno(vista: View) {
        vista.animate().cancel()
        if (reducido(vista)) {
            reiniciar(vista)
            return
        }
        vista.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(RETORNO_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    fun entrada(vista: View, indice: Int = 0) {
        vista.animate().cancel()
        if (reducido(vista)) {
            reiniciar(vista)
            return
        }
        vista.alpha = 0f
        vista.scaleX = 0.97f
        vista.scaleY = 0.97f
        vista.translationY = ENTRADA_DESPLAZAMIENTO
        vista.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(ENTRADA_MS)
            .setStartDelay(indice * ENTRADA_PASO_MS)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .withLayer()
            .start()
    }

    fun toggle(vista: View, rotacion: Float? = null) {
        vista.animate().cancel()
        if (reducido(vista)) {
            reiniciar(vista)
            return
        }
        vista.alpha = 1f
        vista.translationY = 0f
        vista.scaleX = TOGGLE_ESCALA
        vista.scaleY = TOGGLE_ESCALA
        val animador = vista.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(TOGGLE_MS)
            .setInterpolator(OvershootInterpolator(1.5f))
            .withLayer()
        if (rotacion != null) animador.rotation(rotacion)
        animador.start()
    }

    fun dock(indicador: View, activo: Boolean) {
        indicador.animate().cancel()
        if (reducido(indicador)) {
            indicador.alpha = if (activo) 1f else 0f
            indicador.scaleX = 1f
            indicador.translationY = 0f
            return
        }
        if (activo) {
            indicador.alpha = 0f
            indicador.scaleX = 0.5f
            indicador.translationY = 6f
            indicador.animate()
                .alpha(1f)
                .scaleX(1f)
                .translationY(0f)
                .setDuration(DOCK_MS)
                .setInterpolator(OvershootInterpolator(1.15f))
                .withLayer()
                .start()
        } else {
            indicador.animate()
                .alpha(0f)
                .scaleX(0.6f)
                .setDuration(RETORNO_MS)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun reiniciar(vista: View) {
        vista.alpha = 1f
        vista.scaleX = 1f
        vista.scaleY = 1f
        vista.translationX = 0f
        vista.translationY = 0f
    }

    fun reducido(vista: View): Boolean = try {
        Settings.Global.getFloat(
            vista.context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    } catch (_: Exception) {
        false
    }
}

