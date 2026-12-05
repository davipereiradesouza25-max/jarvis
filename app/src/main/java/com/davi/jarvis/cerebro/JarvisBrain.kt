
package com.davi.jarvis.cerebro

import java.util.Locale

class JarvisBrain {

    enum class TipoAcao {
        CONVERSAR,
        ABRIR_CHROME,
        ABRIR_LINK
    }

    data class Resultado(
        val tipo: TipoAcao,
        val conteudo: String
    )

    private fun normalizar(texto: String): String {
        return texto
            .trim()
            .lowercase(Locale("pt", "BR"))
            .replace(Regex("\\s+"), " ")
    }

    private fun removerPontuacaoFinal(texto: String): String {
        return texto.trim().trimEnd('.', ',', '!', '?', ';', ':')
    }

    fun interpretar(mensagem: String): Resultado {

        val texto = mensagem.trim()

        if (texto.isBlank()) {
            return Resultado(
                TipoAcao.CONVERSAR,
                ""
            )
        }

        val inferior = normalizar(texto)
        val limpo = removerPontuacaoFinal(inferior)

        // -----------------------------------------
        // 1. ABRIR NAVEGADOR
        // -----------------------------------------

        val comandosNavegador = setOf(
            "abrir chrome",
            "abra o chrome",
            "abre o chrome",
            "abrir o chrome",
            "abrir navegador",
            "abra o navegador",
            "abre o navegador",
            "abrir google chrome",
            "abra o google chrome",
            "abrir o navegador"
        )

        if (limpo in comandosNavegador) {
            return Resultado(
                TipoAcao.ABRIR_CHROME,
                ""
            )
        }
        
        // -----------------------------------------
        // 2. ABRIR LINK
        // -----------------------------------------

        val prefixosLink = listOf(
            "abra ",
            "abrir ",
            "abre ",
            "acessar ",
            "acesse ",
            "entre em "
        )

        val urlRegex = Regex(
            """https?://[^\s]+""",
            RegexOption.IGNORE_CASE
        )

        val urlEncontrada = urlRegex.find(texto)

        if (urlEncontrada != null) {
            val inicio = urlEncontrada.range.first
            val prefixo = normalizar(texto.substring(0, inicio))

            val temComandoDeAbertura = prefixosLink.any {
                prefixo == it.trim() ||
                prefixo.endsWith(it)
            }

            if (temComandoDeAbertura) {
                val url = urlEncontrada.value.trimEnd(
                    '.', ',', '!', '?', ')', ']'
                )

                return Resultado(
                    TipoAcao.ABRIR_LINK,
                    url
                )
            }
        }

        // -----------------------------------------
        // 3. CONVERSA NORMAL
        // -----------------------------------------

        /*
         * Todas as mensagens que não forem comandos
         * para abrir o navegador ou links seguem
         * para o cérebro principal da Molly.
         *
         * Não existe mais comando de pesquisa Google
         * neste arquivo.
         *
         * O Gemini continua responsável por responder
         * às perguntas através do MainActivity.
         */

        return Resultado(
            TipoAcao.CONVERSAR,
            texto
        )
    }
}
