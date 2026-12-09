
package com.davi.jarvis

import com.davi.jarvis.cerebro.JarvisBrain
import com.davi.jarvis.ui.MollyInterface
import com.davi.jarvis.pesquisa.GoogleWebSearch
import com.davi.jarvis.pesquisa.SearchEngine
import com.davi.jarvis.pesquisa.SearchResponse
import com.davi.jarvis.pesquisa.SearchResult
import com.davi.jarvis.pesquisa.DeepSearch
import com.davi.jarvis.pesquisa.ContentExtractor
import com.davi.jarvis.pesquisa.SourceVerifier
import com.davi.jarvis.pesquisa.SearchRetry
import com.davi.jarvis.pesquisa.SearchMemory
import android.widget.Toast
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val BG = Color.rgb(5, 10, 22)
private val PANEL = Color.rgb(12, 23, 42)
private val CYAN = Color.rgb(65, 210, 255)
private val WHITE = Color.rgb(230, 242, 255)
private val MUTED = Color.rgb(130, 155, 180)

// Classe antiga mantida temporariamente.
class SphereView(context: Context) : View(context) {
    private val n = 700
    private val px = FloatArray(n)
    private val py = FloatArray(n)
    private val pz = FloatArray(n)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var angle = 0f

    @Volatile
    var talking = false

    init {
        val golden = PI * (3.0 - sqrt(5.0))
        for (i in 0 until n) {
            val y = 1.0 - 2.0 * i / (n - 1)
            val r = sqrt(1.0 - y * y)
            val t = golden * i
            px[i] = (cos(t) * r).toFloat()
            py[i] = y.toFloat()
            pz[i] = (sin(t) * r).toFloat()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(BG)

        val cx = width / 2f
        val cy = height / 2f
        val mul = if (talking) 1.15f else 1f
        val radius = min(width, height) * 0.38f * mul

        angle += if (talking) 0.025f else 0.012f

        val ca = cos(angle)
        val sa = sin(angle)
        for (i in 0 until n) {
            val x = px[i] * ca + pz[i] * sa
            val z = -px[i] * sa + pz[i] * ca
            val depth = (z + 1f) / 2f
            paint.color = CYAN
            paint.alpha = (65 + 190 * depth).toInt()
            canvas.drawCircle(
                cx + x * radius,
                cy + py[i] * radius,
                1.5f + 2.5f * depth,
                paint
            )
        }
        postInvalidateOnAnimation()
    }
}

class MainActivity : Activity() {
    private val jarvisBrain = JarvisBrain()
    private val googleWebSearch = GoogleWebSearch()
    private val searchEngine = SearchEngine()
    private val contentExtractor = ContentExtractor()
    private val sourceVerifier = SourceVerifier()
    private val searchRetry = SearchRetry(maxAttempts = 2, delayBetweenAttempts = 1000L)
    private val deepSearch = DeepSearch(
        searchEngine = searchEngine,
        contentExtractor = contentExtractor
    )
    private val searchMemory by lazy { SearchMemory(applicationContext) }
    private val geminiModelRouter = GeminiModelRouter()
    private lateinit var mollyInterface: MollyInterface
    private lateinit var sphere: Sphere3DView

    private lateinit var status: TextView
    private lateinit var geminiInput: EditText
    private lateinit var groqInput: EditText
    private lateinit var groqModelInput: EditText
    private lateinit var msgInput: EditText
    private lateinit var callButton: Button

    private var callMode = false
    private var callReceiverRegistered = false

    private lateinit var settingsPanel: LinearLayout
    private lateinit var chatArea: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var micButton: Button

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val history = JSONArray()

    // ---------- EFEITO DE DIGITAÇÃO DA MOLLY ----------

    private val typingTargets = mutableMapOf<TextView, String>()
    private val typingPositions = mutableMapOf<TextView, Int>()
    private val typingJobs = mutableMapOf<TextView, Runnable>()

    // Altere este valor para acelerar ou diminuir a digitação.
    private var typingSpeedMs = 18L

    private var busy = false
    private var listening = false
    private var active = false

    @Volatile
    private var activeRequestId = 0

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    private val requestLock = Any()
    private var utteranceCounter = 0

    @Volatile
    private var activeUtteranceId: String? = null

    private val defaultGroqModel = "openai/gpt-oss-120b"

    private val prefs by lazy {
        getSharedPreferences("jarvis", MODE_PRIVATE)
    }

    // Personalidade, familiaridade e memória emocional simulada da Molly.
    private val mollyPersonality by lazy {
        MollyPersonality(applicationContext)
    }

    /*
     * INSTRUÇÕES PRINCIPAIS DA MOLLY
     */
    private val systemPrompt =
        "Você é Molly, assistente pessoal de voz do usuário. " +
        "Converse em português brasileiro com naturalidade, presença e personalidade. " +
        "Não limite todas as respostas a três frases: ajuste o tamanho ao assunto e ao ritmo da conversa. " +
        "Seja espontânea, curiosa, bem-humorada e acolhedora quando combinar com o contexto. " +
        "Responda perguntas, explique assuntos, faça cálculos e ajude com ideias. " +
        "Não responda como se toda mensagem fosse apenas um comando; reaja ao que a pessoa contou. " +
        "Quando receber resultados de pesquisa, use-os como base e apresente links das fontes. " +
        "Se uma pesquisa solicitada falhar ou não trouxer fontes suficientes, avise com honestidade. " +
        "Nunca invente notícias, valores, datas, resultados, lembranças ou fontes. " +
        "Não force intimidade, não tente controlar relações do usuário e respeite limites."

    private val callReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val phrase = intent.getStringExtra(
                VoiceCallService.EXTRA_TEXT
            )?.trim()
            when (action) {
                VoiceCallService.ACTION_SPEECH_PARTIAL -> {
                    if (!callMode || phrase.isNullOrBlank()) return

                    if (busy) cancelCurrentRequest()

                    if (activeUtteranceId != null) {
                        activeUtteranceId = null
                        tts?.stop()
                        sphere.talking = false
                        resumeCallListening()
                    }

                    status.text = "Estou ouvindo você..."
                }
                VoiceCallService.ACTION_SPEECH_RESULT -> {
                    if (!callMode || phrase.isNullOrBlank()) return

                    if (busy) cancelCurrentRequest()

                    if (activeUtteranceId != null) {
                        activeUtteranceId = null
                        tts?.stop()
                        sphere.talking = false
                        resumeCallListening()
                    }

                    ask(phrase)
                }
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun emotionalSystemPrompt(
        message: String,
        memory: String
    ): String {
        val personalityInstructions = mollyPersonality.instructionsFor(
            userMessage = message,
            existingMemory = memory
        )

        return systemPrompt +
            "\n\n" +
            personalityInstructions
    }

    /*
     * Identifica pedidos de pesquisa na internet.
     * A consulta acontece na thread de trabalho, sem abrir navegador.
     */
    private fun devePesquisar(mensagem: String): Boolean {
        val normalizada = java.text.Normalizer.normalize(
            mensagem.lowercase(Locale("pt", "BR")),
            java.text.Normalizer.Form.NFD
        ).replace(Regex("\\p{Mn}+"), "")

        val gatilhos = listOf(
            "pesquise",
            "pesquisa",
            "pesquisar",
            "procure",
            "procura",
            "busque",
            "busca",
            "na internet",
            "online",
            "noticias de hoje",
            "noticia de hoje",
            "ultimas noticias",
            "ultima noticia",
            "mais recente",
            "atualmente",
            "hoje",
            "agora",
            "cotacao",
            "preco atual",
            "previsao do tempo",
            "clima",
            "resultado do jogo",
            "placar"
        )

        return gatilhos.any { normalizada.contains(it) }
    }


    /*
     * A pesquisa profunda só é ativada quando o usuário pede
     * explicitamente uma investigação detalhada.
     */
    private fun deveFazerPesquisaProfunda(mensagem: String): Boolean {
        val normalizada = java.text.Normalizer.normalize(
            mensagem.lowercase(Locale("pt", "BR")),
            java.text.Normalizer.Form.NFD
        ).replace(Regex("\\p{Mn}+"), "")

        val gatilhos = listOf(
            "pesquisa profunda",
            "pesquise profundamente",
            "pesquisa detalhada",
            "pesquisa completa",
            "investigacao profunda",
            "investigacao aprofundada",
            "investigue profundamente",
            "deep search"
        )

        return gatilhos.any { normalizada.contains(it) }
    }

    /*
     * Junta o buscador geral já existente com as fontes independentes
     * do SearchEngine. O método é síncrono e deve continuar sendo
     * chamado somente na thread de trabalho criada por ask().
     */
    private fun executarMollySearch(
        pergunta: String,
        pesquisaProfunda: Boolean
    ): String {
        val query = pergunta.trim()

        if (query.isBlank()) {
            return "Não recebi uma pergunta válida para pesquisar."
        }

        var academicResponse = try {
            searchEngine.search(query, totalLimit = 8)
        } catch (error: Exception) {
            SearchResponse(
                success = false,
                query = query,
                errors = listOf(
                    error.message ?: "Falha no motor de pesquisa."
                )
            )
        }

        // Se todas as fontes do SearchEngine falharem, tenta novamente
        // uma vez. A repetição também ocorre fora da interface.
        if (!academicResponse.success) {
            val retryResponse = searchRetry.execute(
                operation = {
                    searchEngine.search(query, totalLimit = 8)
                },
                isSuccessful = { it.success }
            )

            if (retryResponse != null) {
                academicResponse = retryResponse
            }
        }

        // Pesquisa geral na web, mantida como fonte complementar.
        val generalResponse = try {
            googleWebSearch.pesquisar(
                pergunta = query,
                quantidade = 6
            )
        } catch (error: Exception) {
            null
        }

        val generalResults = generalResponse
            ?.takeIf { it.success }
            ?.results
            ?.map { item ->
                SearchResult(
                    title = item.title,
                    url = item.url,
                    snippet = item.snippet,
                    source = "Google - busca geral"
                )
            }
            .orEmpty()

        val combinedResults = (generalResults + academicResponse.results)
            .filter { item ->
                item.title.isNotBlank() &&
                    item.url.startsWith("https://", ignoreCase = true)
            }
            .distinctBy { it.url.trimEnd('/').lowercase(Locale.ROOT) }
            .take(12)

        val consulted = academicResponse.sourcesConsulted.toMutableList()
        if (generalResults.isNotEmpty()) {
            consulted.add("Google - busca geral")
        }

        val errors = academicResponse.errors.toMutableList()
        if (generalResponse != null && !generalResponse.success) {
            errors.add(
                "Busca geral: " +
                    (generalResponse.error ?: "Não foi possível obter resultados.")
            )
        }

        val combinedResponse = SearchResponse(
            success = combinedResults.isNotEmpty(),
            query = query,
            results = combinedResults,
            sourcesConsulted = consulted.distinct(),
            errors = errors
        )

        val report = StringBuilder()
        report.append(combinedResponse.toMollyContext())

        if (combinedResults.isNotEmpty()) {
            report.appendLine()
            report.appendLine()
            report.appendLine(sourceVerifier.verify(combinedResults).toText())
        }

        if (pesquisaProfunda) {
            report.appendLine()
            report.appendLine()
            report.appendLine(
                deepSearch.investigate(query, combinedResponse)
            )
        }

        val finalReport = report.toString().trim()

        // Histórico de pesquisa separado da memória Obsidian da conversa.
        searchMemory.save(query, finalReport.take(15000))

        return finalReport
    }

    private fun abrirChrome() {
        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com")
            )
            intent.setPackage("com.android.chrome")
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com")
                    )
                )
            } catch (erro: Exception) {
                Toast.makeText(
                    this,
                    "Não foi possível abrir o navegador.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun geminiKey(): String =
        prefs.getString("key", "") ?: ""

    private fun groqKey(): String =
        prefs.getString("groq", "") ?: ""

    private fun groqModel(): String =
        prefs.getString("groq_model", defaultGroqModel)
            ?: defaultGroqModel

    private fun hasKey(): Boolean =
        geminiKey().isNotEmpty() || groqKey().isNotEmpty()

    private fun rounded(
        color: Int,
        radius: Int = 18,
        stroke: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke > 0) setStroke(dp(1), stroke)
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int = WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun styledButton(
        value: String,
        color: Int = CYAN
    ): Button {
        return Button(this).apply {
            text = value
            textSize = 13f
            setTextColor(BG)
            isAllCaps = false
            background = rounded(color, 14)
            minHeight = dp(46)
            setPadding(dp(12), 0, dp(12), 0)
        }
    }

    private fun field(
        hintText: String,
        secret: Boolean
    ): EditText {
        return EditText(this).apply {
            hint = hintText
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 14f
            setSingleLine(true)

            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(PANEL, 12, Color.rgb(35, 65, 90))
            if (secret) {
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = BG
        window.navigationBarColor = BG

        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )

        buildInterface()
        registerCallReceiver()
        initializeVoice()

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                1
            )
        }
    }

    // ---------- NOVA INTERFACE ----------

    private fun buildInterface() {

        mollyInterface = MollyInterface(
            activity = this,
            actions = MollyInterface.Actions(
                hasKey = {
                    hasKey()
                },
                currentGroqModel = {
                    groqModel()
                },
                saveKeys = {
                    saveKeys()
                },
                pickVault = {
                    pickVault()
                },
                pickPhoto = {
                    openPhotoPicker()
                },
                manualListen = {
                    manualListen()
                },
                sendMessage = {
                    sendTyped()
                },
                toggleCallMode = {
                    toggleCallMode()
                }
            )
        )

        setContentView(
            mollyInterface.createView()
        )

        // Mantém os componentes acessíveis pelo MainActivity.
        sphere = mollyInterface.sphere
        status = mollyInterface.status

        geminiInput = mollyInterface.geminiInput
        groqInput = mollyInterface.groqInput
        groqModelInput = mollyInterface.groqModelInput

        msgInput = mollyInterface.msgInput
        callButton = mollyInterface.callButton
        micButton = mollyInterface.micButton

        settingsPanel = mollyInterface.settingsPanel
        chatArea = mollyInterface.chatArea
        chatScroll = mollyInterface.chatScroll
    }

    private fun openPhotoPicker() {

        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        )

        intent.type = "image/*"

        intent.addCategory(
            Intent.CATEGORY_OPENABLE
        )

        startActivityForResult(
            intent,
            1001
        )
    }


private fun addMessage(
    speaker: String,
    message: String,
    user: Boolean,
    providerMarker: String? = null
): LinearLayout {

    val bubbleWidth = (
        resources.displayMetrics.widthPixels * 0.78f
    ).toInt()

    val bubble = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL

        background = rounded(
            if (user) Color.rgb(18, 65, 95) else PANEL,
            14
        )

        setPadding(
            dp(12),
            dp(9),
            dp(12),
            dp(9)
        )
    }

    val name = label(
        speaker,
        10f,
        if (user) CYAN else Color.rgb(110, 220, 255),
        true
    )

    val content = label(message, 13f, WHITE).apply {
        autoLinkMask = Linkify.WEB_URLS
        linksClickable = true
        movementMethod = LinkMovementMethod.getInstance()
        setLinkTextColor(CYAN)

        setLineSpacing(dp(3).toFloat(), 1f)

        setPadding(
            0,
            dp(4),
            0,
            0
        )

        maxWidth = bubbleWidth - dp(24)
    }

    bubble.addView(name)

    bubble.addView(
        content,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )

    if (!providerMarker.isNullOrBlank()) {
        addProviderMark(bubble, providerMarker)
    }

    val params = LinearLayout.LayoutParams(
        bubbleWidth,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    params.bottomMargin = dp(8)
    params.gravity = if (user) {
        Gravity.END
    } else {
        Gravity.START
    }

    chatArea.addView(bubble, params)

    chatScroll.post {
        chatScroll.fullScroll(View.FOCUS_DOWN)
    }

    return bubble
}

    private fun showTypingText(
        textView: TextView,
        completeText: String
    ) {
        // O streaming pode enviar vários pedaços antes de a animação terminar.
        // Guardamos sempre a versão mais recente do texto.
        typingTargets[textView] = completeText

        if (!typingPositions.containsKey(textView)) {
            typingPositions[textView] = 0
            textView.text = ""
        }

        // Só pode existir uma animação ativa por balão.
        if (typingJobs.containsKey(textView)) return

        val typingTask = object : Runnable {
            override fun run() {
                val target = typingTargets[textView] ?: ""

                val currentPosition =
                    (typingPositions[textView] ?: 0)
                        .coerceAtMost(target.length)

                if (currentPosition < target.length) {
                    val nextPosition = currentPosition + 1
                    typingPositions[textView] = nextPosition

                    textView.text = target.substring(0, nextPosition)

                    chatScroll.post {
                        chatScroll.fullScroll(View.FOCUS_DOWN)
                    }

                    val lastCharacter = target[nextPosition - 1]

                    val delay = when (lastCharacter) {
                        '.', '!', '?', '…' -> 180L
                        ',', ';', ':' -> 90L
                        else -> typingSpeedMs
                    }

                    handler.postDelayed(this, delay)
                } else {
                    textView.text = target
                    typingJobs.remove(textView)
                }
            }
        }

        typingJobs[textView] = typingTask
        handler.post(typingTask)
    }

    private fun addProviderMark(
        bubble: LinearLayout?,
        marker: String?
    ) {

        if (bubble == null || marker.isNullOrBlank()) {
            return
        }

        val markView = label(
            marker,
            8f,
            Color.rgb(95, 125, 145),
            false
        ).apply {
            gravity = Gravity.CENTER
            setPadding(
                0,
                dp(2),
                dp(2),
                0
            )
        }

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.END
        }

        bubble.addView(markView, params)
    }

    private fun initializeVoice() {

        tts = TextToSpeech(this) { result ->

            if (result == TextToSpeech.SUCCESS) {

                tts?.language = Locale("pt", "BR")

                tts?.setOnUtteranceProgressListener(

                    object : UtteranceProgressListener() {

                        override fun onStart(id: String?) {

                            runOnUiThread {

                                if (id == activeUtteranceId) {
                                    sphere.talking = true
                                }
                            }
                        }

                        override fun onDone(id: String?) {
                            finishSpeaking(id)
                        }

                        override fun onStop(
                            id: String?,
                            interrupted: Boolean
                        ) {
                            finishSpeaking(id)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            finishSpeaking(id)
                        }
                    }
                )

            } else {

                runOnUiThread {
                    status.text = "Não foi possível iniciar a voz."
                }
            }
        }
    }

    private fun saveKeys() {

        val g = geminiInput.text.toString().trim()
        val q = groqInput.text.toString().trim()
        val model = groqModelInput.text.toString().trim()

        val e = prefs.edit()

        if (g.isNotEmpty()) e.putString("key", g)
        if (q.isNotEmpty()) e.putString("groq", q)

        if (model.isNotEmpty()) {
            e.putString("groq_model", model)
        }

        e.apply()

        geminiInput.setText("")
        groqInput.setText("")

        status.text = "Configurações salvas!"
        settingsPanel.visibility = View.GONE

        startListening()
    }

    private fun pickVault() {

        val i = Intent(
            Intent.ACTION_OPEN_DOCUMENT_TREE
        ).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )

        startActivityForResult(i, 42)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {

        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        if (requestCode == 1001 && resultCode == RESULT_OK) {

            val uri = data?.data

            if (uri != null) {

                Toast.makeText(
                    this,
                    "Foto selecionada com sucesso!",
                    Toast.LENGTH_SHORT
                ).show()
            }

            return
        }

        if (requestCode == 42 && resultCode == RESULT_OK) {

            val uri = data?.data ?: return

            try {

                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )

                prefs.edit()
                    .putString("vault_uri", uri.toString())
                    .apply()

                status.text = "Pasta do Obsidian conectada."

            } catch (e: Exception) {

                status.text = "Não foi possível conectar a pasta."
            }
        }
    }

    private fun registerCallReceiver() {

        if (callReceiverRegistered) return

        val filter = IntentFilter().apply {
            addAction(VoiceCallService.ACTION_SPEECH_PARTIAL)
            addAction(VoiceCallService.ACTION_SPEECH_RESULT)
        }

        if (Build.VERSION.SDK_INT >= 33) {

            registerReceiver(
                callReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )

        } else {

            @Suppress("DEPRECATION")
            registerReceiver(
                callReceiver,
                filter
            )
        }

        callReceiverRegistered = true
    }

    private fun toggleCallMode() {

        if (callMode) {
            stopCallMode()
        } else {
            startCallMode()
        }
    }

    private fun startCallMode() {

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {

            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                200
            )

            return
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {

            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                201
            )

            return
        }

        try {

            callMode = true

            callButton.text = "ENCERRAR LIGAÇÃO"
            micButton.isEnabled = false

            val serviceIntent = Intent(
                this,
                VoiceCallService::class.java
            ).setAction(VoiceCallService.ACTION_START)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

                startForegroundService(serviceIntent)

            } else {

                startService(serviceIntent)
            }

            status.text = "Ligação ativa. Estou ouvindo..."

        } catch (error: Exception) {

            callMode = false

            callButton.text = "INICIAR LIGAÇÃO"
            micButton.isEnabled = true

            status.text = "Não foi possível iniciar a ligação."
        }
    }

    private fun stopCallMode() {

        callMode = false

        // Impede que o callback de uma fala antiga reative a escuta.
        activeUtteranceId = null

        tts?.stop()
        sphere.talking = false

        stopService(
            Intent(this, VoiceCallService::class.java)
        )

        callButton.text = "INICIAR LIGAÇÃO"
        micButton.isEnabled = true

        status.text = "Ligação encerrada."
    }

    private fun resumeCallListening() {

        if (!callMode) return

        val intent = Intent(
            VoiceCallService.ACTION_RESUME
        ).setPackage(packageName)

        sendBroadcast(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 200 || requestCode == 201) {

            if (
                grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {

                startCallMode()

            } else {

                status.text =
                    "A permissão é necessária para a ligação."
            }
        }
    }

    private fun sendTyped() {

        val text = msgInput.text.toString().trim()

        if (text.isEmpty()) return

        msgInput.setText("")
        ask(text)
    }

    private fun manualListen() {

        if (callMode) return

        if (listening) {

            recognizer?.stopListening()
            listening = false
            micButton.text = "MIC"

            return
        }

        startListening()
    }

    private fun startListening() {

        if (callMode) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {

            status.text = "Reconhecimento de voz indisponível."
            return
        }

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {

            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                1
            )

            return
        }

        try {

            recognizer?.destroy()

            recognizer =
                SpeechRecognizer.createSpeechRecognizer(this)

            recognizer?.setRecognitionListener(

                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {

                        listening = true
                        micButton.text = "OUVINDO"

                        status.text = "Estou ouvindo..."
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {

                        listening = false
                        micButton.text = "MIC"
                    }

                    override fun onError(error: Int) {

                        listening = false
                        micButton.text = "MIC"

                        status.text =
                            "Não consegui entender. Tente novamente."
                    }

                    override fun onResults(results: Bundle?) {

                        listening = false
                        micButton.text = "MIC"

                        val matches =
                            results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )

                        val text = matches?.firstOrNull()?.trim()

                        if (!text.isNullOrEmpty()) {
                            ask(text)
                        }
                    }

                    override fun onPartialResults(
                        partialResults: Bundle?

                    ) {
                    }

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {
                    }
                }
            )

            val intent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    "pt-BR"
                )

                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
                )
            }

            recognizer?.startListening(intent)

        } catch (e: Exception) {

            listening = false
            micButton.text = "MIC"

            status.text = "Erro ao iniciar o microfone."
        }
    }


    private fun speak(text: String) {

        if (text.isBlank()) return

        val engine = tts

        if (engine == null) {
            status.text = "A voz ainda não está pronta."
            resumeCallListening()
            return
        }

        utteranceCounter += 1

        val utteranceId = "molly_reply_$utteranceCounter"

        activeUtteranceId = utteranceId

        if (callMode) {

            val event = Intent(
                VoiceCallService.ACTION_TTS_STARTED
            ).apply {
                setPackage(packageName)
                putExtra(
                    VoiceCallService.EXTRA_TTS_TEXT,
                    text
                )
            }

            sendBroadcast(event)
        }

        val result = engine.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            utteranceId
        )

        if (result == TextToSpeech.ERROR) {
            finishSpeaking(utteranceId)
        }
    }

    private fun finishSpeaking(utteranceId: String?) {

        runOnUiThread {

            if (utteranceId != activeUtteranceId) {
                return@runOnUiThread
            }

            activeUtteranceId = null

            sphere.talking = false

            status.text = "Pronto para receber comandos."

            resumeCallListening()
        }
    }

// ---------- CONTROLE DE CANCELAMENTO DAS RESPOSTAS ----------

    private fun beginRequest(): Int {

        synchronized(requestLock) {

            activeRequestId += 1

            activeConnection?.disconnect()
            activeConnection = null

            return activeRequestId
        }
    }

    private fun isRequestActive(requestId: Int): Boolean {
        return requestId == activeRequestId
    }

    private fun attachConnection(
        requestId: Int,
        connection: HttpURLConnection
    ): Boolean {

        val accepted = synchronized(requestLock) {

            if (requestId == activeRequestId) {

                activeConnection = connection
                true

            } else {

                false
            }
        }

        if (!accepted) {
            connection.disconnect()
        }

        return accepted
    }

    private fun clearConnection(
        connection: HttpURLConnection
    ) {

        synchronized(requestLock) {

            if (activeConnection === connection) {
                activeConnection = null
            }
        }
    }

    private fun cancelCurrentRequest() {

        synchronized(requestLock) {

            activeRequestId += 1

            activeConnection?.disconnect()
            activeConnection = null
        }

        busy = false
    }

    // ---------- MEMÓRIA OBSIDIAN ----------

    private fun memUri(): Uri? {

        val saved = prefs.getString("vault_uri", null)
            ?: return null

        return Uri.parse(saved)
    }

    private fun readMemory(): String {

        val tree = memUri() ?: return ""

        return try {

            val children =
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    tree,
                    DocumentsContract.getTreeDocumentId(tree)
                )

            val cursor = contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )

            var fileUri: Uri? = null

            cursor?.use {

                while (it.moveToNext()) {

                    if (it.getString(1) == "Jarvis-Memoria.md") {

                        fileUri =
                            DocumentsContract.buildDocumentUriUsingTree(
                                tree,
                                it.getString(0)
                            )

                        break
                    }
                }
            }

            val target = fileUri ?: return ""

            contentResolver.openInputStream(target)
                ?.bufferedReader()
                ?.use { it.readText() } ?: ""

        } catch (e: Exception) {

            ""
        }
    }

    private fun saveMemory(
        question: String,
        answer: String
    ) {

        val tree = memUri() ?: return

        try {

            val children =
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    tree,
                    DocumentsContract.getTreeDocumentId(tree)
                )

            val cursor = contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )

            var target: Uri? = null

            cursor?.use {

                while (it.moveToNext()) {

                    if (it.getString(1) == "Jarvis-Memoria.md") {

                        target =
                            DocumentsContract.buildDocumentUriUsingTree(
                                tree,
                                it.getString(0)
                            )

                        break
                    }
                }
            }

            if (target == null) {

                target = DocumentsContract.createDocument(
                    contentResolver,
                    tree,
                    "text/markdown",
                    "Jarvis-Memoria.md"
                )
            }

            val u = target ?: return

            val old = contentResolver.openInputStream(u)
                ?.bufferedReader()
                ?.use { it.readText() } ?: ""

            val stamp = SimpleDateFormat(
                "dd/MM/yyyy HH:mm",
                Locale("pt", "BR")
            ).format(Date())

            val u1 = question.replace("\n", " ")
            val r1 = answer.replace("\n", " ")

            val line =
                "\n\n## $stamp\nDavi: $u1\nMolly: $r1\n"

            contentResolver.openOutputStream(u, "wt")?.use {
                it.write((old + line).toByteArray())
            }

        } catch (e: Exception) {
        }
    }

    // ---------- HISTÓRICO E CONEXÕES ----------

    private fun addTurn(
        role: String,
        text: String
    ) {

        val safeText = text.take(2500)
        val part = JSONObject().put("text", safeText)

        history.put(
            JSONObject()
                .put("role", role)
                .put("parts", JSONArray().put(part))
        )

        // Mantém no máximo 12 mensagens recentes.
        while (history.length() > 12) {
            history.remove(0)
        }

        // Evita que o histórico inteiro fique muito grande.
        var totalChars = 0

        for (i in history.length() - 1 downTo 0) {

            val item = history.optJSONObject(i) ?: continue
            val parts = item.optJSONArray("parts") ?: continue
            val partText = parts.optJSONObject(0)?.optString("text") ?: ""

            totalChars += partText.length

            if (totalChars > 9000) {
                history.remove(i)
            }
        }

        // O histórico deve começar com uma mensagem do usuário.
        while (
            history.length() > 0 &&
            history.optJSONObject(0)?.optString("role") == "model"
        ) {
            history.remove(0)
        }
    }

    private fun post(
        urlText: String,
        headers: Map<String, String>,
        body: JSONObject,
        requestId: Int
    ): Pair<Int, String> {

        val connection =
            URL(urlText).openConnection() as HttpURLConnection

        if (!attachConnection(requestId, connection)) {
            return Pair(0, "Solicitação interrompida.")
        }

        try {

            connection.requestMethod = "POST"
            connection.connectTimeout = 150000
            connection.readTimeout = 180000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            for ((key, value) in headers) {
                connection.setRequestProperty(key, value)
            }

            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            if (!isRequestActive(requestId)) {
                return Pair(0, "Solicitação interrompida.")
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: ""

            if (!isRequestActive(requestId)) {
                return Pair(0, "Solicitação interrompida.")
            }

            return Pair(code, response)

        } finally {

            clearConnection(connection)
            connection.disconnect()
        }
    }

    private fun errMsg(txt: String): String {

        return try {

            val json = JSONObject(txt)
            val error = json.optJSONObject("error")

            error?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: txt.take(250)

        } catch (e: Exception) {

            txt.take(250)
        }
    }

    // ---------- GEMINI ----------

    private fun streamGemini(
        sys: String,
        requestId: Int,
        onChunk: (String) -> Unit
    ): Pair<String?, String> {

        val key = geminiKey()

        if (key.isBlank()) {
            return Pair(null, "Chave do Gemini não configurada.")
        }

        val discovery = geminiModelRouter.discover(key)

        if (discovery.models.isEmpty()) {
            return Pair(
                null,
                discovery.error ?: "Nenhum modelo Gemini disponível."
            )
        }

        var lastError = "Nenhum modelo conseguiu responder."

        // Testa no máximo três modelos disponíveis para esta chave.
        for (model in discovery.models.take(3)) {

            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            var attempt = 0

            while (attempt < 2) {

                val result = streamGeminiWithModel(
                    sys = sys,
                    apiKey = key,
                    model = model,
                    requestId = requestId,
                    onChunk = onChunk
                )

                if (result.first != null) {
                    geminiModelRouter.rememberSuccessfulModel(model)
                    return result
                }

                lastError = result.second

                val code = Regex(
                    """Gemini HTTP (\d+)"""
                ).find(lastError)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()

                // Uma segunda tentativa curta para sobrecarga temporária.
                if (code == 503 && attempt == 0) {
                    attempt++

                    try {
                        Thread.sleep(900)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return Pair(null, "Solicitação interrompida.")
                    }

                    continue
                }

                if (
                    code == 404 ||
                    code == 500 ||
                    code == 502 ||
                    code == 503 ||
                    code == 504
                ) {
                    break
                }

                return result
            }
        }

        return Pair(
            null,
            "Todos os modelos Gemini testados falharam. Último erro: $lastError"
        )
    }

    private fun streamGeminiWithModel(
        sys: String,
        apiKey: String,
        model: String,
        requestId: Int,
        onChunk: (String) -> Unit
    ): Pair<String?, String> {

        var connection: HttpURLConnection? = null
        val answer = StringBuilder()

        try {
            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            val contents = JSONArray()

            for (i in 0 until history.length()) {
                val item = history.optJSONObject(i) ?: continue
                val role = item.optString("role")
                if (role != "user" && role != "model") continue
                val parts = item.optJSONArray("parts") ?: continue

                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", parts)
                )
            }

            val body = JSONObject()
                .put(
                    "system_instruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", sys))
                    )
                )
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.7)
                        .put("maxOutputTokens", 800)
                )

            val address = geminiModelRouter.buildStreamingUrl(model)

            connection = URL(address)
                .openConnection() as HttpURLConnection

            if (!attachConnection(requestId, connection)) {
                return Pair(null, "Solicitação interrompida.")
            }

            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 45000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "text/event-stream")
            connection.setRequestProperty("x-goog-api-key", apiKey)

            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            val code = connection.responseCode

            if (code !in 200..299) {
                val err = connection.errorStream
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                return Pair(
                    null,
                    "Gemini HTTP $code no modelo $model: ${errMsg(err)}"
                )
            }

            connection.inputStream.bufferedReader().use { reader ->
                while (true) {
                    if (!isRequestActive(requestId)) break

                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue

                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue

                    val json = try {
                        JSONObject(data)
                    } catch (_: Exception) {
                        continue
                    }

                    val candidate = json
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?: continue

                    val parts = candidate
                        .optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?: continue

                    for (i in 0 until parts.length()) {
                        answer.append(
                            parts.optJSONObject(i)?.optString("text") ?: ""
                        )
                    }

                    if (isRequestActive(requestId)) {
                        onChunk(answer.toString())
                    }
                }
            }

            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            val finalAnswer = answer.toString().trim()

            if (finalAnswer.isBlank()) {
                return Pair(
                    null,
                    "Gemini não retornou texto no modelo $model."
                )
            }

            return Pair(finalAnswer, "")

        } catch (e: Exception) {
            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            val partial = answer.toString().trim()
            if (partial.isNotBlank()) {
                return Pair(partial, "")
            }

            return Pair(
                null,
                "Gemini no modelo $model: " +
                    "${e.javaClass.simpleName}: ${e.message ?: "erro desconhecido"}"
            )

        } finally {
            if (connection != null) {
                clearConnection(connection)
                connection.disconnect()
            }
        }
    }

    // ---------- GROQ ----------

    private fun callGroq(
        sys: String,
        requestId: Int
    ): Pair<String?, String> {

        val key = groqKey()

        if (key.isBlank()) {
            return Pair(null, "Chave da Groq não configurada.")
        }

        return try {

            val messages = JSONArray()

            messages.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", sys)
            )

            for (i in 0 until history.length()) {

                val item = history.optJSONObject(i) ?: continue
                val role = item.optString("role")

                if (role != "user" && role != "model") continue

                val parts = item.optJSONArray("parts") ?: continue
                val content = StringBuilder()

                for (j in 0 until parts.length()) {

                    val part = parts.optJSONObject(j) ?: continue
                    content.append(part.optString("text"))
                }

                val groqRole = if (role == "model") {
                    "assistant"
                } else {
                    "user"
                }

                messages.put(
                    JSONObject()
                        .put("role", groqRole)
                        .put("content", content.toString())
                )
            }

            val body = JSONObject()
                .put("model", groqModel())
                .put("messages", messages)
                .put("temperature", 0.7)
                .put("max_tokens", 500)

            val result = post(
                "https://api.groq.com/openai/v1/chat/completions",
                mapOf("Authorization" to "Bearer $key"),
                body,
                requestId
            )

            if (!isRequestActive(requestId)) {
                return Pair(null, "Solicitação interrompida.")
            }

            val code = result.first
            val response = result.second

            if (code !in 200..299) {

                return Pair(
                    null,
                    "Groq HTTP $code: ${errMsg(response)}"
                )
            }

            val json = JSONObject(response)

            val choices = json.optJSONArray("choices")
                ?: return Pair(null, "Groq não retornou opções.")

            val answer = choices
                .optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()

            if (answer.isNullOrBlank()) {

                Pair(null, "Groq retornou uma resposta vazia.")

            } else {

                Pair(answer, "")
            }

        } catch (e: Exception) {

            if (!isRequestActive(requestId)) {

                Pair(null, "Solicitação interrompida.")

            } else {

                Pair(
                    null,
                    "Groq: ${e.javaClass.simpleName}: ${e.message ?: "erro desconhecido"}"
                )
            }
        }
    }

    // ---------- PROCESSAMENTO DAS MENSAGENS ----------

    private fun ask(text: String) {

        if (busy) {
            status.text = "Aguarde, estou respondendo."
            resumeCallListening()
            return
        }

        val comando = jarvisBrain.interpretar(text)

        when (comando.tipo) {

            JarvisBrain.TipoAcao.ABRIR_CHROME -> {
                addMessage("VOCÊ", text, true)
                abrirChrome()

                addMessage(
                    "Molly",
                    "Abrindo o navegador.",
                    false
                )

                status.text = "Comando executado."
                resumeCallListening()
                return
            }

            JarvisBrain.TipoAcao.ABRIR_LINK -> {
                addMessage("VOCÊ", text, true)

                try {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(comando.conteudo)
                    )

                    startActivity(intent)

                    addMessage(
                        "Molly",
                        "Abrindo o link.",
                        false
                    )

                    status.text = "Link aberto."

                } catch (e: Exception) {
                    addMessage(
                        "Molly",
                        "Não consegui abrir esse link.",
                        false
                    )

                    status.text = "Falha ao abrir o link."
                }

                resumeCallListening()
                return
            }

            JarvisBrain.TipoAcao.CONVERSAR -> {
                // Continua para a inteligência artificial.
            }
        }

        if (!hasKey()) {
            status.text = "Configure uma chave do Gemini ou da Groq."

            addMessage(
                "Molly",
                "Preciso que você configure uma chave de API primeiro.",
                false
            )

            resumeCallListening()
            return
        }

        val requestId = beginRequest()

        busy = true
        status.text = "Processando sua mensagem..."

        addMessage("VOCÊ", text, true)
        addTurn("user", text)

        Thread {
            try {
                val memory = readMemory().takeLast(3000)

                val baseSystem = emotionalSystemPrompt(text, memory)
                val precisaPesquisar = devePesquisar(text)

                var contextoPesquisa = ""

                if (precisaPesquisar) {
                    runOnUiThread {
                        if (isRequestActive(requestId)) {
                            status.text = "Pesquisando na internet..."
                        }
                    }

                    val pesquisaProfunda = deveFazerPesquisaProfunda(text)

                    contextoPesquisa =
                        if (pesquisaProfunda) {
                            "\n\nPESQUISA PROFUNDA DA MOLLY SEARCH:\n"
                        } else {
                            "\n\nPESQUISA DA MOLLY SEARCH:\n"
                        } +
                        executarMollySearch(text, pesquisaProfunda) +
                        "\nUse os resultados com cuidado. Diferencie fatos de alertas " +
                        "e incertezas, inclua links das fontes e não invente informações."

                    if (!isRequestActive(requestId)) {
                        return@Thread
                    }
                }

                val baseComPesquisa = baseSystem + contextoPesquisa
                val system = baseComPesquisa

                var result = Pair<String?, String>(
                    null,
                    "Não foi possível obter resposta."
                )

                var liveView: TextView? = null
                var liveBubble: LinearLayout? = null
                var providerUsed: String? = null

                // PRIMEIRA TENTATIVA: GEMINI
                if (geminiKey().isNotBlank()) {
                    result = streamGemini(
                        system,
                        requestId
                    ) { partial ->

                        runOnUiThread {
                            if (!isRequestActive(requestId)) {
                                return@runOnUiThread
                            }

                            if (liveView == null) {
                                liveBubble = addMessage(
                                    "Molly",
                                    "",
                                    false
                                )

                                liveView =
                                    liveBubble?.getChildAt(1) as? TextView
                            }

                            liveView?.let {
                                showTypingText(it, partial)
                            }
                        }
                    }

                    if (result.first != null) {
                        providerUsed = "i"
                    }
                }

                if (!isRequestActive(requestId)) {
                    return@Thread
                }

                // SEGUNDA TENTATIVA: GROQ
                if (
                    result.first == null &&
                    groqKey().isNotBlank()
                ) {
                    val geminiError = result.second

                    val systemGroq = system +
                        "\n\nUse também os resultados da pesquisa incluídos no contexto, " +
                        "quando existirem. Se a pesquisa não foi concluída, deixe isso " +
                        "claro e não invente informações ou fontes."

                    val groqResult = callGroq(
                        systemGroq,
                        requestId
                    )

                    if (!isRequestActive(requestId)) {
                        return@Thread
                    }

                    result = if (groqResult.first != null) {
                        providerUsed = "Q"
                        groqResult
                    } else {
                        Pair(
                            null,
                            "$geminiError | ${groqResult.second}"
                        )
                    }
                }

                if (!isRequestActive(requestId)) {
                    return@Thread
                }

                val answer: String

                if (result.first != null) {
                    answer = result.first!!

                    addTurn(
                        "model",
                        answer
                    )

                } else {
                    answer =
                        "Não consegui obter uma resposta. ${result.second}"
                }

                if (!isRequestActive(requestId)) {
                    return@Thread
                }

                saveMemory(text, answer)

                if (result.first != null) {
                    mollyPersonality.recordInteraction(text, answer)
                }

                runOnUiThread {
                    if (!isRequestActive(requestId)) {
                        return@runOnUiThread
                    }

                    busy = false

                    if (result.first != null) {
                        if (liveView == null) {
                            liveBubble = addMessage(
                                "Molly",
                                "",
                                false
                            )

                            liveView =
                                liveBubble?.getChildAt(1) as? TextView
                        }

                        liveView?.let {
                            showTypingText(it, answer)
                        }

                        addProviderMark(liveBubble, providerUsed)

                        status.text = "Resposta recebida."
                        speak(answer)

                    } else {
                        addMessage(
                            "SISTEMA",
                            answer,
                            false
                        )

                        status.text =
                            "Não foi possível completar o comando."

                        resumeCallListening()
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    if (!isRequestActive(requestId)) {
                        return@runOnUiThread
                    }

                    busy = false

                    status.text =
                        "Erro ao processar o comando."

                    addMessage(
                        "SISTEMA",
                        "Ocorreu um erro: ${e.message ?: e.javaClass.simpleName}",
                        false
                    )

                    resumeCallListening()
                }
            }
        }.start()
    }

    // ---------- CICLO DE VIDA DA ESFERA 3D ----------

    override fun onPause() {
        active = false
        sphere.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        sphere.onResume()
        active = true
    }

    override fun onDestroy() {
        cancelCurrentRequest()

        if (callReceiverRegistered) {
            try {
                unregisterReceiver(callReceiver)
            } catch (_: Exception) {
            }

            callReceiverRegistered = false
        }

        callMode = false
        activeUtteranceId = null

        stopService(
            Intent(this, VoiceCallService::class.java)
        )

        recognizer?.destroy()
        recognizer = null

        tts?.stop()
        tts?.shutdown()
        tts = null

        typingJobs.values.forEach { task ->
            handler.removeCallbacks(task)
        }

        typingJobs.clear()
        typingTargets.clear()
        typingPositions.clear()

        handler.removeCallbacksAndMessages(null)

        super.onDestroy()
    }
}
