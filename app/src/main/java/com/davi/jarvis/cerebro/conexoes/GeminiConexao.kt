
package com.davi.jarvis.cerebro.conexoes

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

class GeminiConexao(
    private val apiKey: String
) {

    fun perguntar(pergunta: String): String {
        if (apiKey.isBlank()) {
            return "Chave da Gemini não configurada."
        }

        var conexao: HttpURLConnection? = null

        return try {
            val endereco =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" +
                URLEncoder.encode(apiKey, "UTF-8")

            conexao = URL(endereco).openConnection() as HttpURLConnection
            conexao.requestMethod = "POST"
            conexao.connectTimeout = 15000
            conexao.readTimeout = 30000
            conexao.doOutput = true
            conexao.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            val corpo = JSONObject()
                .put(
                    "contents",
                    org.json.JSONArray().put(
                        JSONObject().put(
                            "parts",
                            org.json.JSONArray().put(
                                JSONObject().put("text", pergunta)
                            )
                        )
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
                "Erro Gemini HTTP $codigo: $resposta"
            } else {
                JSONObject(resposta)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
            }

        } catch (erro: Exception) {
            "Falha na conexão com Gemini: ${erro.message}"
        } finally {
            conexao?.disconnect()
        }
    }
}
