package com.davi.jarvis.pesquisa

/**
 * Coordena uma pesquisa mais profunda.
 *
 * Usa o SearchEngine para encontrar resultados
 * e o PageReader para tentar ler algumas páginas.
 *
 * Este módulo é síncrono: deve ser chamado em uma
 * thread de segundo plano, nunca diretamente na
 * thread principal da interface.
 */
class DeepSearch(
    private val searchEngine: SearchEngine = SearchEngine(),
    private val pageReader: PageReader = PageReader(),
    private val contentExtractor: ContentExtractor = ContentExtractor()
) {

    /**
     * Quantidade máxima de páginas que serão abertas.
     */
    private val maxPagesToRead = 4

    /**
     * Executa a pesquisa profunda.
     */
    fun investigate(question: String): String {
        val query = question.trim()

        if (query.isEmpty()) {
            return "Digite uma pergunta para iniciar a pesquisa."
        }

        val response = searchEngine.search(
            query = query,
            totalLimit = 12
        )

        return investigate(query, response)
    }

    /**
     * Continua a pesquisa profunda a partir de resultados já encontrados.
     * Isso evita repetir chamadas às fontes quando o MainActivity já
     * executou a pesquisa inicial.
     */
    fun investigate(question: String, response: SearchResponse): String {
        val query = question.trim()

        if (query.isEmpty()) {
            return "Digite uma pergunta para iniciar a pesquisa."
        }

        if (!response.success || response.results.isEmpty()) {
            return buildString {
                appendLine("Não encontrei resultados suficientes.")
                appendLine("Pergunta: $query")

                if (response.errors.isNotEmpty()) {
                    appendLine()
                    appendLine("Problemas encontrados:")
                    response.errors.forEach {
                        appendLine("- $it")
                    }
                }
            }
        }

        val report = StringBuilder()

        report.appendLine("PESQUISA PROFUNDA")
        report.appendLine("Pergunta: $query")
        report.appendLine()

        report.appendLine("FONTES CONSULTADAS")
        response.sourcesConsulted.forEach {
            report.appendLine("- $it")
        }

        report.appendLine()
        report.appendLine("RESULTADOS ENCONTRADOS")

        response.results.forEachIndexed { index, result ->
            report.appendLine()
            report.appendLine("${index + 1}. ${result.title}")
            report.appendLine("Fonte: ${result.source}")
            report.appendLine("Link: ${result.url}")
            report.appendLine("Resumo: ${result.snippet}")
        }

        report.appendLine()
        report.appendLine("CONTEÚDO DAS PÁGINAS")

        var pagesRead = 0

        for (result in response.results) {
            if (pagesRead >= maxPagesToRead) {
                break
            }

            // Por segurança, só tentamos abrir links HTTPS.
            if (!result.url.startsWith("https://", ignoreCase = true)) {
                continue
            }

            val page = pageReader.readPage(result.url)

            if (page.success && page.text.isNotBlank()) {
                pagesRead++

                report.appendLine()
                report.appendLine("PÁGINA: ${page.title.ifBlank { result.title }}")
                report.appendLine("Endereço: ${page.url}")
                report.appendLine("Trechos selecionados para a pergunta:")
                report.appendLine(
                    contentExtractor.extract(page.text, query).take(3500)
                )
            }
        }

        if (pagesRead == 0) {
            report.appendLine()
            report.appendLine(
                "Não foi possível extrair o conteúdo completo das páginas. " +
                "Os resultados e seus resumos continuam disponíveis acima."
            )
        }

        report.appendLine()
        report.appendLine("TOTAL DE PÁGINAS LIDAS: $pagesRead")

        return report.toString()
    }
}
