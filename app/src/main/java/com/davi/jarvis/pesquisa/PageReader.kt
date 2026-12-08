
package com.davi.jarvis.pesquisa

import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException

data class PageContent(
    val success: Boolean,
    val url: String,
    val title: String = "",
    val text: String = "",
    val error: String? = null
)

class PageReader {

    companion object {
        private const val CONNECT_TIMEOUT = 12000
        private const val READ_TIMEOUT = 20000
        private const val MAX_HTML_SIZE = 2_000_000
        private const val MAX_TEXT_SIZE = 15000
    }

    fun readPage(address: String): PageContent {

        val cleanUrl = address.trim()

        if (!isValidUrl(cleanUrl)) {
            return PageContent(
                success = false,
                url = cleanUrl,
                error = "Endereço inválido ou não permitido."
            )
        }

        var connection: HttpURLConnection? = null

        return try {
            connection = URL(cleanUrl)
                .openConnection() as HttpURLConnection

            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT
            connection.instanceFollowRedirects = true
            connection.useCaches = false

            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            )

            connection.setRequestProperty(
                "Accept",
                "text/html,application/xhtml+xml"
            )

            val responseCode = connection.responseCode

            if (responseCode !in 200..299) {
                return PageContent(
                    success = false,
                    url = cleanUrl,
                    error = "O site respondeu com HTTP $responseCode."
                )
            }

            val contentType = connection.contentType ?: ""

            if (!contentType.contains("text/html", true) &&
                !contentType.contains("application/xhtml+xml", true)
            ) {
                return PageContent(
                    success = false,
                    url = cleanUrl,
                    error = "O endereço não retornou uma página HTML."
                )
            }

            val length = connection.contentLengthLong

            if (length > MAX_HTML_SIZE) {
                return PageContent(
                    success = false,
                    url = cleanUrl,
                    error = "A página é grande demais para leitura."
                )
            }

            val html = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { reader ->
                    val output = StringBuilder()
                    val buffer = CharArray(8192)
                    var total = 0
                    var count: Int

                    while (reader.read(buffer).also {
                            count = it
                        } != -1
                    ) {
                        total += count

                        if (total > MAX_HTML_SIZE) {
                            throw Exception(
                                "A página ultrapassou o limite de tamanho."
                            )
                        }

                        output.append(buffer, 0, count)
                    }

                    output.toString()
                }

            val title = extractTitle(html)
            val text = extractText(html)

            if (text.isBlank()) {
                return PageContent(
                    success = false,
                    url = cleanUrl,
                    title = title,
                    error = "Não foi possível extrair texto da página."
                )
            }

            PageContent(
                success = true,
                url = cleanUrl,
                title = title,
                text = text.take(MAX_TEXT_SIZE)
            )

        } catch (error: SocketTimeoutException) {
            PageContent(
                success = false,
                url = cleanUrl,
                error = "O site demorou demais para responder."
            )

        } catch (error: Exception) {
            PageContent(
                success = false,
                url = cleanUrl,
                error = error.message ?: "Erro ao ler a página."
            )

        } finally {
            connection?.disconnect()
        }
    }

    private fun isValidUrl(address: String): Boolean {
        return try {
            val url = URL(address)

            url.protocol == "https" &&
                !url.host.isNullOrBlank() &&
                url.userInfo == null
        } catch (error: Exception) {
            false
        }
    }

    private fun extractTitle(html: String): String {
        val match = Regex(
            "(?is)<title[^>]*>(.*?)</title>"
        ).find(html)

        return cleanText(match?.groupValues?.get(1) ?: "")
    }

    private fun extractText(html: String): String {

        var content = html

        content = content.replace(
            Regex("(?is)<(script|style|noscript|svg|nav|footer|header)[^>]*>.*?</\\1>"),
            " "
        )

        content = content.replace(
            Regex("(?is)<!--.*?-->"),
            " "
        )

        content = content.replace(
            Regex("(?i)<br\\s*/?>"),
            "\n"
        )

        content = content.replace(
            Regex("(?i)</(p|div|article|section|h[1-6]|li)>"),
            "\n"
        )

        content = content.replace(
            Regex("(?is)<[^>]+>"),
            " "
        )

        return cleanText(content)
    }

    private fun cleanText(value: String): String {

        return value
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("&#(\\d+);")) { match ->
                match.groupValues[1].toIntOrNull()
                    ?.toChar()
                    ?.toString() ?: ""
            }
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
