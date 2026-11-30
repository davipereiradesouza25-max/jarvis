
package com.davi.jarvis.cerebro.ferramentas

import java.net.HttpURLConnection
import java.net.URL

class Pesquisa {

    fun pesquisar(consulta: String): String {
        val texto = consulta.trim()

        if (texto.isEmpty()) {
            return "Digite o que deseja pesquisar."
        }

        return try {
            val url = URL(
                "https://pt.wikipedia.org/w/api.php?action=query&list=search&srsearch=" +
                java.net.URLEncoder.encode(texto, "UTF-8") +
                "&format=json"
            )

            val conexao = url.openConnection() as HttpURLConnection
            conexao.requestMethod = "GET"
            conexao.connectTimeout = 10000
            conexao.readTimeout = 10000

            val resultado = conexao.inputStream
                .bufferedReader()
                .use { it.readText() }

            conexao.disconnect()

            resultado

        } catch (erro: Exception) {
            "Não consegui realizar a pesquisa: ${erro.message}"
        }
    }
}
