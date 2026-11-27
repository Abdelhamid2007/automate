package com.declic.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.declic.app.data.Repository
import com.declic.app.engine.Engine
import com.declic.app.engine.MonitorService
import com.declic.app.engine.RunLog
import com.declic.app.engine.TaskRunner
import com.declic.app.engine.Variables
import com.declic.app.model.describe

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Profils", Icons.Default.Star),
    Tab("Tâches", Icons.Default.PlayArrow),
    Tab("Variables", Icons.Default.Info),
    Tab("Journal", Icons.AutoMirrored.Filled.List),
)

@Composable
fun HomeScreen(tab: Int, onTab: (Int) -> Unit, open: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val data by Repository.data.collectAsState()
    var addVar by remember { mutableStateOf(false) }
    var missing by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        missing = Perms.all(ctx).count { !it.granted }
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Déclic") },
                actions = {
                    Switch(
                        checked = data.serviceEnabled,
                        onCheckedChange = {
                            Repository.setServiceEnabled(it)
                            MonitorService.sync(ctx)
                        },
                    )
                    IconButton(onClick = { open(Screen.Permissions) }) {
                        Icon(if (missing > 0) Icons.Default.Warning else Icons.Default.Settings, "Autorisations")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { onTab(i) },
                        icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            when (tab) {
                0 -> FloatingActionButton(onClick = { open(Screen.EditProfile(null)) }) { Icon(Icons.Default.Add, "Nouveau profil") }
                1 -> FloatingActionButton(onClick = { open(Screen.EditTask(null)) }) { Icon(Icons.Default.Add, "Nouvelle tâche") }
                2 -> FloatingActionButton(onClick = { addVar = true }) { Icon(Icons.Default.Add, "Nouvelle variable") }
                else -> {}
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (!data.serviceEnabled) {
                Banner("La surveillance est en pause : aucun profil ne se déclenchera. Activez l'interrupteur en haut.")
            } else if (missing > 0) {
                Banner("$missing autorisation(s) manquante(s). Touchez ⚠ en haut pour les accorder.") { open(Screen.Permissions) }
            }
            when (tab) {
                0 -> ProfilesTab(open)
                1 -> TasksTab(open)
                2 -> VariablesTab()
                else -> LogTab()
            }
        }
    }

    if (addVar) VariableDialog("", "", onDismiss = { addVar = false }) { n, v ->
        Repository.setVariable(n, v); addVar = false
    }
}

@Composable
private fun Banner(text: String, onClick: (() -> Unit)? = null) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth().padding(12.dp).let { if (onClick != null) it.clickable { onClick() } else it },
    ) {
        Text(text, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ProfilesTab(open: (Screen) -> Unit) {
    val data by Repository.data.collectAsState()
    val active by Engine.activeProfiles.collectAsState()
    if (data.profiles.isEmpty()) return EmptyHint("Aucun profil. Touchez + pour créer votre première automatisation.")
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(data.profiles, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth().clickable { open(Screen.EditProfile(p.id)) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape)
                            .background(if (p.id in active) Color(0xFF22C55E) else MaterialTheme.colorScheme.outlineVariant)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        p.triggers.forEach { Text("• " + it.describe(), style = MaterialTheme.typography.bodySmall) }
                        val enter = data.tasks.find { it.id == p.enterTaskId }?.name
                        val exit = data.tasks.find { it.id == p.exitTaskId }?.name
                        if (enter != null) Text("→ $enter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (exit != null) Text("← $exit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Switch(checked = p.enabled, onCheckedChange = { Repository.upsertProfile(p.copy(enabled = it)) })
                }
            }
        }
    }
}

@Composable
private fun TasksTab(open: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val data by Repository.data.collectAsState()
    if (data.tasks.isEmpty()) return EmptyHint("Aucune tâche. Touchez + pour en créer une.")
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(data.tasks, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth().clickable { open(Screen.EditTask(t.id)) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleMedium)
                        Text("${t.steps.size} action(s)", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { TaskRunner.run(ctx, t.id, "lancement manuel") }) {
                        Icon(Icons.Default.PlayArrow, "Lancer")
                    }
                }
            }
        }
    }
}

@Composable
private fun VariablesTab() {
    val data by Repository.data.collectAsState()
    val state by Engine.state.collectAsState()
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Vos variables", style = MaterialTheme.typography.titleMedium) }
        if (data.variables.isEmpty()) item {
            Text("Aucune pour l'instant. Créez-en avec + ou avec l'action « Définir une variable ».", style = MaterialTheme.typography.bodySmall)
        }
        items(data.variables.toList(), key = { it.first }) { (n, v) ->
            Card(Modifier.fillMaxWidth().clickable { editing = n to v }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("%$n", style = MaterialTheme.typography.titleSmall)
                        Text(v, style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = { Repository.setVariable(n, null) }) { Icon(Icons.Default.Delete, "Supprimer") }
                }
            }
        }
        item {
            Spacer(Modifier.padding(6.dp))
            Text("Variables intégrées (lecture seule)", style = MaterialTheme.typography.titleMedium)
        }
        items(Variables.builtinNames, key = { "b_" + it.first }) { (n, label) ->
            // state est lu pour rafraîchir les valeurs quand l'état du téléphone change.
            val value = if (state.battery >= -1) Variables.builtin(n) else null
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("%$n", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    Text(label, style = MaterialTheme.typography.bodySmall)
                }
                Text(value?.ifBlank { "—" } ?: "—", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    editing?.let { (n, v) ->
        VariableDialog(n, v, onDismiss = { editing = null }) { nn, nv ->
            if (nn != n) Repository.setVariable(n, null)
            Repository.setVariable(nn, nv)
            editing = null
        }
    }
}

@Composable
private fun VariableDialog(name: String, value: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var n by remember { mutableStateOf(name) }
    var v by remember { mutableStateOf(value) }
    val valid = n.isNotBlank() && n != n.lowercase() && n.all { it.isLetterOrDigit() || it == '_' }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Variable globale") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInput("Nom (avec au moins une majuscule)", n, { n = it.removePrefix("%").replace(' ', '_') })
                TextInput("Valeur", v, { v = it })
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(n, v) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun LogTab() {
    val log by RunLog.entries.collectAsState()
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Dernières exécutions", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { RunLog.clear() }) { Text("Effacer") }
        }
        if (log.isEmpty()) EmptyHint("Rien pour l'instant. Les tâches lancées apparaîtront ici, avec les erreurs éventuelles.")
        LazyColumn(contentPadding = PaddingValues(12.dp)) {
            items(log) { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 3.dp))
            }
        }
    }
}

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(Perms.all(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        items = Perms.all(ctx)
    }
    LifecycleResumeEffect(Unit) {
        items = Perms.all(ctx)
        onPauseOrDispose { }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Autorisations") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Accordez seulement ce dont vos profils ont besoin. Si un réglage est grisé (« paramètre restreint »), ouvrez Paramètres › Applications › Déclic › ⋮ › Autoriser les paramètres restreints.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(items, key = { it.title }) { perm ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (perm.granted) Icons.Default.CheckCircle else Icons.Default.Lock, null,
                            tint = if (perm.granted) Color(0xFF22C55E) else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(perm.title, style = MaterialTheme.typography.titleSmall)
                            Text(perm.why, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!perm.granted) {
                            Button(onClick = {
                                if (perm.runtime.isNotEmpty()) {
                                    launcher.launch(perm.runtime.toTypedArray())
                                } else {
                                    perm.settingsIntent?.let { i ->
                                        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    }
                                }
                            }) { Text("Accorder") }
                        }
                    }
                }
            }
            item {
                Text(
                    "Sur Samsung, ajoutez aussi Déclic dans Paramètres › Batterie › Limites d'utilisation en arrière-plan › Applications jamais en veille.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
