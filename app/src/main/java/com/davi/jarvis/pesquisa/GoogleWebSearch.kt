package com.davi.jarvis.pesquisa

import android.net.Uri
import android.os.Build
import android.text.Html
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

data class GoogleSearchResult(
    val title: String,
    val url: String,
    val snippet: String = ""
)

data class GoogleSearchResponse(
    val success: Boolean,
    val query: String,
    val results: List<GoogleSearchResult> = emptyList(),
    val error: String? = null,
    val errorCode: String? = null
) {
    fun paraContextoDaMolly(): String {
        if (!success) {
            return buildString {
                appendLine("A pesquisa não foi concluída.")
                appendLine("Motivo: ${error ?: "Erro desconhecido."}")
                if (!errorCode.isNullOrBlank()) {
                    appendLine("Código: $errorCode")
                }
            }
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
            return falha(
                query,
                "A pergunta está vazia.",
                "SEARCH_EMPTY_QUERY"
            )
        }

        if (!verificarIntervalo()) {
            return falha(
                query,
                "Aguarde alguns segundos antes de pesquisar novamente.",
                "SEARCH_RATE_LIMIT"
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
                    "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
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
                return falha(
                    query,
                    when (code) {
                        403 -> "O Google recusou a solicitação."
                        429 -> "O Google limitou temporariamente as consultas."
                        503 -> "O Google está temporariamente indisponível."
                        else -> "O Google retornou o erro HTTP $code."
                    },
                    when (code) {
                        403 -> "SEARCH_BLOCKED"
                        429 -> "SEARCH_RATE_LIMIT"
                        503 -> "SEARCH_SERVICE_UNAVAILABLE"
                        else -> "SEARCH_HTTP_ERROR"
                    }
                )
            }

            val html = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            if (html.isBlank()) {
                return falha(
                    query,
                    "O Google retornou uma página vazia.",
                    "SEARCH_EMPTY_PAGE"
                )
            }

            if (paginaBloqueada(html)) {
                return falha(
                    query,
                    "O Google apresentou uma verificação ou bloqueou esta consulta. " +
                        "Não tentaremos contornar essa proteção.",
                    "SEARCH_BLOCKED"
                )
            }

            if (paginaPareceInesperada(html)) {
                return falha(
                    query,
                    "A página recebida não corresponde ao formato esperado. " +
                        "O Google pode ter alterado a estrutura da página.",
                    "SEARCH_STRUCTURE_CHANGED"
                )
            }

            val results = extrairResultados(html, limit)

            if (results.isEmpty()) {
                return falha(
                    query,
                    "A página foi recebida, mas não foi possível identificar resultados. " +
                        "A estrutura pode ter mudado ou o Google pode ter apresentado " +
                        "um formato de conteúdo diferente.",
                    "SEARCH_STRUCTURE_CHANGED"
                )
            }

            GoogleSearchResponse(
                success = true,
                query = query,
                results = results
            )

        } catch (e: SocketTimeoutException) {
            falha(
                query,
                "A pesquisa demorou demais para responder.",
                "SEARCH_TIMEOUT"
            )

        } catch (e: UnknownHostException) {
            falha(
                query,
                "Não foi possível conectar à internet.",
                "SEARCH_CONNECTION_ERROR"
            )

        } catch (e: Exception) {
            falha(
                query,
                "Erro de pesquisa: ${e.message ?: e.javaClass.simpleName}",
                "SEARCH_UNKNOWN_ERROR"
            )

        } finally {
            connection?.disconnect()
        }
    }

    private fun falha(
        query: String,
        mensagem: String,
        codigo: String
    ): GoogleSearchResponse {
        return GoogleSearchResponse(
            success = false,
            query = query,
            error = mensagem,
            errorCode = codigo
        )
    }
        private fun verificarIntervalo(): Boolean {
        synchronized(rateLock) {
            val now = System.currentTimeMillis()

            if (now - lastRequestTime < MIN_INTERVAL_MS) {
                return false
            }

            lastRequestTime = now
            return true
        }
    }

    /*
     * Verifica se o HTML recebido parece ser uma página
     * de pesquisa ou uma página inesperada.
     *
     * Isso não confirma que o Google atualizou o site.
     * Apenas identifica quando o formato recebido não
     * corresponde aos sinais que esperamos encontrar.
     */
    private fun paginaPareceInesperada(html: String): Boolean {
        val text = html.lowercase()

        val temEstruturaHtml =
            text.contains("<html") ||
            text.contains("<!doctype html")

        if (!temEstruturaHtml) {
            return true
        }

        val temSinalDePesquisa =
            text.contains("<a") ||
            text.contains("<h3") ||
            text.contains("search") ||
            text.contains("pesquisa") ||
            text.contains("google")

        return !temSinalDePesquisa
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
                ?.groupValues
                ?.get(1)
                ?: continue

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

            host = Uri.parse(destination).host?.lowercase()
                ?: return null
        }

        if (
            !destination.startsWith("https://") &&
            !destination.startsWith("http://")
        ) {
            return null
        }

        if (
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.com.br" ||
            host.endsWith(".google.com.br") ||
            host == "webcache.googleusercontent.com"
        ) {
            return null
        }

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
            .replace(
                Regex("""(?is)<script\b.*?</script>"""),
                ""
            )
            .replace(
                Regex("""(?is)<style\b.*?</style>"""),
                ""
            )

        return decodeHtml(withoutScripts)
            .replace(Regex("""(?is)<[^>]+>"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun decodeHtml(value: String): String {
        return if (Build.VERSION.SDK_INT >= 24) {
            Html.fromHtml(
                value,
                Html.FROM_HTML_MODE_LEGACY
            ).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(value).toString()
        }
    }
}
