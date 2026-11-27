package com.declic.app.engine

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.declic.app.data.Repository
import com.declic.app.model.Action
import com.declic.app.model.Panel
import com.declic.app.model.RingerMode
import com.declic.app.model.TaskDef
import com.declic.app.model.VolumeStream
import com.declic.app.model.title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object TaskRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun run(ctx: Context, taskId: String, reason: String, locals: Map<String, String> = emptyMap()) {
        val task = Repository.task(taskId) ?: return
        val app = ctx.applicationContext
        scope.launch { execute(app, task, locals.toMutableMap(), 0, reason) }
    }

    private suspend fun execute(ctx: Context, task: TaskDef, locals: MutableMap<String, String>, depth: Int, reason: String) {
        if (depth > 5) {
            RunLog.add("⚠ ${task.name} : trop d'appels imbriqués")
            return
        }
        RunLog.add("▶ ${task.name} ($reason)")
        for (step in task.steps) {
            if (step.condition != null && !Variables.check(step.condition, locals)) continue
            val keepGoing = try {
                perform(ctx, step.action, locals, depth)
            } catch (e: Exception) {
                RunLog.add("⚠ ${task.name} › ${step.action.title()} : ${e.message ?: e.javaClass.simpleName}")
                true
            }
            if (!keepGoing) break
        }
    }

    /** Retourne false pour arrêter la tâche. */
    private suspend fun perform(ctx: Context, a: Action, locals: MutableMap<String, String>, depth: Int): Boolean {
        fun s(t: String) = Variables.substitute(t, locals)
        when (a) {
            is Action.Notify -> Notifier.show(ctx, s(a.title), s(a.text))

            is Action.Toast -> withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(ctx, s(a.text), android.widget.Toast.LENGTH_LONG).show()
            }

            is Action.Vibrate -> {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    ctx.getSystemService(VibratorManager::class.java).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Vibrator::class.java)
                }
                vibrator.vibrate(VibrationEffect.createOneShot(a.ms.coerceIn(10, 10_000).toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            }

            is Action.Speak -> withTimeoutOrNull(60_000) { speak(ctx, s(a.text)) }

            is Action.Flashlight -> {
                val cm = ctx.getSystemService(CameraManager::class.java)
                val id = cm.cameraIdList.firstOrNull { id ->
                    val c = cm.getCameraCharacteristics(id)
                    c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                } ?: throw IllegalStateException("Aucun flash trouvé")
                cm.setTorchMode(id, a.on)
            }

            is Action.Ringer -> {
                val am = ctx.getSystemService(AudioManager::class.java)
                if (a.mode == RingerMode.SILENT) requireDndAccess(ctx)
                am.ringerMode = when (a.mode) {
                    RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
                    RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                    RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
                }
            }

            is Action.Volume -> {
                val am = ctx.getSystemService(AudioManager::class.java)
                val stream = when (a.stream) {
                    VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
                    VolumeStream.RING -> AudioManager.STREAM_RING
                    VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
                    VolumeStream.ALARM -> AudioManager.STREAM_ALARM
                }
                val max = am.getStreamMaxVolume(stream)
                am.setStreamVolume(stream, (max * a.percent.coerceIn(0, 100) + 50) / 100, 0)
            }

            is Action.DoNotDisturb -> {
                requireDndAccess(ctx)
                val nm = ctx.getSystemService(NotificationManager::class.java)
                nm.setInterruptionFilter(
                    if (a.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
                )
            }

            is Action.Brightness -> {
                if (!Settings.System.canWrite(ctx)) throw IllegalStateException("Autorisation « Modifier les paramètres système » requise")
                val cr = ctx.contentResolver
                if (a.auto) {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                } else {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (a.percent.coerceIn(1, 100) * 255) / 100)
                }
            }

            is Action.LaunchApp -> {
                val intent = ctx.packageManager.getLaunchIntentForPackage(a.packageName)
                    ?: throw IllegalStateException("Application introuvable : ${a.packageName}")
                startActivity(ctx, intent)
            }

            is Action.OpenUrl -> startActivity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(s(a.url))))

            is Action.SettingsPanel -> startActivity(
                ctx,
                Intent(
                    when (a.panel) {
                        Panel.WIFI -> Settings.Panel.ACTION_WIFI
                        Panel.INTERNET -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                        Panel.VOLUME -> Settings.Panel.ACTION_VOLUME
                        Panel.NFC -> Settings.Panel.ACTION_NFC
                        Panel.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
                    }
                ),
            )

            is Action.SetVariable -> {
                val raw = s(a.value)
                val value = if (a.math) Expr.format(Expr.eval(raw)) else raw
                Variables.set(a.name, value, locals)
            }

            is Action.ClearVariable -> Variables.set(a.name, null, locals)

            is Action.Wait -> delay(a.seconds.coerceIn(0, 3600) * 1000L)

            is Action.RunTask -> {
                val t = Repository.task(a.taskId) ?: throw IllegalStateException("Tâche introuvable")
                execute(ctx, t, locals, depth + 1, "appelée")
            }

            is Action.Stop -> return false
        }
        return true
    }

    private fun requireDndAccess(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) throw IllegalStateException("Accès « Ne pas déranger » requis")
    }

    private suspend fun startActivity(ctx: Context, intent: Intent) = withContext(Dispatchers.Main) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    private suspend fun speak(ctx: Context, text: String) = suspendCancellableCoroutine<Unit> { cont ->
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(ctx) { status ->
            if (status != TextToSpeech.SUCCESS) {
                tts.shutdown()
                if (cont.isActive) cont.resume(Unit)
            } else {
                startSpeaking(tts, text) { if (cont.isActive) cont.resume(Unit) }
            }
        }
        cont.invokeOnCancellation { runCatching { tts.shutdown() } }
    }

    private fun startSpeaking(tts: TextToSpeech, text: String, done: () -> Unit) {
            tts.language = Locale.FRENCH
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    tts.shutdown()
                    done()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    tts.shutdown()
                    done()
                }
            })
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "declic")
    }
}
