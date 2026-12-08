
package com.davi.jarvis.pesquisa

/**
 * Executa uma operação novamente quando ela falha.
 *
 * Exemplo:
 * Se uma fonte estiver temporariamente fora do ar,
 * o módulo tenta novamente antes de desistir.
 */
class SearchRetry(
    private val maxAttempts: Int = 3,
    private val delayBetweenAttempts: Long = 1000L
) {

    /**
     * Executa a operação e repete em caso de erro.
     */
    fun <T> execute(
        operation: () -> T,
        isSuccessful: (T) -> Boolean
    ): T? {

        val attempts = maxAttempts.coerceIn(1, 5)
        val delayTime = delayBetweenAttempts.coerceIn(0L, 5000L)

        repeat(attempts) { attempt ->
            try {
                val result = operation()

                if (isSuccessful(result)) {
                    return result
                }
            } catch (_: Exception) {
                // A operação falhou. Vamos tentar novamente.
            }

            if (attempt < attempts - 1 && delayTime > 0) {
                try {
                    Thread.sleep(delayTime)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
        }

        return null
    }

    /**
     * Versão simples para operações que retornam texto.
     */
    fun executeText(operation: () -> String): String? {
        return execute(
            operation = operation,
            isSuccessful = { it.isNotBlank() }
        )
    }
}
