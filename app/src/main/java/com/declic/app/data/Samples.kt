package com.declic.app.data

import com.declic.app.model.Action
import com.declic.app.model.AppData
import com.declic.app.model.CondOp
import com.declic.app.model.Condition
import com.declic.app.model.Profile
import com.declic.app.model.Step
import com.declic.app.model.TaskDef
import com.declic.app.model.Trigger

/** Exemples créés au premier lancement (profils désactivés : rien ne se passe sans votre accord). */
object Samples {
    fun seed(d: AppData): AppData {
        val lowBattery = TaskDef(
            name = "Alerte batterie",
            steps = listOf(
                Step(Action.Notify("Batterie faible", "Il reste %BATT % de batterie")),
                Step(Action.Vibrate(400)),
            ),
        )
        val night = TaskDef(
            name = "Mode nuit",
            steps = listOf(
                Step(Action.DoNotDisturb(true)),
                Step(Action.Brightness(10)),
                Step(Action.Toast("Bonne nuit !")),
            ),
        )
        val day = TaskDef(
            name = "Mode jour",
            steps = listOf(
                Step(Action.DoNotDisturb(false)),
                Step(Action.Brightness(60, auto = true)),
            ),
        )
        val counter = TaskDef(
            name = "Compteur (exemple de variables)",
            steps = listOf(
                Step(Action.SetVariable("COMPTEUR", "0"), Condition("COMPTEUR", CondOp.UNSET)),
                Step(Action.SetVariable("COMPTEUR", "%COMPTEUR + 1", math = true)),
                Step(Action.Toast("Tâche lancée %COMPTEUR fois. Il est %HEURE.")),
            ),
        )
        val profiles = listOf(
            Profile(
                name = "Batterie faible",
                enabled = false,
                triggers = listOf(Trigger.Battery(0, 15), Trigger.Charging(false)),
                enterTaskId = lowBattery.id,
            ),
            Profile(
                name = "Nuit",
                enabled = false,
                triggers = listOf(Trigger.Time(22 * 60 + 30, 7 * 60)),
                enterTaskId = night.id,
                exitTaskId = day.id,
            ),
        )
        return d.copy(
            tasks = d.tasks + listOf(lowBattery, night, day, counter),
            profiles = d.profiles + profiles,
            seeded = true,
        )
    }
}
