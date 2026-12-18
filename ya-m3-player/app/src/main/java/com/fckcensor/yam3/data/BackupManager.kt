package com.fckcensor.yam3.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.fckcensor.yam3.ui.UiCustomization
import org.json.JSONObject
import java.io.File

object BackupManager {
    fun exportBackupAndShare(context: Context): Boolean {
        return runCatching {
            val uiSp = context.getSharedPreferences("yam3_ui", Context.MODE_PRIVATE)
            val authSp = context.getSharedPreferences("yam3_auth", Context.MODE_PRIVATE)
            val fckSp = context.getSharedPreferences("fckcensor_prefs", Context.MODE_PRIVATE)

            val uiObj = JSONObject()
            uiSp.all.forEach { (k, v) -> if (v != null) uiObj.put(k, v) }

            val audioObj = JSONObject()
                .put("audio_quality", authSp.getInt("audio_quality", 0))
                .put("crossfade_seconds", authSp.getInt("crossfade_seconds", 0))
                .put("skip_ai_tracks", authSp.getBoolean("skip_ai_tracks", false))

            val fckObj = JSONObject()
            fckSp.all.forEach { (k, v) -> if (v != null) fckObj.put(k, v) }

            val root = JSONObject()
                .put("app", "Auralis")
                .put("version", 1)
                .put("ui", uiObj)
                .put("audio", audioObj)
                .put("fckcensor", fckObj)

            val dir = File(context.cacheDir, "backups").apply { mkdirs() }
            val file = File(dir, "auralis_backup.json")
            file.writeText(root.toString(2))

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Экспорт бэкапа Auralis"))
            true
        }.getOrDefault(false)
    }

    fun importBackupFromUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return false
            val root = JSONObject(raw)

            root.optJSONObject("ui")?.let { uiObj ->
                val ed = context.getSharedPreferences("yam3_ui", Context.MODE_PRIVATE).edit()
                val keys = uiObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    when (val v = uiObj.opt(k)) {
                        is Boolean -> ed.putBoolean(k, v)
                        is Int -> ed.putInt(k, v)
                        is Long -> ed.putLong(k, v)
                        is String -> ed.putString(k, v)
                    }
                }
                ed.apply()
            }

            root.optJSONObject("audio")?.let { aObj ->
                YandexMusicApi.setAudioQuality(context, aObj.optInt("audio_quality", 0))
                YandexMusicApi.setCrossfadeSeconds(context, aObj.optInt("crossfade_seconds", 0))
                YandexMusicApi.setSkipAiTracks(context, aObj.optBoolean("skip_ai_tracks", false))
            }

            root.optJSONObject("fckcensor")?.let { fObj ->
                val ed = context.getSharedPreferences("fckcensor_prefs", Context.MODE_PRIVATE).edit()
                val keys = fObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = fObj.opt(k)
                    if (v is String) ed.putString(k, v)
                }
                ed.apply()
                FckCensorEngine.init(context)
            }

            UiCustomization.init(context)
            true
        }.getOrDefault(false)
    }
}
