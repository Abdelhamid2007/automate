package com.declic.app.data

import android.content.Context
import com.declic.app.model.AppData
import com.declic.app.model.Profile
import com.declic.app.model.TaskDef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/** Stockage de toute la configuration dans un fichier JSON privé de l'application. */
object Repository {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private lateinit var file: File
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "declic.json")
        val loaded = runCatching { json.decodeFromString(AppData.serializer(), file.readText()) }.getOrNull()
        if (loaded != null && loaded.seeded) {
            _data.value = loaded
        } else {
            _data.value = Samples.seed(loaded ?: AppData())
            save()
        }
    }

    fun update(transform: (AppData) -> AppData) {
        _data.update(transform)
        save()
    }

    private fun save() {
        scope.launch {
            lock.withLock {
                val text = json.encodeToString(AppData.serializer(), _data.value)
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(file)) {
                    file.writeText(text)
                    tmp.delete()
                }
            }
        }
    }

    fun task(id: String?): TaskDef? = id?.let { i -> _data.value.tasks.find { it.id == i } }
    fun profile(id: String?): Profile? = id?.let { i -> _data.value.profiles.find { it.id == i } }

    fun upsertProfile(p: Profile) = update { d ->
        val exists = d.profiles.any { it.id == p.id }
        d.copy(profiles = if (exists) d.profiles.map { if (it.id == p.id) p else it } else d.profiles + p)
    }

    fun deleteProfile(id: String) = update { d -> d.copy(profiles = d.profiles.filterNot { it.id == id }) }

    fun upsertTask(t: TaskDef) = update { d ->
        val exists = d.tasks.any { it.id == t.id }
        d.copy(tasks = if (exists) d.tasks.map { if (it.id == t.id) t else it } else d.tasks + t)
    }

    fun deleteTask(id: String) = update { d ->
        d.copy(
            tasks = d.tasks.filterNot { it.id == id },
            profiles = d.profiles.map {
                it.copy(
                    enterTaskId = it.enterTaskId.takeUnless { t -> t == id },
                    exitTaskId = it.exitTaskId.takeUnless { t -> t == id },
                )
            },
        )
    }

    fun setVariable(name: String, value: String?) = update { d ->
        d.copy(variables = if (value == null) d.variables - name else d.variables + (name to value))
    }

    fun setServiceEnabled(enabled: Boolean) = update { it.copy(serviceEnabled = enabled) }

    fun exportJson(): String = json.encodeToString(AppData.serializer(), _data.value)

    fun importJson(text: String): Boolean {
        val parsed = runCatching { json.decodeFromString(AppData.serializer(), text) }.getOrNull() ?: return false
        update { parsed.copy(seeded = true) }
        return true
    }
}
