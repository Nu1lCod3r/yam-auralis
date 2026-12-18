package com.fckcensor.yam3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.fckcensor.yam3.data.FckCensorEngine
import com.fckcensor.yam3.data.OfflineCacheManager
import com.fckcensor.yam3.data.YandexMusicApi
import com.fckcensor.yam3.ui.MainApp
import com.fckcensor.yam3.ui.OAuthLoginScreen
import com.fckcensor.yam3.ui.PlayerController
import com.fckcensor.yam3.ui.YaM3Theme

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerController
    private var headsetReceiver: HeadsetConnectReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView ->
                val icon = splashView.iconView
                if (icon != null) {
                    icon.animate()
                        .scaleX(1.32f)
                        .scaleY(1.32f)
                        .alpha(0f)
                        .setDuration(360L)
                        .setInterpolator(android.view.animation.AccelerateInterpolator())
                        .start()
                }
                splashView.animate()
                    .alpha(0f)
                    .setDuration(380L)
                    .withEndAction { splashView.remove() }
                    .start()
            }
        }
        enableEdgeToEdge()
        FckCensorEngine.init(this)
        OfflineCacheManager.init(this)
        YandexMusicApi.init(this)
        com.fckcensor.yam3.data.SoundCloudApi.init(this)
        com.fckcensor.yam3.data.ListeningStatsManager.init(this)
        com.fckcensor.yam3.ui.UiCustomization.init(this)
        com.fckcensor.yam3.AudioBeatAnalyzer.init(this)
        player = PlayerController.getInstance(this)

        // Request runtime permissions on Android 12/13+ so notifications & Bluetooth headset events work
        runCatching {
            val perms = mutableListOf<String>()
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            if (android.os.Build.VERSION.SDK_INT >= 31 &&
                checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(android.Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (perms.isNotEmpty()) {
                requestPermissions(perms.toTypedArray(), 101)
            }
        }

        // Register dynamic receiver for wired & Bluetooth headset connect autoplay
        runCatching {
            val rx = HeadsetConnectReceiver()
            val filter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_HEADSET_PLUG)
                addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(rx, filter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(rx, filter)
            }
            headsetReceiver = rx
        }
        if (intent?.getBooleanExtra("extra_autoplay", false) == true && !player.isPlaying.value) {
            player.togglePlayPause()
        }

        setContent {
            val prefs = remember { getSharedPreferences("yam3_ui", MODE_PRIVATE) }
            var themeMode by remember { mutableIntStateOf(prefs.getInt("theme_mode", 0)) } // 0=system, 1=light, 2=dark
            var colorSource by remember { mutableIntStateOf(prefs.getInt("color_source", 0)) } // 0=Material You, 1=Cover, 2=Auralis
            val currentTrack by player.currentTrack.collectAsState()
            var coverSeed by remember { mutableStateOf<androidx.compose.ui.graphics.Color?>(null) }

            LaunchedEffect(colorSource, currentTrack?.coverUrl) {
                if (colorSource == 1) {
                    coverSeed = com.fckcensor.yam3.ui.extractCoverSeedColor(this@MainActivity, currentTrack?.coverUrl)
                }
            }

            val darkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            YaM3Theme(darkTheme = darkTheme, colorSource = colorSource, coverSeed = coverSeed) {
                var loggedIn by remember { mutableStateOf(!YandexMusicApi.token.isNullOrBlank()) }
                if (loggedIn) {
                    MainApp(
                        player = player,
                        themeMode = themeMode,
                        colorSource = colorSource,
                        onThemeModeChange = {
                            themeMode = it
                            prefs.edit().putInt("theme_mode", it).apply()
                        },
                        onColorSourceChange = {
                            colorSource = it
                            prefs.edit().putInt("color_source", it).apply()
                        },
                        onLogout = {
                            YandexMusicApi.logout(this)
                            loggedIn = false
                        }
                    )
                } else {
                    OAuthLoginScreen(
                        onTokenReceived = { token ->
                            YandexMusicApi.saveToken(this, token)
                            loggedIn = true
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("extra_autoplay", false) && !player.isPlaying.value) {
            player.togglePlayPause()
        }
    }

    override fun onDestroy() {
        headsetReceiver?.let { runCatching { unregisterReceiver(it) } }
        headsetReceiver = null
        super.onDestroy()
        // Keep PlayerController singleton alive so background playback & MediaSession stay synced on reopen
    }
}
