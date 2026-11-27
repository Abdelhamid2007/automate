package com.declic.app.ui

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.declic.app.BuildConfig
import com.declic.app.engine.NotificationWatcher

/** Une autorisation nécessaire à certaines fonctions, avec son état et la façon de l'accorder. */
data class PermItem(
    val title: String,
    val why: String,
    val granted: Boolean,
    /** Autorisations Android à demander par la boîte de dialogue système (sinon on ouvre [settingsIntent]). */
    val runtime: List<String> = emptyList(),
    val settingsIntent: Intent? = null,
)

object Perms {
    private fun has(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun usageAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun notificationAccess(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(ctx, NotificationWatcher::class.java)
        return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
    }

    fun fineLocation(ctx: Context) = has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    fun all(ctx: Context): List<PermItem> {
        val pkgUri = Uri.parse("package:" + ctx.packageName)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val list = mutableListOf<PermItem>()
        if (Build.VERSION.SDK_INT >= 33) {
            list += PermItem(
                "Notifications", "Afficher les notifications de vos tâches.",
                has(ctx, Manifest.permission.POST_NOTIFICATIONS),
                runtime = listOf(Manifest.permission.POST_NOTIFICATIONS),
            )
        }
        list += PermItem(
            "Pas d'optimisation de batterie",
            "Indispensable sur Samsung pour que Déclic ne soit pas mis en veille.",
            pm.isIgnoringBatteryOptimizations(ctx.packageName),
            settingsIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
        )
        list += PermItem(
            "Localisation", "Déclencheur « Lieu » et lecture du nom du Wi-Fi.",
            fineLocation(ctx),
            runtime = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        )
        list += PermItem(
            "Localisation en arrière-plan",
            "Choisir « Toujours autoriser » pour que les lieux et le Wi-Fi marchent écran éteint.",
            has(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            runtime = if (fineLocation(ctx)) listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else emptyList(),
            settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
        )
        if (Build.VERSION.SDK_INT >= 31) {
            list += PermItem(
                "Appareils à proximité (Bluetooth)", "Déclencheur « Bluetooth ».",
                has(ctx, Manifest.permission.BLUETOOTH_CONNECT),
                runtime = listOf(Manifest.permission.BLUETOOTH_CONNECT),
            )
        }
        list += PermItem(
            "Accès aux données d'utilisation", "Déclencheur « Application ouverte ».",
            usageAccess(ctx),
            settingsIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
        )
        if (BuildConfig.NOTIFICATIONS) list += PermItem(
            "Accès aux notifications", "Déclencheur « Notification reçue ».",
            notificationAccess(ctx),
            settingsIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        list += PermItem(
            "Accès « Ne pas déranger »", "Actions « Ne pas déranger » et « Mode silencieux ».",
            nm.isNotificationPolicyAccessGranted,
            settingsIntent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        )
        list += PermItem(
            "Modifier les paramètres système", "Action « Luminosité ».",
            Settings.System.canWrite(ctx),
            settingsIntent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri),
        )
        list += PermItem(
            "Affichage par-dessus les autres applis",
            "Permet d'ouvrir une appli ou un lien depuis l'arrière-plan.",
            Settings.canDrawOverlays(ctx),
            settingsIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri),
        )
        return list
    }
}
