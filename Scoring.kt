package com.quaesitor.scoring

import com.quaesitor.config.Config
import com.quaesitor.model.EstadoPiso
import com.quaesitor.model.Piso
import com.quaesitor.model.ScoreDetalle
import io.github.oshai.kotlinlogging.KotlinLogging

private val log = KotlinLogging.logger {}

// ─────────────────────────────────────────────
// FILTROS DUROS
// ─────────────────────────────────────────────

data class FiltroResultado(val piso: Piso, val motivo: String?)

fun aplicarFiltrosDuros(pisos: List<Piso>): Pair<List<Piso>, List<Piso>> {
    val candidatos = mutableListOf<Piso>()
    val descartados = mutableListOf<Piso>()

    for (p in pisos) {
        val motivo = when {
            p.estado == EstadoPiso.A_REFORMAR ->
                "A reformar"
            p.planta < Config.plantaMinima ->
                "Planta baja (planta ${p.planta})"
            p.precio > Config.precioMaxAbsoluto ->
                "Precio ${p.precio.toInt()}€ > máximo absoluto"
            !p.tieneAscensor && p.planta > Config.maxPlantaSinAscensor ->
                "Sin ascensor en planta ${p.planta}"
            p.distanciaKm > Config.radioKm ->
                "Demasiado lejos (${String.format("%.1f", p.distanciaKm)} km)"
            else -> null
        }

        if (motivo != null) {
            descartados.add(p.copy(descartado = true, razonDescarte = motivo))
        } else {
            candidatos.add(p)
        }
    }

    log.info { "Filtros duros: ${descartados.size} descartados, ${candidatos.size} candidatos" }
    return Pair(candidatos, descartados)
}

// ─────────────────────────────────────────────
// SCORING NUMÉRICO
// ─────────────────────────────────────────────

private fun scorePrecio(precio: Double): Double = when {
    precio <= Config.precioChollo  -> 100.0
    precio <= Config.precioIdeal   -> {
        val ratio = (precio - Config.precioChollo) / (Config.precioIdeal - Config.precioChollo)
        100.0 - ratio * 30.0
    }
    precio <= Config.precioMaxAbsoluto -> {
        val ratio = (precio - Config.precioIdeal) / (Config.precioMaxAbsoluto - Config.precioIdeal)
        70.0 - ratio * 60.0
    }
    else -> maxOf(0.0, 10.0 - (precio - Config.precioMaxAbsoluto) / 5000.0)
}

private fun scoreDistancia(km: Double): Double = when {
    km <= 5.0  -> 100.0
    km <= 15.0 -> 100.0 - (km - 5.0) * 4.0
    km <= Config.radioKm -> 60.0 - (km - 15.0) * 2.0
    else -> 0.0
}

private fun scoreTamano(metros: Double, habitaciones: Int): Double {
    val sM2 = if (metros > 0) ((metros - 50.0) / 100.0 * 80.0 + 20.0).coerceIn(0.0, 100.0) else 30.0
    val sHab = when (habitaciones) {
        1    -> 20.0
        2    -> 60.0
        3    -> 85.0
        4    -> 95.0
        else -> if (habitaciones > 4) 100.0 else 20.0
    }
    return (sM2 + sHab) / 2.0
}

private fun scoreExtras(p: Piso): Double {
    var puntos = 50.0
    if (p.tieneTrastero)  puntos += 15.0
    if (p.tieneAscensor)  puntos += 10.0
    puntos += when {
        p.añoConstruccion == null       -> 0.0
        p.añoConstruccion >= 2010       -> 20.0
        p.añoConstruccion >= 2000       -> 10.0
        p.añoConstruccion >= 1990       ->  0.0
        else                            -> -10.0
    }
    return puntos.coerceIn(0.0, 100.0)
}

fun calcularScoreBase(p: Piso): Piso {
    val detalle = ScoreDetalle(
        precio    = scorePrecio(p.precio),
        distancia = scoreDistancia(p.distanciaKm),
        estado    = 50.0,   // La IA lo refinará
        tamano    = scoreTamano(p.metros, p.habitaciones),
        parking   = if (p.tieneGaraje) 100.0 else 30.0,  // La IA puede subir si zona fácil
        extras    = scoreExtras(p),
    )

    val total = with(Config) {
        detalle.precio    * pesoPrecio    / 100.0 +
        detalle.distancia * pesoDistancia / 100.0 +
        detalle.estado    * pesoEstado    / 100.0 +
        detalle.tamano    * pesoTamano    / 100.0 +
        detalle.parking   * pesoParking   / 100.0 +
        detalle.extras    * pesoExtras    / 100.0
    }

    return p.copy(scoreDetalle = detalle, scoreTotal = total.coerceIn(0.0, 100.0))
}

fun recalcularConIA(
    p: Piso,
    scoreEstado: Double,
    scoreParkingZona: Double,
    ajuste: Double,
): Piso {
    val det = p.scoreDetalle.copy(
        estado  = scoreEstado,
        parking = scoreParkingZona,
    )
    val total = with(Config) {
        det.precio    * pesoPrecio    / 100.0 +
        det.distancia * pesoDistancia / 100.0 +
        det.estado    * pesoEstado    / 100.0 +
        det.tamano    * pesoTamano    / 100.0 +
        det.parking   * pesoParking   / 100.0 +
        det.extras    * pesoExtras    / 100.0
    }
    return p.copy(
        scoreDetalle = det,
        scoreTotal   = (total + ajuste).coerceIn(0.0, 100.0),
    )
}
