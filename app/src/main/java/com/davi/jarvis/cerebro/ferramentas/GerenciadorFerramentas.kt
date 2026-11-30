
package com.davi.jarvis.cerebro.ferramentas

class GerenciadorFerramentas {

    private val ferramentas = mutableMapOf<String, (String) -> String>()

    fun registrar(
        nome: String,
        ferramenta: (String) -> String
    ) {
        ferramentas[nome.lowercase()] = ferramenta
    }

    fun executar(nome: String, entrada: String): String {
        val ferramenta = ferramentas[nome.lowercase()]

        return ferramenta?.invoke(entrada)
            ?: "Ferramenta '$nome' não encontrada."
    }

    fun listar(): List<String> {
        return ferramentas.keys.toList()
    }
}
