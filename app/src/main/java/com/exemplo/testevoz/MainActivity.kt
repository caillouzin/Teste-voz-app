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

        val switchModoNoturno = findViewById<Switch>(R.id.switchModoNoturno)
        val modoNoturnoSalvo = prefs.getBoolean("modo_noturno", false)
        switchModoNoturno.isChecked = modoNoturnoSalvo
        aplicarTemaManual(modoNoturnoSalvo)

        switchModoNoturno.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("modo_noturno", isChecked).apply()
            aplicarTemaManual(isChecked)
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
                if (voz != null && isTts
