
package com.davi.jarvis.pesquisa

/**
 * Organiza o conteúdo encontrado durante as pesquisas.
 *
 * Esta primeira versão faz uma extração simples:
 * remove espaços repetidos, divide o texto em trechos
 * e seleciona os trechos relacionados à pergunta.
 */
class ContentExtractor {

    /**
     * Limite de caracteres do conteúdo organizado.
     */
    private val maxCharacters = 12000

    /**
     * Extrai os trechos mais relevantes de um texto.
     */
    fun extract(text: String, question: String): String {
        if (text.isBlank()) {
            return "Nenhum conteúdo disponível para analisar."
        }

        val cleanText = clean(text)

        if (cleanText.isBlank()) {
            return "Não foi possível extrair texto útil."
        }

        val keywords = getKeywords(question)

        if (keywords.isEmpty()) {
            return cleanText.take(maxCharacters)
        }

        val paragraphs = cleanText
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.length >= 30 }

        val selected = paragraphs
            .map { paragraph ->
                val score = keywords.count { keyword ->
                    paragraph.contains(keyword, ignoreCase = true)
                }

                paragraph to score
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }

        if (selected.isEmpty()) {
            return cleanText.take(maxCharacters)
        }

        val result = StringBuilder()

        for (paragraph in selected) {
            if (result.length + paragraph.length > maxCharacters) {
                break
            }

            result.appendLine(paragraph)
            result.appendLine()
        }

        return result.toString().trim()
    }

    /**
     * Remove espaços e quebras de linha desnecessários.
     */
    private fun clean(text: String): String {
        return text
            .replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Separa a pergunta em palavras importantes.
     */
    private fun getKeywords(question: String): List<String> {
        val ignoredWords = setOf(
            "a", "o", "as", "os",
            "um", "uma", "uns", "umas",
            "de", "do", "da", "dos", "das",
            "em", "no", "na", "nos", "nas",
            "por", "para", "com", "sem",
            "que", "qual", "quais",
            "como", "quando", "onde",
            "é", "ser", "foi", "são",
            "me", "minha", "meu",
            "sobre", "mais", "menos"
        )

        return question
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in ignoredWords }
            .distinct()
    }
}
