package com.quaesitor

import com.quaesitor.ai.AnthropicClient
import com.quaesitor.config.Config
import com.quaesitor.model.SearchStrategy
import com.quaesitor.output.*
import com.quaesitor.scraper.IdealistaClient
import com.quaesitor.scoring.aplicarFiltrosDuros
import com.quaesitor.scoring.calcularScoreBase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import io.github.oshai.kotlinlogging.KotlinLogging

private val log = KotlinLogging.logger {}

/**
 * Uso:
 *   ./quaesitor                   → Ejecución única
 *   ./quaesitor --daemon          → Bucle cada 6h
 *   ./quaesitor --skip-ia         → Sin análisis Claude (más rápido, para debug)
 *   ./quaesitor --daemon --skip-ia
 */
fun main(args: Array<String>) = runBlocking {
    val daemon  = "--daemon"  in args
    val skipIA  = "--skip-ia" in args
    val hours   = args.firstOrNull { it.startsWith("--interval=") }
        ?.removePrefix("--interval=")?.toLongOrNull() ?: 6L

    printBanner()

    try {
        Config.validate()
    } catch (e: IllegalStateException) {
        println("❌ Configuración inválida: ${e.message}")
        println("   Copia .env.example a .env y rellena las API keys.")
        return@runBlocking
    }

    if (daemon) {
        log.info { "Modo daemon: ejecutando cada ${hours}h" }
        while (true) {
            try {
                ejecutarCiclo(skipIA, SearchStrategy.API)
            } catch (e: Exception) {
                log.error(e) { "Error en ciclo" }
            }
            println("\nPróxima ejecución en ${hours}h...")
            delay(hours * 3_600_000L)
        }
    } else {
        val estrategia = mostrarMenu() ?: run {
            println("  Hasta luego.")
            return@runBlocking
        }
        ejecutarCiclo(skipIA, estrategia)
    }
}

suspend fun ejecutarCiclo(skipIA: Boolean, estrategia: SearchStrategy) {
    // 1 — Obtención de pisos
    val todosRaw = when (estrategia) {
        SearchStrategy.API -> {
            log.info { "Conectando con Idealista API..." }
            IdealistaClient().scrapeTodo().also {
                log.info { "${it.size} pisos obtenidos via API" }
            }
        }
        SearchStrategy.SCRAPING -> {
            println("  🚧 Scraping web pendiente de implementar.")
            return
        }
    }

    // 2 — Filtros duros
    val (candidatosRaw, descartados) = aplicarFiltrosDuros(todosRaw)
    printFiltros(todosRaw.size, candidatosRaw.size, descartados.size)

    // 3 — Score base
    val candidatosConScore = candidatosRaw.map { calcularScoreBase(it) }

    // 4 — Análisis IA
    val candidatos = if (skipIA) {
        println("⚡ Saltando análisis IA (--skip-ia)")
        candidatosConScore
    } else {
        log.info { "Enviando top ${Config.maxPisosParaIA} a Claude..." }
        AnthropicClient().enriquecerPisos(candidatosConScore)
    }

    // 5 — Novedades
    val historial = cargarHistorial()
    val nuevos = detectarNuevos(candidatos, historial)
    log.info { "${nuevos.size} pisos nuevos detectados" }

    // 6 — Output
    printTabla(candidatos)
    printTop10(candidatos)
    printDescartados(descartados)

    // 7 — Persistencia
    guardarSnapshot(candidatos, todosRaw + descartados)
    guardarHistorial(historial + candidatos.map { it.id }.toSet())

    println("✅ Resultados guardados en resultados/ y pisos_candidatos.json")
}
