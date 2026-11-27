package com.declic.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.declic.app.BuildConfig
import com.declic.app.data.Repository
import com.declic.app.engine.TaskRunner
import com.declic.app.model.Profile
import com.declic.app.model.Step
import com.declic.app.model.TaskDef
import com.declic.app.model.Trigger
import com.declic.app.model.actionTemplates
import com.declic.app.model.describe
import com.declic.app.model.title
import com.declic.app.model.triggerTemplates

@Composable
fun ProfileEditorScreen(id: String?, onDone: () -> Unit, onNewTask: () -> Unit) {
    val data by Repository.data.collectAsState()
    var p by remember { mutableStateOf(Repository.profile(id) ?: Profile(name = "Nouveau profil")) }
    var choosingType by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Int, Trigger>?>(null) }
    val isNew = id == null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Nouveau profil" else "Modifier le profil") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
                actions = {
                    if (!isNew) IconButton(onClick = { Repository.deleteProfile(p.id); onDone() }) {
                        Icon(Icons.Default.Delete, "Supprimer")
                    }
                    IconButton(onClick = { Repository.upsertProfile(p); onDone() }) { Icon(Icons.Default.Check, "Enregistrer") }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { TextInput("Nom du profil", p.name, { p = p.copy(name = it) }) }
            item { SwitchRow("Profil activé", p.enabled) { p = p.copy(enabled = it) } }
            item {
                Text("Déclencheurs", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Le profil devient actif quand TOUS ses déclencheurs sont vrais.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            itemsIndexed(p.triggers) { i, t ->
                Card(Modifier.fillMaxWidth().clickable { editing = i to t }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title(), style = MaterialTheme.typography.titleSmall)
                            Text(t.describe(), style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = { p = p.copy(triggers = p.triggers.filterIndexed { j, _ -> j != i }) }) {
                            Icon(Icons.Default.Delete, "Retirer")
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { choosingType = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Ajouter un déclencheur")
                }
            }
            item { Text("Tâches", style = MaterialTheme.typography.titleMedium) }
            item {
                val options = listOf<TaskDef?>(null) + data.tasks
                Dropdown("À l'entrée (quand le profil devient actif)", options, data.tasks.find { it.id == p.enterTaskId },
                    { it?.name ?: "Aucune" }, { p = p.copy(enterTaskId = it?.id) })
            }
            item {
                val options = listOf<TaskDef?>(null) + data.tasks
                Dropdown("À la sortie (quand il cesse d'être actif)", options, data.tasks.find { it.id == p.exitTaskId },
                    { it?.name ?: "Aucune" }, { p = p.copy(exitTaskId = it?.id) })
            }
            item {
                OutlinedButton(onClick = { Repository.upsertProfile(p); onNewTask() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Créer une nouvelle tâche")
                }
                Spacer(Modifier.padding(24.dp))
            }
        }
    }

    if (choosingType) {
        ChoiceDialog("Type de déclencheur", triggerTemplates.filter { BuildConfig.NOTIFICATIONS || !it.isEvent }, { it.title() }, { choosingType = false }) {
            choosingType = false
            editing = -1 to it
        }
    }
    editing?.let { (index, trig) ->
        TriggerEditorDialog(trig, onDismiss = { editing = null }) { saved ->
            p = p.copy(
                triggers = if (index < 0) p.triggers + saved else p.triggers.mapIndexed { j, o -> if (j == index) saved else o },
            )
            editing = null
        }
    }
}

@Composable
fun TaskEditorScreen(id: String?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val data by Repository.data.collectAsState()
    var task by remember { mutableStateOf(Repository.task(id) ?: TaskDef(name = "Nouvelle tâche")) }
    var choosingType by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Int, Step>?>(null) }
    val isNew = id == null
    val taskName: (String) -> String? = { tid -> data.tasks.find { it.id == tid }?.name }

    fun move(i: Int, delta: Int) {
        val j = i + delta
        if (j !in task.steps.indices) return
        val l = task.steps.toMutableList()
        val x = l[i]; l[i] = l[j]; l[j] = x
        task = task.copy(steps = l)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Nouvelle tâche" else "Modifier la tâche") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
                actions = {
                    if (!isNew) IconButton(onClick = { Repository.deleteTask(task.id); onDone() }) {
                        Icon(Icons.Default.Delete, "Supprimer")
                    }
                    IconButton(onClick = { Repository.upsertTask(task); onDone() }) { Icon(Icons.Default.Check, "Enregistrer") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    Repository.upsertTask(task)
                    TaskRunner.run(ctx, task.id, "test manuel")
                },
                icon = { Icon(Icons.Default.PlayArrow, null) },
                text = { Text("Tester") },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { TextInput("Nom de la tâche", task.name, { task = task.copy(name = it) }) }
            item {
                Text("Actions (exécutées dans l'ordre)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Les textes peuvent contenir des variables, par ex. %BATT, %HEURE ou les vôtres.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            itemsIndexed(task.steps) { i, step ->
                Card(Modifier.fillMaxWidth().clickable { editing = i to step }) {
                    Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(step.action.title(), style = MaterialTheme.typography.titleSmall)
                            Text(step.action.describe(taskName), style = MaterialTheme.typography.bodyMedium)
                            step.condition?.let {
                                Text(it.describe(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column {
                            IconButton(onClick = { move(i, -1) }) { Icon(Icons.Default.KeyboardArrowUp, "Monter") }
                            IconButton(onClick = { move(i, 1) }) { Icon(Icons.Default.KeyboardArrowDown, "Descendre") }
                        }
                        IconButton(onClick = { task = task.copy(steps = task.steps.filterIndexed { j, _ -> j != i }) }) {
                            Icon(Icons.Default.Delete, "Retirer")
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { choosingType = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Ajouter une action")
                }
                Spacer(Modifier.padding(40.dp))
            }
        }
    }

    if (choosingType) {
        ChoiceDialog("Type d'action", actionTemplates, { it.title() }, { choosingType = false }) {
            choosingType = false
            editing = -1 to Step(it)
        }
    }
    editing?.let { (index, step) ->
        StepEditorDialog(step, data.tasks.filter { it.id != task.id }, onDismiss = { editing = null }) { saved ->
            task = task.copy(
                steps = if (index < 0) task.steps + saved else task.steps.mapIndexed { j, o -> if (j == index) saved else o },
            )
            editing = null
        }
    }
}
