
package com.davi.jarvis.cerebro

/**
 * Cérebro principal do JARVIS.
 * Coordena o processamento das mensagens.
 */
class JarvisBrain {

    fun processarMensagem(mensagem: String): String {
        val texto = mensagem.trim()

        if (texto.isEmpty()) {
            return "Não recebi nenhuma mensagem."
        }

        return "Estou analisando sua mensagem: $texto"
    }
}
