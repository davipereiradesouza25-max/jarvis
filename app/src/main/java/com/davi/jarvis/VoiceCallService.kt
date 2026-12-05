
package com.davi.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer
import java.util.Locale

class VoiceCallService : Service() {

    companion object {
        const val ACTION_START = "com.davi.jarvis.CALL_START"
        const val ACTION_RESUME = "com.davi.jarvis.CALL_RESUME"
        const val ACTION_TTS_STARTED = "com.davi.jarvis.TTS_STARTED"
        const val ACTION_SPEECH_RESULT = "com.davi.jarvis.SPEECH_RESULT"
        const val ACTION_SPEECH_PARTIAL = "com.davi.jarvis.SPEECH_PARTIAL"

        const val EXTRA_TEXT = "recognized_text"
        const val EXTRA_TTS_TEXT = "tts_text"

        private const val CHANNEL_ID = "molly_call_channel"
        private const val NOTIFICATION_ID = 2026
    }

    private val handler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null

    private var callActive = false
    private var listening = false
    private var ttsActive = false
    private var receiverRegistered = false

    private var lastTtsText = ""
    private var lastTtsTime = 0L

    private val retryTask = Runnable {
        if (callActive && !listening) {
            startRecognition()
        }
    }

    private val clearTtsTask = Runnable {
        if (!ttsActive) {
            lastTtsText = ""
        }
    }

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(
            context: Context?,
            intent: Intent?
        ) {
            when (intent?.action) {
                ACTION_TTS_STARTED -> {
                    ttsActive = true
                    lastTtsText =
                        intent.getStringExtra(EXTRA_TTS_TEXT) ?: ""
                    lastTtsTime = System.currentTimeMillis()
                    handler.removeCallbacks(clearTtsTask)
                }

                ACTION_RESUME -> {
                    ttsActive = false
                    lastTtsTime = System.currentTimeMillis()
                    handler.removeCallbacks(clearTtsTask)
                    handler.postDelayed(clearTtsTask, 2200)

                    if (!listening) {
                        scheduleRetry(300)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()

        val filter = IntentFilter().apply {
            addAction(ACTION_TTS_STARTED)
            addAction(ACTION_RESUME)
        }

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                controlReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(controlReceiver, filter)
        }

        receiverRegistered = true
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        callActive = true

        startForeground(
            NOTIFICATION_ID,
            createNotification()
        )

        scheduleRetry(300)

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ligação com Molly",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager =
                getSystemService(NotificationManager::class.java)

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Molly em ligação")
                .setContentText("Modo de voz ativo.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Molly em ligação")
                .setContentText("Modo de voz ativo.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        }
    }

    private fun scheduleRetry(delay: Long) {
        if (!callActive || listening) return

        handler.removeCallbacks(retryTask)
        handler.postDelayed(retryTask, delay)
    }

    private fun startRecognition() {
        if (!callActive || listening) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleRetry(2500)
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
                    }

                    override fun onBeginningOfSpeech() {
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                    }

                    override fun onEndOfSpeech() {
                        listening = false
                    }

                    override fun onError(error: Int) {
                        listening = false

                        try {
                            recognizer?.destroy()
                        } catch (_: Exception) {
                        }

                        recognizer = null
                        scheduleRetry(700)
                    }

                    override fun onPartialResults(
                        partialResults: Bundle?
                    ) {
                        val matches =
                            partialResults?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )

                        val phrase = matches?.firstOrNull()?.trim()

                        if (!phrase.isNullOrBlank() &&
                            !isProbablyMollyEcho(phrase)
                        ) {
                            sendPhrase(
                                ACTION_SPEECH_PARTIAL,
                                phrase
                            )
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false

                        val matches =
                            results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )

                        val phrase = matches?.firstOrNull()?.trim()

                        if (!phrase.isNullOrBlank() &&
                            !isProbablyMollyEcho(phrase)
                        ) {
                            sendPhrase(
                                ACTION_SPEECH_RESULT,
                                phrase
                            )
                        }

                        scheduleRetry(400)
                    }

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {
                    }
                }
            )

            val speechIntent = Intent(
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
                    true
                )
                putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )
            }

            listening = true
            recognizer?.startListening(speechIntent)

        } catch (_: Exception) {
            listening = false

            try {
                recognizer?.destroy()
            } catch (_: Exception) {
            }

            recognizer = null
            scheduleRetry(1200)
        }
    }
  
    private fun sendPhrase(action: String, phrase: String) {
        val event = Intent(action).apply {
            setPackage(packageName)
            putExtra(EXTRA_TEXT, phrase)
        }

        sendBroadcast(event)
    }

    // Compara o reconhecimento com o texto que a Molly acabou de falar.
    // Isso é uma proteção simples contra eco, não um cancelamento acústico.
    private fun normalizeText(text: String): String {
        val normalized = Normalizer.normalize(
            text.lowercase(Locale.ROOT),
            Normalizer.Form.NFD
        )

        return normalized
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isProbablyMollyEcho(recognized: String): Boolean {
        if (lastTtsText.isBlank()) return false

        val elapsed = System.currentTimeMillis() - lastTtsTime

        // Considera a fala atual e um pequeno intervalo após ela terminar.
        if (!ttsActive && elapsed > 2200) return false

        val heard = normalizeText(recognized)
        val spoken = normalizeText(lastTtsText)

        if (heard.isBlank() || spoken.isBlank()) return false

        if (spoken.contains(heard) || heard.contains(spoken)) {
            return true
        }

        val heardWords = heard.split(" ").filter { it.isNotBlank() }
        val spokenWords = spoken.split(" ").filter { it.isNotBlank() }

        if (heardWords.size < 4) return false

        val matchingWords = heardWords.count { word ->
            spokenWords.contains(word)
        }

        val similarity =
            matchingWords.toFloat() / heardWords.size.toFloat()

        return similarity >= 0.85f
    }

    override fun onDestroy() {
        callActive = false
        ttsActive = false
        listening = false

        handler.removeCallbacksAndMessages(null)

        if (receiverRegistered) {
            try {
                unregisterReceiver(controlReceiver)
            } catch (_: Exception) {
            }

            receiverRegistered = false
        }

        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
