
package com.davi.jarvis

import java.text.Normalizer
import java.util.Locale

enum class MollyEmotion {
    AFFECTION,
    JOY,
    GRATITUDE,
    SADNESS,
    ANXIETY,
    FEAR,
    ANGER,
    LONELINESS,
    NEUTRAL
}

object MollyEmotionDetector {

    private data class EmotionPattern(
        val emotion: MollyEmotion,
        val phrases: List<String>
    )

    private val patterns = listOf(

        EmotionPattern(
            MollyEmotion.SADNESS,
            listOf(
                "estou triste",
                "to triste",
                "me sinto triste",
                "triste",
                "desanimado",
                "desanimada",
                "decepcionado",
                "decepcionada",
                "chateado",
                "chateada",
                "estou mal",
                "me sinto mal",
                "quero chorar",
                "estou chorando",
                "me magoaram",
                "estou sofrendo"
            )
        ),

        EmotionPattern(
            MollyEmotion.ANXIETY,
            listOf(
                "ansioso",
                "ansiosa",
                "ansiedade",
                "preocupado",
                "preocupada",
                "nervoso",
                "nervosa",
                "sobrecarregado",
                "sobrecarregada",
                "crise de ansiedade",
                "medo do futuro",
                "nao consigo parar de pensar"
            )
        ),

        EmotionPattern(
            MollyEmotion.FEAR,
            listOf(
                "estou com medo",
                "tenho medo",
                "com medo",
                "assustado",
                "assustada",
                "apavorado",
                "apavorada",
                "estou assustado",
                "estou assustada",
                "estou com receio"
            )
        ),

        EmotionPattern(
            MollyEmotion.ANGER,
            listOf(
                "estou com raiva",
                "com muita raiva",
                "raiva",
                "irritado",
                "irritada",
                "furioso",
                "furiosa",
                "estou bravo",
                "estou brava",
                "estou estressado",
                "estou estressada",
                "com odio",
                "estou revoltado",
                "estou revoltada"
            )
        ),

        EmotionPattern(
            MollyEmotion.LONELINESS,
            listOf(
                "estou sozinho",
                "estou sozinha",
                "me sinto sozinho",
                "me sinto sozinha",
                "ninguem liga para mim",
                "ninguem se importa comigo",
                "me sinto isolado",
                "me sinto isolada",
                "estou abandonado",
                "estou abandonada",
                "nao tenho amigos"
            )
        ),

        EmotionPattern(
            MollyEmotion.AFFECTION,
            listOf(
                "eu te amo",
                "te amo",
                "amo voce",
                "gosto de voce",
                "adoro voce",
                "voce e especial",
                "voce e importante",
                "gosto de conversar com voce",
                "amo conversar com voce",
                "tenho carinho por voce",
                "sinto sua falta",
                "saudade de voce",
                "voce e incrivel"
            )
        ),

        EmotionPattern(
            MollyEmotion.JOY,
            listOf(
                "estou feliz",
                "muito feliz",
                "to feliz",
                "estou animado",
                "estou animada",
                "empolgado",
                "empolgada",
                "consegui",
                "deu certo",
                "estou bem",
                "to bem",
                "que legal",
                "incrivel",
                "maravilhoso",
                "estou comemorando",
                "que felicidade"
            )
        ),

        EmotionPattern(
            MollyEmotion.GRATITUDE,
            listOf(
                "muito obrigado",
                "muito obrigada",
                "obrigado",
                "obrigada",
                "valeu",
                "agradeco",
                "sou grato",
                "sou grata",
                "agradecido",
                "agradecida"
            )
        )
    )

    fun detect(message: String): MollyEmotion {

        val normalized = normalize(message)

        if (normalized.isBlank()) {
            return MollyEmotion.NEUTRAL
        }

        for (pattern in patterns) {
            if (containsAnyPhrase(normalized, pattern.phrases)) {
                return pattern.emotion
            }
        }

        return MollyEmotion.NEUTRAL
    }

    private fun normalize(text: String): String {
        return Normalizer.normalize(
            text.lowercase(Locale.ROOT),
            Normalizer.Form.NFD
        )
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAnyPhrase(
        text: String,
        phrases: List<String>
    ): Boolean {

        val paddedText = " $text "

        for (phrase in phrases.sortedByDescending { it.length }) {

            val marker = " $phrase "
            var index = paddedText.indexOf(marker)

            while (index >= 0) {

                if (!isNegatedBefore(paddedText, index)) {
                    return true
                }

                index = paddedText.indexOf(
                    marker,
                    index + marker.length
                )
            }
        }

        return false
    }

    private fun isNegatedBefore(
        text: String,
        index: Int
    ): Boolean {

        val prefix = text.substring(0, index).trim()

        val negations = listOf(
            "nao",
            "nunca",
            "jamais",
            "nao estou",
            "nao estou mais",
            "nao to",
            "nao sou",
            "nao era",
            "nao estava",
            "nao me sinto",
            "nao sinto",
            "nao sinto mais",
            "nao tenho",
            "nao gosto",
            "nao quero"
        )

        return negations.any { negation ->
            prefix == negation ||
                prefix.endsWith(" $negation")
        }
    }
}
