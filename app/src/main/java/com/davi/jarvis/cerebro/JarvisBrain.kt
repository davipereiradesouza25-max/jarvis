
package com.davi.jarvis.cerebro

import java.util.Locale

class JarvisBrain {

    enum class TipoAcao {
        CONVERSAR,
        PESQUISAR_GOOGLE,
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
        // 3. PESQUISA EXPLÍCITA
        // -----------------------------------------

        val comandosPesquisa = listOf(
            "pesquise no google",
            "pesquisar no google",
            "procure no google",
            "procurar no google",
            "busque no google",
            "buscar no google",
            "pesquise na internet",
            "pesquisar na internet",
            "procure na internet",
            "procurar na internet",
            "busque na internet",
            "buscar na internet",
            "pesquise sobre",
            "pesquisar sobre",
            "procure sobre",
            "pesquisa sobre",
            "busque sobre",
            "faça uma pesquisa sobre",
            "faca uma pesquisa sobre",
            "encontre informações sobre",
            "encontre informacoes sobre"
        )

        val comandoEncontrado = comandosPesquisa
            .sortedByDescending { it.length }
            .firstOrNull { comando ->
                inferior == comando ||
                inferior.startsWith("$comando ") ||
                inferior.startsWith("$comando:")
            }

        if (comandoEncontrado != null) {

            val consulta = texto
                .drop(comandoEncontrado.length)
                .trim()
                .trimStart(':', '-', ' ')

            if (consulta.isNotBlank()) {
                return Resultado(
                    TipoAcao.PESQUISAR_GOOGLE,
                    consulta
                )
            }
        }

        // -----------------------------------------
        // 4. CONVERSA NORMAL
        // -----------------------------------------

        /*
         * Perguntas como:
         *
         * "Quanto está o dólar?"
         * "Quem ganhou o jogo ontem?"
         * "Como está o clima?"
         *
         * Não devem depender de comandos fixos.
         *
         * Elas seguem para o Gemini, que recebe
         * a ferramenta Google Search no MainActivity
         * e decide se precisa pesquisar.
         */

        return Resultado(
            TipoAcao.CONVERSAR,
            texto
        )
    }
}
