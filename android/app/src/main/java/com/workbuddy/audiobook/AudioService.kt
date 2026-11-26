package com.workbuddy.audiobook

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import java.io.File

class AudioService : Service() {

    companion object {
        const val CHANNEL_ID = "audiobook_service"
        const val EVENT = "com.workbuddy.audiobook.AUDIO_EVENT"
        const val ACTION_PLAY = "play"
        const val ACTION_PAUSE = "pause"
        const val ACTION_RESUME = "resume"
        const val ACTION_STOP = "stop"
        const val ACTION_SEEK = "seek"
        const val ACTION_RATE = "rate"
        const val ACTION_REC_START = "rec_start"
        const val ACTION_REC_STOP = "rec_stop"
        const val ACTION_TOGGLE = "toggle"
    }

    private var player: MediaPlayer? = null
    private var recorder: MediaRecorder? = null
    private var recFile: File? = null
    private var recStart = 0L
    private var recKind = "read"
    private var entryId = ""
    private var pendingSeekMs = 0
    private var playing = false
    private val handler = Handler(Looper.getMainLooper())
    private val progress = object : Runnable {
        override fun run() {
            player?.let {
                if (it.isPlaying && it.duration > 0) {
                    emit("progress", entryId, it.currentPosition.toString(), it.duration.toString())
                }
            }
            handler.postDelayed(this, 300)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val path = intent.getStringExtra("path") ?: ""
                entryId = intent.getStringExtra("id") ?: ""
                val rate = intent.getFloatExtra("rate", 1f)
                pendingSeekMs = intent.getIntExtra("seek", 0)
                startPlayback(path, rate)
            }
            ACTION_PAUSE -> pausePlayback()
            ACTION_RESUME -> resumePlayback()
            ACTION_STOP -> stopAll()
            ACTION_SEEK -> {
                val ratio = intent.getFloatExtra("ratio", 0f)
                player?.let { if (it.duration > 0) it.seekTo((it.duration * ratio).toInt()) }
            }
            ACTION_RATE -> {
                val rate = intent.getFloatExtra("rate", 1f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) player?.playbackParams = PlaybackParams().setSpeed(rate)
            }
            ACTION_REC_START -> startRecording(intent.getStringExtra("kind") ?: "read")
            ACTION_REC_STOP -> stopRecording()
            ACTION_TOGGLE -> {
                if (recorder != null) stopRecording()
                else if (playing) pausePlayback()
                else resumePlayback()
            }
            else -> stopAll()
        }
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun showNotification(title: String, text: String, forRecord: Boolean = false) {
        createChannel()
        val toggle = PendingIntent.getService(
            this, 1, Intent(ACTION_TOGGLE, null, this, AudioService::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(ACTION_STOP, null, this, AudioService::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .addAction(R.drawable.ic_notification, "暂停/继续", toggle)
            .addAction(R.drawable.ic_notification, "结束", stop)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // 按当前用途申请类型：录音未授权麦克风时不带 MICROPHONE，避免 SecurityException
            val type = if (forRecord && hasMicPermission()) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            startForeground(1, notification, type)
        } else {
            startForeground(1, notification)
        }
    }

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startPlayback(path: String, rate: Float) {
        stopPlaybackOnly()
        try {
            player = MediaPlayer().apply {
                setDataSource(path)
                setOnPreparedListener { mp ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) mp.playbackParams = PlaybackParams().setSpeed(rate)
                    if (pendingSeekMs > 0) {
                        val target = if (mp.duration > 1) pendingSeekMs.coerceAtMost(mp.duration - 1) else pendingSeekMs
                        try { mp.seekTo(target) } catch (_: Exception) {}
                        pendingSeekMs = 0
                    }
                    mp.start()
                    playing = true
                    handler.removeCallbacks(progress)
                    handler.post(progress)
                    showNotification("正在播放", "听书笔记 · 后台播放")
                }
                setOnCompletionListener { mp ->
                    if (player !== mp) return@setOnCompletionListener
                    emit("ended", entryId, "", "")
                    stopPlaybackOnly()
                    stopForeground(true)
                    stopSelf()
                }
                setOnErrorListener { mp, _, _ ->
                    if (player !== mp) return@setOnErrorListener true
                    emit("ended", entryId, "", "")
                    stopAll()
                    true
                }
                prepareAsync()
            }
            showNotification("准备播放", "听书笔记")
        } catch (e: Exception) {
            emit("ended", entryId, "", "")
            stopAll()
        }
    }

    private fun pausePlayback() {
        val p = player ?: run { stopForeground(true); stopSelf(); return }
        if (p.isPlaying) p.pause()
        playing = false
        handler.removeCallbacks(progress)
        showNotification("已暂停", "听书笔记")
    }

    private fun resumePlayback() {
        val p = player ?: run { stopForeground(true); stopSelf(); return }
        if (!p.isPlaying) {
            p.start()
            playing = true
            handler.removeCallbacks(progress)
            handler.post(progress)
            showNotification("正在播放", "听书笔记 · 后台播放")
        }
    }

    private fun startRecording(kind: String) {
        try {
            stopPlaybackOnly()
            recKind = kind
            recFile = File(cacheDir, "rec_${System.currentTimeMillis()}.3gp")
            recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
                setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
                setOutputFile(recFile!!.absolutePath)
                prepare()
                start()
            }
            recStart = System.currentTimeMillis()
            showNotification("正在录音", if (kind == "read") "朗读录音" else "感想录音", forRecord = true)
        } catch (e: Exception) {
            emit("record", recKind, "", "0")
            stopAll()
        }
    }

    private fun stopRecording() {
        try {
            recorder?.stop()
        } catch (e: Exception) {
        }
        try {
            recorder?.release()
        } catch (e: Exception) {
        }
        recorder = null
        val file = recFile
        val duration = ((System.currentTimeMillis() - recStart) / 1000).toInt()
        val data = if (file != null && file.exists()) {
            "data:audio/3gpp;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        } else ""
        emit("record", recKind, data, duration.toString())
        stopForeground(true)
        stopSelf()
    }

    private fun stopPlaybackOnly() {
        handler.removeCallbacks(progress)
        try {
            player?.stop()
        } catch (e: Exception) {
        }
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        playing = false
    }

    private fun stopAll() {
        pendingSeekMs = 0
        stopPlaybackOnly()
        try {
            recorder?.stop()
        } catch (e: Exception) {
        }
        try {
            recorder?.release()
        } catch (e: Exception) {
        }
        recorder = null
        stopForeground(true)
        stopSelf()
    }

    private fun emit(type: String, id: String, value: String, value2: String) {
        val intent = Intent(EVENT).setPackage(packageName)
        intent.putExtra("type", type)
        intent.putExtra("id", id)
        intent.putExtra("value", value)
        intent.putExtra("value2", value2)
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        stopPlaybackOnly()
        try {
            recorder?.release()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}
