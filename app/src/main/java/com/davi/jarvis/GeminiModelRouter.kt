
package com.davi.jarvis

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GeminiModelDiscovery(
    val models: List<String>,
    val error: String? = null
)

class GeminiModelRouter {

    companion object {
        private const val CACHE_TIME_MS = 10 * 60 * 1000L
        private const val MAX_PAGES = 5
    }

    private val cacheLock = Any()
    private var cachedModels: List<String> = emptyList()
    private var cachedAt = 0L
    private var cachedKeyFingerprint = 0

    @Volatile
    private var lastSuccessfulModel: String? = null

    fun discover(apiKey: String): GeminiModelDiscovery {
        if (apiKey.isBlank()) {
            return GeminiModelDiscovery(
                emptyList(),
                "Chave do Gemini não configurada."
            )
        }

        val fingerprint = apiKey.hashCode()
        val now = System.currentTimeMillis()

        synchronized(cacheLock) {
            if (
                cachedModels.isNotEmpty() &&
                cachedKeyFingerprint == fingerprint &&
                now - cachedAt < CACHE_TIME_MS
            ) {
                return GeminiModelDiscovery(ordenarModelos(cachedModels))
            }
        }

        val encontrados = linkedSetOf<String>()
        var pageToken: String? = null
        var page = 0

        try {
            while (page < MAX_PAGES) {
                val address =
                    "https://generativelanguage.googleapis.com/v1beta/models" +
                    (pageToken?.let {
                        "?pageToken=" + URLEncoder.encode(it, "UTF-8")
                    } ?: "")

                var connection: HttpURLConnection? = null

                try {
                    connection = URL(address)
                        .openConnection() as HttpURLConnection

                    connection.requestMethod = "GET"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 15000
                    connection.setRequestProperty("x-goog-api-key", apiKey)
                    connection.setRequestProperty("Accept", "application/json")

                    val code = connection.responseCode
                    val stream = if (code in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                    val response = stream
                        ?.bufferedReader()
                        ?.use { it.readText() } ?: ""

                    if (code !in 200..299) {
                        return GeminiModelDiscovery(
                            emptyList(),
                            "Consulta de modelos Gemini HTTP $code: ${mensagemErro(response)}"
                        )
                    }

                    val json = JSONObject(response)
                    val models = json.optJSONArray("models")

                    if (models != null) {
                        for (i in 0 until models.length()) {
                            val item = models.optJSONObject(i) ?: continue
                            val modelName = item.optString("name")
                                .substringAfterLast("/")

                            val methods = item.optJSONArray(
                                "supportedGenerationMethods"
                            )

                            val supportsGeneration = methods?.let { array ->
                                (0 until array.length()).any { index ->
                                    array.optString(index) == "generateContent"
                                }
                            } ?: false

                            if (!supportsGeneration) continue
                            if (!modelName.startsWith("gemini-", ignoreCase = true)) continue

                            val id = modelName.lowercase()
                            val excluded = listOf(
                                "embedding",
                                "aqa",
                                "tts",
                                "audio",
                                "live",
                                "robotics",
                                "computer-use",
                                "image"
                            )

                            if (excluded.any { id.contains(it) }) continue
                            encontrados.add(modelName)
                        }
                    }

                    pageToken = json.optString("nextPageToken", "")
                        .takeIf { it.isNotBlank() }
                } finally {
                    connection?.disconnect()
                }

                page++
                if (pageToken == null) break
            }

            val ordered = ordenarModelos(encontrados.toList())
            if (ordered.isEmpty()) {
                return GeminiModelDiscovery(
                    emptyList(),
                    "A API não encontrou modelos Gemini compatíveis com geração de texto."
                )
            }

            synchronized(cacheLock) {
                cachedModels = ordered
                cachedAt = System.currentTimeMillis()
                cachedKeyFingerprint = fingerprint
            }

            return GeminiModelDiscovery(ordered)
        } catch (e: Exception) {
            return GeminiModelDiscovery(
                emptyList(),
                "Não consegui consultar os modelos Gemini: " +
                    (e.message ?: e.javaClass.simpleName)
            )
        }
    }

    private fun ordenarModelos(models: List<String>): List<String> {
        val ordered = models
            .distinct()
            .sortedWith(
                compareByDescending<String> { pontuacao(it) }
                    .thenBy { it }
            )

        val preferred = lastSuccessfulModel
        return if (preferred != null && ordered.contains(preferred)) {
            listOf(preferred) + ordered.filter { it != preferred }
        } else {
            ordered
        }
    }

    private fun pontuacao(model: String): Int {
        val id = model.lowercase()
        var score = when {
            id.contains("flash") -> 100
            id.contains("pro") -> 70
            else -> 30
        }

        val experimental =
            id.contains("preview") || id.contains("experimental")

        if (!experimental) score += 25 else score -= 15
        if (id.contains("lite")) score -= 5
        return score
    }

    fun rememberSuccessfulModel(model: String) {
        lastSuccessfulModel = model
    }

    fun buildStreamingUrl(model: String): String {
        val safeModel = model.removePrefix("models/")

        require(safeModel.matches(Regex("[A-Za-z0-9._-]+"))) {
            "Nome de modelo Gemini inválido."
        }

        return "https://generativelanguage.googleapis.com/" +
            "v1beta/models/$safeModel:streamGenerateContent?alt=sse"
    }

    private fun mensagemErro(body: String): String {
        return try {
            JSONObject(body)
                .optJSONObject("error")
                ?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: body.take(250)
        } catch (_: Exception) {
            body.take(250)
        }
    }
}
