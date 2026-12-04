
package com.davi.jarvis.cerebro.nucleo

import com.davi.jarvis.cerebro.conexoes.GeminiConexao
import com.davi.jarvis.cerebro.conexoes.GroqConexao

class FallbackIA(
    private val gemini: GeminiConexao,
    private val groq: GroqConexao
) {

    private fun falhou(resposta: String): Boolean {
        val texto = resposta.trim()

        return texto.isBlank() ||
            texto.startsWith("ERRO:", ignoreCase = true) ||
            texto.startsWith("Erro", ignoreCase = true) ||
            texto.startsWith("Falha", ignoreCase = true)
    }

    fun tentarResolver(pergunta: String): String {

        if (pergunta.isBlank()) {
            return "Não recebi uma pergunta."
        }

        val respostaGemini = try {
            gemini.perguntar(pergunta)
        } catch (erro: Exception) {
            "ERRO: ${erro.message}"
        }

        if (!falhou(respostaGemini)) {
            return respostaGemini
        }

        val respostaGroq = try {
            groq.perguntar(pergunta)
        } catch (erro: Exception) {
            "ERRO: ${erro.message}"
        }

        if (!falhou(respostaGroq)) {
            return respostaGroq
        }

        return "Não consegui obter uma resposta agora. Verifique sua conexão com a internet e as chaves das IAs."
    }
}
