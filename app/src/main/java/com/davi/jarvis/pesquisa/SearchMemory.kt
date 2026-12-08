
package com.davi.jarvis.pesquisa

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Guarda o histórico de pesquisas da Molly
 * no armazenamento privado do aplicativo.
 */
class SearchMemory(context: Context) {

    private val preferences = context.getSharedPreferences(
        "molly_search_memory",
        Context.MODE_PRIVATE
    )

    private val historyKey = "search_history"
    private val maxHistory = 100

    /**
     * Salva uma pesquisa no histórico.
     */
    fun save(query: String, result: String): Boolean {
        if (query.isBlank() || result.isBlank()) {
            return false
        }

        return try {
            val history = loadJson()

            val item = JSONObject().apply {
                put("query", query.trim())
                put("result", result)
                put("timestamp", System.currentTimeMillis())
            }

            history.put(item)

            // Mantém somente as pesquisas mais recentes.
            val limitedHistory = JSONArray()
            val start = (history.length() - maxHistory).coerceAtLeast(0)

            for (index in start until history.length()) {
                limitedHistory.put(history.getJSONObject(index))
            }

            preferences.edit()
                .putString(historyKey, limitedHistory.toString())
                .apply()

            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Recupera todo o histórico de pesquisas.
     */
    fun getAll(): List<SearchEntry> {
        val history = loadJson()
        val entries = mutableListOf<SearchEntry>()

        for (index in history.length() - 1 downTo 0) {
            try {
                val item = history.getJSONObject(index)

                entries.add(
                    SearchEntry(
                        query = item.optString("query"),
                        result = item.optString("result"),
                        timestamp = item.optLong("timestamp")
                    )
                )
            } catch (_: Exception) {
                // Ignora entradas corrompidas.
            }
        }

        return entries
    }

    /**
     * Procura pesquisas anteriores por palavra-chave.
     */
    fun searchHistory(term: String): List<SearchEntry> {
        if (term.isBlank()) return emptyList()

        return getAll().filter {
            it.query.contains(term, ignoreCase = true) ||
                it.result.contains(term, ignoreCase = true)
        }
    }

    /**
     * Apaga todo o histórico de pesquisas.
     */
    fun clear(): Boolean {
        return try {
            preferences.edit()
                .remove(historyKey)
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Lê os dados armazenados.
     */
    private fun loadJson(): JSONArray {
        return try {
            val saved = preferences.getString(historyKey, "[]")
            JSONArray(saved)
        } catch (_: Exception) {
            JSONArray()
        }
    }
}

/**
 * Representa uma pesquisa armazenada.
 */
data class SearchEntry(
    val query: String,
    val result: String,
    val timestamp: Long
)
