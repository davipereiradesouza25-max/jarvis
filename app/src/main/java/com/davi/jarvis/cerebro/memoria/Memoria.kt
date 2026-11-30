
package com.davi.jarvis.cerebro.memoria

class Memoria {

    private val lembrancas = mutableListOf<String>()

    fun guardar(informacao: String) {
        val texto = informacao.trim()

        if (texto.isNotEmpty()) {
            lembrancas.add(texto)
        }
    }

    fun consultar(): List<String> {
        return lembrancas.toList()
    }

    fun limpar() {
        lembrancas.clear()
    }
}
