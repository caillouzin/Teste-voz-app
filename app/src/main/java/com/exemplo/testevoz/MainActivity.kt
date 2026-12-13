package com.exemplo.testevoz

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.card.MaterialCardView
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

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var spinnerVoz: Spinner
    private var isTtsReady = false
    private var volumeFala = 1.0f
    private var velocidadeFala = 1.0f
    private var tomFala = 1.0f
    private var vozesDisponiveis: List<Voice> = emptyList()
    private var vozSelecionada: Voice? = null

    private lateinit var edtTexto: EditText
    private lateinit var previewCamera: PreviewView
    private lateinit var imgPreview: ImageView
    private lateinit var cardImagem: MaterialCardView
    private var fotoCameraUri: Uri? = null
    private var cameraAtivaNoQuadrado = false
    private var imageCapture: ImageCapture? = null

    private val reconhecedorTexto by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val selecionarImagemLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                cameraAtivaNoQuadrado = false
                previewCamera.visibility = View.GONE
                exibirImagemEmQuadrado(uri)
                reconhecerTextoDaImagem(uri)
            } else {
                Toast.makeText(this, "Nenhuma imagem selecionada", Toast.LENGTH_SHORT).show()
            }
        }

    private val pedirPermissaoCameraLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { concedida: Boolean ->
            if (concedida) {
                iniciarCameraNoQuadrado()
            } else {
                Toast.makeText(
                    this,
                    "Permissão de câmera negada para tirar fotos",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)

        edtTexto = findViewById(R.id.edtTexto)
        previewCamera = findViewById(R.id.previewCamera)
        imgPreview = findViewById(R.id.imgPreview)
        cardImagem = findViewById(R.id.cardImagem)
        spinnerVoz = findViewById(R.id.spinnerVoz)

        val btnFalar = findViewById<Button>(R.id.btnFalar)
        val btnTirarFoto = findViewById<Button>(R.id.btnTirarFoto)
        val btnLerImagem = findViewById<Button>(R.id.btnLerImagem)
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
                tomFala = (progress.coerceAtLeast(50)) / 100f
                txtTomLabel.text =
                    String.format(Locale.getDefault(), "Tom da voz: %.1fx", tomFala)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        seekVelocidade.max = 200
        seekVelocidade.progress = 100
        velocidadeFala = 1.0f

        seekVelocidade.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                velocidadeFala = (progress.coerceAtLeast(50)) / 100f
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
                vozSelecionada?.let { aplicarVozAtual(it) }
                tts.setPitch(tomFala)
                tts.setSpeechRate(velocidadeFala)
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFala)
                }
                tts.speak(texto, TextToSpeech.QUEUE_FLUSH, params, "fala_id")
            }
        }

        btnTirarFoto.setOnClickListener {
            if (!cameraAtivaNoQuadrado) {
                verificarPermissaoEAbrirCameraNoQuadrado()
            } else {
                capturarFotoDoQuadrado()
            }
        }

        btnLerImagem.setOnClickListener {
            selecionarImagemLauncher.launch("image/*")
        }

        btnLimpar.setOnClickListener {
            if (::tts.isInitialized) {
                tts.stop()
            }
            try {
                ProcessCameraProvider.getInstance(this).get().unbindAll()
            } catch (_: Exception) {
            }
            cameraAtivaNoQuadrado = false
            imageCapture = null
            edtTexto.setText("")
            previewCamera.visibility = View.GONE
            imgPreview.visibility = View.GONE
            imgPreview.setImageURI(null)
            cardImagem.visibility = View.GONE
        }
    }

    private fun verificarPermissaoEAbrirCameraNoQuadrado() {
        val temPermissao = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (temPermissao) {
            iniciarCameraNoQuadrado()
        } else {
            pedirPermissaoCameraLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun iniciarCameraNoQuadrado() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewCamera.surfaceProvider)
                }
                imageCapture = ImageCapture.Builder().build()

                val seletorCamera = CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, seletorCamera, preview, imageCapture)

                cameraAtivaNoQuadrado = true
                cardImagem.visibility = View.VISIBLE
                imgPreview.visibility = View.GONE
                previewCamera.visibility = View.VISIBLE
            } catch (e: Exception) {
                cameraAtivaNoQuadrado = false
                Toast.makeText(
                    this,
                    "Erro ao iniciar câmera no quadrado: ${e.localizedMessage ?: "falha"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun capturarFotoDoQuadrado() {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "Câmera ainda não está pronta", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val pastaImagens = File(cacheDir, "images").apply {
                if (!exists()) mkdirs()
            }
            val ficheiroFoto = File(pastaImagens, "captura_ocr.jpg")
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                ficheiroFoto
            )
            fotoCameraUri = uri

            val opcoesSaida = ImageCapture.OutputFileOptions.Builder(ficheiroFoto).build()

            capture.takePicture(
                opcoesSaida,
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        reconhecerTextoDaImagem(uri)
                        iniciarCameraNoQuadrado()
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Toast.makeText(
                            this@MainActivity,
                            "Erro ao capturar foto: ${exception.localizedMessage ?: "falha"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Erro ao preparar captura: ${e.localizedMessage ?: "falha"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun exibirImagemEmQuadrado(uri: Uri) {
        cardImagem.visibility = View.VISIBLE
        imgPreview.visibility = View.VISIBLE
        imgPreview.post {
            val lado = imgPreview.width
            if (lado > 0) {
                val params = imgPreview.layoutParams
                params.height = lado
                imgPreview.layoutParams = params
            }
            imgPreview.setImageDrawable(null)
            imgPreview.setImageURI(uri)
            imgPreview.invalidate()
        }
    }

    private fun aplicarVozAtual(voz: Voice) {
        try {
            tts.language = voz.locale
            tts.voice = voz
        } catch (_: Exception) {
        }
    }

    private fun configurarVozesDisponiveis() {
        val todasVozes = tts.voices?.toList().orEmpty()
        val vozesPt = todasVozes.filter { voz ->
            voz.locale.language.equals("pt", ignoreCase = true)
        }

        vozesDisponiveis = if (vozesPt.isNotEmpty()) {
            vozesPt.sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenByDescending { it.locale.country.equals("BR", ignoreCase = true) }
                    .thenBy { it.name }
            )
        } else {
            todasVozes.sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )
        }

        if (vozesDisponiveis.isEmpty()) {
            spinnerVoz.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                listOf("Voz padrão do sistema")
            ).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            return
        }

        val nomesVozes = vozesDisponiveis.mapIndexed { index, voz ->
            val regiao = voz.locale.country.takeIf { it.isNotBlank() }?.let { "-$it" }.orEmpty()
            val modo = if (voz.isNetworkConnectionRequired) "online" else "local"
            "Voz ${index + 1}: ${voz.locale.language}$regiao ($modo)"
        }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            nomesVozes
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerVoz.adapter = adapter

        val indiceInicial = 0
        spinnerVoz.setSelection(indiceInicial)
        vozSelecionada = vozesDisponiveis.getOrNull(indiceInicial)
        vozSelecionada?.let { aplicarVozAtual(it) }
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
        Toast.makeText(this, "A traduzir online...", Toast.LENGTH_SHORT).show()

        val blocos = dividirEmBlocos(textoOriginal, 400)

        Thread {
            try {
                val traducaoCompleta = StringBuilder()

                for (bloco in blocos) {
                    val textoCodificado = URLEncoder.encode(bloco, "UTF-8")
                    val url = URL("https://api.mymemory.translated.net/get?q=$textoCodificado&langpair=en|pt")
                    val conexao = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 10000
                        readTimeout = 10000
                    }

                    try {
                        val codigo = conexao.responseCode
                        if (codigo !in 200..299) {
                            throw Exception("HTTP $codigo")
                        }

                        val resposta = BufferedReader(InputStreamReader(conexao.inputStream)).use { reader ->
                            reader.readText()
                        }

                        val json = JSONObject(resposta)
                        val responseData = json.optJSONObject("responseData")
                        val traduzido = responseData?.optString("translatedText", "")?.trim().orEmpty()

                        if (traduzido.isEmpty()) {
                            throw Exception("Resposta vazia da API")
                        }

                        if (traducaoCompleta.isNotEmpty()) {
                            traducaoCompleta.append("\n")
                        }
                        traducaoCompleta.append(traduzido)
                    } finally {
                        conexao.disconnect()
                    }
                }

                val resultadoFinal = traducaoCompleta.toString()
                runOnUiThread {
                    edtTexto.setText(resultadoFinal)
                    Toast.makeText(this, "Texto traduzido!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Erro na tradução online: ${e.localizedMessage ?: "sem ligação"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun dividirEmBlocos(texto: String, limiteChars: Int): List<String> {
        if (texto.length <= limiteChars) return listOf(texto)

        val linhas = texto.split("\n")
        val blocos = mutableListOf<String>()
        val atual = StringBuilder()

        for (linha in linhas) {
            val candidato = if (atual.isEmpty()) linha else "${atual}\n$linha"
            if (candidato.length <= limiteChars) {
                atual.clear()
                atual.append(candidato)
            } else {
                if (atual.isNotEmpty()) {
                    blocos.add(atual.toString())
                    atual.clear()
                }
                if (linha.length <= limiteChars) {
                    atual.append(linha)
                } else {
                    var inicio = 0
                    while (inicio < linha.length) {
                        val fim = (inicio + limiteChars).coerceAtMost(linha.length)
                        blocos.add(linha.substring(inicio, fim))
                        inicio = fim
                    }
                }
            }
        }

        if (atual.isNotEmpty()) {
            blocos.add(atual.toString())
        }

        return blocos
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
            configurarVozesDisponiveis()
        }
    }

    override fun onDestroy() {
        reconhecedorTexto.close()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
