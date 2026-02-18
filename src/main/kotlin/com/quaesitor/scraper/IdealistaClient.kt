package com.quaesitor.scraper

import com.quaesitor.config.Config
import com.quaesitor.model.EstadoPiso
import com.quaesitor.model.Piso
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import java.time.Instant
import java.util.Base64
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.math.pow


private val log = KotlinLogging.logger {}

class IdealistaClient {

    private val http = HttpClient(CIO) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        install(Logging) { level = LogLevel.NONE }
    }

    private var token: String = ""
    private var tokenExpiry: Long = 0

    // ── Auth ──────────────────────────────────────────────────

    private suspend fun ensureToken() {
        if (System.currentTimeMillis() < tokenExpiry) return
        val creds = Base64.getEncoder()
            .encodeToString("${Config.idealistaKey}:${Config.idealistaSecret}".toByteArray())

        val resp = http.post("https://api.idealista.com/oauth/token") {
            headers { append("Authorization", "Basic $creds") }
            setBody(FormDataContent(Parameters.build {
                append("grant_type", "client_credentials")
                append("scope", "read")
            }))
        }
        val json = resp.body<JsonObject>()
        token = json["access_token"]!!.jsonPrimitive.content
        val expiresIn = json["expires_in"]?.jsonPrimitive?.long ?: 3600L
        tokenExpiry = System.currentTimeMillis() + (expiresIn - 60) * 1000
        log.info { "Token Idealista renovado, válido ${expiresIn}s" }
    }

    // ── Search ────────────────────────────────────────────────

    private suspend fun buscarPagina(pagina: Int): JsonObject {
        ensureToken()
        return http.post("https://api.idealista.com/3.5/es/search") {
            headers { append("Authorization", "Bearer $token") }
            contentType(ContentType.Application.FormUrlEncoded)
            setBody(FormDataContent(Parameters.build {
                append("center",        "${Config.elcheLat},${Config.elcheLon}")
                append("distance",      (Config.radioKm * 1000).toInt().toString())
                append("propertyType",  "homes")
                append("operation",     "sale")
                append("maxPrice",      Config.precioMaxAbsoluto.toInt().toString())
                append("minRooms",      "2")
                append("order",         "publicationDate")
                append("sort",          "desc")
                append("numPage",       pagina.toString())
                append("maxItems",      "50")
                append("language",      "es")
            }))
        }.body()
    }

    // ── Parse ─────────────────────────────────────────────────

    private fun parsePiso(item: JsonObject): Piso {
        val lat  = item["latitude"]?.jsonPrimitive?.doubleOrNull  ?: Config.elcheLat
        val lon  = item["longitude"]?.jsonPrimitive?.doubleOrNull ?: Config.elcheLon
        val dist = calcDistanciaKm(lat, lon)

        val plantaRaw = item["floor"]?.jsonPrimitive?.contentOrNull
        val planta = plantaRaw?.toIntOrNull() ?: when (plantaRaw) {
            "bj", "en", "ss" -> 0
            else -> 0
        }

        val parkingObj = item["parkingSpace"]?.jsonObject
        val tieneGaraje = parkingObj?.get("hasParkingSpace")?.jsonPrimitive?.booleanOrNull == true ||
                          parkingObj?.get("isParkingSpaceIncludedInPrice")?.jsonPrimitive?.booleanOrNull == true

        val fotos = item["multimedia"]?.jsonObject
            ?.get("images")?.jsonArray
            ?.take(3)
            ?.mapNotNull { it.jsonObject["url"]?.jsonPrimitive?.contentOrNull }
            ?: emptyList()

        return Piso(
            id              = item["propertyCode"]!!.jsonPrimitive.content,
            url             = item["url"]?.jsonPrimitive?.contentOrNull ?: "",
            titulo          = item["suggestedTexts"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull ?: "Sin título",
            precio          = item["price"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            metros          = item["size"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            habitaciones    = item["rooms"]?.jsonPrimitive?.intOrNull ?: 0,
            banos           = item["bathrooms"]?.jsonPrimitive?.intOrNull ?: 0,
            planta          = planta,
            tieneAscensor   = item["hasLift"]?.jsonPrimitive?.booleanOrNull ?: false,
            tieneGaraje     = tieneGaraje,
            tieneTrastero   = item["hasBoxRoom"]?.jsonPrimitive?.booleanOrNull ?: false,
            lat             = lat,
            lon             = lon,
            añoConstruccion = item["constructionYear"]?.jsonPrimitive?.intOrNull,
            estado          = EstadoPiso.from(item["status"]?.jsonPrimitive?.contentOrNull),
            descripcion     = item["description"]?.jsonPrimitive?.contentOrNull ?: "",
            fotos           = fotos,
            distanciaKm     = dist,
            fechaScraping   = Instant.now().toString(),
        )
    }

    private fun calcDistanciaKm(lat: Double, lon: Double): Double {
        val R = 6371.0
        val dLat = Math.toRadians(lat - Config.elcheLat)
        val dLon = Math.toRadians(lon - Config.elcheLon)
        val a = Math.sin(dLat / 2).pow(2) +
                Math.cos(Math.toRadians(Config.elcheLat)) *
                Math.cos(Math.toRadians(lat)) *
                Math.sin(dLon / 2).pow(2)
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    // ── Public API ────────────────────────────────────────────

    suspend fun scrapeTodo(): List<Piso> {
        val pisos = mutableListOf<Piso>()
        var pagina = 1

        while (true) {
            log.info { "Scraping página $pagina..." }
            val data = try { buscarPagina(pagina) }
            catch (e: Exception) { log.error(e) { "Error en página $pagina" }; break }

            val items = data["elementList"]?.jsonArray ?: break
            if (items.isEmpty()) break

            items.forEach { pisos.add(parsePiso(it.jsonObject)) }

            val total = data["total"]?.jsonPrimitive?.intOrNull ?: 0
            log.info { "  → ${pisos.size}/$total pisos" }

            if (pisos.size >= total || pagina >= 20) break
            pagina++
            delay(1_000)
        }

        return pisos
    }
}
