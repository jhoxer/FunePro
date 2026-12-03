package com.funeingresos.app

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast

class CalculadoraTasaDialog(context: Context) : Dialog(context, TemaApp.estiloDialogo(context)) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calculadora_tasa)
        AnimacionApp.vincularPulsos(findViewById(android.R.id.content))

        window?.let { ventana ->
            val metricas = context.resources.displayMetrics
            ventana.setLayout((metricas.widthPixels * 0.90).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
            ventana.setGravity(Gravity.CENTER)
            ventana.setDimAmount(0.42f)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                ventana.setBackgroundBlurRadius(28)
            }
            ventana.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        setCanceledOnTouchOutside(true)

        val bloque = findViewById<View>(R.id.calc_bloque)
        val calculadora = CalculadoraFune(
            raiz = bloque,
            contexto = context,
            alCopiar = { valor, etiqueta ->
                Toast.makeText(
                    context,
                    context.getString(R.string.monto_copiado, "$etiqueta $valor"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
        calculadora.botonPlegar.visibility = View.GONE
        calculadora.conectar()

        val prefs = context.getSharedPreferences("tasas_funerarios", Context.MODE_PRIVATE)
        calculadora.setTasas(
            prefs.getFloat("tasa_dolar", 0f).toDouble(),
            prefs.getFloat("tasa_euro", 0f).toDouble(),
            prefs.getFloat("tasa_usdt", 0f).toDouble()
        )
    }
}

