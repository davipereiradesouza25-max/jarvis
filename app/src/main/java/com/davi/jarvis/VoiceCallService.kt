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

class VoiceCallService : Service() {

    companion object {
        const val ACTION_START = "com.davi.jarvis.CALL_START"
        const val ACTION_RESUME = "com.davi.jarvis.CALL_RESUME"
        const val ACTION_TTS_STARTED = "com.davi.jarvis.TTS_STARTED"
        const val ACTION_SPEECH_RESULT = "com.davi.jarvis.SPEECH_RESULT"

        const val EXTRA_TEXT = "recognized_text"

        private const val CHANNEL_ID = "molly_call_channel"
        private const val NOTIFICATION_ID = 2026
    }

    private val handler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null

    private var callActive = false
    private var listening = false
    private var ttsActive = false
    private var receiverRegistered = false

    private val retryTask = Runnable {
        if (callActive && !ttsActive && !listening) {
            startRecognition()
        }
    }

    private val controlReceiver = object : BroadcastReceiver() {

        override fun onReceive(
            context: Context?,
            intent: Intent?
        ) {

            when (intent?.action) {

                ACTION_TTS_STARTED -> {
                    pauseRecognition()
                }

                ACTION_RESUME -> {
                    resumeRecognition()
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
            registerReceiver(
                controlReceiver,
                filter
            )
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

    // ---------------- NOTIFICAÇÃO ----------------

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
                .setContentText(
                    "Modo de voz ativo."
                )
                .setSmallIcon(
                    android.R.drawable.ic_btn_speak_now
                )
                .setOngoing(true)
                .build()

        } else {

            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Molly em ligação")
                .setContentText(
                    "Modo de voz ativo."
                )
                .setSmallIcon(
                    android.R.drawable.ic_btn_speak_now
                )
                .setOngoing(true)
                .build()
        }
    }

    // ---------------- CONTROLE DO MICROFONE ----------------

    private fun scheduleRetry(delay: Long) {

        if (!callActive || ttsActive) return

        handler.removeCallbacks(retryTask)

        handler.postDelayed(
            retryTask,
            delay
        )
    }

    private fun pauseRecognition() {

        ttsActive = true

        // Cancela qualquer tentativa de reiniciar o microfone.
        handler.removeCallbacks(retryTask)

        // Desliga o reconhecimento enquanto a Molly fala.
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }

        recognizer = null
        listening = false
    }

    private fun resumeRecognition() {

        if (!callActive) return

        ttsActive = false
        listening = false

        // Pequeno intervalo para evitar capturar o final do áudio.
        scheduleRetry(700)
    }

    // ---------------- RECONHECIMENTO DE VOZ ----------------

    private fun startRecognition() {

        if (!callActive) return
        if (ttsActive) return
        if (listening) return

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

                    override fun onReadyForSpeech(
                        params: Bundle?
                    ) {
                        if (!ttsActive) {
                            listening = true
                        }
                    }

                    override fun onBeginningOfSpeech() {
                        // Não enviamos eventos de interrupção aqui.
                        // A Molly não deve ouvir o próprio alto-falante.
                    }

                    override fun onRmsChanged(
                        rmsdB: Float
                    ) {
                    }

                    override fun onBufferReceived(
                        buffer: ByteArray?
                    ) {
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

                        if (!ttsActive) {
                            scheduleRetry(1000)
                        }
                    }

                    override fun onResults(
                        results: Bundle?
                    ) {

                        listening = false

                        val matches =
                            results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )

                        val phrase =
                            matches?.firstOrNull()?.trim()

                        if (!phrase.isNullOrBlank()) {

                            sendRecognizedPhrase(phrase)

                        } else {

                            scheduleRetry(600)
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
                    false
                )

                putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )
            }

            listening = true

            recognizer?.startListening(speechIntent)

        } catch (error: Exception) {

            listening = false

            try {
                recognizer?.destroy()
            } catch (_: Exception) {
            }

            recognizer = null

            scheduleRetry(1500)
        }
    }

    private fun sendRecognizedPhrase(phrase: String) {

        val resultIntent = Intent(
            ACTION_SPEECH_RESULT
        ).apply {

            setPackage(packageName)

            putExtra(
                EXTRA_TEXT,
                phrase
            )
        }

        sendBroadcast(resultIntent)
    }

    // ---------------- ENCERRAMENTO ----------------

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
