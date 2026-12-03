package com.marrdev.gymcoachai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

/** Mantiene viva la sesión mientras la pantalla está apagada y emite avisos sonoros entre fases. */
class WorkoutForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        WorkoutNotifications.createChannels(this)
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:WorkoutTimer").apply {
            setReferenceCounted(false)
            acquire(8 * 60 * 60 * 1000L)
        }
        startForeground(WorkoutNotifications.FOREGROUND_ID, WorkoutNotifications.foreground(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

object WorkoutNotifications {
    const val FOREGROUND_ID = 7310
    private const val CHANNEL_RUNNING = "workout_running"
    private const val CHANNEL_TRANSITIONS = "workout_transitions"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RUNNING, "Entrenamiento en curso", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mantiene activo el cronómetro durante el entrenamiento"
                setSound(null, null)
            },
        )
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TRANSITIONS, "Cambios de ejercicio", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisos sonoros al comenzar ejercicios y descansos"
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
                enableVibration(true)
            },
        )
    }

    fun foreground(context: Context): Notification = NotificationCompat.Builder(context, CHANNEL_RUNNING)
        .setSmallIcon(android.R.drawable.ic_media_play)
        .setContentTitle("GymCoachAI · Entrenamiento activo")
        .setContentText("El cronómetro continúa aunque bloquees el teléfono")
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .build()

    fun transition(context: Context, title: String, text: String) {
        createChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSITIONS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(7311, notification)
    }
}
