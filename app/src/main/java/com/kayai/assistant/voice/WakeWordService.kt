package com.kayai.assistant.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.kayai.assistant.MainActivity
import androidx.core.app.NotificationCompat

/**
 * Wake-word execution is intentionally paused while KayAI's own STT model is built.
 * This service never calls Android/Google SpeechRecognizer and never starts TTS.
 */
class WakeWordService : Service() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "KayAI voice status", NotificationManager.IMPORTANCE_LOW)
            channel.description = "KayAI own STT model readiness"
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSharedPreferences("kayai_voice_state", Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("KayAI wake word paused")
            .setContentText("Waiting for KayAI's own Hindi-English STT model.")
            .setContentIntent(android.app.PendingIntent.getActivity(
                this, 1, Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            ))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.kayai.assistant.voice.START"
        const val ACTION_STOP = "com.kayai.assistant.voice.STOP"
        private const val CHANNEL_ID = "kayai_voice"
        private const val NOTIFICATION_ID = 4201
    }
}
