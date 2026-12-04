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

/**
 * Serviço de reconhecimento de voz do modo de conversa da Molly.
 *
 * Este serviço não controla o TextToSpeech diretamente: a fala da Molly
 * pertence à MainActivity. Quando detecta que o usuário começou a falar,
 * envia ACTION_SPEECH_STARTED para a Activity interromper o áudio.
 */
class VoiceCallService : Service() {

    companion object {
        const val ACTION_START = "com.davi.jarvis.CALL_START"
        const val ACTION_RESUME = "com.davi.jarvis.CALL_RESUME"
        const val ACTION_TTS_STARTED = "com.davi.jarvis.TTS_STARTED"
        const val ACTION_SPEECH_STARTED = "com.davi.jarvis.USER_SPEECH_STARTED"
        const val ACTION_SPEECH_RESULT = "com.davi.jarvis.SPEECH_RESULT"
        const val EXTRA_TEXT = "recognized_text"

        private const val CHANNEL_ID = "molly_call_channel"
        private const val NOTIFICATION_ID = 2026
    }

    private val handler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var callActive = false
    private var ttsActive = false
    private var speechStartSent = false
    private var receiverRegistered = false

    private val retryTask = Runnable {
        if (callActive && !listening) {
            startRecognition()
        }
    }

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_TTS_STARTED -> {
                    // A Molly começou a falar. Mantemos o reconhecimento
                    // ativo para detectar quando o usuário quiser interromper.
                    ttsActive = true
                    scheduleRetry(250)
                }

                ACTION_RESUME -> {
                    // A fala da Molly terminou normalmente.
                    ttsActive = false
                    scheduleRetry(250)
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

        scheduleRetry(150)
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ligação com Molly",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Molly em ligação")
                .setContentText("Microfone ativo. Encerre a ligação pelo aplicativo.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Molly em ligação")
                .setContentText("Microfone ativo. Encerre a ligação pelo aplicativo.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        }
    }

    private fun scheduleRetry(delay: Long) {
        if (!callActive) return
        handler.removeCallbacks(retryTask)
        handler.postDelayed(retryTask, delay)
    }

    private fun notifyUserStartedSpeaking() {
        if (speechStartSent) return
        speechStartSent = true

        // A MainActivity receberá este aviso e chamará tts.stop().
        val event = Intent(ACTION_SPEECH_STARTED).setPackage(packageName)
        sendBroadcast(event)

        // A partir daqui, a Molly já deve estar sendo interrompida.
        ttsActive = false
    }

    private fun sendRecognizedPhrase(phrase: String) {
        val resultIntent = Intent(ACTION_SPEECH_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_TEXT, phrase)
        }
        sendBroadcast(resultIntent)
    }
        private fun startRecognition() {
        if (!callActive || listening) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleRetry(2500)
            return
        }

        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechStartSent = false

            recognizer?.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                    }

                    override fun onBeginningOfSpeech() {
                        // Se a Molly estiver falando, este evento sinaliza
                        // que o usuário quer assumir a conversa.
                        if (ttsActive) {
                            notifyUserStartedSpeaking()
                        }
                    }

                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        listening = false
                    }

                    override fun onError(error: Int) {
                        listening = false
                        recognizer?.destroy()
                        recognizer = null

                        // Durante a fala da Molly, tenta reabrir a escuta
                        // rapidamente caso o reconhecimento tenha falhado.
                        scheduleRetry(if (ttsActive) 450 else 1100)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false

                        val matches = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )
                        val phrase = matches?.firstOrNull()?.trim()

                        if (!phrase.isNullOrBlank()) {
                            sendRecognizedPhrase(phrase)
                            // A MainActivity processará a frase e avisará
                            // quando a Molly começar a responder por voz.
                        } else {
                            scheduleRetry(if (ttsActive) 450 else 700)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        // O resultado final é usado para evitar enviar
                        // a mesma frase várias vezes.
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }
            )

            val speechIntent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            listening = true
            recognizer?.startListening(speechIntent)

        } catch (error: Exception) {
            listening = false
            recognizer?.destroy()
            recognizer = null
            scheduleRetry(1500)
        }
    }

    override fun onDestroy() {
        callActive = false
        ttsActive = false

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
        listening = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
