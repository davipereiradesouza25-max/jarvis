
package com.davi.jarvis.cerebro

data class ConfiguracaoCerebro(
    val usarMemoria: Boolean = true,
    val usarPesquisa: Boolean = true,
    val usarGemini: Boolean = true,
    val usarGroq: Boolean = true,
    val limiteDeContexto: Int = 30,
    val tentarGeminiPrimeiro: Boolean = true
)
