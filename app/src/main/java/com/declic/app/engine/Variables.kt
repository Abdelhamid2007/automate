package com.declic.app.engine

import com.declic.app.data.Repository
import com.declic.app.model.CondOp
import com.declic.app.model.Condition
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Variables :
 *  - nom tout en minuscules (%resultat) = variable locale, vit le temps d'une exécution de tâche ;
 *  - nom avec au moins une majuscule (%COMPTEUR) = variable globale, enregistrée ;
 *  - variables intégrées en lecture seule (%HEURE, %BATT, ...).
 */
object Variables {
    private val pattern = Regex("%([A-Za-z_][A-Za-z0-9_]*)")

    val builtinNames = listOf(
        "HEURE" to "Heure actuelle (HH:mm)",
        "DATE" to "Date du jour (jj/mm/aaaa)",
        "JOUR" to "Jour de la semaine",
        "BATT" to "Niveau de batterie (%)",
        "CHARGE" to "En charge (oui/non)",
        "WIFI" to "Nom du Wi-Fi connecté",
        "BT" to "Appareils Bluetooth connectés",
        "APP" to "Application au premier plan",
        "LAT" to "Latitude",
        "LON" to "Longitude",
        "NTITRE" to "Titre de la dernière notification",
        "NTEXTE" to "Texte de la dernière notification",
        "NAPP" to "Appli de la dernière notification",
        "PROFIL" to "Profil qui a lancé la tâche",
    )

    fun builtin(name: String): String? {
        val s = Engine.state.value
        val now = LocalDateTime.now()
        return when (name) {
            "HEURE" -> now.format(DateTimeFormatter.ofPattern("HH:mm"))
            "DATE" -> now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            "JOUR" -> now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH)
            "BATT" -> if (s.battery >= 0) s.battery.toString() else null
            "CHARGE" -> if (s.charging) "oui" else "non"
            "WIFI" -> s.wifiSsid.ifBlank { if (s.wifiConnected) "?" else "" }
            "BT" -> s.btDevices.joinToString(", ")
            "APP" -> s.foregroundApp
            "LAT" -> s.lat?.toString()
            "LON" -> s.lon?.toString()
            "NTITRE" -> Engine.lastNotification.value.title
            "NTEXTE" -> Engine.lastNotification.value.text
            "NAPP" -> Engine.lastNotification.value.pkg
            else -> null
        }
    }

    fun clean(name: String) = name.trim().removePrefix("%")

    fun isLocal(name: String) = name == name.lowercase()

    fun get(name: String, locals: Map<String, String>): String? =
        locals[name] ?: if (isLocal(name)) null
        else builtin(name) ?: Repository.data.value.variables[name]

    fun set(name: String, value: String?, locals: MutableMap<String, String>) {
        val n = clean(name)
        if (n.isBlank()) return
        if (isLocal(n)) {
            if (value == null) locals.remove(n) else locals[n] = value
        } else {
            Repository.setVariable(n, value)
        }
    }

    fun substitute(text: String, locals: Map<String, String>): String =
        pattern.replace(text) { m -> get(m.groupValues[1], locals) ?: m.value }

    fun check(c: Condition, locals: Map<String, String>): Boolean {
        val current = get(clean(c.variable), locals)
        val expected = substitute(c.value, locals)
        return when (c.op) {
            CondOp.SET -> current != null
            CondOp.UNSET -> current == null
            CondOp.EQ -> current.equals(expected, ignoreCase = true)
            CondOp.NEQ -> !current.equals(expected, ignoreCase = true)
            CondOp.CONTAINS -> current?.contains(expected, ignoreCase = true) == true
            CondOp.LT, CondOp.GT -> {
                val a = current?.replace(',', '.')?.toDoubleOrNull()
                val b = expected.replace(',', '.').toDoubleOrNull()
                if (a == null || b == null) false else if (c.op == CondOp.LT) a < b else a > b
            }
        }
    }
}

/** Petit évaluateur d'expressions : + - * / % et parenthèses. */
object Expr {
    fun eval(text: String): Double {
        val p = Parser(text.replace(',', '.').filterNot { it.isWhitespace() })
        val v = p.expr()
        if (p.pos != p.s.length) throw IllegalArgumentException("Expression invalide : $text")
        return v
    }

    fun format(v: Double): String =
        if (v == Math.floor(v) && !v.isInfinite() && kotlin.math.abs(v) < 1e15) v.toLong().toString()
        else "%.4f".format(Locale.US, v).trimEnd('0').trimEnd('.')

    private class Parser(val s: String) {
        var pos = 0
        fun expr(): Double {
            var v = term()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }
        fun term(): Double {
            var v = factor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/' || s[pos] == '%')) {
                val op = s[pos++]
                val r = factor()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }
        fun factor(): Double {
            if (pos < s.length && s[pos] == '-') { pos++; return -factor() }
            if (pos < s.length && s[pos] == '+') { pos++; return factor() }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val v = expr()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Parenthèse manquante")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Nombre attendu dans « $s »")
            return s.substring(start, pos).toDouble()
        }
    }
}
