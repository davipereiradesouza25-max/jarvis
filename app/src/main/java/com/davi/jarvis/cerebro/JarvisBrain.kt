
package com.davi.jarvis.cerebro

import java.net.URLEncoder

class JarvisBrain {

    enum class TipoAcao {
        CONVERSAR,
        PESQUISAR_GOOGLE,
        ABRIR_CHROME,
        ABRIR_LINK
    }

    data class Resultado(
        val tipo: TipoAcao,
        val conteudo: String
    )

    fun interpretar(mensagem: String): Resultado {
        val texto = mensagem.trim()
        val inferior = texto.lowercase()

        if (texto.isBlank()) {
            return Resultado(
                TipoAcao.CONVERSAR,
                "Não recebi uma mensagem."
            )
        }

        if (
            inferior == "abrir chrome" ||
            inferior == "abra o chrome" ||
            inferior == "abrir navegador"
        ) {
            return Resultado(TipoAcao.ABRIR_CHROME, "")
        }

        val comandosPesquisa = listOf(
            "pesquise no google",
            "pesquisar no google",
            "procure no google",
            "pesquise na internet",
            "procure na internet",
            "pesquise sobre"
        )

        val comando = comandosPesquisa.firstOrNull {
            inferior.startsWith(it)
        }

        if (comando != null) {
            val consulta = texto
                .drop(comando.length)
                .trim()

            if (consulta.isNotBlank()) {
                return Resultado(
                    TipoAcao.PESQUISAR_GOOGLE,
                    consulta
                )
            }
        }

        if (
            inferior.startsWith("abra https://") ||
            inferior.startsWith("abra http://")
        ) {
            return Resultado(
                TipoAcao.ABRIR_LINK,
                texto.substringAfter("abra ").trim()
            )
        }

        return Resultado(TipoAcao.CONVERSAR, texto)
    }
}
