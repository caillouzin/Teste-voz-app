package com.exemplo.testevoz

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

class CapturaFlutuanteActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var previewView: PreviewView
    private lateinit var txtStatus: TextView
    private var imageCapture: ImageCapture? = null
    private lateinit var tts: TextToSpeech
    private var ttsPronto = false
    private var jaCapturou = false
    private val handler = Handler(Looper.getMainLooper())

    private val reconhecedorTexto by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val raiz = FrameLayout(this).apply {
            setBackgroundColor(0x88000000.toInt())
        }

        val caixa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF161B26.toInt())
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        txtStatus = TextView(this).apply {
            text = "Aponte para a placa..."
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 15f
        }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (260 * resources.displayMetrics.density).toInt()
            ).apply {
                topMargin = (10 * resources.displayMetrics.density).toInt()
            }
        }

        val linhaBotoes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
            }
        }

        val btnCapturar = Button(this).apply {
            text = "Ler agora"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { capturarETraduzir() }
        }

        val btnFechar = Button(this).apply {
            text = "Fechar"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { finish() }
        }

        linhaBotoes.addView(btnCapturar)
        linhaBotoes.addView(btnFechar)

        caixa.addView(txtStatus)
        caixa.addView(previewView)
        caixa.addView(linhaBotoes)

        raiz.addView(
            caixa,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                val m = (18 * resources.displayMetrics.density).toInt()
                setMargins(m, m, m, m)
            }
        )

        setContentView(raiz)
        iniciarCamera()
    }

    private fun iniciarCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                previewView.scaleType = PreviewView.ScaleType.FIT_CENTER
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                imageCapture = ImageCapture.Builder().build()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)

                handler.postDelayed({
                    if (!jaCapturou && !isFinishing) {
                        capturarETraduzir()
                    }
                }, 1200)
            } catch (e: Exception) {
                Toast.makeText(this, "Erro na câmera: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun capturarETraduzir() {
        if (jaCapturou) return
        val capture = imageCapture ?: return
        jaCapturou = true
        txtStatus.text = "Lendo texto da placa..."

        val arquivo = File(cacheDir, "placa_flutuante.jpg")
        val opcoes = ImageCapture.OutputFileOptions.Builder(arquivo).build()

        capture.takePicture(
            opcoes,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    processarOcr(arquivo)
                }

                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(
                        this@CapturaFlutuanteActivity,
                        "Falha ao capturar: ${exception.localizedMessage}",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
            }
        )
    }

    private fun processarOcr(arquivo: File) {
        try {
            val imagem = InputImage.fromFilePath(this, Uri.fromFile(arquivo))
            reconhecedorTexto.process(imagem)
                .addOnSuccessListener { visao ->
                    val texto = visao.text.trim()
                    if (texto.isEmpty()) {
                        Toast.makeText(this, "Nenhum texto encontrado", Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        txtStatus.text = "Traduzindo..."
                        traduzirEFalar(texto)
                    }
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Erro no OCR", Toast.LENGTH_SHORT).show()
                    finish()
                }
        } catch (_: Exception) {
            finish()
        }
    }

    private fun traduzirEFalar(textoOriginal: String) {
        Thread {
            try {
                val codificado = URLEncoder.encode(textoOriginal, "UTF-8")
                val url = URL("https://api.mymemory.translated.net/get?q=$codificado&langpair=en|pt")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val resposta = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                conn.disconnect()

                val traduzido = JSONObject(resposta)
                    .optJSONObject("responseData")
                    ?.optString("translatedText", "")
                    ?.trim()
                    .orEmpty()

                val finalTexto = if (traduzido.isNotEmpty()) traduzido else textoOriginal

                runOnUiThread {
                    txtStatus.text = finalTexto
                    Toast.makeText(this, finalTexto, Toast.LENGTH_LONG).show()
                    if (ttsPronto) {
                        tts.speak(finalTexto, TextToSpeech.QUEUE_FLUSH, null, "fala_placa")
                    }
                    handler.postDelayed({
                        if (!isFinishing) finish()
                    }, 3500)
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, textoOriginal, Toast.LENGTH_LONG).show()
                    if (ttsPronto) {
                        tts.speak(textoOriginal, TextToSpeech.QUEUE_FLUSH, null, "fala_placa")
                    }
                    handler.postDelayed({
                        if (!isFinishing) finish()
                    }, 3000)
                }
            }
        }.start()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("pt", "BR")
            ttsPronto = true
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        reconhecedorTexto.close()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
