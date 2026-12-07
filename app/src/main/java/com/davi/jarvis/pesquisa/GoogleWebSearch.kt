package com.davi.jarvis.pesquisa

import android.net.Uri
import android.os.Build
import android.text.Html
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GoogleSearchResult(
    val title: String,
    val url: String,
    val snippet: String = ""
)

data class GoogleSearchResponse(
    val success: Boolean,
    val query: String,
    val results: List<GoogleSearchResult> = emptyList(),
    val error: String? = null
) {
    fun paraContextoDaMolly(): String {
        if (!success) {
            return "A pesquisa não foi concluída: ${error ?: "erro desconhecido"}"
        }

        if (results.isEmpty()) {
            return "A pesquisa não encontrou resultados."
        }

        return buildString {
            appendLine("RESULTADOS DA PESQUISA:")
            appendLine("Pergunta: $query")
            appendLine()

            results.forEachIndexed { index, item ->
                appendLine("${index + 1}. ${item.title}")
                if (item.snippet.isNotBlank()) {
                    appendLine("Resumo: ${item.snippet}")
                }
                appendLine("Link: ${item.url}")
                appendLine()
            }
        }
    }
}

class GoogleWebSearch {

    companion object {
        private const val MIN_INTERVAL_MS = 5000L
        private val rateLock = Any()
        private var lastRequestTime = 0L
    }

    private val anchorRegex = Regex(
        """(?is)<a\b[^>]*href\s*=\s*(['"])(.*?)\1[^>]*>(.*?)</a>"""
    )

    private val headingRegex = Regex(
        """(?is)<h3\b[^>]*>(.*?)</h3>"""
    )

    private val snippetRegex = Regex(
        """(?is)<div\b[^>]*class\s*=\s*['"][^'"]*VwiC3b[^'"]*['"][^>]*>(.*?)</div>"""
    )

    fun pesquisar(
        pergunta: String,
        quantidade: Int = 5
    ): GoogleSearchResponse {
        val query = pergunta.trim()

        if (query.isBlank()) {
            return GoogleSearchResponse(
                success = false,
                query = query,
                error = "A pergunta está vazia."
            )
        }

        if (!verificarIntervalo()) {
            return GoogleSearchResponse(
                success = false,
                query = query,
                error = "Aguarde alguns segundos antes de pesquisar novamente."
            )
        }

        var connection: HttpURLConnection? = null

        return try {
            val limit = quantidade.coerceIn(1, 10)
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val address =
                "https://www.google.com/search?q=$encodedQuery" +
                "&num=$limit&hl=pt-BR"

            connection = URL(address)
                .openConnection() as HttpURLConnection

            connection.apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 15000
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty(
                    "User-Agent",
                    "MollyAndroid/1.0 (Android; automatic search)"
                )
                setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml"
                )
                setRequestProperty(
                    "Accept-Language",
                    "pt-BR,pt;q=0.9"
                )
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                return GoogleSearchResponse(
                    success = false,
                    query = query,
                    error = when (code) {
                        429 -> "O Google limitou temporariamente as consultas."
                        503 -> "O Google está temporariamente indisponível."
                        else -> "O Google retornou o erro HTTP $code."
                    }
                )
            }

            val html = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            if (paginaBloqueada(html)) {
                return GoogleSearchResponse(
                    success = false,
                    query = query,
                    error = "O Google apresentou uma verificação ou bloqueou esta consulta. Não tentaremos contornar essa proteção."
                )
            }

            val results = extrairResultados(html, limit)
            if (results.isEmpty()) {
                return GoogleSearchResponse(
                    success = false,
                    query = query,
                    error = "Não consegui identificar os resultados. O Google pode ter alterado a estrutura da página."
                )
            }

            GoogleSearchResponse(
                success = true,
                query = query,
                results = results
            )
        } catch (e: Exception) {
            GoogleSearchResponse(
                success = false,
                query = query,
                error = "Erro de pesquisa: ${e.message ?: e.javaClass.simpleName}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun verificarIntervalo(): Boolean {
        synchronized(rateLock) {
            val now = System.currentTimeMillis()
            if (now - lastRequestTime < MIN_INTERVAL_MS) return false
            lastRequestTime = now
            return true
        }
    }

    private fun extrairResultados(
        html: String,
        limit: Int
    ): List<GoogleSearchResult> {
        val snippets = snippetRegex.findAll(html)
            .map { limparHtml(it.groupValues[1]) }
            .toList()

        val found = mutableListOf<GoogleSearchResult>()
        val usedLinks = mutableSetOf<String>()

        for (match in anchorRegex.findAll(html)) {
            val href = match.groupValues[2]
            val content = match.groupValues[3]
            val titleHtml = headingRegex.find(content)
                ?.groupValues?.get(1) ?: continue
            val title = limparHtml(titleHtml)
            if (title.length < 3) continue

            val link = normalizarLink(href) ?: continue
            if (!usedLinks.add(link)) continue

            val snippet = snippets.getOrNull(found.size) ?: ""
            found.add(
                GoogleSearchResult(
                    title = title,
                    url = link,
                    snippet = snippet
                )
            )

            if (found.size >= limit) break
        }

        return found
    }

    private fun normalizarLink(endereco: String): String? {
        val clean = decodeHtml(endereco.trim())
        val uri = try {
            if (clean.startsWith("/")) {
                Uri.parse("https://www.google.com$clean")
            } else {
                Uri.parse(clean)
            }
        } catch (_: Exception) {
            return null
        }

        var destination = uri.toString()
        var host = uri.host?.lowercase() ?: return null

        val isGoogleDomain =
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.com.br" ||
            host.endsWith(".google.com.br")

        if (isGoogleDomain) {
            destination = uri.getQueryParameter("q")
                ?: uri.getQueryParameter("url")
                ?: return null
            host = Uri.parse(destination).host?.lowercase() ?: return null
        }

        if (!destination.startsWith("https://") &&
            !destination.startsWith("http://")) return null

        if (
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.com.br" ||
            host.endsWith(".google.com.br") ||
            host == "webcache.googleusercontent.com"
        ) return null

        return destination
    }

    private fun paginaBloqueada(html: String): Boolean {
        val text = html.lowercase()
        return text.contains("unusual traffic") ||
            text.contains("automated queries") ||
            text.contains("g-recaptcha") ||
            text.contains("/sorry/") ||
            text.contains("consent.google.com")
    }

    private fun limparHtml(value: String): String {
        val withoutScripts = value
            .replace(Regex("""(?is)<script\b.*?</script>"""), "")
            .replace(Regex("""(?is)<style\b.*?</style>"""), "")

        return decodeHtml(withoutScripts)
            .replace(Regex("""(?is)<[^>]+>"""), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeHtml(value: String): String {
        return if (Build.VERSION.SDK_INT >= 24) {
            Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(value).toString()
        }
    }
}
