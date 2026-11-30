
package com.davi.jarvis.cerebro.memoria

import android.content.Context
import org.json.JSONArray

class MemoriaPersistente(context: Context) {

    private val preferencias = context.getSharedPreferences(
        "jarvis_memoria_propria",
        Context.MODE_PRIVATE
    )

    fun guardar(informacao: String) {
        val memorias = consultar().toMutableList()
        val texto = informacao.trim()

        if (texto.isEmpty()) return

        memorias.add(texto)

        val json = JSONArray()

        memorias.takeLast(500).forEach {
            json.put(it)
        }

        preferencias.edit()
            .putString("memorias", json.toString())
            .apply()
    }

    fun consultar(): List<String> {
        val conteudo = preferencias.getString("memorias", "[]")
            ?: "[]"

        return try {
            val json = JSONArray(conteudo)

            List(json.length()) { indice ->
                json.getString(indice)
            }
        } catch (erro: Exception) {
            emptyList()
        }
    }
}
