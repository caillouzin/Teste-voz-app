package com.exemplo.testevoz

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.google.android.material.button.MaterialButton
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
    private lateinit var frameCameraContainer: View
    private var fotoCameraUri: Uri? = null
    private var cameraAtivaNoQuadrado = false
    private var imageCapture: ImageCapture? = null
    private var cameraControlAtual: CameraControl? = null
    private var zoomMinimo = 1.0f
    private var zoomMaximo = 4.0f
    private var indiceAlturaEnquadramento = 0
    private val alturasEnquadramentoDp = listOf(300, 380, 220)
    private val nomesAlturaEnquadramento = listOf("Média", "Alta", "Baixa")

    private lateinit var switchBotaoFlutuante: Switch
    private var aguardandoPermissaoSobreposicao = false

    private val handlerAuto = Handler(Looper.getMainLooper())
    private var modoAutoAtivo = false
    private var intervaloAutoMs = 5000L
    private val opcoesIntervaloSegundos = listOf(3, 5, 8, 10, 15)

    private val opcoesRepeticoes = listOf(1, 2, 3)
    private var repeticoesTexto = 1
    private var ultimoTextoFalado: String? = null

    private val prefs by lazy {
        getSharedPreferences("prefs_leitor_voz", MODE_PRIVATE)
    }

    private val runnableProximaCaptura = Runnable {
        if (modoAutoAtivo && !isFinishing && !isDestroyed) {
            if (cameraAtivaNoQuadrado) {
                capturarFotoDoQuadrado()
            } else {
                verificarPermissaoEAbrirCameraNoQuadrado()
            }
        }
    }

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
                if (modoAutoAtivo) {
                    agendarProximaCaptura()
                }
            } else {
                modoAutoAtivo = false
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
        savedInstanceState?.getString("texto_atual")?.let {
            edtTexto.setText(it)
        }

        previewCamera = findViewById(R.id.previewCamera)
        previewCamera.scaleType = PreviewView.ScaleType.FIT_CENTER
        imgPreview = findViewById(R.id.imgPreview)
        imgPreview.scaleType = ImageView.ScaleType.FIT_CENTER
        cardImagem = findViewById(R.id.cardImagem)
        frameCameraContainer = findViewById(R.id.frameCameraContainer)
        spinnerVoz = findViewById(R.id.spinnerVoz)

        val switchModoNoturno = findViewById<Switch>(R.id.switchModoNoturno)
        val modoNoturnoSalvo = prefs.getBoolean("modo_noturno", false)
        switchModoNoturno.isChecked = modoNoturnoSalvo
        aplicarTemaManual(modoNoturnoSalvo)

        switchModoNoturno.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("modo_noturno", isChecked).apply()
            aplicarTemaManual(isChecked)
        }

        switchBotaoFlutuante = findViewById(R.id.switchBotaoFlutuante)
        switchBotaoFlutuante.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                ativarBotaoFlutuante()
            } else {
                pararBotaoFlutuante()
            }
        }

        val txtZoomLabel = findViewById<TextView>(R.id.txtZoomLabel)
        val seekZoomCamera = findViewById<SeekBar>(R.id.seekZoomCamera)
        val btnAlturaEnquadramento = findViewById<Button>(R.id.btnAlturaEnquadramento)

        seekZoomCamera.max = 100
        seekZoomCamera.progress = 0

        seekZoomCamera.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val proporcao = progress / 100f
                val zoomAlvo = zoomMinimo + (zoomMaximo - zoomMinimo) * proporcao
                txtZoomLabel.text = String.format(Locale.getDefault(), "Zoom: %.1fx", zoomAlvo)
                cameraControlAtual?.setZoomRatio(zoomAlvo)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnAlturaEnquadramento.setOnClickListener {
            indiceAlturaEnquadramento = (indiceAlturaEnquadramento + 1) % alturasEnquadramentoDp.size
            val novaAlturaDp = alturasEnquadramentoDp[indiceAlturaEnquadramento]
            val params = frameCameraContainer.layoutParams
            params.height = (novaAlturaDp * resources.displayMetrics.density).toInt()
            frameCameraContainer.layoutParams = params
            btnAlturaEnquadramento.text = "Altura: ${nomesAlturaEnquadramento[indiceAlturaEnquadramento]}"
        }

        val btnFalar = findViewById<Button>(R.id.btnFalar)
        val btnTirarFoto = findViewById<Button>(R.id.btnTirarFoto)
        val btnLerImagem = findViewById<Button>(R.id.btnLerImagem)
        val btnLimpar = findViewById<Button>(R.id.btnLimpar)
        val switchModoAuto = findViewById<Switch>(R.id.switchModoAuto)
        val spinnerIntervalo = findViewById<Spinner>(R.id.spinnerIntervalo)
        val spinnerRepeticoes = findViewById<Spinner>(R.id.spinnerRepeticoes)

        val txtTomLabel = findViewById<TextView>(R.id.txtTomLabel)
        val seekTom = findViewById<SeekBar>(R.id.seekTom)
        val txtVelocidadeLabel = findViewById<TextView>(R.id.txtVelocidadeLabel)
        val seekVelocidade = findViewById<SeekBar>(R.id.seekVelocidade)
        val txtVolumeLabel = findViewById<TextView>(R.id.txtVolumeLabel)
        val seekVolume = findViewById<SeekBar>(R.id.seekVolume)

        val labelsIntervalo = opcoesIntervaloSegundos.map { "$it segundos" }
        spinnerIntervalo.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labelsIntervalo
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerIntervalo.setSelection(1)

        spinnerIntervalo.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                val segundos = opcoesIntervaloSegundos.getOrNull(position) ?: 5
                intervaloAutoMs = segundos * 1000L
                if (modoAutoAtivo) {
                    agendarProximaCaptura()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val labelsRepeticoes = opcoesRepeticoes.map { qtd ->
            if (qtd == 1) "1 vez" else "$qtd vezes"
        }
        spinnerRepeticoes.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labelsRepeticoes
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerRepeticoes.setSelection(0)

        spinnerRepeticoes.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                repeticoesTexto = opcoesRepeticoes.getOrNull(position) ?: 1
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        switchModoAuto.setOnCheckedChangeListener { _, isChecked ->
            modoAutoAtivo = isChecked
            if (isChecked) {
                if (!cameraAtivaNoQuadrado) {
                    verificarPermissaoEAbrirCameraNoQuadrado()
                } else {
                    capturarFotoDoQuadrado()
                }
                Toast.makeText(this, "Modo automático ativado", Toast.LENGTH_SHORT).show()
            } else {
                cancelarAgendamentoAuto()
                if (::tts.isInitialized) {
                    tts.stop()
                }
                Toast.makeText(this, "Modo automático desligado", Toast.LENGTH_SHORT).show()
            }
        }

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
                falarTextoAtual(texto, forcarRepeticao = true)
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
            cancelarAgendamentoAuto()
            modoAutoAtivo = false
            switchModoAuto.isChecked = false
            ultimoTextoFalado = null
            if (::tts.isInitialized) {
                tts.stop()
            }
            try {
                ProcessCameraProvider.getInstance(this).get().unbindAll()
            } catch (_: Exception) {
            }
            cameraAtivaNoQuadrado = false
            cameraControlAtual = null
            imageCapture = null
            edtTexto.setText("")
            previewCamera.visibility = View.GONE
            imgPreview.visibility = View.GONE
            imgPreview.setImageURI(null)
            cardImagem.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        if (aguardandoPermissaoSobreposicao) {
            aguardandoPermissaoSobreposicao = false
            if (Settings.canDrawOverlays(this)) {
                iniciarServicoBotaoFlutuante()
            } else {
                switchBotaoFlutuante.isChecked = false
                Toast.makeText(
                    this,
                    "Permissão de sobreposição não concedida",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun ativarBotaoFlutuante() {
        if (!Settings.canDrawOverlays(this)) {
            aguardandoPermissaoSobreposicao = true
            Toast.makeText(
                this,
                "Ative 'Exibir sobre outros apps' e volte ao app",
                Toast.LENGTH_LONG
            ).show()
            val intentPermissao = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intentPermissao)
            return
        }
        iniciarServicoBotaoFlutuante()
    }

    private fun iniciarServicoBotaoFlutuante() {
        val intentServico = Intent(this, BotaoFlutuanteService::class.java)
        ContextCompat.startForegroundService(this, intentServico)
        Toast.makeText(this, "Botão flutuante ativado!", Toast.LENGTH_SHORT).show()
    }

    private fun pararBotaoFlutuante() {
        stopService(Intent(this, BotaoFlutuanteService::class.java))
        Toast.makeText(this, "Botão flutuante desativado", Toast.LENGTH_SHORT).show()
    }

    private fun aplicarTemaManual(noturno: Boolean) {
        val fundoTela = Color.parseColor(if (noturno) "#0B0F19" else "#EEF2F6")
        val fundoCard = Color.parseColor(if (noturno) "#161B26" else "#FFFFFF")
        val bordaCard = Color.parseColor(if (noturno) "#262F40" else "#E2E8F0")
        val textoPrincipal = Color.parseColor(if (noturno) "#F8FAFC" else "#0F172A")
        val textoSecundario = Color.parseColor(if (noturno) "#94A3B8" else "#475569")
        val textoLabel = Color.parseColor(if (noturno) "#E2E8F0" else "#334155")
        val hintTexto = Color.parseColor(if (noturno) "#64748B" else "#94A3B8")
        val caixaInterna = Color.parseColor(if (noturno) "#1E2636" else "#F8FAFC")
        val campoEdtCor = Color.parseColor(if (noturno) "#0F1420" else "#FFFFFF")

        findViewById<ScrollView>(R.id.scrollPrincipal).setBackgroundColor(fundoTela)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = fundoTela
            WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightStatusBars = !noturno
        }

        findViewById<TextView>(R.id.txtTituloApp).setTextColor(textoPrincipal)
        findViewById<TextView>(R.id.txtSubtituloApp).setTextColor(textoSecundario)
        findViewById<TextView>(R.id.txtLabelModoNoturno).setTextColor(textoPrincipal)
        findViewById<TextView>(R.id.txtLabelFlutuante).setTextColor(textoPrincipal)
        findViewById<TextView>(R.id.txtZoomLabel).setTextColor(textoLabel)

        listOf(
            R.id.cardModoNoturno,
            R.id.cardImagem,
            R.id.cardTexto,
            R.id.cardAuto,
            R.id.cardVoz
        ).forEach { id ->
            findViewById<MaterialCardView>(id).apply {
                setCardBackgroundColor(fundoCard)
                strokeColor = bordaCard
            }
        }

        listOf(R.id.txtSecaoTexto, R.id.txtSecaoAuto, R.id.txtSecaoVoz).forEach { id ->
            findViewById<TextView>(id).setTextColor(textoSecundario)
        }

        listOf(
            R.id.txtTituloModoAuto,
            R.id.txtLabelIntervalo,
            R.id.txtLabelRepeticoes,
            R.id.txtLabelVoz,
            R.id.txtTomLabel,
            R.id.txtVelocidadeLabel,
            R.id.txtVolumeLabel
        ).forEach { id ->
            findViewById<TextView>(id).setTextColor(textoLabel)
        }
        findViewById<TextView>(R.id.txtDescModoAuto).setTextColor(textoSecundario)

        edtTexto.setTextColor(textoPrincipal)
        edtTexto.setHintTextColor(hintTexto)
        edtTexto.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f * resources.displayMetrics.density
            setColor(campoEdtCor)
            setStroke((1f * resources.displayMetrics.density).toInt(), bordaCard)
        }

        val criarCaixaSpinner = {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * resources.displayMetrics.density
                setColor(caixaInterna)
                setStroke((1f * resources.displayMetrics.density).toInt(), bordaCard)
            }
        }

        findViewById<LinearLayout>(R.id.boxSwitchAuto).background = criarCaixaSpinner()
        findViewById<Spinner>(R.id.spinnerIntervalo).background = criarCaixaSpinner()
        findViewById<Spinner>(R.id.spinnerRepeticoes).background = criarCaixaSpinner()
        spinnerVoz.background = criarCaixaSpinner()

        findViewById<MaterialButton>(R.id.btnLerImagem).apply {
            setBackgroundColor(Color.parseColor(if (noturno) "#1E293B" else "#E2E8F0"))
            setTextColor(Color.parseColor(if (noturno) "#E2E8F0" else "#1E293B"))
        }

        findViewById<MaterialButton>(R.id.btnAlturaEnquadramento).apply {
            setBackgroundColor(Color.parseColor(if (noturno) "#1E293B" else "#E2E8F0"))
            setTextColor(Color.parseColor(if (noturno) "#E2E8F0" else "#1E293B"))
        }

        findViewById<MaterialButton>(R.id.btnLimpar).apply {
            setBackgroundColor(Color.parseColor(if (noturno) "#451A1A" else "#FEE2E2"))
            setTextColor(Color.parseColor(if (noturno) "#FCA5A5" else "#991B1B"))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::edtTexto.isInitialized) {
            outState.putString("texto_atual", edtTexto.text.toString())
        }
    }

    private fun agendarProximaCaptura() {
        handlerAuto.removeCallbacks(runnableProximaCaptura)
        if (modoAutoAtivo && !isFinishing && !isDestroyed) {
            handlerAuto.postDelayed(runnableProximaCaptura, intervaloAutoMs)
        }
    }

    private fun cancelarAgendamentoAuto() {
        handlerAuto.removeCallbacks(runnableProximaCaptura)
    }

    private fun falarTextoAtual(texto: String, forcarRepeticao: Boolean = false) {
        if (texto.isBlank() || !isTtsReady) return
        if (!forcarRepeticao && texto == ultimoTextoFalado) {
            return
        }

        ultimoTextoFalado = texto
        vozSelecionada?.let { aplicarVozAtual(it) }
        tts.setPitch(tomFala)
        tts.setSpeechRate(velocidadeFala)
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFala)
        }

        val totalRepeticoes = repeticoesTexto.coerceAtLeast(1)
        for (i in 0 until totalRepeticoes) {
            val modoFila = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts.speak(texto, modoFila, params, "fala_id_$i")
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
                previewCamera.scaleType = PreviewView.ScaleType.FIT_CENTER
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewCamera.surfaceProvider)
                }
                imageCapture = ImageCapture.Builder().build()

                val seletorCamera = CameraSelector.DEFAULT_BACK_CAMERA
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(this, seletorCamera, preview, imageCapture)
                cameraControlAtual = camera.cameraControl
                val zoomState = camera.cameraInfo.zoomState.value
                if (zoomState != null) {
                    zoomMinimo = zoomState.minZoomRatio
                    zoomMaximo = zoomState.maxZoomRatio.coerceAtMost(8.0f)
                }

                cameraAtivaNoQuadrado = true
                cardImagem.visibility = View.VISIBLE
                imgPreview.visibility = View.GONE
                previewCamera.visibility = View.VISIBLE
            } catch (e: Exception) {
                cameraAtivaNoQuadrado = false
                cameraControlAtual = null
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
            if (modoAutoAtivo) {
                agendarProximaCaptura()
            }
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
                        if (modoAutoAtivo) {
                            agendarProximaCaptura()
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Erro ao preparar captura: ${e.localizedMessage ?: "falha"}",
                Toast.LENGTH_LONG
            ).show()
            if (modoAutoAtivo) {
                agendarProximaCaptura()
            }
        }
    }

    private fun exibirImagemEmQuadrado(uri: Uri) {
        cardImagem.visibility = View.VISIBLE
        imgPreview.visibility = View.VISIBLE
        imgPreview.scaleType = ImageView.ScaleType.FIT_CENTER
        imgPreview.post {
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
                        if (modoAutoAtivo) {
                            agendarProximaCaptura()
                        }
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
                    if (modoAutoAtivo) {
                        agendarProximaCaptura()
                    }
                }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Não foi possível abrir a imagem: ${e.localizedMessage ?: "erro"}",
                Toast.LENGTH_LONG
            ).show()
            if (modoAutoAtivo) {
                agendarProximaCaptura()
            }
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
                    if (modoAutoAtivo) {
                        falarTextoAtual(resultadoFinal, forcarRepeticao = false)
                        agendarProximaCaptura()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Erro na tradução online: ${e.localizedMessage ?: "sem ligação"}",
                        Toast.LENGTH_LONG
                    ).show()
                    if (modoAutoAtivo) {
                        agendarProximaCaptura()
                    }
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
        cancelarAgendamentoAuto()
        reconhecedorTexto.close()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
