
package com.davi.jarvis

import org.json.JSONArray
import org.json.JSONObject

object GoogleSearch {

    /**
     * Cria a ferramenta Google Search
     * que será enviada ao Gemini.
     */
    fun criarFerramenta(): JSONArray {
        return JSONArray().put(
            JSONObject().put(
                "google_search",
                JSONObject()
            )
        )
    }
}
