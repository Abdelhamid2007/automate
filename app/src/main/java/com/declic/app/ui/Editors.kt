package com.declic.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.TimePickerDialog
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.declic.app.engine.Engine
import com.declic.app.model.Action
import com.declic.app.model.CondOp
import com.declic.app.model.Condition
import com.declic.app.model.Panel
import com.declic.app.model.RingerMode
import com.declic.app.model.Step
import com.declic.app.model.TaskDef
import com.declic.app.model.Trigger
import com.declic.app.model.VolumeStream
import com.declic.app.model.minutesToText
import com.declic.app.model.title

private val dayLabels = listOf("L", "M", "M", "J", "V", "S", "D")

private fun pickTime(ctx: Context, minutes: Int, onPick: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, minutes / 60, minutes % 60, true).show()
}

@Composable
fun TriggerEditorDialog(initial: Trigger, onDismiss: () -> Unit, onSave: (Trigger) -> Unit) {
    val ctx = LocalContext.current
    var t by remember { mutableStateOf(initial) }
    var pickApp by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.title()) },
        confirmButton = { TextButton(onClick = { onSave(t) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (val c = t) {
                    is Trigger.Time -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickTime(ctx, c.start) { t = c.copy(start = it) } }) {
                                Text("Début ${minutesToText(c.start)}")
                            }
                            OutlinedButton(onClick = { pickTime(ctx, c.end) { t = c.copy(end = it) } }) {
                                Text("Fin ${minutesToText(c.end)}")
                            }
                        }
                        Text(
                            "Astuce : même heure de début et de fin = se déclenche une fois, à cette minute précise.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (1..7).forEach { d ->
                                FilterChip(
                                    selected = d in c.days,
                                    onClick = { t = c.copy(days = if (d in c.days) c.days - d else c.days + d) },
                                    label = { Text(dayLabels[d - 1]) },
                                )
                            }
                        }
                    }
                    is Trigger.App -> {
                        OutlinedButton(onClick = { pickApp = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(c.label.ifBlank { "Choisir une application" })
                        }
                        if (pickApp) AppPickerDialog(ctx, onDismiss = { pickApp = false }) {
                            t = c.copy(packageName = it.packageName, label = it.label); pickApp = false
                        }
                    }
                    is Trigger.Battery -> {
                        Text("Entre ${c.min} % et ${c.max} %")
                        Text("Minimum", style = MaterialTheme.typography.labelMedium)
                        Slider(value = c.min.toFloat(), onValueChange = { t = c.copy(min = it.toInt().coerceAtMost(c.max)) }, valueRange = 0f..100f)
                        Text("Maximum", style = MaterialTheme.typography.labelMedium)
                        Slider(value = c.max.toFloat(), onValueChange = { t = c.copy(max = it.toInt().coerceAtLeast(c.min)) }, valueRange = 0f..100f)
                    }
                    is Trigger.Charging -> SwitchRow("En charge (désactivé = sur batterie)", c.charging) { t = c.copy(charging = it) }
                    is Trigger.Wifi -> {
                        SwitchRow("Connecté (désactivé = non connecté)", c.connected) { t = c.copy(connected = it) }
                        TextInput("Nom du réseau (vide = n'importe lequel)", c.ssid, { t = c.copy(ssid = it) })
                        val current = Engine.state.value.wifiSsid
                        if (current.isNotBlank()) {
                            TextButton(onClick = { t = c.copy(ssid = current) }) { Text("Utiliser le réseau actuel : $current") }
                        }
                    }
                    is Trigger.Bluetooth -> {
                        SwitchRow("Connecté (désactivé = non connecté)", c.connected) { t = c.copy(connected = it) }
                        TextInput("Nom de l'appareil (vide = n'importe lequel)", c.deviceName, { t = c.copy(deviceName = it) })
                        val paired = remember { pairedDevices(ctx) }
                        if (paired.isNotEmpty()) {
                            Text("Appareils associés :", style = MaterialTheme.typography.labelMedium)
                            paired.forEach { name -> TextButton(onClick = { t = c.copy(deviceName = name) }) { Text(name) } }
                        }
                    }
                    is Trigger.Location -> {
                        TextInput("Nom du lieu (ex. Maison)", c.label, { t = c.copy(label = it) })
                        SwitchRow("À l'intérieur de la zone (désactivé = en dehors)", c.inside) { t = c.copy(inside = it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DoubleInput("Latitude", c.lat, { t = (t as Trigger.Location).copy(lat = it) }, Modifier.weight(1f))
                            DoubleInput("Longitude", c.lon, { t = (t as Trigger.Location).copy(lon = it) }, Modifier.weight(1f))
                        }
                        OutlinedButton(onClick = {
                            currentLocation(ctx) { lat, lon -> t = (t as Trigger.Location).copy(lat = lat, lon = lon) }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Utiliser ma position actuelle") }
                        Text("Rayon : ${c.radius} m")
                        Slider(value = c.radius.toFloat(), onValueChange = { t = c.copy(radius = it.toInt()) }, valueRange = 50f..2000f)
                    }
                    is Trigger.Notification -> {
                        OutlinedButton(onClick = { pickApp = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(c.label.ifBlank { "N'importe quelle application" })
                        }
                        if (c.packageName.isNotBlank()) {
                            TextButton(onClick = { t = c.copy(packageName = "", label = "") }) { Text("Toutes les applications") }
                        }
                        if (pickApp) AppPickerDialog(ctx, onDismiss = { pickApp = false }) {
                            t = c.copy(packageName = it.packageName, label = it.label); pickApp = false
                        }
                        TextInput("Le texte contient (facultatif)", c.contains, { t = c.copy(contains = it) })
                        Text(
                            "C'est un événement : la tâche d'entrée se lance à chaque notification correspondante. Utilisez %NTITRE et %NTEXTE dans vos actions.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
    )
}

@SuppressLint("MissingPermission")
private fun pairedDevices(ctx: Context): List<String> {
    if (Build.VERSION.SDK_INT >= 31 &&
        ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) return emptyList()
    return runCatching {
        ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.mapNotNull { it.name }?.sorted()
    }.getOrNull() ?: emptyList()
}

@SuppressLint("MissingPermission")
private fun currentLocation(ctx: Context, onResult: (Double, Double) -> Unit) {
    if (!Perms.fineLocation(ctx)) {
        android.widget.Toast.makeText(ctx, "Accordez d'abord la localisation (écran Autorisations)", android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val lm = ctx.getSystemService(LocationManager::class.java)
    val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
    android.widget.Toast.makeText(ctx, "Recherche de la position…", android.widget.Toast.LENGTH_SHORT).show()
    if (Build.VERSION.SDK_INT >= 30) {
        lm.getCurrentLocation(provider, null, ctx.mainExecutor) { loc ->
            if (loc != null) onResult(loc.latitude, loc.longitude)
            else android.widget.Toast.makeText(ctx, "Position introuvable, activez la localisation", android.widget.Toast.LENGTH_LONG).show()
        }
    } else {
        val loc = lm.getLastKnownLocation(provider)
        if (loc != null) onResult(loc.latitude, loc.longitude)
    }
}

@Composable
fun StepEditorDialog(initial: Step, tasks: List<TaskDef>, onDismiss: () -> Unit, onSave: (Step) -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf(initial.action) }
    var cond by remember { mutableStateOf(initial.condition) }
    var pickApp by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(a.title()) },
        confirmButton = { TextButton(onClick = { onSave(Step(a, cond?.takeIf { it.variable.isNotBlank() })) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (val c = a) {
                    is Action.Notify -> {
                        TextInput("Titre", c.title, { a = c.copy(title = it) })
                        TextInput("Texte", c.text, { a = c.copy(text = it) }, singleLine = false)
                    }
                    is Action.Toast -> TextInput("Message", c.text, { a = c.copy(text = it) }, singleLine = false)
                    is Action.Vibrate -> IntInput("Durée (millisecondes)", c.ms) { a = c.copy(ms = it) }
                    is Action.Speak -> TextInput("Texte à lire", c.text, { a = c.copy(text = it) }, singleLine = false)
                    is Action.Flashlight -> SwitchRow("Allumer (désactivé = éteindre)", c.on) { a = c.copy(on = it) }
                    is Action.Ringer -> Dropdown("Mode", RingerMode.entries, c.mode, { it.label }, { a = c.copy(mode = it) })
                    is Action.Volume -> {
                        Dropdown("Type de volume", VolumeStream.entries, c.stream, { it.label }, { a = c.copy(stream = it) })
                        Text("Niveau : ${c.percent} %")
                        Slider(value = c.percent.toFloat(), onValueChange = { a = c.copy(percent = it.toInt()) }, valueRange = 0f..100f)
                    }
                    is Action.DoNotDisturb -> SwitchRow("Activer (désactivé = désactiver)", c.on) { a = c.copy(on = it) }
                    is Action.Brightness -> {
                        SwitchRow("Luminosité automatique", c.auto) { a = c.copy(auto = it) }
                        if (!c.auto) {
                            Text("Niveau : ${c.percent} %")
                            Slider(value = c.percent.toFloat(), onValueChange = { a = c.copy(percent = it.toInt()) }, valueRange = 1f..100f)
                        }
                    }
                    is Action.LaunchApp -> {
                        OutlinedButton(onClick = { pickApp = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(c.label.ifBlank { "Choisir une application" })
                        }
                        if (pickApp) AppPickerDialog(ctx, onDismiss = { pickApp = false }) {
                            a = c.copy(packageName = it.packageName, label = it.label); pickApp = false
                        }
                    }
                    is Action.OpenUrl -> TextInput("Adresse (https://…, tel:…, geo:…)", c.url, { a = c.copy(url = it) })
                    is Action.SettingsPanel -> Dropdown("Panneau", Panel.entries, c.panel, { it.label }, { a = c.copy(panel = it) })
                    is Action.SetVariable -> {
                        TextInput("Nom (MAJUSCULES = globale, minuscules = locale)", c.name, { a = c.copy(name = it.removePrefix("%")) })
                        TextInput("Valeur (peut contenir %AUTRE_VARIABLE)", c.value, { a = c.copy(value = it) })
                        SwitchRow("Calculer (ex. %COMPTEUR + 1)", c.math) { a = c.copy(math = it) }
                    }
                    is Action.ClearVariable -> TextInput("Nom de la variable", c.name, { a = c.copy(name = it.removePrefix("%")) })
                    is Action.Wait -> IntInput("Secondes", c.seconds) { a = c.copy(seconds = it) }
                    is Action.RunTask -> {
                        val selected = tasks.find { it.id == c.taskId }
                        if (tasks.isEmpty()) Text("Aucune autre tâche.")
                        else Dropdown<TaskDef?>("Tâche", tasks, selected, { it?.name ?: "Choisir…" }, { a = c.copy(taskId = it?.id ?: "") })
                    }
                    is Action.Stop -> Text("La tâche s'arrête à cette étape (utile avec une condition).")
                }

                HorizontalDivider()
                SwitchRow("Exécuter seulement si…", cond != null) { on -> cond = if (on) Condition() else null }
                cond?.let { k ->
                    TextInput("Variable (ex. BATT, COMPTEUR)", k.variable, { cond = k.copy(variable = it.removePrefix("%")) })
                    Dropdown("Condition", CondOp.entries, k.op, { it.label }, { cond = k.copy(op = it) })
                    if (k.op != CondOp.SET && k.op != CondOp.UNSET) {
                        TextInput("Valeur", k.value, { cond = k.copy(value = it) })
                    }
                }
            }
        },
    )
}
