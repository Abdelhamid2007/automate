package com.declic.app.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(8)

@Serializable
data class AppData(
    val profiles: List<Profile> = emptyList(),
    val tasks: List<TaskDef> = emptyList(),
    val variables: Map<String, String> = emptyMap(),
    val serviceEnabled: Boolean = true,
    val seeded: Boolean = false,
)

/** Un profil : quand tous ses déclencheurs sont vrais, la tâche d'entrée s'exécute ; quand ils cessent de l'être, la tâche de sortie. */
@Serializable
data class Profile(
    val id: String = newId(),
    val name: String = "",
    val enabled: Boolean = true,
    val triggers: List<Trigger> = emptyList(),
    val enterTaskId: String? = null,
    val exitTaskId: String? = null,
)

@Serializable
data class TaskDef(
    val id: String = newId(),
    val name: String = "",
    val steps: List<Step> = emptyList(),
)

@Serializable
data class Step(
    val action: Action,
    val condition: Condition? = null,
)

@Serializable
data class Condition(
    val variable: String = "",
    val op: CondOp = CondOp.EQ,
    val value: String = "",
)

@Serializable
enum class CondOp(val label: String) {
    EQ("est égal à"),
    NEQ("est différent de"),
    LT("est inférieur à"),
    GT("est supérieur à"),
    CONTAINS("contient"),
    SET("est définie"),
    UNSET("n'est pas définie"),
}

@Serializable
enum class RingerMode(val label: String) { SILENT("Silencieux"), VIBRATE("Vibreur"), NORMAL("Sonnerie") }

@Serializable
enum class VolumeStream(val label: String) { MEDIA("Médias"), RING("Sonnerie"), NOTIFICATION("Notifications"), ALARM("Alarme") }

@Serializable
enum class Panel(val label: String) { WIFI("Wi-Fi"), INTERNET("Connexion Internet"), BLUETOOTH("Bluetooth"), VOLUME("Volume"), NFC("NFC") }

@Serializable
sealed class Trigger {
    /** Plage horaire. Si début == fin, le déclencheur est vrai pendant la minute exacte. Jours : 1 = lundi … 7 = dimanche. */
    @Serializable @SerialName("time")
    data class Time(val start: Int = 8 * 60, val end: Int = 9 * 60, val days: Set<Int> = (1..7).toSet()) : Trigger()

    @Serializable @SerialName("app")
    data class App(val packageName: String = "", val label: String = "") : Trigger()

    @Serializable @SerialName("battery")
    data class Battery(val min: Int = 0, val max: Int = 20) : Trigger()

    @Serializable @SerialName("charging")
    data class Charging(val charging: Boolean = true) : Trigger()

    /** SSID vide = n'importe quel Wi-Fi. */
    @Serializable @SerialName("wifi")
    data class Wifi(val ssid: String = "", val connected: Boolean = true) : Trigger()

    /** Nom vide = n'importe quel appareil. */
    @Serializable @SerialName("bluetooth")
    data class Bluetooth(val deviceName: String = "", val connected: Boolean = true) : Trigger()

    @Serializable @SerialName("location")
    data class Location(val lat: Double = 0.0, val lon: Double = 0.0, val radius: Int = 200, val label: String = "", val inside: Boolean = true) : Trigger()

    /** Événement : se déclenche à la réception d'une notification. */
    @Serializable @SerialName("notification")
    data class Notification(val packageName: String = "", val label: String = "", val contains: String = "") : Trigger()

    val isEvent: Boolean get() = this is Notification
}

@Serializable
sealed class Action {
    @Serializable @SerialName("notify")
    data class Notify(val title: String = "Déclic", val text: String = "") : Action()

    @Serializable @SerialName("toast")
    data class Toast(val text: String = "") : Action()

    @Serializable @SerialName("vibrate")
    data class Vibrate(val ms: Int = 500) : Action()

    @Serializable @SerialName("speak")
    data class Speak(val text: String = "") : Action()

    @Serializable @SerialName("flashlight")
    data class Flashlight(val on: Boolean = true) : Action()

    @Serializable @SerialName("ringer")
    data class Ringer(val mode: RingerMode = RingerMode.VIBRATE) : Action()

    @Serializable @SerialName("volume")
    data class Volume(val stream: VolumeStream = VolumeStream.MEDIA, val percent: Int = 50) : Action()

    @Serializable @SerialName("dnd")
    data class DoNotDisturb(val on: Boolean = true) : Action()

    @Serializable @SerialName("brightness")
    data class Brightness(val percent: Int = 50, val auto: Boolean = false) : Action()

    @Serializable @SerialName("launch")
    data class LaunchApp(val packageName: String = "", val label: String = "") : Action()

    @Serializable @SerialName("url")
    data class OpenUrl(val url: String = "https://") : Action()

    @Serializable @SerialName("panel")
    data class SettingsPanel(val panel: Panel = Panel.WIFI) : Action()

    @Serializable @SerialName("setvar")
    data class SetVariable(val name: String = "", val value: String = "", val math: Boolean = false) : Action()

    @Serializable @SerialName("clearvar")
    data class ClearVariable(val name: String = "") : Action()

    @Serializable @SerialName("wait")
    data class Wait(val seconds: Int = 5) : Action()

    @Serializable @SerialName("runtask")
    data class RunTask(val taskId: String = "") : Action()

    @Serializable @SerialName("stop")
    data class Stop(val unused: Boolean = false) : Action()
}
