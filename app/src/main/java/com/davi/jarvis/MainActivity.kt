package com.davi.jarvis

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class SphereView(context: Context) : View(context) {
    private val n = 700
    private val px = FloatArray(n)
    private val py = FloatArray(n)
    private val pz = FloatArray(n)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var angle = 0f
    @Volatile var talking = false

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
        c.drawColor(Color.BLACK)
        val cx = width / 2f
        val cy = height / 2f
        val mul = if (talking) 1.15f else 1f
        val radius = min(width, height) * 0.35f * mul
        angle += if (talking) 0.02f else 0.01f
        val ca = cos(angle)
        val sa = sin(angle)
        paint.color = Color.rgb(150, 220, 255)
        for (i in 0 until n) {
            val x = px[i] * ca + pz[i] * sa
            val z = -px[i] * sa + pz[i] * ca
            val depth = (z + 1f) / 2f
            paint.alpha = (80 + 175 * depth).toInt()
            c.drawCircle(cx + x * radius, cy + py[i] * radius, 2f + 2.5f * depth, paint)
        }
        postInvalidateOnAnimation()
    }
}

class MainActivity : Activity() {
    private lateinit var sphere: SphereView
    private lateinit var status: TextView
    private lateinit var keyInput: EditText
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val history = JSONArray()
    private var busy = false
    private var listening = false
    private var active = false

    private val systemPrompt =
        "Você é o Jarvis, assistente de voz do Davi. Responda em português do Brasil, " +
        "em no máximo 3 frases curtas, de forma simpática, sem markdown e sem asteriscos."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        sphere = SphereView(this)
        root.addView(sphere, LinearLayout.LayoutParams(match, 0, 1f))

        status = TextView(this).apply {
            setTextColor(Color.rgb(150, 220, 255))
            textSize = 16f
            setPadding(32, 16, 32, 16)
            text = "Cole a chave do Gemini e toque em Salvar"
        }
        root.addView(status)

        keyInput = EditText(this).apply {
            hint = if (getKey().isNotEmpty()) "Chave salva (cole outra para trocar)" else "Cole a chave do Gemini"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(keyInput, LinearLayout.LayoutParams(match, ViewGroup.LayoutParams.WRAP_CONTENT))

        val save = Button(this).apply {
            text = "Salvar chave"
            setOnClickListener {
                val k = keyInput.text.toString().trim()
                if (k.isNotEmpty()) {
                    getSharedPreferences("jarvis", MODE_PRIVATE).edit().putString("key", k).apply()
                    keyInput.setText("")
                    keyInput.hint = "Chave salva (cole outra para trocar)"
                    status.text = "Chave salva!"
                    startListening()
                }
            }
        }
        root.addView(save, LinearLayout.LayoutParams(match, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        tts = TextToSpeech(this) { s ->
            if (s == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { sphere.talking = true }
                    override fun onDone(id: String?) { finishSpeaking() }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { finishSpeaking() }
                })
            }
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }

    private fun getKey(): String =
        getSharedPreferences("jarvis", MODE_PRIVATE).getString("key", "") ?: ""

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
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
            handler.postDelayed({ startListening() }, 400)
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
            if (active && !busy) handler.postDelayed({ startListening() }, 700)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull() ?: ""
            if (text.contains("jarvis", ignoreCase = true)) {
                ask(text)
            } else if (active && !busy) {
                handler.postDelayed({ startListening() }, 300)
            }
        }
    }

    private fun startListening() {
        if (!active || busy || listening) return
        if (getKey().isEmpty()) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Reconhecimento de voz indisponível neste celular"
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(listener)
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
        }
        listening = true
        status.text = "Ouvindo... diga: Jarvis, ..."
        recognizer?.startListening(intent)
    }

    private fun addTurn(role: String, text: String) {
        val part = JSONObject().put("text", text)
        history.put(JSONObject().put("role", role).put("parts", JSONArray().put(part)))
        while (history.length() > 10) history.remove(0)
    }

    private fun ask(text: String) {
        busy = true
        status.text = "Pensando..."
        addTurn("user", text)
        Thread {
            var reply: String
            try {
                val body = JSONObject()
                    .put("system_instruction", JSONObject().put("parts",
                        JSONArray().put(JSONObject().put("text", systemPrompt))))
                    .put("contents", history)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent")
                val con = url.openConnection() as HttpURLConnection
                con.requestMethod = "POST"
                con.connectTimeout = 15000
                con.readTimeout = 30000
                con.setRequestProperty("Content-Type", "application/json")
                con.setRequestProperty("x-goog-api-key", getKey())
                con.doOutput = true
                con.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = con.responseCode
                if (code == 200) {
                    val resp = con.inputStream.bufferedReader().readText()
                    reply = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                        .getJSONObject(0).getString("text")
                        .replace("*", "").trim()
                    addTurn("model", reply)
                } else {
                    reply = "Erro $code do Gemini."
                    history.remove(history.length() - 1)
                }
            } catch (e: Exception) {
                reply = "Não consegui falar com o Gemini."
                history.remove(history.length() - 1)
            }
            runOnUiThread {
                status.text = reply
                if (reply.length > 3500) reply = reply.take(3500)
                tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
            }
        }.start()
    }
}
