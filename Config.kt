package com.quaesitor.config

import io.github.cdimascio.dotenv.dotenv

object Config {
    private val env = dotenv {
        ignoreIfMissing = true
    }

    // ── Credenciales ──────────────────────────────────────────
    val idealistaKey: String    get() = env["IDEALISTA_API_KEY"]
    val idealistaSecret: String get() = env["IDEALISTA_SECRET"]
    val anthropicKey: String    get() = env["ANTHROPIC_API_KEY"]

    // ── Ubicación ─────────────────────────────────────────────
    val elcheLat: Double  = env.get("ELCHE_LAT",  "38.2699").toDouble()
    val elcheLon: Double  = env.get("ELCHE_LON",  "-0.7016").toDouble()
    val radioKm: Double   = env.get("RADIO_KM",   "30.0").toDouble()

    // ── Precios ───────────────────────────────────────────────
    val precioMaxAbsoluto: Double  = env.get("PRECIO_MAX_ABSOLUTO", "210000").toDouble()
    val precioIdeal: Double        = env.get("PRECIO_IDEAL",        "180000").toDouble()
    val precioChollo: Double       = env.get("PRECIO_CHOLLO",       "120000").toDouble()

    // ── Filtros duros ─────────────────────────────────────────
    val plantaMinima: Int          = env.get("PLANTA_MINIMA",       "1").toInt()
    val maxPlantaSinAscensor: Int  = env.get("MAX_PLANTA_SIN_ASCE", "3").toInt()

    // ── Scoring — pesos (deben sumar 100) ─────────────────────
    val pesoPrecio: Int    = env.get("PESO_PRECIO",    "25").toInt()
    val pesoDistancia: Int = env.get("PESO_DISTANCIA", "20").toInt()
    val pesoEstado: Int    = env.get("PESO_ESTADO",    "20").toInt()
    val pesoTamano: Int    = env.get("PESO_TAMANO",    "15").toInt()
    val pesoParking: Int   = env.get("PESO_PARKING",   "10").toInt()
    val pesoExtras: Int    = env.get("PESO_EXTRAS",    "10").toInt()

    // ── IA ────────────────────────────────────────────────────
    val maxPisosParaIA: Int = env.get("MAX_PISOS_IA", "50").toInt()
    val iaBatchSize: Int    = env.get("IA_BATCH_SIZE", "10").toInt()

    // ── Notificaciones (opcionales) ───────────────────────────
    val telegramToken: String? = env.getOrNull("TELEGRAM_BOT_TOKEN")
    val telegramChatId: String? = env.getOrNull("TELEGRAM_CHAT_ID")

    // Validación al arrancar
    fun validate() {
        check(idealistaKey.isNotBlank()) { "Falta IDEALISTA_API_KEY en .env" }
        check(idealistaSecret.isNotBlank()) { "Falta IDEALISTA_SECRET en .env" }
        check(anthropicKey.isNotBlank()) { "Falta ANTHROPIC_API_KEY en .env" }
        val sumaPesos = pesoPrecio + pesoDistancia + pesoEstado + pesoTamano + pesoParking + pesoExtras
        check(sumaPesos == 100) { "Los pesos del scoring deben sumar 100, suman $sumaPesos" }
    }
}
