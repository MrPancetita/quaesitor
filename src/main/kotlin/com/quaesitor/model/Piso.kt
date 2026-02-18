package com.quaesitor.model

import kotlinx.serialization.Serializable

enum class EstadoPiso {
    NUEVO, BUEN_ESTADO, A_REFORMAR, DESCONOCIDO;

    companion object {
        fun from(raw: String?): EstadoPiso = when {
            raw == null                          -> DESCONOCIDO
            raw.contains("reform", true)         -> A_REFORMAR
            raw.contains("nuevo", true) ||
            raw.contains("obra nueva", true)     -> NUEVO
            raw.contains("buen", true)           -> BUEN_ESTADO
            else                                 -> DESCONOCIDO
        }
    }
}

@Serializable
data class ScoreDetalle(
    val precio: Double    = 0.0,
    val distancia: Double = 0.0,
    val estado: Double    = 50.0,  // placeholder hasta análisis IA
    val tamano: Double    = 0.0,
    val parking: Double   = 30.0,  // placeholder hasta análisis IA
    val extras: Double    = 0.0,
)

@Serializable
data class Piso(
    val id: String,
    val url: String,
    val titulo: String,
    val precio: Double,
    val metros: Double,
    val habitaciones: Int,
    val banos: Int,
    val planta: Int,
    val tieneAscensor: Boolean,
    val tieneGaraje: Boolean,
    val tieneTrastero: Boolean,
    val lat: Double,
    val lon: Double,
    val añoConstruccion: Int?,
    val estado: EstadoPiso,
    val descripcion: String,
    val fotos: List<String> = emptyList(),
    // Calculados
    val distanciaKm: Double = 0.0,
    val scoreTotal: Double = 0.0,
    val scoreDetalle: ScoreDetalle = ScoreDetalle(),
    val justificacionIA: String = "",
    val banderasRojas: List<String> = emptyList(),
    val banderasVerdes: List<String> = emptyList(),
    val descartado: Boolean = false,
    val razonDescarte: String = "",
    val fechaScraping: String = "",
)

// Resultado del análisis de Claude para un piso
@Serializable
data class AnalisisIA(
    val id: String,
    val scoreEstado: Double,
    val scoreParkingZona: Double,
    val banderasRojas: List<String> = emptyList(),
    val banderasVerdes: List<String> = emptyList(),
    val resumen: String,
    val ajusteScore: Double = 0.0,
)
