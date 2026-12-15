package com.exemplo.testevoz

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var spinnerVoz: Spinner
    private lateinit var edtTexto: EditText

    private var isTtsReady = false
    private var volumeFala = 1.0f
    private var velocidadeFala = 1.0f
    private var tomFala = 1.0f
    private var vozesDisponiveis: List<Voice> = emptyList()
    private var vozSelecionada: Voice? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)

        edtTexto = findViewById(R.id.edtTexto)
        savedInstanceState?.getString("texto_atual")?.let {
            edtTexto.setText(it)
        }

        spinnerVoz = findViewById(R.id.spinnerVoz)

        val btnFalar = findViewById<Button>(R.id.btnFalar)
        val btnLimpar = findViewById<Button>(R.id.btnLimpar)

        val txtTomLabel = findViewById<TextView>(R.id.txtTomLabel)
        val seekTom = findViewById<SeekBar>(R.id.seekTom)
        val txtVelocidadeLabel = findViewById<TextView>(R.id.txtVelocidadeLabel)
        val seekVelocidade = findViewById<SeekBar>(R.id.seekVelocidade)
        val txtVolumeLabel = findViewById<TextView>(R.id.txtVolumeLabel)
        val seekVolume = findViewById<SeekBar>(R.id.seekVolume)

        spinnerVoz.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val voz = vozesDisponiveis.getOrNull(position)
                vozSelecionada = voz
                if (voz != null && isTtsReady) {
                    aplicarVozAtual(voz)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        seekTom.max = 150
        seekTom.progress = 100
        tomFala = 1.0f

        seekTom.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tomFala = progress.coerceAtLeast(50) / 100f
                txtTomLabel.text = String.format(Locale.getDefault(), "Tom da voz: %.1fx", tomFala)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekVelocidade.max = 200
        seekVelocidade.progress = 100
        velocidadeFala = 1.0f

        seekVelocidade.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                velocidadeFala = progress.coerceAtLeast(50) / 100f
                txtVelocidadeLabel.text =
                    String.format(Locale.getDefault(), "Velocidade da fala: %.1fx", velocidadeFala)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekVolume.max = 100
        seekVolume.progress = 100
        volumeFala = 1.0f

        seekVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                volumeFala = progress / 100f
                txtVolumeLabel.text = "Volume da fala: $progress%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnFalar.setOnClickListener {
            val texto = edtTexto.text.toString().trim()
            if (texto.isEmpty()) {
                Toast.makeText(this, "Escreve algum texto primeiro", Toast.LENGTH_SHORT).show()
            } else if (!isTtsReady) {
                Toast.makeText(this, "O motor de voz ainda está a iniciar...", Toast.LENGTH_SHORT).show()
            } else {
                falarTexto(texto)
            }
        }

        btnLimpar.setOnClickListener {
            edtTexto.setText("")
            if (::tts.isInitialized) {
                tts.stop()
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            val idiomaPadrao = Locale("pt", "BR")
            val resultadoIdioma = tts.setLanguage(idiomaPadrao)
            if (resultadoIdioma == TextToSpeech.LANG_MISSING_DATA ||
                resultadoIdioma == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                tts.language = Locale.getDefault()
            }

            val vozes = tts.voices?.toList().orEmpty()
            vozesDisponiveis = vozes
            if (vozes.isNotEmpty()) {
                val nomesVozes = vozes.mapIndexed { index, voz ->
                    "${voz.locale.displayName} (${voz.name.takeLast(8).ifEmpty { "Voz ${index + 1}" }})"
                }
                spinnerVoz.adapter = ArrayAdapter(
                    this,
                    android.R.layout.simple_spinner_item,
                    nomesVozes
                ).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }

                val indicePt = vozes.indexOfFirst { it.locale.language.equals("pt", ignoreCase = true) }
                if (indicePt >= 0) {
                    spinnerVoz.setSelection(indicePt)
                    vozSelecionada = vozes[indicePt]
                    aplicarVozAtual(vozes[indicePt])
                }
            }
        } else {
            Toast.makeText(this, "Falha ao iniciar o motor de voz", Toast.LENGTH_SHORT).show()
        }
    }

    private fun aplicarVozAtual(voz: Voice) {
        if (!isTtsReady) return
        tts.voice = voz
    }

    private fun falarTexto(texto: String) {
        if (!isTtsReady) return
        vozSelecionada?.let { aplicarVozAtual(it) }
        tts.setPitch(tomFala)
        tts.setSpeechRate(velocidadeFala)

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFala)
        }
        tts.speak(texto, TextToSpeech.QUEUE_FLUSH, params, "fala_manual")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::edtTexto.isInitialized) {
            outState.putString("texto_atual", edtTexto.text.toString())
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
