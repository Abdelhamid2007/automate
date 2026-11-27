package com.declic.app.model

private val dayNames = listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim")

fun minutesToText(m: Int): String = "%02d:%02d".format(m / 60, m % 60)

fun daysText(days: Set<Int>): String = when {
    days.size == 7 -> "tous les jours"
    days == setOf(1, 2, 3, 4, 5) -> "en semaine"
    days == setOf(6, 7) -> "le week-end"
    days.isEmpty() -> "aucun jour"
    else -> days.sorted().joinToString(", ") { dayNames[it - 1] }
}

fun Trigger.title(): String = when (this) {
    is Trigger.Time -> "Heure"
    is Trigger.App -> "Application ouverte"
    is Trigger.Battery -> "Niveau de batterie"
    is Trigger.Charging -> "Chargement"
    is Trigger.Wifi -> "Wi-Fi"
    is Trigger.Bluetooth -> "Bluetooth"
    is Trigger.Location -> "Lieu"
    is Trigger.Notification -> "Notification reçue"
}

fun Trigger.describe(): String = when (this) {
    is Trigger.Time ->
        if (start == end) "À ${minutesToText(start)}, ${daysText(days)}"
        else "De ${minutesToText(start)} à ${minutesToText(end)}, ${daysText(days)}"
    is Trigger.App -> "Quand « ${label.ifBlank { packageName }} » est au premier plan"
    is Trigger.Battery -> "Batterie entre $min % et $max %"
    is Trigger.Charging -> if (charging) "Téléphone en charge" else "Téléphone non branché"
    is Trigger.Wifi -> {
        val net = if (ssid.isBlank()) "un Wi-Fi" else "« $ssid »"
        if (connected) "Connecté à $net" else "Non connecté à $net"
    }
    is Trigger.Bluetooth -> {
        val dev = if (deviceName.isBlank()) "un appareil Bluetooth" else "« $deviceName »"
        if (connected) "Connecté à $dev" else "Non connecté à $dev"
    }
    is Trigger.Location -> {
        val place = label.ifBlank { "%.4f, %.4f".format(lat, lon) }
        (if (inside) "Dans un rayon de $radius m de " else "Hors de $radius m autour de ") + place
    }
    is Trigger.Notification -> buildString {
        append("Notification de ")
        append(if (packageName.isBlank()) "n'importe quelle appli" else "« ${label.ifBlank { packageName }} »")
        if (contains.isNotBlank()) append(" contenant « $contains »")
    }
}

fun Action.title(): String = when (this) {
    is Action.Notify -> "Afficher une notification"
    is Action.Toast -> "Message rapide (toast)"
    is Action.Vibrate -> "Vibrer"
    is Action.Speak -> "Lire un texte à voix haute"
    is Action.Flashlight -> "Lampe torche"
    is Action.Ringer -> "Mode sonnerie"
    is Action.Volume -> "Régler le volume"
    is Action.DoNotDisturb -> "Ne pas déranger"
    is Action.Brightness -> "Luminosité de l'écran"
    is Action.LaunchApp -> "Ouvrir une application"
    is Action.OpenUrl -> "Ouvrir un lien"
    is Action.SettingsPanel -> "Panneau de réglage rapide"
    is Action.SetVariable -> "Définir une variable"
    is Action.ClearVariable -> "Effacer une variable"
    is Action.Wait -> "Attendre"
    is Action.RunTask -> "Lancer une autre tâche"
    is Action.Stop -> "Arrêter la tâche"
}

fun Action.describe(taskName: (String) -> String? = { null }): String = when (this) {
    is Action.Notify -> "Notification : $title — $text"
    is Action.Toast -> "Toast : $text"
    is Action.Vibrate -> "Vibrer $ms ms"
    is Action.Speak -> "Dire : « $text »"
    is Action.Flashlight -> if (on) "Allumer la lampe torche" else "Éteindre la lampe torche"
    is Action.Ringer -> "Mode : ${mode.label}"
    is Action.Volume -> "Volume ${stream.label} à $percent %"
    is Action.DoNotDisturb -> if (on) "Activer Ne pas déranger" else "Désactiver Ne pas déranger"
    is Action.Brightness -> if (auto) "Luminosité automatique" else "Luminosité à $percent %"
    is Action.LaunchApp -> "Ouvrir « ${label.ifBlank { packageName }} »"
    is Action.OpenUrl -> "Ouvrir $url"
    is Action.SettingsPanel -> "Afficher le panneau ${panel.label}"
    is Action.SetVariable -> "%$name = $value" + if (math) " (calcul)" else ""
    is Action.ClearVariable -> "Effacer %$name"
    is Action.Wait -> "Attendre $seconds s"
    is Action.RunTask -> "Lancer « ${taskName(taskId) ?: "?"} »"
    is Action.Stop -> "Arrêter ici"
}

fun Condition.describe(): String = when (op) {
    CondOp.SET, CondOp.UNSET -> "si %$variable ${op.label}"
    else -> "si %$variable ${op.label} « $value »"
}

/** Un exemplaire par défaut de chaque type, dans l'ordre affiché dans les menus. */
val triggerTemplates: List<Trigger> = listOf(
    Trigger.Time(), Trigger.App(), Trigger.Battery(), Trigger.Charging(),
    Trigger.Wifi(), Trigger.Bluetooth(), Trigger.Location(), Trigger.Notification(),
)

val actionTemplates: List<Action> = listOf(
    Action.Notify(), Action.Toast(), Action.Vibrate(), Action.Speak(), Action.Flashlight(),
    Action.Ringer(), Action.Volume(), Action.DoNotDisturb(), Action.Brightness(),
    Action.LaunchApp(), Action.OpenUrl(), Action.SettingsPanel(),
    Action.SetVariable(), Action.ClearVariable(), Action.Wait(), Action.RunTask(), Action.Stop(),
)
