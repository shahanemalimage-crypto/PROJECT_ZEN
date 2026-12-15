package com.projectneo.app

import android.app.*
import android.content.*
import android.media.*
import android.os.*
import android.speech.*
import java.util.Locale
import kotlin.math.sqrt

class NeoListeningService : Service() {
    companion object {
        const val ACTION_STATUS = "com.projectneo.app.STATUS"
        const val EXTRA_STATUS = "status"
        const val EXTRA_COMMAND = "command"
        private const val CHANNEL_ID = "neo_armed"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_STOP = "com.projectneo.app.STOP"
    }

    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var lastSnap = 0L
    private var speechActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIFICATION_ID, notification)

        if (!running) {
            running = true
            broadcastStatus("STATUS: ARMED — LISTENING FOR A SNAP")
            startSnapDetection()
        }
        return START_NOT_STICKY
    }

    private fun startSnapDetection() {
        worker = Thread {
            try {
                val sampleRate = 16000
                val minBuffer = AudioRecord.getMinBufferSize(
                    sampleRate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuffer <= 0) {
                    broadcastStatus("MICROPHONE INITIALIZATION FAILED")
                    stopSelf()
                    return@Thread
                }
                val buffer = ShortArray(minBuffer / 2)
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC, sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, minBuffer
                )
                recorder?.startRecording()
                var previousRms = 0.0
                while (running && !speechActive) {
                    val count = recorder?.read(buffer, 0, buffer.size) ?: 0
                    if (count > 0) {
                        var sum = 0.0
                        for (i in 0 until count) {
                            val v = buffer[i].toDouble()
                            sum += v * v
                        }
                        val rms = sqrt(sum / count)
                        val now = System.currentTimeMillis()
                        // Simple transient detector; sensitivity varies by phone and environment.
                        if (rms > 9500 && previousRms < 3500 && now - lastSnap > 1400) {
                            lastSnap = now
                            runOnMain { beginVoiceCommand() }
                        }
                        previousRms = rms
                    }
                }
            } catch (_: SecurityException) {
                broadcastStatus("MICROPHONE PERMISSION DENIED")
                stopSelf()
            } catch (_: Exception) {
                broadcastStatus("SNAP DETECTION STOPPED")
                stopSelf()
            }
        }.apply { name = "NEO-SnapDetector"; start() }
    }

    private fun beginVoiceCommand() {
        if (!running || speechActive) return
        speechActive = true
        try { recorder?.stop() } catch (_: Exception) {}
        recorder?.release()
        recorder = null
        broadcastStatus("SNAP DETECTED — LISTENING TO COMMAND")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            broadcastStatus("VOICE RECOGNITION IS NOT AVAILABLE")
            restartSnapDetection()
            return
        }
        speechRecognizer = if (Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else SpeechRecognizer.createSpeechRecognizer(this)

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { broadcastStatus("LISTENING — SPEAK NOW") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { broadcastStatus("PROCESSING COMMAND...") }
            override fun onError(error: Int) {
                broadcastStatus("DIDN'T CATCH THAT — TRY AGAIN")
                restartSnapDetection()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                broadcastStatus("COMMAND RECEIVED", spoken)
                handleCommand(spoken)
                restartSnapDetection()
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try { speechRecognizer?.startListening(intent) }
        catch (_: Exception) {
            broadcastStatus("COULDN'T START VOICE RECOGNITION")
            restartSnapDetection()
        }
    }

    private fun handleCommand(raw: String) {
        val command = raw.lowercase(Locale.getDefault()).trim()
        when {
            command.contains("open") && command.contains("youtube") ->
                openUrl("https://www.youtube.com")
            command.contains("open") && command.contains("chrome") ->
                launchPackage("com.android.chrome")
            command.startsWith("search ") || command.contains("search for ") -> {
                val query = command.replace("search for ", "").removePrefix("search ").trim()
                if (query.isNotBlank()) openUrl("https://www.google.com/search?q=" + android.net.Uri.encode(query))
            }
            command.contains("open") && command.contains("settings") ->
                startActivitySafe(Intent(android.provider.Settings.ACTION_SETTINGS))
            else -> openUrl("https://www.google.com/search?q=" + android.net.Uri.encode(raw))
        }
    }

    private fun openUrl(url: String) {
        startActivitySafe(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launchPackage(packageName: String) {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        if (launch != null) startActivitySafe(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else openUrl("https://play.google.com/store/search?q=Chrome&c=apps")
    }

    private fun startActivitySafe(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Exception) { broadcastStatus("COULDN'T OPEN THAT APP") }
    }

    private fun restartSnapDetection() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        speechActive = false
        if (running) startSnapDetection()
    }

    private fun runOnMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }

    private fun broadcastStatus(status: String, command: String? = null) {
        val intent = Intent(ACTION_STATUS).setPackage(packageName)
            .putExtra(EXTRA_STATUS, status)
        if (command != null) intent.putExtra(EXTRA_COMMAND, command)
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "NEO armed microphone",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Visible notification while NEO snap detection is armed."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, NeoListeningService::class.java).setAction(ACTION_STOP)
        val pending = PendingIntent.getService(this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("NEO is armed")
                .setContentText("Microphone active for snap detection. Tap Disarm to stop.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "Disarm", pending)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("NEO is armed")
                .setContentText("Microphone active for snap detection.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "Disarm", pending)
                .build()
        }
    }

    override fun onDestroy() {
        running = false
        try { recorder?.stop() } catch (_: Exception) {}
        recorder?.release()
        recorder = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        worker?.interrupt()
        broadcastStatus("STATUS: DISARMED")
        super.onDestroy()
    }
}
