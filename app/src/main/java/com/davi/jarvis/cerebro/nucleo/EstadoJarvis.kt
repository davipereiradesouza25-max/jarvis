
package com.davi.jarvis.cerebro.nucleo

enum class EstadoJarvis {
    AGUARDANDO,
    OUVINDO,
    PENSANDO,
    RESPONDENDO,
    PESQUISANDO,
    ERRO
}

class GerenciadorEstado {

    var estadoAtual: EstadoJarvis = EstadoJarvis.AGUARDANDO
        private set

    fun atualizar(novoEstado: EstadoJarvis) {
        estadoAtual = novoEstado
    }

    fun estaOcupado(): Boolean {
        return estadoAtual == EstadoJarvis.PENSANDO ||
               estadoAtual == EstadoJarvis.RESPONDENDO ||
               estadoAtual == EstadoJarvis.PESQUISANDO
    }
}
