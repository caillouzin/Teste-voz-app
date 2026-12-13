package com.exemplo.testevoz

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.card.MaterialCardView
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private var isTtsReady = false
    private lateinit var edtTexto: EditText
    private lateinit var imgPreview: ImageView
    private lateinit var cardImagem: MaterialCardView

    private val reconhecedorTexto by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val tradutorEnPt: Translator by lazy {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.PORTUGUESE)
            .build()
        Translation.getClient(options)
    }

    private val selecionarImagemLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                imgPreview.setImageURI(uri)
                cardImagem.visibility = View.VISIBLE
                reconhecerTextoDaImagem(uri)
            } else {
                Toast.makeText(this, "Nenhuma imagem selecionada", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)

        edtTexto = findViewById(R.id.edtTexto)
        imgPreview = findViewById(R.id.imgPreview)
        cardImagem = findViewById(R.id.cardImagem)
        val btnFalar = findViewById<Button>(R.id.btnFalar)
        val btnLerImagem = findViewById<Button>(R.id.btnLerImagem)
        val btnLimpar = findViewById<Button>(R.id.btnLimpar)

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

        btnLerImagem.setOnClickListener {
            selecionarImagemLauncher.launch("image/*")
        }

        btnLimpar.setOnClickListener {
            if (::tts.isInitialized) {
                tts.stop()
            }
            edtTexto.setText("")
            cardImagem.visibility = View.GONE
            imgPreview.setImageURI(null)
        }
    }

    private fun reconhecerTextoDaImagem(uri: Uri) {
        try {
            val imagem = InputImage.fromFilePath(this, uri)
            Toast.makeText(this, "A ler texto da imagem...", Toast.LENGTH_SHORT).show()

            reconhecedorTexto.process(imagem)
                .addOnSuccessListener { visionText ->
                    val textoExtraido = visionText.text.trim()
                    if (textoExtraido.isEmpty()) {
                        Toast.makeText(
                            this,
                            "Nenhum texto encontrado na imagem",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        edtTexto.setText(textoExtraido)
                        traduzirParaPortugues(textoExtraido)
                    }
                }
                .addOnFailureListener { erro ->
                    Toast.makeText(
                        this,
                        "Erro no OCR: ${erro.localizedMessage ?: "falha ao ler imagem"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Não foi possível abrir a imagem: ${e.localizedMessage ?: "erro"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun traduzirParaPortugues(textoOriginal: String) {
        Toast.makeText(this, "A baixar/preparar tradutor...", Toast.LENGTH_SHORT).show()
        val condicoes = DownloadConditions.Builder()
            .build()

        tradutorEnPt.downloadModelIfNeeded(condicoes)
            .addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    val detalhe = task.exception?.localizedMessage
                        ?: task.exception?.message
                        ?: if (task.isCanceled) "download cancelado" else "sem conclusão"
                    Toast.makeText(
                        this,
                        "Falha no modelo: $detalhe",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnSuccessListener {
                tradutorEnPt.translate(textoOriginal)
                    .addOnSuccessListener { textoTraduzido ->
                        edtTexto.setText(textoTraduzido)
                        Toast.makeText(this, "Texto traduzido!", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { erro ->
                        Toast.makeText(
                            this,
                            "Erro na tradução: ${erro.localizedMessage ?: "falha"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
            .addOnFailureListener { erro ->
                Toast.makeText(
                    this,
                    "Erro no modelo de idioma: ${erro.localizedMessage ?: "sem download"}",
                    Toast.LENGTH_LONG
                ).show()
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
        reconhecedorTexto.close()
        tradutorEnPt.close()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
