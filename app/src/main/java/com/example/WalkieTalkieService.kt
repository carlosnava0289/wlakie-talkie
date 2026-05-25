package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Vibrator
import android.os.VibrationEffect
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.charset.StandardCharsets

class WalkieTalkieService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var multicastLock: WifiManager.MulticastLock? = null
    private var receiveJob: Job? = null
    private var broadcastJob: Job? = null
    private var resetReceivingTimeoutJob: Job? = null
    private var socket: DatagramSocket? = null

    companion object {
        // Shared global states for Compose UI sychronization
        val isServiceRunning = MutableStateFlow(false)
        val activePin = MutableStateFlow("")
        val isBroadcasting = MutableStateFlow(false)
        val isReceiving = MutableStateFlow(false)
        val activeSpeakerEmail = MutableStateFlow<String?>(null)
        val lastRingerEmail = MutableStateFlow<String?>(null)
        val ringReceivedTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        
        val currentUserEmail = MutableStateFlow("carlosnava0289@gmail.com")
        val currentUserDisplayName = MutableStateFlow("Carlos")

        // Helper commands
        fun startService(context: Context, email: String, name: String, pin: String) {
            try {
                val intent = Intent(context, WalkieTalkieService::class.java).apply {
                    action = "ACTION_START"
                    putExtra("email", email)
                    putExtra("name", name)
                    putExtra("pin", pin)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Failed to start service: ${e.message}")
            }
        }

        fun stopService(context: Context) {
            try {
                val intent = Intent(context, WalkieTalkieService::class.java).apply {
                    action = "ACTION_STOP"
                }
                context.startService(intent)
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Failed to stop service: ${e.message}")
            }
        }
        
        fun sendBuzzerRing(context: Context) {
            try {
                val intent = Intent(context, WalkieTalkieService::class.java).apply {
                    action = "ACTION_SEND_RING"
                }
                context.startService(intent)
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Failed to send buzzer ring: ${e.message}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d("WalkieTalkieService", "Service onCreate")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d("WalkieTalkieService", "onStartCommand with Action: $action")
        
        when (action) {
            "ACTION_START" -> {
                val email = intent.getStringExtra("email") ?: "carlosnava0289@gmail.com"
                val name = intent.getStringExtra("name") ?: "Carlos"
                val pin = intent.getStringExtra("pin") ?: "1234"

                currentUserEmail.value = email
                currentUserDisplayName.value = name
                activePin.value = pin
                isServiceRunning.value = true

                acquireMulticastLock()
                startForegroundServiceCompat(includeMic = false)
                startListening()
                setupBroadcastingObserver()
            }
            "ACTION_STOP" -> {
                stopSelfCompat()
            }
            "ACTION_SEND_RING" -> {
                sendRingNetworkPacket()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireMulticastLock() {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifiManager.createMulticastLock("WalkieTalkieMulticastLock").apply {
                setReferenceCounted(true)
                acquire()
            }
            Log.d("WalkieTalkieService", "WiFi Multicast Lock Acquired")
        } catch (e: Exception) {
            Log.e("WalkieTalkieService", "Error acquiring multicast lock: ${e.message}")
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
            multicastLock = null
            Log.d("WalkieTalkieService", "WiFi Multicast Lock Released")
        } catch (e: Exception) {
            Log.e("WalkieTalkieService", "Error releasing multicast lock: ${e.message}")
        }
    }

    private fun startForegroundServiceCompat(includeMic: Boolean = false) {
        val channelId = "walkie_talkie_channel"
        val channelName = "Comunicación de Walkie Talkie"
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Transmisor intercomunicador local activo"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notificationIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (includeMic) {
            "Transmisión de voz activa... (Hablando)"
        } else {
            "PIN: ${activePin.value} | Sintonizado por: ${currentUserEmail.value}"
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Walkie Talkie Activo")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (includeMic) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or 
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                }
            } else {
                if (includeMic) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            }
            try {
                if (type != 0) {
                    startForeground(101, notification, type)
                } else {
                    startForeground(101, notification)
                }
                Log.d("WalkieTalkieService", "Foreground service started with includeMic=$includeMic type=$type")
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Fallback starting FGS with type failed: ${e.message}")
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(101, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    } else {
                        startForeground(101, notification)
                    }
                } catch (e2: Exception) {
                    Log.e("WalkieTalkieService", "FATAL FGS fallback start failed: ${e2.message}")
                    stopSelf()
                }
            }
        } else {
            startForeground(101, notification)
        }
    }

    private fun startListening() {
        receiveJob?.cancel()
        receiveJob = serviceScope.launch(Dispatchers.IO) {
            val buffer = ByteArray(2048)
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(java.net.InetSocketAddress(50005))
                }
                Log.d("WalkieTalkieService", "Socket bound and listening on Port 50005")

                val sampleRate = 8000
                val outFormat = AudioFormat.CHANNEL_OUT_MONO
                val audioFormat = AudioFormat.ENCODING_PCM_16BIT
                val minPlayBuf = AudioTrack.getMinBufferSize(sampleRate, outFormat, audioFormat).coerceAtLeast(640)

                val audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                    .setAudioFormat(AudioFormat.Builder()
                        .setChannelMask(outFormat)
                        .setEncoding(audioFormat)
                        .setSampleRate(sampleRate)
                        .build())
                    .setBufferSizeInBytes(minPlayBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack.play()
                Log.d("WalkieTalkieService", "AudioTrack active and playing stream")

                while (isActive && isServiceRunning.value) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket?.receive(packet)
                        val len = packet.length
                        if (len >= 33) {
                            val data = packet.data
                            val type = data[0]
                            val rcvPin = fixedBytesToString(data, 1, 8)
                            val rcvSender = fixedBytesToString(data, 9, 24)

                            // Only process if PIN matches, and NOT sent by us!
                            if (rcvPin == activePin.value && rcvSender != currentUserEmail.value) {
                                if (type == 1.toByte()) { // Audio Stream
                                    val audioSize = (len - 33).coerceAtMost(640)
                                    if (audioSize > 0) {
                                        withContext(Dispatchers.Main) {
                                            isReceiving.value = true
                                            activeSpeakerEmail.value = if (rcvSender.isBlank()) "Anónimo" else rcvSender
                                        }

                                        audioTrack.write(data, 33, audioSize)

                                        // Keep active on Main Thread
                                        resetReceivingTimeoutJob?.cancel()
                                        resetReceivingTimeoutJob = serviceScope.launch(Dispatchers.Main) {
                                            delay(500)
                                            isReceiving.value = false
                                            activeSpeakerEmail.value = null
                                        }
                                    }
                                } else if (type == 2.toByte()) { // Timbre (Ring)
                                    withContext(Dispatchers.Main) {
                                        lastRingerEmail.value = if (rcvSender.isBlank()) "Alguien" else rcvSender
                                        ringReceivedTrigger.tryEmit(Unit)
                                    }
                                    playRetroChirpTone()
                                    vibratePhoneHardware()
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("WalkieTalkieService", "Packet receive warning: ${e.message}")
                    }
                }

                try {
                    audioTrack.stop()
                    audioTrack.release()
                } catch (e: java.lang.Exception) {}

            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Socket receiver loop crashed: ${e.message}")
            } finally {
                closeSocket()
            }
        }
    }

    private fun setupBroadcastingObserver() {
        serviceScope.launch {
            isBroadcasting.collect { broadcasting ->
                if (broadcasting) {
                    startBroadcastingAudio()
                } else {
                    stopBroadcastingAudio()
                }
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun startBroadcastingAudio() {
        broadcastJob?.cancel()
        // Promote foreground service to MICROPHONE type synchronously so that OS knows it's interactive
        startForegroundServiceCompat(includeMic = true)
        broadcastJob = serviceScope.launch(Dispatchers.IO) {
            val sampleRate = 8000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBufSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat).coerceAtLeast(640)

            var audioRecord: AudioRecord? = null
            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION, // Echo/Noise Cancellation
                    sampleRate,
                    channelConfig,
                    audioFormat,
                    minBufSize
                )

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    Log.e("WalkieTalkieService", "AudioRecord initialization error")
                    return@launch
                }

                audioRecord.startRecording()
                Log.d("WalkieTalkieService", "Recording Broadcast Started successfully")

                val recordBuffer = ByteArray(640)
                val broadcastIp = InetAddress.getByName("255.255.255.255")

                while (isActive && isBroadcasting.value && isServiceRunning.value) {
                    val read = audioRecord.read(recordBuffer, 0, 640)
                    if (read > 0) {
                        val packetData = ByteArray(33 + read)
                        packetData[0] = 1.toByte() // Voice Packet
                        System.arraycopy(stringToFixedBytes(activePin.value, 8), 0, packetData, 1, 8)
                        System.arraycopy(stringToFixedBytes(currentUserEmail.value, 24), 0, packetData, 9, 24)
                        System.arraycopy(recordBuffer, 0, packetData, 33, read)

                        val packet = DatagramPacket(packetData, packetData.size, broadcastIp, 50005)
                        socket?.send(packet)
                    }
                }
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Voice stream broadcast failed: ${e.message}")
            } finally {
                try {
                    audioRecord?.stop()
                } catch (e: Exception) {}
                try {
                    audioRecord?.release()
                } catch (e: Exception) {}
                Log.d("WalkieTalkieService", "Recording Broadcast Stopped")
            }
        }
    }

    private fun stopBroadcastingAudio() {
        broadcastJob?.cancel()
        broadcastJob = null
        // Demote foreground service back to MEDIA_PLAYBACK (releases microphone foreground requirements)
        startForegroundServiceCompat(includeMic = false)
    }

    private fun sendRingNetworkPacket() {
        serviceScope.launch(Dispatchers.IO) {
            try {
                val packetData = ByteArray(33)
                packetData[0] = 2.toByte() // Timbre
                System.arraycopy(stringToFixedBytes(activePin.value, 8), 0, packetData, 1, 8)
                System.arraycopy(stringToFixedBytes(currentUserEmail.value, 24), 0, packetData, 9, 24)

                val broadcastIp = InetAddress.getByName("255.255.255.255")
                val packet = DatagramPacket(packetData, packetData.size, broadcastIp, 50005)
                socket?.send(packet)
                Log.d("WalkieTalkieService", "Buzzer ring packets broadcasted!")
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Buzzer send ring crash: ${e.message}")
            }
        }
    }

    private fun playRetroChirpTone() {
        serviceScope.launch(Dispatchers.IO) {
            try {
                val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
                delay(300)
                toneGen.release()
            } catch (e: Exception) {
                Log.e("WalkieTalkieService", "Chirp tone failure: ${e.message}")
            }
        }
    }

    private fun vibratePhoneHardware() {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(250)
            }
        } catch (e: Exception) {
            Log.e("WalkieTalkieService", "Vibration warning: ${e.message}")
        }
    }

    private fun stopSelfCompat() {
        isServiceRunning.value = false
        isBroadcasting.value = false
        isReceiving.value = false
        activeSpeakerEmail.value = null

        broadcastJob?.cancel()
        receiveJob?.cancel()
        resetReceivingTimeoutJob?.cancel()

        closeSocket()
        releaseMulticastLock()
        stopForeground(true)
        stopSelf()
        Log.d("WalkieTalkieService", "Service Stopped Completely")
    }

    private fun closeSocket() {
        try {
            socket?.let {
                if (!it.isClosed) {
                    it.close()
                }
            }
        } catch (e: Exception) {}
        socket = null
    }

    override fun onDestroy() {
        stopSelfCompat()
        serviceScope.cancel()
        super.onDestroy()
        Log.d("WalkieTalkieService", "Service onDestroy")
    }

    // Helper functions for byte array conversions
    private fun stringToFixedBytes(str: String, size: Int): ByteArray {
        val arr = ByteArray(size)
        val strBytes = str.toByteArray(StandardCharsets.UTF_8)
        val len = strBytes.size.coerceAtMost(size)
        System.arraycopy(strBytes, 0, arr, 0, len)
        return arr
    }

    private fun fixedBytesToString(arr: ByteArray, offset: Int, size: Int): String {
        var len = 0
        while (len < size && arr[offset + len] != 0.toByte()) {
            len++
        }
        return String(arr, offset, len, StandardCharsets.UTF_8).trim()
    }
}
