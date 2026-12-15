package com.exemplo.testevoz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class BotaoFlutuanteService : Service() {

    private lateinit var windowManager: WindowManager
    private var botaoFlutuante: View? = null
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val canalId = "canal_botao_flutuante"

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        criarCanalNotificacao()
        startForeground(101, criarNotificacao())
        exibirBotaoFlutuante()
    }

    private fun criarCanalNotificacao() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                canalId,
                "Botão Flutuante de Tradução",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(canal)
        }
    }

    private fun criarNotificacao(): Notification {
        val intentAbrirApp = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intentAbrirApp,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, canalId)
            .setContentTitle("Tradutor flutuante ativo")
            .setContentText("Toque na bolha na tela para ler e traduzir uma placa")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun exibirBotaoFlutuante() {
        val tamanhoPx = (58 * resources.displayMetrics.density).toInt()

        val bolha = TextView(this).apply {
            text = "PT"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2563EB"))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.WHITE)
            }
            elevation = 10f
        }

        val tipoJanela = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            tamanhoPx,
            tamanhoPx,
            tipoJanela,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 300
        }

        var inicioX = 0
        var inicioY = 0
        var toqueX = 0f
        var toqueY = 0f
        var moveu = false

        bolha.setOnTouchListener { _, evento ->
            when (evento.action) {
                MotionEvent.ACTION_DOWN -> {
                    inicioX = layoutParams.x
                    inicioY = layoutParams.y
                    toqueX = evento.rawX
                    toqueY = evento.rawY
                    moveu = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (evento.rawX - toqueX).toInt()
                    val dy = (evento.rawY - toqueY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moveu = true
                    }
                    layoutParams.x = inicioX + dx
                    layoutParams.y = inicioY + dy
                    windowManager.updateViewLayout(bolha, layoutParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moveu) {
                        abrirCapturaRapida()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(bolha, layoutParams)
        botaoFlutuante = bolha
    }

    private fun abrirCapturaRapida() {
        val intent = Intent(this, CapturaFlutuanteActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    override fun onDestroy() {
        botaoFlutuante?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        botaoFlutuante = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
