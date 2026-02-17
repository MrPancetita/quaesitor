# 🏛 Quaesitor — *Ilici Domus*

> *Quaesitor* — el que investiga, el que busca. Nombre del magistrado romano encargado de la instrucción.  
> *Ilici* — nombre latino de Elche.

Agente autónomo de búsqueda de pisos en un radio de 30 km de Elche con scoring híbrido (algoritmo + Claude).

---

## Stack

- **Kotlin** + Coroutines
- **Ktor Client** — HTTP y OAuth2 con Idealista
- **kotlinx.serialization** — JSON
- **Mordant** — output de terminal con colores
- **Anthropic REST API** — análisis cualitativo con Claude Opus

---

## Instalación

```bash
# Requisito: JDK 17+
java -version

# Clonar y configurar
git clone https://github.com/tuuser/quaesitor
cd quaesitor
cp .env.example .env
# → Edita .env con tus API keys

# Compilar (fat JAR con todas las dependencias)
./gradlew jar

# Ejecutar
java -jar build/libs/quaesitor-1.0.0.jar
```

---

## API Keys necesarias

| Key | Dónde | Coste |
|-----|-------|-------|
| `IDEALISTA_API_KEY` + `IDEALISTA_SECRET` | [developers.idealista.com/access-request](https://developers.idealista.com/access-request) | Gratis (personal) |
| `ANTHROPIC_API_KEY` | [console.anthropic.com](https://console.anthropic.com) | ~$0.02–0.05 por ejecución |

> La API de Idealista para uso personal tarda 24-48h en aprobarse. Es el único paso manual.

---

## Uso

```bash
# Ejecución única (scraping + scoring + IA + tabla)
java -jar build/libs/quaesitor-1.0.0.jar

# Sin análisis IA — útil para debug o cuando quieres resultado rápido
java -jar build/libs/quaesitor-1.0.0.jar --skip-ia

# Modo daemon — ejecuta cada 6 horas
java -jar build/libs/quaesitor-1.0.0.jar --daemon

# Daemon con intervalo personalizado (en horas)
java -jar build/libs/quaesitor-1.0.0.jar --daemon --interval=12
```

---

## Cómo funciona el scoring

### 1. Filtros duros — descarte inmediato

| Criterio | Regla |
|----------|-------|
| Planta baja | planta < 1 |
| A reformar | estado = A_REFORMAR |
| Sin ascensor alto | sin ascensor y planta > 3 |
| Precio | > 210.000€ |
| Distancia | > 30 km de Elche |

### 2. Scoring numérico (0–100 por dimensión)

| Dimensión | Peso | Lógica |
|-----------|------|--------|
| Precio | 25% | 100pts ≤120k€ · 70pts ≤180k€ · 10pts a 210k€ |
| Distancia | 20% | 100pts ≤5km · lineal a 0pts en 30km |
| Estado | 20% | Placeholder 50 → refinado por IA |
| Tamaño | 15% | m² + habitaciones combinados |
| Parking | 10% | 100 con garaje · 30 sin garaje → refinado por IA |
| Extras | 10% | Trastero +15 · ascensor +10 · año ±10/20 |

### 3. Análisis con Claude Opus

Para los top-50 candidatos por score numérico, Claude:
- Lee la descripción real del anuncio
- Evalúa el estado (instalaciones, certificado energético, reformas recientes...)
- Estima si la zona tiene aparcamiento fácil
- Detecta banderas rojas: ocupas, aluminosis, comunidad cara, ruido, precio fuera de mercado
- Aplica un ajuste de -20 a +15 puntos al score final

---

## Ajustar preferencias

Todo configurable en `.env` sin tocar código:

```bash
PRECIO_IDEAL=180000      # A partir de aquí el score de precio cae más rápido
PRECIO_CHOLLO=120000     # Por debajo de esto = 100 puntos en precio
RADIO_KM=30              # Radio de búsqueda en km

PESO_PRECIO=25           # Ajusta los pesos según tus prioridades
PESO_DISTANCIA=20        # (deben sumar 100)
PESO_ESTADO=20
...
```

---

## Outputs

Después de cada ejecución:
- **Terminal**: tabla con top-30 + detalle de top-10 con barras de score
- `pisos_candidatos.json` — último resultado (sobreescribe)
- `resultados/candidatos_YYYYMMDD_HHmm.json` — snapshot con timestamp
- `resultados/todos_YYYYMMDD_HHmm.json` — todos incluyendo descartados
- `historial_ids.json` — IDs ya vistos para deduplicación entre ejecuciones

---

## Automatización con cron

```bash
# Cada 6 horas
crontab -e
0 */6 * * * cd /ruta/quaesitor && java -jar build/libs/quaesitor-1.0.0.jar >> logs/quaesitor.log 2>&1
```

O simplemente ejecutar en modo daemon en un screen/tmux:

```bash
screen -dmS quaesitor java -jar build/libs/quaesitor-1.0.0.jar --daemon
```
