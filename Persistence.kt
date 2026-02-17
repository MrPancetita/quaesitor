package com.quaesitor.output

import com.quaesitor.model.Piso
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.*

private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
}

private val fmtTs = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")
private val resultadosDir = Path.of("resultados")
private val historialFile = Path.of("historial_ids.json")

fun guardarResultados(pisos: List<Piso>, nombre: String) {
    resultadosDir.createDirectories()
    val archivo = resultadosDir / nombre
    archivo.writeText(json.encodeToString(pisos))
}

fun guardarSnapshot(candidatos: List<Piso>, todos: List<Piso>) {
    val ts = LocalDateTime.now().format(fmtTs)
    guardarResultados(candidatos, "candidatos_$ts.json")
    guardarResultados(todos,      "todos_$ts.json")
    // Siempre sobreescribir el "último" para acceso rápido
    guardarResultados(candidatos, "../pisos_candidatos.json")
}

// ── Historial para deduplicación ──────────────────────────

fun cargarHistorial(): Set<String> {
    if (!historialFile.exists()) return emptySet()
    return try {
        json.decodeFromString<List<String>>(historialFile.readText()).toSet()
    } catch (e: Exception) {
        emptySet()
    }
}

fun guardarHistorial(ids: Set<String>) {
    historialFile.writeText(json.encodeToString(ids.toList()))
}

fun detectarNuevos(pisos: List<Piso>, historial: Set<String>): List<Piso> =
    pisos.filter { it.id !in historial }
