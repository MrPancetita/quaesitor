package com.quaesitor.ai

import com.quaesitor.config.Config
import com.quaesitor.model.AnalisisIA
import com.quaesitor.model.Piso
import com.quaesitor.scoring.recalcularConIA
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import io.github.oshai.kotlinlogging.KotlinLogging

private val log = KotlinLogging.logger {}

private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private const val SYSTEM_PROMPT = """Eres un experto inmobiliario en la provincia de Alicante (España), 
especialmente la zona de Elche y municipios cercanos.
El comprador busca piso para vivir (no invertir). Prioridades:
- Año y estado del piso (máxima prioridad)
- Distancia a Elche (máxima prioridad)
- Precio razonable (ideal ≤180k€, chollo ≤120k€, máximo absoluto 210k€)
- Garaje o zona fácil para aparcar
- NO bajos, NO reformas, NO sin ascensor salvo planta muy baja
- Mínimo 2 habitaciones, ideal 3
- Trastero, ascensor, orientación sur son ventajas

Para cada piso devuelve SOLO un array JSON, sin texto extra, sin markdown:
[
  {
    "id": "...",
    "scoreEstado": 0-100,
    "scoreParkingZona": 0-100,
    "banderasRojas": ["..."],
    "banderasVerdes": ["..."],
    "resumen": "2-3 frases concisas",
    "ajusteScore": número entre -20 y 15
  }
]

scoreEstado: evalúa año, estado declarado, señales en descripción (reforma reciente, 
             instalaciones nuevas, certificado energético, materiales, etc.)
scoreParkingZona: 100 si garaje incluido o zona con aparcamiento muy fácil; 
                  0 si zona conflictiva sin garaje
banderasRojas: ocupas, aluminosis, comunidad cara, ruido, precio fuera de mercado,
               descripción vaga/sospechosa, zona problemática conocida
banderasVerdes: buena orientación, recién reformado, zona tranquila, cerca servicios, etc.
ajusteScore: penaliza/premia factores no cuantificables que el scoring numérico no captura"""

class AnthropicClient {

    private val http = HttpClient(CIO) {
        install(ContentNegotiation) { json(json) }
    }

    private fun pisosAJson(pisos: List<Piso>): String {
        val arr = buildJsonArray {
            pisos.forEach { p ->
                addJsonObject {
                    put("id",              p.id)
                    put("titulo",          p.titulo)
                    put("precio",          p.precio)
                    put("metros",          p.metros)
                    put("habitaciones",    p.habitaciones)
                    put("planta",          p.planta)
                    put("ascensor",        p.tieneAscensor)
                    put("garaje",          p.tieneGaraje)
                    put("trastero",        p.tieneTrastero)
                    put("año",             p.añoConstruccion ?: JsonNull)
                    put("estado",          p.estado.name)
                    put("distanciaKm",     p.distanciaKm)
                    put("scoreBase",       p.scoreTotal)
                    put("descripcion",     p.descripcion.take(800))
                }
            }
        }
        return arr.toString()
    }

    private suspend fun analizarBatch(pisos: List<Piso>): List<AnalisisIA> {
        val body = buildJsonObject {
            put("model", "claude-opus-4-5-20251101")
            put("max_tokens", 2000)
            put("system", SYSTEM_PROMPT)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "Analiza estos ${pisos.size} pisos:\n\n${pisosAJson(pisos)}")
                }
            }
        }

        val resp = http.post("https://api.anthropic.com/v1/messages") {
            headers {
                append("x-api-key", Config.anthropicKey)
                append("anthropic-version", "2023-06-01")
            }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        val respJson = resp.body<JsonObject>()
        val texto = respJson["content"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("text")
            ?.jsonPrimitive
            ?.content
            ?: return emptyList()

        // Limpiar posibles bloques markdown
        val limpio = texto
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        return try {
            json.decodeFromString<List<AnalisisIA>>(limpio)
        } catch (e: Exception) {
            log.error(e) { "Error parseando respuesta IA: ${limpio.take(200)}" }
            emptyList()
        }
    }

    suspend fun enriquecerPisos(pisos: List<Piso>): List<Piso> {
        // Solo analizamos los top candidatos por score base
        val candidatos = pisos
            .sortedByDescending { it.scoreTotal }
            .take(Config.maxPisosParaIA)

        val resultados = mutableMapOf<String, AnalisisIA>()

        candidatos.chunked(Config.iaBatchSize).forEachIndexed { i, batch ->
            log.info { "Batch IA ${i + 1}/${(candidatos.size + Config.iaBatchSize - 1) / Config.iaBatchSize}..." }
            try {
                val analisis = analizarBatch(batch)
                analisis.forEach { resultados[it.id] = it }
            } catch (e: Exception) {
                log.error(e) { "Error en batch IA ${i + 1}" }
            }
            delay(1_000)
        }

        // Aplicar resultados — los que no tienen análisis IA quedan con score base
        return pisos.map { p ->
            val analisis = resultados[p.id] ?: return@map p
            val enriquecido = recalcularConIA(
                p,
                scoreEstado      = analisis.scoreEstado,
                scoreParkingZona = analisis.scoreParkingZona,
                ajuste           = analisis.ajusteScore,
            )
            enriquecido.copy(
                justificacionIA  = analisis.resumen,
                banderasRojas    = analisis.banderasRojas,
                banderasVerdes   = analisis.banderasVerdes,
            )
        }
    }
}
