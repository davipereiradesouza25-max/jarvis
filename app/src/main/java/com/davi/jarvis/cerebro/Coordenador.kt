
package com.davi.jarvis.cerebro

import com.davi.jarvis.cerebro.nucleo.Raciocinio
import com.davi.jarvis.cerebro.nucleo.Decisao
import com.davi.jarvis.cerebro.memoria.Memoria
import com.davi.jarvis.cerebro.conexoes.GeminiConexao
import com.davi.jarvis.cerebro.conexoes.GroqConexao

class Coordenador(
    geminiKey: String,
    groqKey: String
) {
    private val raciocinio = Raciocinio()
    private val decisao = Decisao()
    private val memoria = Memoria()

    private val gemini = GeminiConexao(geminiKey)
    private val groq = GroqConexao(groqKey)

    fun processar(mensagem: String): String {
        val texto = mensagem.trim()

        if (texto.isEmpty()) {
            return "Não recebi nenhuma mensagem."
        }

        memoria.guardar("Usuário: $texto")

        val resposta = when (decisao.escolherAcao(texto)) {
            Decisao.Acao.RESPONDER ->
                raciocinio.analisar(texto)

            Decisao.Acao.PESQUISAR ->
                "O módulo de pesquisa será conectado na próxima etapa."

            Decisao.Acao.USAR_GEMINI ->
                gemini.perguntar(texto)

            Decisao.Acao.USAR_GROQ ->
                groq.perguntar(texto)
        }

        memoria.guardar("JARVIS: $resposta")

        return resposta
    }
}
