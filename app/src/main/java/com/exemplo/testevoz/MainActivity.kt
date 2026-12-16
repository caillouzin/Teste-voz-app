package com.exemplo.testevoz

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.MotionEvent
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
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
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
    private lateinit var switchModoNoturno: Switch
    private lateinit var btnLerImagem: MaterialButton
    private lateinit var btnLimpar: MaterialButton
    private var fotoCameraUri: Uri? = null
    private var cameraAtivaNoQuadrado = false
    private var imageCapture: ImageCapture? = null

    private val handlerAuto = Handler(Looper.getMainLooper())
    private var modoAutoAtivo = false
    private var intervaloAutoMs = 5000L
    private val opcoesIntervaloSegundos = listOf(3, 5, 8, 10, 15)

    private val opcoesRepeticoes = listOf(1, 2, 3)
    private var repeticoesTexto = 1
    private var ultimoTextoFalado: String? = null

    // Cache e controle de estabilidade/velocidade da tradução online
    private var ultimoTextoOrigemNormalizado: String = ""
    private var ultimaTraducaoGerada: String = ""
    private var traducaoEmAndamento: Boolean = false
    private var geracaoTraducao: Int = 0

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

        val raizScroll = findViewById<ScrollView>(R.id.scrollPrincipal)
        val paddingTopOriginal = raizScroll.paddingTop
        val paddingBottomOriginal = raizScroll.paddingBottom
        val folgaExtraTopo = (8f * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(raizScroll) { view, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                top = paddingTopOriginal + barras.top + folgaExtraTopo,
                bottom = paddingBottomOriginal + barras.bottom
            )
            insets
        }

        findViewById<TextView>(R.id.txtTituloApp)?.visibility = View.GONE
        findViewById<TextView>(R.id.txtSubtituloApp)?.visibility = View.GONE

        tts = TextToSpeech(this, this)

        edtTexto = findViewById(R.id.edtTexto)
        savedInstanceState?.getString("texto_atual")?.let {
            edtTexto.setText(it)
        }

        previewCamera = findViewById(R.id.previewCamera)
        previewCamera.scaleType = PreviewView.ScaleType.FIT_CENTER
        imgPreview = findViewById(R.id.imgPreview)
        cardImagem = findViewById(R.id.cardImagem)
        spinnerVoz = findViewById(R.id.spinnerVoz)

        val btnFalar = findViewById<Button>(R.id.btnFalar)
        val btnTirarFoto = findViewById<Button>(R.id.btnTirarFoto)
        btnLerImagem = findViewById(R.id.btnLerImagem)
        btnLimpar = findViewById(R.id.btnLimpar)

        configurarIconeBotao(btnTirarFoto, R.drawable.ic_camera, Color.WHITE)
        configurarIconeBotao(btnFalar, R.drawable.ic_volume, Color.WHITE)

        switchModoNoturno = findViewById(R.id.switchModoNoturno)
        val modoNoturnoSalvo = prefs.getBoolean("modo_noturno", false)
        switchModoNoturno.isChecked = modoNoturnoSalvo
        aplicarTemaManual(modoNoturnoSalvo)

        switchModoNoturno.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("modo_noturno", isChecked).apply()
            aplicarTemaManual(isChecked)
        }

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
                    cardImagem.visibility = View.VISIBLE
                    imgPreview.visibility = View.GONE
                    previewCamera.visibility = View.VISIBLE
                    agendarProximaCaptura()
                }
                Toast.makeText(
                    this,
                    "Modo automático ligado — aponta a câmera antes da leitura",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                cancelarAgendamentoAuto()
                traducaoEmAndamento = false
                geracaoTraducao++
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
            ultimoTextoOrigemNormalizado = ""
            ultimaTraducaoGerada = ""
            traducaoEmAndamento = false
            geracaoTraducao++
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
    private fun normalizarTextoComparacao(texto: String): String {
        return texto.trim().replace(Regex("\\s+"), " ").lowercase(Locale.getDefault())
    }

    private fun configurarIconeBotao(
        botao: Button,
        drawableRes: Int,
        corTint: Int
    ) {
        val icone = ContextCompat.getDrawable(this, drawableRes)?.mutate()?.apply {
            setTint(corTint)
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }

        if (botao is MaterialButton) {
            botao.icon = icone
            botao.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            botao.iconPadding = (8f * resources.displayMetrics.density).toInt()
        } else {
            botao.setCompoundDrawables(icone, null, null, null)
            botao.compoundDrawablePadding = (8f * resources.displayMetrics.density).toInt()
        }
    }

    private fun atualizarIconeModoNoturno(noturno: Boolean) {
        val drawableRes = if (noturno) R.drawable.ic_moon else R.drawable.ic_sun
        val icone = ContextCompat.getDrawable(this, drawableRes)?.mutate()?.apply {
            val corIcone = Color.parseColor(if (noturno) "#8CE8FF" else "#1D63DC")
            setTint(corIcone)
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }
        switchModoNoturno.setCompoundDrawables(icone, null, null, null)
        switchModoNoturno.compoundDrawablePadding = (8f * resources.displayMetrics.density).toInt()
    }

    private fun atualizarIconesBotoesTema(noturno: Boolean) {
        val corTextoLer = Color.parseColor(if (noturno) "#FFFFFF" else "#143D99")
        val corTextoLimpar = Color.parseColor(if (noturno) "#FCA5A5" else "#991B1B")

        configurarIconeBotao(btnLerImagem, R.drawable.ic_image, corTextoLer)
        configurarIconeBotao(btnLimpar, R.drawable.ic_delete, corTextoLimpar)
    }

    private fun aplicarTemaManual(noturno: Boolean) {
        val azulPrimario = Color.parseColor("#1D63DC")
        val azulSecundario = Color.parseColor("#143D99")
        val azulDestaque = Color.parseColor("#8CE8FF")

        val fundoTela = Color.parseColor(if (noturno) "#070D1A" else "#EBF2FC")
        val fundoCard = Color.parseColor(if (noturno) "#0F1A2E" else "#FFFFFF")
        val bordaCard = Color.parseColor(if (noturno) "#143D99" else "#C7D8F5")
        val textoPrincipal = Color.parseColor(if (noturno) "#F0F6FF" else "#0B1933")
        val textoSecundario = Color.parseColor(if (noturno) "#8BA3C7" else "#3B527A")
        val textoLabel = Color.parseColor(if (noturno) "#DCE8FA" else "#143D99")
        val hintTexto = Color.parseColor(if (noturno) "#5D769C" else "#6B82A8")
        val caixaInterna = Color.parseColor(if (noturno) "#14233D" else "#F4F8FF")
        val campoEdtCor = Color.parseColor(if (noturno) "#0B1324" else "#FFFFFF")

        findViewById<ScrollView>(R.id.scrollPrincipal).setBackgroundColor(fundoTela)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = fundoTela
            WindowCompat.getInsetsController(window, window.decorView)
                .isAppearanceLightStatusBars = !noturno
        }

        findViewById<TextView>(R.id.txtTituloApp)?.setTextColor(textoPrincipal)
        findViewById<TextView>(R.id.txtSubtituloApp)?.setTextColor(textoSecundario)
        findViewById<TextView>(R.id.txtLabelModoNoturno).setTextColor(textoPrincipal)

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
            findViewById<TextView>(id).setTextColor(if (noturno) azulDestaque else azulPrimario)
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
        spinnerIntervaloOrNull()?.background = criarCaixaSpinner()
        findViewById<Spinner>(R.id.spinnerRepeticoes).background = criarCaixaSpinner()
        spinnerVoz.background = criarCaixaSpinner()

        btnLerImagem.apply {
            setBackgroundColor(if (noturno) azulPrimario else azulDestaque)
            setTextColor(if (noturno) Color.WHITE else azulSecundario)
        }

        btnLimpar.apply {
            setBackgroundColor(Color.parseColor(if (noturno) "#3B151A" else "#FEE2E2"))
            setTextColor(Color.parseColor(if (noturno) "#FCA5A5" else "#991B1B"))
        }

        atualizarIconeModoNoturno(noturno)
        atualizarIconesBotoesTema(noturno)
    }

    private fun spinnerIntervaloOrNull(): Spinner? = findViewById(R.id.spinnerIntervalo)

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
                val camera = cameraProvider.bindToLifecycle(
                    this,
                    seletorCamera,
                    preview,
                    imageCapture
                )

                previewCamera.setOnTouchListener { view, event ->
                    if (event.action == MotionEvent.ACTION_UP) {
                        val ponto = previewCamera.meteringPointFactory.createPoint(event.x, event.y)
                        val acaoFoco = FocusMeteringAction.Builder(
                            ponto,
                            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                        ).build()
                        camera.cameraControl.startFocusAndMetering(acaoFoco)
                        Toast.makeText(this, "A focar...", Toast.LENGTH_SHORT).show()
                        view.performClick()
                    }
                    true
                }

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
            if (!modoAutoAtivo) {
                Toast.makeText(this, "A ler texto da imagem...", Toast.LENGTH_SHORT).show()
            }

            reconhecedorTexto.process(imagem)
                .addOnSuccessListener { visionText ->
                    val textoExtraido = visionText.text.trim()
                    if (textoExtraido.isEmpty()) {
                        if (!modoAutoAtivo) {
                            Toast.makeText(
                                this,
                                "Nenhum texto encontrado na imagem",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        if (modoAutoAtivo) {
                            agendarProximaCaptura()
                        }
                    } else {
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
        val textoLimpo = textoOriginal.trim()
        if (textoLimpo.isEmpty()) {
            if (modoAutoAtivo) agendarProximaCaptura()
            return
        }

        val chaveNormalizada = normalizarTextoComparacao(textoLimpo)

        if (chaveNormalizada == ultimoTextoOrigemNormalizado && ultimaTraducaoGerada.isNotBlank()) {
            edtTexto.setText(ultimaTraducaoGerada)
            if (modoAutoAtivo) {
                falarTextoAtual(ultimaTraducaoGerada, forcarRepeticao = false)
                agendarProximaCaptura()
            }
            return
        }

        if (traducaoEmAndamento) {
            if (modoAutoAtivo) agendarProximaCaptura()
            return
        }

        traducaoEmAndamento = true
        val geracaoAtual = ++geracaoTraducao

        if (!modoAutoAtivo) {
            Toast.makeText(this, "A traduzir online...", Toast.LENGTH_SHORT).show()
        }

        val blocos = dividirEmBlocos(textoLimpo, 700)

        Thread {
            try {
                val traducaoCompleta = StringBuilder()

                for (bloco in blocos) {
                    if (geracaoAtual != geracaoTraducao) {
                        throw InterruptedException("Traducao substituida por nova captura")
                    }

                    val textoCodificado = URLEncoder.encode(bloco, "UTF-8")
                    val url = URL("https://api.mymemory.translated.net/get?q=$textoCodificado&langpair=en|pt")
                    val conexao = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 5000
                        readTimeout = 6000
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

                val resultadoFinal = traducaoCompleta.toString().trim().ifEmpty { textoLimpo }
                runOnUiThread {
                    traducaoEmAndamento = false
                    if (isFinishing || isDestroyed || geracaoAtual != geracaoTraducao) {
                        if (modoAutoAtivo) agendarProximaCaptura()
                        return@runOnUiThread
                    }

                    ultimoTextoOrigemNormalizado = chaveNormalizada
                    ultimaTraducaoGerada = resultadoFinal

                    edtTexto.setText(resultadoFinal)
                    if (!modoAutoAtivo) {
                        Toast.makeText(this, "Texto traduzido!", Toast.LENGTH_SHORT).show()
                    } else {
                        falarTextoAtual(resultadoFinal, forcarRepeticao = false)
                        agendarProximaCaptura()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    traducaoEmAndamento = false
                    if (isFinishing || isDestroyed || geracaoAtual != geracaoTraducao) {
                        if (modoAutoAtivo) agendarProximaCaptura()
                        return@runOnUiThread
                    }

                    edtTexto.setText(textoLimpo)
                    if (!modoAutoAtivo) {
                        Toast.makeText(
                            this,
                            "Falha na tradução online: exibindo texto original",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        falarTextoAtual(textoLimpo, forcarRepeticao = false)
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
