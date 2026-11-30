
package com.davi.jarvis.cerebro.memoria

data class MensagemContexto(
    val autor: String,
    val conteudo: String
)

class ContextoConversa(
    private val limite: Int = 30
) {

    private val mensagens = mutableListOf<MensagemContexto>()

    fun adicionar(autor: String, conteudo: String) {
        if (conteudo.isBlank()) return

        mensagens.add(
            MensagemContexto(
                autor = autor,
                conteudo = conteudo
            )
        )

        while (mensagens.size > limite) {
            mensagens.removeAt(0)
        }
    }

    fun consultar(): List<MensagemContexto> {
        return mensagens.toList()
    }

    fun limpar() {
        mensagens.clear()
    }
}
