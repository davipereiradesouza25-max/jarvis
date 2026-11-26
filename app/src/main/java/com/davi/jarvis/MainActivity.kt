
package com.davi.jarvis

import android.Manifest
import android.app.Activity
import android.content.Context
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

    override fun onDraw(c: Canvas) {
        c.drawColor(BG)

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

            c.drawCircle(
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

    private lateinit var sphere: SphereView
    private lateinit var status: TextView
    private lateinit var geminiInput: EditText
    private lateinit var groqInput: EditText
    private lateinit var groqModelInput: EditText
    private lateinit var msgInput: EditText
    private lateinit var settingsPanel: LinearLayout
    private lateinit var chatArea: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var micButton: Button

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val history = JSONArray()

    private var busy = false
    private var listening = false
    private var active = false

    private val defaultGroqModel = "llama-3.1-8b-instant"

    private val prefs by lazy {
        getSharedPreferences("jarvis", MODE_PRIVATE)
    }

    private val systemPrompt =
        "Você é o Jarvis, assistente de voz do Davi. " +
        "Responda em português do Brasil, em no máximo 3 frases curtas, " +
        "de forma simpática, sem markdown e sem asteriscos."

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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

            if (stroke > 0) {
                setStroke(dp(1), stroke)
            }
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

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }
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

    private fun buildInterface() {
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        // CABEÇALHO

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(12))
        }

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        titleColumn.addView(
            label("J.A.R.V.I.S.", 23f, CYAN, true)
        )

        titleColumn.addView(
            label("ASSISTENTE PESSOAL", 10f, MUTED, true)
        )

        header.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, wrap, 1f)
        )

        val online = label("● ONLINE", 11f, CYAN, true)
        header.addView(online)

        root.addView(header)

        // ESFERA HOLOGRÁFICA

        val spherePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(PANEL, 22, Color.rgb(20, 65, 95))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        sphere = SphereView(this)

        spherePanel.addView(
            sphere,
            LinearLayout.LayoutParams(match, dp(190))
        )

        val sphereCaption = label(
            "NÚCLEO DE INTELIGÊNCIA",
            10f,
            CYAN,
            true
        )

        sphereCaption.gravity = Gravity.CENTER
        sphereCaption.setPadding(0, dp(4), 0, dp(8))

        spherePanel.addView(sphereCaption)

        root.addView(
            spherePanel,
            LinearLayout.LayoutParams(match, wrap)
        )

        // STATUS

        status = label(
            if (hasKey()) "Sistema pronto para receber comandos."
            else "Configure suas chaves para começar.",
            12f,
            MUTED
        )

        status.gravity = Gravity.CENTER
        status.setPadding(dp(4), dp(12), dp(4), dp(8))

        root.addView(status)

        // CONVERSA

        val chatTitle = label(
            "CONVERSA",
            11f,
            CYAN,
            true
        )

        chatTitle.setPadding(dp(4), dp(4), 0, dp(8))
        root.addView(chatTitle)

        chatScroll = ScrollView(this).apply {
            isFillViewport = false
            background = rounded(
                Color.rgb(8, 17, 32),
                16
            )
            clipToPadding = false
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        chatArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val welcome = label(
            "JARVIS: Olá! Estou aguardando suas instruções.",
            13f,
            WHITE
        )

        welcome.setPadding(dp(12), dp(10), dp(12), dp(10))
        welcome.background = rounded(PANEL, 14)

        chatArea.addView(
            welcome,
            LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(8)
            }
        )

        chatScroll.addView(chatArea)

        root.addView(
            chatScroll,
            LinearLayout.LayoutParams(match, 0, 1f).apply {
                bottomMargin = dp(10)
            }
        )

        // PAINEL DE CONFIGURAÇÕES

        settingsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = rounded(PANEL, 18, CYAN)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val settingsTitle = label(
            "CONFIGURAÇÕES DO SISTEMA",
            14f,
            CYAN,
            true
        )

        settingsPanel.addView(settingsTitle)

        geminiInput = field(
            "Chave do Gemini (vazio = manter)",
            true
        )

        groqInput = field(
            "Chave da Groq (vazio = manter)",
            true
        )

        groqModelInput = field(
            "Modelo da Groq (ID exato do Console)",
            false
        )

        groqModelInput.setText(groqModel())

        for (input in listOf(
            geminiInput,
            groqInput,
            groqModelInput
        )) {
            settingsPanel.addView(
                input,
                LinearLayout.LayoutParams(match, wrap).apply {
                    topMargin = dp(8)
                }
            )
        }

        val saveKeys = styledButton("SALVAR CONFIGURAÇÕES")

        saveKeys.setOnClickListener {
            saveKeys()
        }

        settingsPanel.addView(
            saveKeys,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(8)
            }
        )

        val pick = styledButton(
            "CONECTAR PASTA DO OBSIDIAN",
            Color.rgb(100, 190, 220)
        )

        pick.setOnClickListener {
            pickVault()
        }

        settingsPanel.addView(
            pick,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(8)
            }
        )

        root.addView(
            settingsPanel,
            LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(10)
            }
        )

        // CAMPO DE MENSAGEM

        val inputPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(PANEL, 18, Color.rgb(30, 75, 105))
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        msgInput = EditText(this).apply {
            hint = "Digite um comando..."
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 14f
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(10), dp(8), dp(8), dp(8))
            background = null
        }

        inputPanel.addView(
            msgInput,
            LinearLayout.LayoutParams(0, wrap, 1f)
        )

        micButton = styledButton("MIC")

        micButton.setOnClickListener {
            manualListen()
        }

        inputPanel.addView(
            micButton,
            LinearLayout.LayoutParams(wrap, dp(44)).apply {
                marginStart = dp(4)
            }
        )

        val send = styledButton("ENVIAR")

        send.setOnClickListener {
            sendTyped()
        }

        inputPanel.addView(
            send,
            LinearLayout.LayoutParams(wrap, dp(44)).apply {
                marginStart = dp(4)
            }
        )

        root.addView(
            inputPanel,
            LinearLayout.LayoutParams(match, wrap)
        )

        // BOTÃO DE CONFIGURAÇÕES

        val config = styledButton(
            "⚙  CONFIGURAÇÕES",
            Color.rgb(35, 65, 90)
        )

        config.setTextColor(WHITE)

        config.setOnClickListener {
            settingsPanel.visibility =
                if (settingsPanel.visibility == View.VISIBLE) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

            groqModelInput.setText(groqModel())
        }

        root.addView(
            config,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(8)
            }
        )

        val footer = label(
            "GEMINI  •  GROQ  •  MEMÓRIA OBSIDIAN",
            9f,
            MUTED,
            true
        )

        footer.gravity = Gravity.CENTER
        footer.setPadding(0, dp(10), 0, dp(4))

        root.addView(footer)

        setContentView(root)
    }

    private fun addMessage(
        speaker: String,
        message: String,
        user: Boolean
    ) {
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(
                if (user) Color.rgb(18, 65, 95)
                else PANEL,
                14
            )
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }

        val name = label(
            speaker,
            10f,
            if (user) CYAN else Color.rgb(110, 220, 255),
            true
        )

        val content = label(message, 13f, WHITE)
        content.setPadding(0, dp(4), 0, 0)

        // Correção: maxWidth pertence ao TextView.
        content.maxWidth =
            (resources.displayMetrics.widthPixels * 0.78f).toInt()

        bubble.addView(name)
        bubble.addView(content)

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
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
    }

    private fun initializeVoice() {
        tts = TextToSpeech(this) { s ->
            if (s == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")

                tts?.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {
                            sphere.talking = true
                        }

                        override fun onDone(id: String?) {
                            finishSpeaking()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            finishSpeaking()
                        }
                    }
                )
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

        status.text = "Configurações salvas."
    }

    private fun pickVault() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, 100)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            requestCode == 100 &&
            resultCode == Activity.RESULT_OK
        ) {
            val uri = data?.data ?: return

            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )

            prefs.edit()
                .putString("vault", uri.toString())
                .apply()

            status.text = "Pasta do Obsidian conectada."
        }
    }

    private fun sendTyped() {
        val message = msgInput.text.toString().trim()

        if (message.isEmpty()) return

        msgInput.setText("")
        addMessage("VOCÊ", message, true)
        ask(message)
    }

    private fun manualListen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Reconhecimento de voz indisponível."
            return
        }

        if (listening) {
            recognizer?.cancel()
            listening = false
            micButton.text = "MIC"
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

        startListening()
    }

    private fun startListening() {
        try {
            recognizer?.destroy()

            recognizer = SpeechRecognizer.createSpeechRecognizer(this)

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
                        status.text = "Não consegui entender. Tente novamente."
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
                        micButton.text = "MIC"

                        val matches = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )

                        val text = matches?.firstOrNull()?.trim()

                        if (!text.isNullOrEmpty()) {
                            addMessage("VOCÊ", text, true)
                            ask(text)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {}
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
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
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

        tts?.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "jarvis_${System.currentTimeMillis()}"
        )
    }

    private fun finishSpeaking() {
        runOnUiThread {
            sphere.talking = false
            status.text = "Pronto para receber comandos."
        }
    }

    private fun ask(message: String) {
        if (busy) {
            status.text = "Aguarde, estou respondendo."
            return
        }

        if (!hasKey()) {
            status.text = "Configure uma chave do Gemini ou da Groq."
            addMessage(
                "JARVIS",
                "Preciso que você configure uma chave de API primeiro.",
                false
            )
            return
        }

        busy = true
        status.text = "Processando sua mensagem..."

        history.put(
            JSONObject()
                .put("role", "user")
                .put("content", message)
        )

        Thread {
            var answer = ""

            try {
                if (geminiKey().isNotEmpty()) {
                    answer = askGemini(message)
                }

                if (
                    answer.isBlank() &&
                    groqKey().isNotEmpty()
                ) {
                    answer = askGroq(message)
                }

            } catch (e: Exception) {
                answer = ""
            }

            if (answer.isBlank()) {
                answer = "Não consegui obter uma resposta agora. Verifique sua conexão e as configurações das APIs."
            }

            val finalAnswer = answer

            history.put(
                JSONObject()
                    .put("role", "assistant")
                    .put("content", finalAnswer)
            )

            saveMemory(message, finalAnswer)

            runOnUiThread {
                busy = false
                status.text = "Resposta recebida."
                addMessage("JARVIS", finalAnswer, false)
                speak(finalAnswer)
            }
        }.start()
    }

    private fun askGemini(message: String): String {
        val models = listOf(
            "gemini-2.5-flash",
            "gemini-flash-latest"
        )

        for (model in models) {
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        model +
                        ":generateContent?key=" +
                        geminiKey()
                )

                val connection =
                    url.openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 20000
                connection.readTimeout = 60000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                val contents = JSONArray()

                contents.put(
                    JSONObject()
                        .put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "text",
                                    systemPrompt +
                                        "\n\nHistórico:\n" +
                                        history.toString() +
                                        "\n\nMensagem atual: " +
                                        message
                                )
                            )
                        )
                )

                val body = JSONObject()
                    .put("contents", contents)

                connection.outputStream.use {
                    it.write(body.toString().toByteArray())
                }

                val responseCode = connection.responseCode

                val response = if (responseCode in 200..299) {
                    connection.inputStream.bufferedReader().use {
                        it.readText()
                    }
                } else {
                    connection.errorStream?.bufferedReader()?.use {
                        it.readText()
                    } ?: ""
                }

                connection.disconnect()

                if (responseCode !in 200..299) {
                    continue
                }

                val json = JSONObject(response)

                val candidates = json.optJSONArray("candidates")
                    ?: continue

                val content = candidates
                    .optJSONObject(0)
                    ?.optJSONObject("content")
                    ?: continue

                val parts = content.optJSONArray("parts")
                    ?: continue

                val text = parts
                    .optJSONObject(0)
                    ?.optString("text")
                    ?: ""

                if (text.isNotBlank()) return text.trim()

            } catch (e: Exception) {
                continue
            }
        }

        return ""
    }

    private fun askGroq(message: String): String {
        val url = URL(
            "https://api.groq.com/openai/v1/chat/completions"
        )

        val connection =
            url.openConnection() as HttpURLConnection

        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 60000
        connection.doOutput = true

        connection.setRequestProperty(
            "Content-Type",
            "application/json"
        )

        connection.setRequestProperty(
            "Authorization",
            "Bearer ${groqKey()}"
        )

        val messages = JSONArray()

        messages.put(
            JSONObject()
                .put("role", "system")
                .put("content", systemPrompt)
        )

        val start = maxOf(0, history.length() - 12)

        for (i in start until history.length()) {
            val item = history.optJSONObject(i) ?: continue

            messages.put(item)
        }

        val body = JSONObject()
            .put("model", groqModel())
            .put("messages", messages)
            .put("temperature", 0.7)
            .put("max_tokens", 500)

        connection.outputStream.use {
            it.write(body.toString().toByteArray())
        }

        val responseCode = connection.responseCode

        val response = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use {
                it.readText()
            }
        } else {
            connection.errorStream?.bufferedReader()?.use {
                it.readText()
            } ?: ""
        }

        connection.disconnect()

        if (responseCode !in 200..299) {
            return ""
        }

        val json = JSONObject(response)

        val choices = json.optJSONArray("choices")
            ?: return ""

        return choices
            .optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            ?.trim()
            ?: ""
    }

    private fun saveMemory(
        question: String,
        answer: String
    ) {
        val vault = prefs.getString("vault", "") ?: ""

        if (vault.isBlank()) return

        try {
            val uri = Uri.parse(vault)

            val fileName = "Jarvis-Memoria.md"

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                uri,
                DocumentsContract.getTreeDocumentId(uri)
            )

            val cursor = contentResolver.query(
                childrenUri,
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
                    val name = it.getString(1)

                    if (name == fileName) {
                        val id = it.getString(0)

                        fileUri =
                            DocumentsContract.buildDocumentUriUsingTree(
                                uri,
                                id
                            )

                        break
                    }
                }
            }

            if (fileUri == null) {
                fileUri = DocumentsContract.createDocument(
                    contentResolver,
                    uri,
                    "text/markdown",
                    fileName
                )
            }

            val target = fileUri ?: return

            val oldText = try {
                contentResolver.openInputStream(target)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: ""
            } catch (e: Exception) {
                ""
            }

            val date = SimpleDateFormat(
                "dd/MM/yyyy HH:mm",
                Locale("pt", "BR")
            ).format(Date())

            val newText = oldText +
                "\n\n## Conversa - $date\n\n" +
                "**Davi:** $question\n\n" +
                "**JARVIS:** $answer\n"

            contentResolver.openOutputStream(
                target,
                "wt"
            )?.bufferedWriter()?.use {
                it.write(newText)
            }

        } catch (e: Exception) {
            // A memória não deve interromper a conversa.
        }
    }

    override fun onPause() {
        super.onPause()
        active = false
    }

    override fun onResume() {
        super.onResume()
        active = true
    }

    override fun onDestroy() {
        super.onDestroy()

        recognizer?.destroy()
        recognizer = null

        tts?.stop()
        tts?.shutdown()
        tts = null

        handler.removeCallbacksAndMessages(null)
    }
}
