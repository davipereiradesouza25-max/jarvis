
package com.davi.jarvis.pesquisa

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String,
    val year: Int? = null
)

data class SearchResponse(
    val success: Boolean,
    val query: String,
    val results: List<SearchResult> = emptyList(),
    val sourcesConsulted: List<String> = emptyList(),
    val errors: List<String> = emptyList()
) {
    fun toMollyContext(): String {
        if (results.isEmpty()) {
            return buildString {
                appendLine("A pesquisa não encontrou resultados.")
                if (errors.isNotEmpty()) {
                    appendLine("Problemas encontrados:")
                    errors.forEach { appendLine("- $it") }
                }
            }
        }

        return buildString {
            appendLine("RESULTADOS DA MOLLY SEARCH")
            appendLine("Pergunta: $query")
            appendLine("Fontes consultadas: ${sourcesConsulted.joinToString()}")
            appendLine()

            results.forEachIndexed { index, result ->
                appendLine("${index + 1}. ${result.title}")
                appendLine("Fonte: ${result.source}")

                if (result.year != null) {
                    appendLine("Ano: ${result.year}")
                }

                if (result.snippet.isNotBlank()) {
                    appendLine("Resumo: ${result.snippet}")
                }

                appendLine("Link: ${result.url}")
                appendLine()
            }

            if (errors.isNotEmpty()) {
                appendLine("Algumas fontes não responderam:")
                errors.forEach { appendLine("- $it") }
            }
        }
    }
}
