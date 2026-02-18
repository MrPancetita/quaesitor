package com.quaesitor.output

import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.rendering.TextStyles.*
import com.github.ajalt.mordant.table.table
import com.github.ajalt.mordant.terminal.Terminal
import com.quaesitor.model.Piso
import com.quaesitor.model.SearchStrategy
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val t = Terminal()
private val fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

fun printBanner() {
    t.println()
    t.println(bold(brightBlue("  ╔═══════════════════════════════════╗")))
    t.println(bold(brightBlue("  ║  🏛  QUAESITOR — Ilici Domus    ║")))
    t.println(bold(brightBlue("  ║  Búsqueda inteligente de pisos   ║")))
    t.println(bold(brightBlue("  ╚═══════════════════════════════════╝")))
    t.println(dim("  ${LocalDateTime.now().format(fmt)}"))
    t.println()
}

fun printSeparator(label: String = "") {
    val line = "─".repeat(60)
    if (label.isBlank()) t.println(dim(line))
    else t.println(dim("── ") + bold(label) + dim(" ${"─".repeat(maxOf(0, 57 - label.length))}"))
}

fun printFiltros(total: Int, candidatos: Int, descartados: Int) {
    printSeparator("FILTROS DUROS")
    t.println("  Total scrapeados : ${bold(total.toString())}")
    t.println("  Descartados      : ${bold(red(descartados.toString()))}")
    t.println("  Candidatos       : ${bold(green(candidatos.toString()))}")
    t.println()
}

private fun scoreColor(s: Double) = when {
    s >= 75 -> brightGreen
    s >= 55 -> yellow
    s >= 35 -> brightYellow
    else    -> red
}

private fun barra(valor: Double, ancho: Int = 12): String {
    val llenos = (valor / 100.0 * ancho).toInt().coerceIn(0, ancho)
    val vacios = ancho - llenos
    val color = scoreColor(valor)
    return color("█".repeat(llenos)) + dim("░".repeat(vacios))
}

fun printTabla(pisos: List<Piso>) {
    printSeparator("RESULTADOS — TOP ${minOf(30, pisos.size)}")
    val top = pisos.sortedByDescending { it.scoreTotal }.take(30)

    t.println(table {
        header {
            row {
                cell(bold("Score"))
                cell(bold("Precio"))
                cell(bold("Título"))
                cell(bold("m²/Hab"))
                cell(bold("Pl"))
                cell(bold("Km"))
                cell(bold("Gar"))
                cell(bold("Estado"))
                cell(bold("IA"))
            }
        }
        body {
            top.forEach { p ->
                val color = scoreColor(p.scoreTotal)
                row {
                    cell(bold(color("${p.scoreTotal.toInt()}")))
                    cell("${"%,.0f".format(p.precio)}€")
                    cell(p.titulo.take(32))
                    cell("${p.metros.toInt()}/${p.habitaciones}")
                    cell(p.planta.toString())
                    cell("${"%.1f".format(p.distanciaKm)}")
                    cell(if (p.tieneGaraje) green("✓") else dim("✗"))
                    cell(dim(p.estado.name.take(10).lowercase()))
                    cell(dim((p.justificacionIA.ifBlank { "—" }).take(35)))
                }
            }
        }
    })
}

fun printTop10(pisos: List<Piso>) {
    printSeparator("TOP 10 DETALLADO")
    pisos.sortedByDescending { it.scoreTotal }.take(10).forEachIndexed { i, p ->
        val color = scoreColor(p.scoreTotal)

        t.println()
        t.println("  ${bold("${i + 1}.")} ${bold(color("[${p.scoreTotal.toInt()} pts]"))}  ${bold(p.titulo)}")
        t.println("     💶 ${"%,.0f".format(p.precio)}€   📐 ${p.metros.toInt()} m²   🛏 ${p.habitaciones} hab   🏢 Planta ${p.planta}   📍 ${"%.1f".format(p.distanciaKm)} km")

        val det = p.scoreDetalle
        t.println("     ${barra(det.precio)}  Precio ${scoreColor(det.precio)("${det.precio.toInt()}")}")
        t.println("     ${barra(det.distancia)}  Distancia ${scoreColor(det.distancia)("${det.distancia.toInt()}")}")
        t.println("     ${barra(det.estado)}  Estado ${scoreColor(det.estado)("${det.estado.toInt()}")}")
        t.println("     ${barra(det.tamano)}  Tamaño ${scoreColor(det.tamano)("${det.tamano.toInt()}")}")
        t.println("     ${barra(det.parking)}  Parking ${scoreColor(det.parking)("${det.parking.toInt()}")}")
        t.println("     ${barra(det.extras)}  Extras ${scoreColor(det.extras)("${det.extras.toInt()}")}")

        if (p.banderasVerdes.isNotEmpty())
            t.println("     " + p.banderasVerdes.joinToString("  ") { green("✅ $it") })
        if (p.banderasRojas.isNotEmpty())
            t.println("     " + p.banderasRojas.joinToString("  ") { red("⚠️  $it") })
        if (p.justificacionIA.isNotBlank())
            t.println("     ${dim("→")} ${italic(dim(p.justificacionIA))}")
        t.println("     ${blue(underline(p.url))}")
    }
    t.println()
}

fun mostrarMenu(): SearchStrategy? {
    t.print("  ¿Arrancamos la búsqueda? ${dim("[S/n]")} ")
    val arrancar = readLine()?.trim()?.lowercase() ?: "s"
    if (arrancar == "n") return null

    t.println()
    t.println(bold("  ¿Qué estrategia usamos?"))
    t.println("    ${bold(brightBlue("[1]"))}  API de Idealista  ${dim("(esperando credenciales)")}")
    t.println("    ${bold(brightBlue("[2]"))}  Scraping web      ${dim("(a partir de tu búsqueda guardada)")}")
    t.println()
    t.print("  Elige ${dim("[1/2]")}: ")

    return when (readLine()?.trim()) {
        "2"  -> SearchStrategy.SCRAPING
        else -> SearchStrategy.API
    }
}

fun printDescartados(descartados: List<Piso>) {
    if (descartados.isEmpty()) return
    printSeparator("DESCARTADOS (${descartados.size})")
    descartados.take(10).forEach { p ->
        t.println("  ${dim("✗")} ${dim(p.titulo.take(45))}  ${dim("→ ${p.razonDescarte}")}")
    }
    if (descartados.size > 10)
        t.println("  ${dim("... y ${descartados.size - 10} más (ver JSON)")}")
    t.println()
}
