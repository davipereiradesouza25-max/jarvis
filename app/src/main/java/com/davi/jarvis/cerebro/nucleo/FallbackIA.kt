
package com.davi.jarvis.cerebro.nucleo

import com.davi.jarvis.cerebro.conexoes.GeminiConexao
import com.davi.jarvis.cerebro.conexoes.GroqConexao

class FallbackIA(
    private val gemini: GeminiConexao,
    private val groq: GroqConexao
) {

    fun tentarResolver(pergunta: String): String {
        val respostaGemini = gemini.perguntar(pergunta)

        if (!respostaGemini.startsWith("Erro") &&
            !respostaGemini.startsWith("Falha")) {
            return respostaGemini
        }

        val respostaGroq = groq.perguntar(pergunta)

        if (!respostaGroq.startsWith("Erro") &&
            !respostaGroq.startsWith("Falha")) {
            return respostaGroq
        }

        return "Não consegui resolver agora. Tente novamente mais tarde."
    }
}
