package com.exemplo.testevoz

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private var ttsPronto = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)

        val edtTexto = findViewById<EditText>(R.id.edtTexto)
        val btnFalar = findViewById<Button>(R.id.btnFalar)

        btnFalar.setOnClickListener {
            val texto = edtTexto.text.toString().trim()
            if (texto.isEmpty()) {
                Toast.makeText(this, "Digite algum texto primeiro", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!ttsPronto) {
                Toast.makeText(this, "Voz ainda carregando...", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "ID_TESTE")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val resultado = tts.setLanguage(Locale("pt", "BR"))
            ttsPronto = resultado != TextToSpeech.LANG_MISSING_DATA &&
                resultado != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onDestroy() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
