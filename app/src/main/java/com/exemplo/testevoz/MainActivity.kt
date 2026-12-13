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
    private var isTtsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)

        val edtTexto = findViewById<EditText>(R.id.edtTexto)
        val btnFalar = findViewById<Button>(R.id.btnFalar)

        btnFalar.setOnClickListener {
            val texto = edtTexto.text.toString().trim()
            if (texto.isEmpty()) {
                Toast.makeText(this, "Escreve algum texto primeiro", Toast.LENGTH_SHORT).show()
            } else if (!isTtsReady) {
                Toast.makeText(this, "O motor de voz ainda está a iniciar...", Toast.LENGTH_SHORT).show()
            } else {
                tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "fala_id")
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("pt", "BR"))
            isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            if (!isTtsReady) {
                tts.language = Locale.getDefault()
                isTtsReady = true
            }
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
