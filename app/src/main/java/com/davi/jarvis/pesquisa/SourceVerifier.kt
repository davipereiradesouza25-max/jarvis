
package com.davi.jarvis.pesquisa

/**
 * Analisa a qualidade básica das fontes de uma pesquisa.
 *
 * Importante: este módulo não prova que uma informação
 * é verdadeira. Ele verifica consistência e repetição
 * entre os resultados encontrados.
 */
class SourceVerifier {

    data class VerificationReport(
        val totalSources: Int,
        val validLinks: Int,
        val invalidLinks: Int,
        val repeatedLinks: Int,
        val sourceCounts: Map<String, Int>,
        val warnings: List<String>
    ) {
        fun toText(): String {
            return buildString {
                appendLine("RELATÓRIO DE VERIFICAÇÃO")
                appendLine("Fontes analisadas: $totalSources")
                appendLine("Links válidos: $validLinks")
                appendLine("Links inválidos: $invalidLinks")
                appendLine("Links repetidos: $repeatedLinks")

                appendLine()
                appendLine("FONTES POR ORIGEM")

                sourceCounts.forEach { (source, count) ->
                    appendLine("- $source: $count resultado(s)")
                }

                if (warnings.isNotEmpty()) {
                    appendLine()
                    appendLine("AVISOS")

                    warnings.forEach {
                        appendLine("- $it")
                    }
                }

                appendLine()
                appendLine(
                    "Este relatório não confirma a veracidade " +
                    "das informações. É necessário conferir " +
                    "o conteúdo original das fontes."
                )
            }
        }
    }

    /**
     * Verifica os resultados de uma pesquisa.
     */
    fun verify(results: List<SearchResult>): VerificationReport {
        val warnings = mutableListOf<String>()

        val validResults = results.filter {
            isValidHttpsUrl(it.url)
        }

        val invalidResults = results.filter {
            !isValidHttpsUrl(it.url)
        }

        val normalizedLinks = validResults.map {
            normalizeUrl(it.url)
        }

        val repeatedLinks =
            normalizedLinks.size - normalizedLinks.distinct().size

        if (results.isEmpty()) {
            warnings.add("Nenhum resultado foi recebido.")
        }

        if (invalidResults.isNotEmpty()) {
            warnings.add(
                "${invalidResults.size} resultado(s) possuem links inválidos."
            )
        }

        if (repeatedLinks > 0) {
            warnings.add(
                "Foram encontrados $repeatedLinks link(s) repetidos."
            )
        }

        val sourceCounts = results
            .groupingBy { it.source.ifBlank { "Origem desconhecida" } }
            .eachCount()

        if (sourceCounts.size < 2 && results.isNotEmpty()) {
            warnings.add(
                "Os resultados vieram de poucas origens. " +
                "Procure outras fontes para comparar."
            )
        }

        return VerificationReport(
            totalSources = results.size,
            validLinks = validResults.size,
            invalidLinks = invalidResults.size,
            repeatedLinks = repeatedLinks,
            sourceCounts = sourceCounts,
            warnings = warnings
        )
    }

    /**
     * Aceita somente links HTTPS bem formados.
     */
    private fun isValidHttpsUrl(address: String): Boolean {
        return try {
            val uri = java.net.URI(address)

            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo == null
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Padroniza links para facilitar a comparação.
     */
    private fun normalizeUrl(address: String): String {
        return try {
            val uri = java.net.URI(address).normalize()

            val host = uri.host
                ?.lowercase()
                ?: return address

            val path = uri.path
                ?.trimEnd('/')
                .orEmpty()

            "$host$path"
        } catch (_: Exception) {
            address.trim()
        }
    }
}
