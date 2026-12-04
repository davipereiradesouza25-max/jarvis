
package com.davi.jarvis.cerebro

import com.davi.jarvis.cerebro.nucleo.Raciocinio
import com.davi.jarvis.cerebro.nucleo.Decisao
import com.davi.jarvis.cerebro.nucleo.FallbackIA
import com.davi.jarvis.cerebro.memoria.Memoria
import com.davi.jarvis.cerebro.memoria.ContextoConversa
import com.davi.jarvis.cerebro.conexoes.GeminiConexao
import com.davi.jarvis.cerebro.conexoes.GroqConexao

class Coordenador(
    geminiKey: String,
    groqKey: String
) {

    private val raciocinio = Raciocinio()
    private val decisao = Decisao()
    private val memoria = Memoria()
    private val contexto = ContextoConversa()

    private val gemini = GeminiConexao(geminiKey)
    private val groq = GroqConexao(groqKey)

    private val fallback = FallbackIA(
        gemini,
        groq
    )

    @Synchronized
    fun processar(mensagem: String): String {

        val texto = mensagem.trim()

        if (texto.isBlank()) {
            return "Não recebi nenhuma mensagem."
        }

        contexto.adicionar("Usuário", texto)
        memoria.guardar("Usuário: $texto")

        val historico = contexto.consultar()
            .dropLast(1)
            .takeLast(10)
            .joinToString("\n") {
                "${it.autor}: ${it.conteudo}"
            }

        val perguntaComContexto = if (historico.isBlank()) {
            texto
        } else {
            """
            Histórico recente da conversa:
            $historico

            Nova mensagem do usuário:
            $texto

            Considere o histórico para entender o contexto.
            """.trimIndent()
        }

        val resposta = try {

            when (decisao.escolherAcao(texto)) {

                Decisao.Acao.PESQUISAR -> {
                    val resultado = gemini.perguntar(
                        perguntaComContexto,
                        usarGoogleSearch = true
                    )

                    if (
                        resultado.startsWith("ERRO:") ||
                        resultado.startsWith("Erro") ||
                        resultado.startsWith("Falha")
                    ) {
                        "Não consegui consultar informações atualizadas agora. $resultado"
                    } else {
                        resultado
                    }
                }

                Decisao.Acao.RESPONDER -> {
                    fallback.tentarResolver(perguntaComContexto)
                }

                Decisao.Acao.USAR_GEMINI -> {
                    gemini.perguntar(perguntaComContexto)
                }

                Decisao.Acao.USAR_GROQ -> {
                    groq.perguntar(perguntaComContexto)
                }
            }

        } catch (erro: Exception) {
            "Ocorreu um erro ao processar sua mensagem: ${erro.message}"
        }

        contexto.adicionar("JARVIS", resposta)
        memoria.guardar("JARVIS: $resposta")

        return resposta
    }
}
