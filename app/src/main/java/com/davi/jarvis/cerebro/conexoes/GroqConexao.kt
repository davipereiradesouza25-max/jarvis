
package com.davi.jarvis.cerebro.conexoes

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray

class GroqConexao(
    private val apiKey: String
) {

    fun perguntar(pergunta: String): String {
        if (apiKey.isBlank()) {
            return "Chave do Groq não configurada."
        }

        var conexao: HttpURLConnection? = null

        return try {
            conexao = URL(
                "https://api.groq.com/openai/v1/chat/completions"
            ).openConnection() as HttpURLConnection

            conexao.requestMethod = "POST"
            conexao.connectTimeout = 15000
            conexao.readTimeout = 30000
            conexao.doOutput = true

            conexao.setRequestProperty(
                "Authorization", "Bearer $apiKey"
            )
            conexao.setRequestProperty(
                "Content-Type", "application/json"
            )

            val corpo = JSONObject()
                .put("model", "llama-3.3-70b-versatile")
                .put(
                    "messages",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", pergunta)
                    )
                )

            conexao.outputStream.use {
                it.write(corpo.toString().toByteArray(Charsets.UTF_8))
            }

            val codigo = conexao.responseCode

            val fluxo = if (codigo in 200..299) {
                conexao.inputStream
            } else {
                conexao.errorStream
            }

            val resposta = fluxo.bufferedReader().use { it.readText() }

            if (codigo !in 200..299) {
                "Erro Groq HTTP $codigo: $resposta"
            } else {
                JSONObject(resposta)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }

        } catch (erro: Exception) {
            "Falha na conexão com Groq: ${erro.message}"
        } finally {
            conexao?.disconnect()
        }
    }
}
