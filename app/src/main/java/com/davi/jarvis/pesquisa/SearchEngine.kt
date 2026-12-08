
package com.davi.jarvis.pesquisa

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

private interface SearchProvider {
    val name: String

    fun search(query: String, limit: Int): List<SearchResult>
}

class SearchEngine {

    companion object {
        private const val CONNECT_TIMEOUT = 12000
        private const val READ_TIMEOUT = 15000
        private const val MAX_RESULTS_PER_SOURCE = 5
    }

    private val providers: List<SearchProvider> = listOf(
        WikipediaProvider(),
        OpenAlexProvider(),
        CrossrefProvider()
    )

    fun search(
        query: String,
        totalLimit: Int = 10
    ): SearchResponse {

        val cleanQuery = query.trim()

        if (cleanQuery.isBlank()) {
            return SearchResponse(
                success = false,
                query = cleanQuery,
                errors = listOf("A pergunta está vazia.")
            )
        }

        val allResults = mutableListOf<SearchResult>()
        val consulted = mutableListOf<String>()
        val errors = mutableListOf<String>()

        for (provider in providers) {
            try {
                val found = provider.search(
                    cleanQuery,
                    MAX_RESULTS_PER_SOURCE
                )

                consulted.add(provider.name)
                allResults.addAll(found)

            } catch (error: Exception) {
                errors.add(
                    "${provider.name}: " +
                        (error.message ?: error.javaClass.simpleName)
                )
            }
        }

        val uniqueResults = allResults
            .filter {
                it.title.isNotBlank() &&
                it.url.startsWith("https://")
            }
            .distinctBy { it.url.lowercase() }
            .take(totalLimit.coerceIn(1, 20))

        return SearchResponse(
            success = uniqueResults.isNotEmpty(),
            query = cleanQuery,
            results = uniqueResults,
            sourcesConsulted = consulted,
            errors = errors
        )
    }

    private fun requestJson(address: String): JSONObject {
        var connection: HttpURLConnection? = null

        try {
            connection = URL(address)
                .openConnection() as HttpURLConnection

            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT
            connection.useCaches = false
            connection.instanceFollowRedirects = true

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.setRequestProperty(
                "User-Agent",
                "MollySearch/1.0 (Android research assistant)"
            )

            val code = connection.responseCode

            if (code !in 200..299) {
                throw Exception("Resposta HTTP $code")
            }

            val body = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            return JSONObject(body)

        } catch (error: SocketTimeoutException) {
            throw Exception("A fonte demorou demais para responder.")

        } finally {
            connection?.disconnect()
        }
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }

    private inner class WikipediaProvider : SearchProvider {

        override val name = "Wikipedia"

        override fun search(
            query: String,
            limit: Int
        ): List<SearchResult> {

            val address =
                "https://pt.wikipedia.org/w/api.php" +
                "?action=query" +
                "&list=search" +
                "&srsearch=${encode(query)}" +
                "&srlimit=$limit" +
                "&format=json" +
                "&utf8=1"

            val json = requestJson(address)
            val items = json
                .optJSONObject("query")
                ?.optJSONArray("search")
                ?: return emptyList()

            val results = mutableListOf<SearchResult>()

            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue

                val title = item.optString("title")
                val pageId = item.optLong("pageid", -1)
                val snippet = cleanHtml(
                    item.optString("snippet")
                )

                if (title.isBlank() || pageId < 0) continue

                results.add(
                    SearchResult(
                        title = title,
                        url = "https://pt.wikipedia.org/?curid=$pageId",
                        snippet = snippet,
                        source = name
                    )
                )
            }

            return results
        }
    }

    private inner class OpenAlexProvider : SearchProvider {

        override val name = "OpenAlex"

        override fun search(
            query: String,
            limit: Int
        ): List<SearchResult> {

            val address =
                "https://api.openalex.org/works" +
                "?search=${encode(query)}" +
                "&per-page=$limit"

            val json = requestJson(address)
            val items = json.optJSONArray("results")
                ?: return emptyList()

            val results = mutableListOf<SearchResult>()

            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue

                val title = item.optString("title")
                val url = item
                    .optJSONObject("primary_location")
                    ?.optString("landing_page_url")
                    ?.takeIf { it.startsWith("https://") }
                    ?: item.optString("doi")
                        .takeIf { it.startsWith("https://") }
                    ?: item.optString("id")

                if (title.isBlank() || !url.startsWith("https://")) {
                    continue
                }

                val year = item.optInt("publication_year")
                    .takeIf { it > 0 }

                results.add(
                    SearchResult(
                        title = title,
                        url = url,
                        snippet = "Publicação acadêmica encontrada no OpenAlex.",
                        source = name,
                        year = year
                    )
                )
            }

            return results
        }
    }

    private inner class CrossrefProvider : SearchProvider {

        override val name = "Crossref"

        override fun search(
            query: String,
            limit: Int
        ): List<SearchResult> {

            val address =
                "https://api.crossref.org/works" +
                "?query.bibliographic=${encode(query)}" +
                "&rows=$limit"

            val json = requestJson(address)
            val items = json
                .optJSONObject("message")
                ?.optJSONArray("items")
                ?: return emptyList()

            val results = mutableListOf<SearchResult>()

            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue

                val title = item.optJSONArray("title")
                    ?.optString(0)
                    ?: ""

                val url = item.optString("URL")
                val abstract = cleanHtml(
                    item.optString("abstract")
                )

                if (title.isBlank() || !url.startsWith("https://")) {
                    continue
                }

                val year = item
                    .optJSONObject("published")
                    ?.optJSONArray("date-parts")
                    ?.optJSONArray(0)
                    ?.optInt(0)
                    ?.takeIf { it > 0 }

                results.add(
                    SearchResult(
                        title = title,
                        url = url,
                        snippet = abstract.ifBlank {
                            "Referência acadêmica encontrada no Crossref."
                        },
                        source = name,
                        year = year
                    )
                )
            }

            return results
        }
    }

    private fun cleanHtml(value: String): String {
        return value
            .replace(
                Regex("(?is)<script\\b.*?</script>"),
                ""
            )
            .replace(
                Regex("(?is)<style\\b.*?</style>"),
                ""
            )
            .replace(
                Regex("(?is)<[^>]+>"),
                " "
            )
            .replace(
                Regex("\\s+"),
                " "
            )
            .trim()
    }
}
