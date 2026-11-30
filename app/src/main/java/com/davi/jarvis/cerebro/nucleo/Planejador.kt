
package com.davi.jarvis.cerebro.nucleo

class Planejador {

    fun criarPlano(tarefa: String): List<String> {
        val texto = tarefa.trim()

        if (texto.isEmpty()) {
            return listOf("Aguardando uma tarefa.")
        }

        return listOf(
            "1. Entender o objetivo: $texto",
            "2. Identificar os recursos necessários.",
            "3. Dividir a tarefa em etapas.",
            "4. Executar cada etapa.",
            "5. Verificar o resultado."
        )
    }
}
