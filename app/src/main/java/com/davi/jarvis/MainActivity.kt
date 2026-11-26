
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

        bubble.addView(name)
        bubble.addView(content)

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        params.maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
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
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 42 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return

            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )

                prefs.edit()
                    .putString("vault", uri.toString())
                    .apply()

                status.text = "Pasta do Obsidian conectada!"
                settingsPanel.visibility = View.GONE

            } catch (e: Exception) {
                status.text = "Não consegui usar essa pasta."
            }
        }
    }

    private fun sendTyped() {
        val t = msgInput.text.toString().trim()

        if (t.isEmpty() || busy) return

        if (!hasKey()) {
            status.text = "Salve uma chave em Configurações primeiro."
            return
        }

        msgInput.setText("")
        recognizer?.cancel()
        listening = false

        ask(t)
    }

    private fun manualListen() {
        if (busy) return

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

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Reconhecimento de voz indisponível."
            return
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(listener)
        }

        recognizer?.cancel()
        listening = true

        status.text = "Escutando seu comando..."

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
                RecognizerIntent.EXTRA_PROMPT,
                "Fale com o JARVIS"
            )
        }

        recognizer?.startListening(intent)
    }

    override fun onRequestPermissionsResult(
        code: Int,
        perms: Array<out String>,
        res: IntArray
    ) {
        super.onRequestPermissionsResult(code, perms, res)
        startListening()
    }

    override fun onResume() {
        super.onResume()
        active = true
        startListening()
    }

    override fun onPause() {
        super.onPause()
        active = false
        listening = false
        recognizer?.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        recognizer?.destroy()
        tts?.shutdown()
    }

    private fun finishSpeaking() {
        runOnUiThread {
            sphere.talking = false
            busy = false

            handler.postDelayed(
                { startListening() },
                400
            )
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(p: Bundle?) {}

        override fun onError(error: Int) {
            listening = false

            if (active && !busy) {
                handler.postDelayed(
                    { startListening() },
                    700
                )
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false

            val text = results
                ?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION
                )
                ?.firstOrNull() ?: ""

            if (text.isNotBlank()) {
                if (
                    text.contains("jarvis", ignoreCase = true) ||
                    !text.contains("jarvis", ignoreCase = true)
                ) {
                    if (hasKey()) {
                        ask(text)
                    } else {
                        status.text = "Configure uma chave primeiro."
                    }
                }
            } else if (active && !busy) {
                handler.postDelayed(
                    { startListening() },
                    300
                )
            }
        }
    }

    private fun startListening() {
        if (!active || busy || listening) return
        if (!hasKey()) return

        if (
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text =
                "Reconhecimento de voz indisponível neste celular."
            return
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(listener)
        }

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
        }

        listening = true
        status.text = "Ouvindo... diga: Jarvis, ..."

        recognizer?.startListening(intent)
    }

    // ---------- MEMÓRIA OBSIDIAN ----------

    private fun memUri(): Uri? {
        val vs = prefs.getString("vault", null) ?: return null

        return try {
            val tree = Uri.parse(vs)
            val rootId = DocumentsContract.getTreeDocumentId(tree)

            val children =
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    tree,
                    rootId
                )

            var found: Uri? = null

            contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { c ->
                while (found == null && c.moveToNext()) {
                    val name = c.getString(1) ?: ""

                    if (name.startsWith("Jarvis-Memoria")) {
                        found =
                            DocumentsContract.buildDocumentUriUsingTree(
                                tree,
                                c.getString(0)
                            )
                    }
                }
            }

            found ?: DocumentsContract.createDocument(
                contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(
                    tree,
                    rootId
                ),
                "text/markdown",
                "Jarvis-Memoria.md"
            )

        } catch (e: Exception) {
            null
        }
    }

    private fun readMemory(): String {
        val u = memUri() ?: return ""

        return try {
            val t = contentResolver
                .openInputStream(u)
                ?.bufferedReader()
                ?.use { it.readText() } ?: ""

            if (t.length > 2500) {
                t.takeLast(2500)
            } else {
                t
            }

        } catch (e: Exception) {
            ""
        }
    }

    private fun saveMemory(user: String, reply: String) {
        val u = memUri() ?: return

        try {
            val old = contentResolver
                .openInputStream(u)
                ?.bufferedReader()
                ?.use { it.readText() } ?: ""

            val stamp = SimpleDateFormat(
                "yyyy-MM-dd HH:mm",
                Locale.getDefault()
            ).format(Date())

            val u1 = user.replace("\n", " ")
            val r1 = reply.replace("\n", " ")

            val line =
                "- $stamp | Davi: $u1 | Jarvis: $r1\n"

            contentResolver
                .openOutputStream(u, "wt")
                ?.use {
                    it.write((old + line).toByteArray())
                }

        } catch (e: Exception) {
        }
    }

    // ---------- INTELIGÊNCIA ARTIFICIAL ----------

    private fun addTurn(role: String, text: String) {
        val part = JSONObject().put("text", text)

        history.put(
            JSONObject()
                .put("role", role)
                .put("parts", JSONArray().put(part))
        )

        while (history.length() > 10) {
            history.remove(0)
        }

        while (
            history.length() > 0 &&
            history.getJSONObject(0).getString("role") == "model"
        ) {
            history.remove(0)
        }
    }

    private fun post(
        url: String,
        headers: Map<String, String>,
        body: JSONObject
    ): Pair<Int, String> {

        val con = URL(url).openConnection() as HttpURLConnection

        con.requestMethod = "POST"
        con.connectTimeout = 20000
        con.readTimeout = 60000

        con.setRequestProperty(
            "Content-Type",
            "application/json"
        )

        for ((k, v) in headers) {
            con.setRequestProperty(k, v)
        }

        con.doOutput = true

        con.outputStream.use {
            it.write(body.toString().toByteArray())
        }

        val code = con.responseCode

        val stream =
            if (code in 200..299) {
                con.inputStream
            } else {
                con.errorStream
            }

        val txt = stream
            ?.bufferedReader()
            ?.use { it.readText() } ?: ""

        con.disconnect()

        return Pair(code, txt)
    }

    private fun errMsg(txt: String): String {
        return try {
            JSONObject(txt)
                .getJSONObject("error")
                .getString("message")
                .take(250)
        } catch (e: Exception) {
            txt.take(250)
        }
    }

    private fun callGemini(sys: String): Pair<String?, String> {
        val key = geminiKey()

        if (key.isEmpty()) {
            return Pair(null, "Sem chave do Gemini.")
        }

        val models = listOf(
            "gemini-2.5-flash",
            "gemini-flash-latest"
        )

        var err = "Erro desconhecido."

        for (modelName in models) {
            try {
                val body = JSONObject()
                    .put(
                        "system_instruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", sys)
                            )
                        )
                    )
                    .put("contents", history)

                val res = post(
                    "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent",
                    mapOf("x-goog-api-key" to key),
                    body
                )

                if (res.first == 200) {
                    val candidates =
                        JSONObject(res.second)
                            .optJSONArray("candidates")

                    if (
                        candidates == null ||
                        candidates.length() == 0
                    ) {
                        err = "Gemini não devolveu resposta."
                        continue
                    }

                    val parts = candidates
                        .getJSONObject(0)
                        .optJSONObject("content")
                        ?.optJSONArray("parts")

                    val answer = StringBuilder()

                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            answer.append(
                                parts.getJSONObject(i)
                                    .optString("text", "")
                            )
                        }
                    }

                    val reply = answer
                        .toString()
                        .replace("*", "")
                        .trim()

                    if (reply.isNotEmpty()) {
                        return Pair(reply, "")
                    }

                    err = "O Gemini respondeu com mensagem vazia."

                } else {
                    val detail = errMsg(res.second)

                    err = when (res.first) {
                        504 -> "Gemini: tempo limite excedido (504)."
                        429 -> "Gemini: limite de solicitações atingido (429)."
                        404 -> "Gemini: modelo não encontrado (404). $detail"
                        else -> "Gemini HTTP ${res.first}: $detail"
                    }

                    if (res.first == 401 || res.first == 403) {
                        return Pair(null, err)
                    }
                }

            } catch (e: Exception) {
                err =
                    "Falha de conexão com Gemini: ${e.javaClass.simpleName}."
            }
        }

        return Pair(null, err)
    }

    private fun callGroq(sys: String): Pair<String?, String> {
        val key = groqKey()

        if (key.isEmpty()) {
            return Pair(null, "Sem chave da Groq.")
        }

        return try {
            val msgs = JSONArray().put(
                JSONObject()
                    .put("role", "system")
                    .put("content", sys)
            )

            for (i in 0 until history.length()) {
                val h = history.getJSONObject(i)

                val role =
                    if (h.getString("role") == "model") {
                        "assistant"
                    } else {
                        "user"
                    }

                val content = h
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")

                msgs.put(
                    JSONObject()
                        .put("role", role)
                        .put("content", content)
                )
            }

            val model = groqModel()

            val body = JSONObject()
                .put("model", model)
                .put("messages", msgs)

            val res = post(
                "https://api.groq.com/openai/v1/chat/completions",
                mapOf("Authorization" to "Bearer $key"),
                body
            )

            if (res.first == 200) {
                val t = JSONObject(res.second)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .replace("*", "")
                    .trim()

                if (t.isEmpty()) {
                    Pair(null, "Resposta vazia da Groq.")
                } else {
                    Pair(t, "")
                }

            } else {
                val detail = errMsg(res.second)

                val message = when (res.first) {
                    404 ->
                        "Groq 404: modelo '$model' não encontrado ou sem acesso. Confira o ID no Console da Groq. $detail"
                    401 ->
                        "Groq 401: chave da API inválida. $detail"
                    429 ->
                        "Groq 429: limite de solicitações atingido. $detail"
                    503 ->
                        "Groq 503: serviço temporariamente indisponível. $detail"
                    else ->
                        "Groq HTTP ${res.first}: $detail"
                }

                Pair(null, message)
            }

        } catch (e: Exception) {
            Pair(
                null,
                "Groq: falha de conexão (${e.javaClass.simpleName})."
            )
        }
    }

    private fun ask(text: String) {
        busy = true
        status.text = "Processando comando..."

        addMessage("VOCÊ", text, true)

        addTurn("user", text)

        Thread {
            val mem = readMemory()

            val sys =
                if (mem.isBlank()) {
                    systemPrompt
                } else {
                    systemPrompt +
                        "\n\nMemória de conversas passadas (use só se for relevante):\n" +
                        mem
                }

            var res = callGemini(sys)

            if (res.first == null && groqKey().isNotEmpty()) {
                val geminiError = res.second
                val g = callGroq(sys)

                res =
                    if (g.first != null) {
                        g
                    } else {
                        Pair(null, "$geminiError | ${g.second}")
                    }
            }

            val out: String

            if (res.first != null) {
                out = res.first!!
                addTurn("model", out)
            } else {
                out = "Não consegui obter uma resposta. ${res.second}"
            }

            saveMemory(text, out)

            runOnUiThread {
                if (res.first != null) {
                    addMessage("J.A.R.V.I.S.", out, false)
                    status.text = "Resposta recebida."
                } else {
                    addMessage("SISTEMA", out, false)
                    status.text = "Não foi possível completar o comando."
                }

                val speechResult = tts?.speak(
                    out,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "jarvis_reply"
                )

                if (
                    speechResult == null ||
                    speechResult == TextToSpeech.ERROR
                ) {
                    finishSpeaking()
                }
            }

        }.start()
    }
}
