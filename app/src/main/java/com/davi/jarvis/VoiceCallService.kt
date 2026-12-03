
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
        const val ACTION_SPEECH_RESULT = "com.davi.jarvis.SPEECH_RESULT"
        const val EXTRA_TEXT = "recognized_text"

        private const val CHANNEL_ID = "jarvis_call_channel"
        private const val NOTIFICATION_ID = 2026
    }

    private val handler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var callActive = false

    private val retryTask = Runnable {
        if (callActive && !listening) {
            startRecognition()
        }
    }

    private val resumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_RESUME) {
                scheduleRetry(500)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()

        val filter = IntentFilter(ACTION_RESUME)

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                resumeReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            registerReceiver(resumeReceiver, filter)
        }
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

        startRecognition()

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ligação com JARVIS",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager =
                getSystemService(NotificationManager::class.java)

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("JARVIS em ligação")
            .setContentText(
                "Microfone ativo. Encerre a ligação pelo aplicativo."
            )
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    private fun scheduleRetry(delay: Long) {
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

            recognizer = SpeechRecognizer.createSpeechRecognizer(this)

            recognizer?.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {}

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        listening = false
                    }

                    override fun onError(error: Int) {
                        listening = false
                        scheduleRetry(1200)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false

                        val matches = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )

                        val phrase = matches?.firstOrNull()?.trim()

                        if (!phrase.isNullOrBlank()) {
                            val resultIntent = Intent(
                                ACTION_SPEECH_RESULT
                            ).apply {
                                setPackage(packageName)
                                putExtra(EXTRA_TEXT, phrase)
                            }

                            sendBroadcast(resultIntent)
                        } else {
                            scheduleRetry(700)
                        }
                    }

                    override fun onPartialResults(
                        partialResults: Bundle?
                    ) {}

                    override fun onEvent(
                        eventType: Int,
                        params: Bundle?
                    ) {}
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
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
                )
            }

            listening = true
            recognizer?.startListening(speechIntent)

        } catch (error: Exception) {
            listening = false
            scheduleRetry(1500)
        }
    }

    override fun onDestroy() {
        callActive = false

        handler.removeCallbacksAndMessages(null)

        unregisterReceiver(resumeReceiver)

        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null

        listening = false

        stopForeground(STOP_FOREGROUND_REMOVE)

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
