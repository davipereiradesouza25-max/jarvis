
package com.davi.jarvis.cerebro.nucleo

class Raciocinio {

    fun analisar(mensagem: String): String {
        val texto = mensagem.trim()

        if (texto.isEmpty()) {
            return "Preciso de uma mensagem para analisar."
        }

        val pergunta = texto.lowercase()

        return when {
            pergunta.contains("olá") ||
            pergunta.contains("oi") ->
                "Olá! Como posso ajudar?"

            pergunta.contains("seu nome") ->
                "Eu sou o JARVIS, seu assistente."

            pergunta.contains("obrigado") ->
                "Estou aqui para ajudar!"

            else ->
                "Ainda estou analisando essa solicitação: $texto"
        }
    }
}
