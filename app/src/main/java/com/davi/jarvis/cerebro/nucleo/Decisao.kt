
package com.davi.jarvis.cerebro.nucleo

import java.util.Locale

class Decisao {

    enum class Acao {
        RESPONDER,
        PESQUISAR,
        USAR_GEMINI,
        USAR_GROQ
    }

    fun escolherAcao(mensagem: String): Acao {
        val texto = mensagem
            .trim()
            .lowercase(Locale("pt", "BR"))

        if (texto.isBlank()) return Acao.RESPONDER

        val termosAtuais = listOf(
            "agora",
            "hoje",
            "atualmente",
            "neste momento",
            "em tempo real",
            "último",
            "última",
            "últimos",
            "últimas",
            "cotação",
            "preço atual",
            "valor atual",
            "quanto está",
            "quanto custa",
            "clima",
            "temperatura",
            "previsão do tempo",
            "notícias",
            "notícia",
            "resultado do jogo",
            "resultado de hoje",
            "placar",
            "horário de funcionamento",
            "horas em",
            "data de hoje",
            "dólar",
            "euro",
            "bitcoin",
            "ações da bolsa"
        )

        val comandosPesquisa = listOf(
            "pesquise",
            "pesquisar",
            "pesquisa",
            "procure",
            "procurar",
            "busque",
            "buscar",
            "pesquise no google",
            "pesquise na internet",
            "consulte na internet",
            "veja na internet"
        )

        return when {
            comandosPesquisa.any { texto.contains(it) } ->
                Acao.PESQUISAR

            termosAtuais.any { texto.contains(it) } ->
                Acao.PESQUISAR

            texto.startsWith("qual é o valor") ||
            texto.startsWith("qual o valor") ||
            texto.startsWith("quanto vale") ||
            texto.startsWith("como está") ||
            texto.startsWith("quem ganhou") ||
            texto.startsWith("quem está ganhando") ->
                Acao.PESQUISAR

            else -> Acao.RESPONDER
        }
    }
}
