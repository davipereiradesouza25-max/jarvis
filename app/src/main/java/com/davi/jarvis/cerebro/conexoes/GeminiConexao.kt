
package com.davi.jarvis.cerebro.conexoes

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

class GeminiConexao(
    private val apiKey: String
) {

    fun perguntar(
        pergunta: String,
        usarGoogleSearch: Boolean = false
    ): String {

        if (apiKey.isBlank()) {
            return "ERRO: Chave da Gemini não configurada."
        }

        var conexao: HttpURLConnection? = null

        return try {
            val endereco =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" +
                URLEncoder.encode(apiKey, "UTF-8")

            conexao = URL(endereco).openConnection() as HttpURLConnection

            conexao.requestMethod = "POST"
            conexao.connectTimeout = 20000
            conexao.readTimeout = 60000
            conexao.doOutput = true

            conexao.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            val instrucoes = if (usarGoogleSearch) {
                """
                Responda em português do Brasil.
                Você tem acesso à ferramenta Google Search.
                Pesquise informações atuais quando necessário.
                Para valores, horários, notícias e acontecimentos atuais,
                consulte a internet antes de responder.
                Não invente dados nem diga que pesquisou se não pesquisou.
                Informe quando não conseguir confirmar uma informação.
                """.trimIndent()
            } else {
                """
                Responda em português do Brasil.
                Seja claro, natural e útil.
                """.trimIndent()
            }

            val contents = JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                "$instrucoes\n\nPergunta: $pergunta"
                            )
                        )
                    )
            )

            val corpo = JSONObject()
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.4)
                        .put("maxOutputTokens", 1000)
                )

            if (usarGoogleSearch) {
                corpo.put(
                    "tools",
                    JSONArray().put(
                        JSONObject().put(
                            "google_search",
                            JSONObject()
                        )
                    )
                )
            }

            conexao.outputStream.use { fluxo ->
                fluxo.write(
                    corpo.toString().toByteArray(Charsets.UTF_8)
                )
            }

            val codigo = conexao.responseCode

            val fluxo = if (codigo in 200..299) {
                conexao.inputStream
            } else {
                conexao.errorStream
            } ?: return "ERRO: A Gemini não retornou uma resposta."

            val resposta = fluxo.bufferedReader().use {
                it.readText()
            }

            if (codigo !in 200..299) {
                return "ERRO: Gemini HTTP $codigo: $resposta"
            }

            val json = JSONObject(resposta)

            val candidatos = json.optJSONArray("candidates")
                ?: return "ERRO: A Gemini não retornou candidatos."

            val candidato = candidatos.optJSONObject(0)
                ?: return "ERRO: Resposta vazia da Gemini."

            val partes = candidato
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return "ERRO: A Gemini não retornou texto."

            val texto = StringBuilder()

            for (i in 0 until partes.length()) {
                val parte = partes.optJSONObject(i) ?: continue
                texto.append(parte.optString("text", ""))
            }

            val respostaTexto = texto.toString().trim()

            if (respostaTexto.isBlank()) {
                return "ERRO: A Gemini retornou uma resposta vazia."
            }

            val fontes = linkedMapOf<String, String>()

            val grounding = candidato.optJSONObject(
                "groundingMetadata"
            )

            val chunks = grounding?.optJSONArray("groundingChunks")

            if (chunks != null) {
                for (i in 0 until chunks.length()) {
                    val web = chunks.optJSONObject(i)
                        ?.optJSONObject("web") ?: continue

                    val url = web.optString("uri")
                    val titulo = web.optString("title")

                    if (
                        url.startsWith("https://") ||
                        url.startsWith("http://")
                    ) {
                        fontes[url] = titulo.ifBlank {
                            "Fonte consultada"
                        }
                    }
                }
            }

            buildString {
                append(respostaTexto)

                if (fontes.isNotEmpty()) {
                    append("\n\nFontes consultadas:\n")

                    fontes.entries.take(5).forEachIndexed {
                        indice, fonte ->

                        append(
                            "${indice + 1}. ${fonte.value}: ${fonte.key}\n"
                        )
                    }
                }
            }

        } catch (erro: Exception) {
            "ERRO: Falha na Gemini: ${erro.javaClass.simpleName}: ${erro.message}"

        } finally {
            conexao?.disconnect()
        }
    }
}
