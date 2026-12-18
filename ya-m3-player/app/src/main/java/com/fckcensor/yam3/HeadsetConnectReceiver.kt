package com.fckcensor.yam3

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.fckcensor.yam3.ui.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class HeadsetConnectReceiver : BroadcastReceiver() {

    companion object {
        private const val CHANNEL_ID = "auralis_headset_tips"
        private const val NOTIF_ID = 2026
        @Volatile private var lastTriggerMs = 0L

        private val PHRASES = listOf(
            "Наушники на месте — врубай музыку, вайб сам себя не сделает 🎧",
            "Послушай музыку, сегодня прям топовое настроение для Моей волны ✨",
            "Подключил уши — значит пора качать, жми чтобы включить 🔥",
            "Тишина в наушниках? Непорядок, Auralis уже готов к запуску 🎵",
            "Самое время накинуть любимый трек и идти по делам 🚀",
            "Твой последний трек ждёт тебя — тапни, чтобы продолжить 🎶"
        )

        private fun showMusicTipNotification(context: Context, trackTitle: String?) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Подключение наушников",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(ch)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra("extra_autoplay", true)
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val phrase = PHRASES.random()
            val title = if (!trackTitle.isNullOrBlank()) "Продолжить «$trackTitle»?" else "Auralis"
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(phrase)
                .setStyle(NotificationCompat.BigTextStyle().bigText(phrase))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            runCatching { nm.notify(NOTIF_ID, notif) }
        }

        fun onHeadsetConnected(context: Context) {
            val now = System.currentTimeMillis()
            if (now - lastTriggerMs < 8000L) return
            lastTriggerMs = now

            val appCtx = context.applicationContext
            val pc = PlayerController.getInstance(appCtx)
            if (pc.isPlaying.value) return

            val hasTrack = pc.currentTrack.value != null
            var started = false
            if (hasTrack) {
                started = runCatching {
                    pc.togglePlayPause()
                    true
                }.getOrDefault(false)
            }

            CoroutineScope(Dispatchers.Main).launch {
                delay(1500L)
                if (!started || !pc.isPlaying.value) {
                    showMusicTipNotification(appCtx, pc.currentTrack.value?.title)
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            Intent.ACTION_HEADSET_PLUG -> intent.getIntExtra("state", 0) == 1
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED ->
                intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED
            android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED -> true
            else -> false
        }
        if (!connected) return
        onHeadsetConnected(context)
    }
}
