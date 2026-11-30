
package com.davi.jarvis.cerebro.nucleo

enum class Intencao {
    SAUDACAO,
    PERGUNTA,
    PESQUISA,
    COMANDO,
    CONVERSA,
    DESCONHECIDA
}

class Interpretador {

    fun interpretar(mensagem: String): Intencao {
        val texto = mensagem.trim().lowercase()

        if (texto.isEmpty()) {
            return Intencao.DESCONHECIDA
        }

        return when {
            texto.startsWith("oi") ||
            texto.startsWith("olá") ||
            texto.startsWith("bom dia") ->
                Intencao.SAUDACAO

            texto.contains("pesquise") ||
            texto.contains("procure na internet") ->
                Intencao.PESQUISA

            texto.startsWith("abra") ||
            texto.startsWith("execute") ||
            texto.startsWith("ligue") ->
                Intencao.COMANDO

            texto.endsWith("?") ->
                Intencao.PERGUNTA

            else ->
                Intencao.CONVERSA
        }
    }
}
