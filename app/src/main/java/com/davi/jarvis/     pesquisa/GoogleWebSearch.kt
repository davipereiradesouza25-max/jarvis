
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

        val permitida = verificarIntervalo()

        if (!permitida) {
            return GoogleSearchResponse(
                success = false,
                query = query,
                error = "Aguarde alguns segundos antes de pesquisar novamente."
            )
        }

        var connection: HttpURLConnection? = null

        return try {
            val limite = quantidade.coerceIn(1, 10)

            val encodedQuery = URLEncoder.encode(
                query,
                "UTF-8"
            )

            val address =
                "https://www.google.com/search?q=$encodedQuery" +
                "&num=$limite&hl=pt-BR"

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

            val results = extrairResultados(
                html,
                limite
            )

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
            val agora = System.currentTimeMillis()

            if (agora - lastRequestTime < MIN_INTERVAL_MS) {
                return false
            }

            lastRequestTime = agora
            return true
        }
    }

    private fun extrairResultados(
        html: String,
        limite: Int
    ): List<GoogleSearchResult> {

        val snippets = snippetRegex.findAll(html)
            .map { limparHtml(it.groupValues[1]) }
            .toList()

        val encontrados = mutableListOf<GoogleSearchResult>()
        val linksUsados = mutableSetOf<String>()

        for (match in anchorRegex.findAll(html)) {
            val href = match.groupValues[2]
            val conteudo = match.groupValues[3]

            val tituloHtml = headingRegex
                .find(conteudo)
                ?.groupValues
                ?.get(1)
                ?: continue

            val titulo = limparHtml(tituloHtml)

            if (titulo.length < 3) continue

            val link = normalizarLink(href)
                ?: continue

            if (!linksUsados.add(link)) continue

            val resumo = snippets.getOrNull(encontrados.size)
                ?: ""

            encontrados.add(
                GoogleSearchResult(
                    title = titulo,
                    url = link,
                    snippet = resumo
                )
            )

            if (encontrados.size >= limite) break
        }

        return encontrados
    }

    private fun normalizarLink(
        endereco: String
    ): String? {

        val limpo = decodeHtml(endereco.trim())

        val uri = try {
            if (limpo.startsWith("/")) {
                Uri.parse("https://www.google.com$limpo")
            } else {
                Uri.parse(limpo)
            }
        } catch (_: Exception) {
            return null
        }

        var destino = uri.toString()
        var host = uri.host?.lowercase() ?: return null

        val dominioGoogle =
            host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.com.br" ||
            host.endsWith(".google.com.br")

        if (dominioGoogle) {
            val redirecionado =
                uri.getQueryParameter("q")
                    ?: uri.getQueryParameter("url")
                    ?: return null

            destino = redirecionado

            val destinoUri = Uri.parse(destino)
            host = destinoUri.host?.lowercase() ?: return null
        }

        if (!destino.startsWith("https://") &&
            !destino.startsWith("http://")) {
            return null
        }

        if (host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.com.br" ||
            host.endsWith(".google.com.br") ||
            host == "webcache.googleusercontent.com") {
            return null
        }

        return destino
    }

    private fun paginaBloqueada(html: String): Boolean {
        val texto = html.lowercase()

        return texto.contains("unusual traffic") ||
            texto.contains("automated queries") ||
            texto.contains("g-recaptcha") ||
            texto.contains("/sorry/") ||
            texto.contains("consent.google.com")
    }

    private fun limparHtml(valor: String): String {
        val semScripts = valor
            .replace(
                Regex("""(?is)<script\b.*?</script>"""),
                ""
            )
            .replace(
                Regex("""(?is)<style\b.*?</style>"""),
                ""
            )

        return decodeHtml(semScripts)
            .replace(Regex("""(?is)<[^>]+>"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun decodeHtml(valor: String): String {
        return if (Build.VERSION.SDK_INT >= 24) {
            Html.fromHtml(
                valor,
                Html.FROM_HTML_MODE_LEGACY
            ).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(valor).toString()
        }
    }
}
