package com.declic.app.engine

import android.content.Context
import android.location.Location
import com.declic.app.data.Repository
import com.declic.app.model.Profile
import com.declic.app.model.Trigger
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime

data class DeviceState(
    val battery: Int = -1,
    val charging: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiSsid: String = "",
    val btDevices: Set<String> = emptySet(),
    val foregroundApp: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
)

data class LastNotification(val pkg: String = "", val title: String = "", val text: String = "")

/** Le moteur : évalue les profils à chaque changement d'état et lance les tâches d'entrée / de sortie. */
object Engine {
    val state = MutableStateFlow(DeviceState())
    val activeProfiles = MutableStateFlow<Set<String>>(emptySet())
    val lastNotification = MutableStateFlow(LastNotification())

    private val active = mutableSetOf<String>()
    private var lastNotifKey = ""
    private var lastNotifAt = 0L

    @Synchronized
    fun updateState(ctx: Context, transform: (DeviceState) -> DeviceState) {
        val old = state.value
        val new = transform(old)
        if (new != old) {
            state.value = new
            evaluate(ctx)
        }
    }

    /** Oublie les profils actifs (appelé quand la surveillance s'arrête). */
    @Synchronized
    fun reset() {
        active.clear()
        activeProfiles.value = emptySet()
    }

    @Synchronized
    fun evaluate(ctx: Context) {
        val data = Repository.data.value
        val s = state.value
        val now = LocalDateTime.now()
        for (p in data.profiles) {
            if (p.triggers.any { it.isEvent }) continue
            val match = data.serviceEnabled && p.enabled && p.triggers.isNotEmpty() &&
                p.triggers.all { matches(it, s, now) }
            val was = p.id in active
            if (match && !was) {
                active += p.id
                p.enterTaskId?.let { TaskRunner.run(ctx, it, "entrée de « ${p.name} »", mapOf("PROFIL" to p.name)) }
                    ?: RunLog.add("● Profil « ${p.name} » actif")
            } else if (!match && was) {
                active -= p.id
                p.exitTaskId?.let { TaskRunner.run(ctx, it, "sortie de « ${p.name} »", mapOf("PROFIL" to p.name)) }
                    ?: RunLog.add("○ Profil « ${p.name} » inactif")
            }
        }
        active.retainAll(data.profiles.filter { it.enabled }.map { it.id }.toSet())
        activeProfiles.value = active.toSet()
    }

    @Synchronized
    fun onNotification(ctx: Context, pkg: String, title: String, text: String) {
        val key = "$pkg|$title|$text"
        val t = System.currentTimeMillis()
        if (key == lastNotifKey && t - lastNotifAt < 5_000) return
        lastNotifKey = key
        lastNotifAt = t
        lastNotification.value = LastNotification(pkg, title, text)

        val data = Repository.data.value
        if (!data.serviceEnabled) return
        val s = state.value
        val now = LocalDateTime.now()
        for (p in data.profiles) {
            if (!p.enabled) continue
            val events = p.triggers.filterIsInstance<Trigger.Notification>()
            if (events.isEmpty()) continue
            val eventMatch = events.all { e ->
                (e.packageName.isBlank() || e.packageName == pkg) &&
                    (e.contains.isBlank() || "$title $text".contains(e.contains, ignoreCase = true))
            }
            val statesMatch = p.triggers.filterNot { it.isEvent }.all { matches(it, s, now) }
            if (eventMatch && statesMatch) {
                p.enterTaskId?.let {
                    TaskRunner.run(
                        ctx, it, "notification pour « ${p.name} »",
                        mapOf("PROFIL" to p.name),
                    )
                }
            }
        }
    }

    fun usesApps(profiles: List<Profile>) = profiles.any { p -> p.enabled && p.triggers.any { it is Trigger.App } }
    fun usesLocation(profiles: List<Profile>) = profiles.any { p -> p.enabled && p.triggers.any { it is Trigger.Location } }

    fun matches(t: Trigger, s: DeviceState, now: LocalDateTime): Boolean = when (t) {
        is Trigger.Time -> {
            val m = now.hour * 60 + now.minute
            val day = now.dayOfWeek.value
            val inRange = when {
                t.start == t.end -> m == t.start
                t.start < t.end -> m >= t.start && m < t.end
                else -> m >= t.start || m < t.end
            }
            // Pour une plage qui passe minuit, le jour pris en compte est celui du début.
            val refDay = if (t.start > t.end && m < t.end) (if (day == 1) 7 else day - 1) else day
            inRange && refDay in t.days
        }
        is Trigger.App -> s.foregroundApp == t.packageName
        is Trigger.Battery -> s.battery >= 0 && s.battery in t.min..t.max
        is Trigger.Charging -> s.charging == t.charging
        is Trigger.Wifi -> {
            val on = s.wifiConnected && (t.ssid.isBlank() || t.ssid.equals(s.wifiSsid, ignoreCase = true))
            on == t.connected
        }
        is Trigger.Bluetooth -> {
            val on = if (t.deviceName.isBlank()) s.btDevices.isNotEmpty()
            else s.btDevices.any { it.equals(t.deviceName, ignoreCase = true) }
            on == t.connected
        }
        is Trigger.Location -> {
            val lat = s.lat
            val lon = s.lon
            if (lat == null || lon == null) false
            else {
                val out = FloatArray(1)
                Location.distanceBetween(lat, lon, t.lat, t.lon, out)
                (out[0] <= t.radius) == t.inside
            }
        }
        is Trigger.Notification -> false
    }
}
