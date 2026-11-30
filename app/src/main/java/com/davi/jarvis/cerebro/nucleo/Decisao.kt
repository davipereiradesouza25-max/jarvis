
package com.davi.jarvis.cerebro.nucleo

class Decisao {

    enum class Acao {
        RESPONDER,
        PESQUISAR,
        USAR_GEMINI,
        USAR_GROQ
    }

    fun escolherAcao(mensagem: String): Acao {
        val texto = mensagem.trim().lowercase()

        if (texto.isEmpty()) {
            return Acao.RESPONDER
        }

        return when {
            texto.contains("pesquise") ||
            texto.contains("pesquisar") ||
            texto.contains("na internet") ->
                Acao.PESQUISAR

            else ->
                Acao.RESPONDER
        }
    }
}
