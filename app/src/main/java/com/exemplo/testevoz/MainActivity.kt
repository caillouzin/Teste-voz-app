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

        /*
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

        
