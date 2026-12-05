
package com.davi.jarvis.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.davi.jarvis.Sphere3DView

class MollyInterface(
    private val activity: Activity,
    private val actions: Actions
) {

    data class Actions(
        val hasKey: () -> Boolean,
        val currentGroqModel: () -> String,
        val saveKeys: () -> Unit,
        val pickVault: () -> Unit,
        val pickPhoto: () -> Unit,
        val manualListen: () -> Unit,
        val sendMessage: () -> Unit,
        val toggleCallMode: () -> Unit
    )

    companion object {
        private val BG = Color.rgb(5, 10, 22)
        private val PANEL = Color.rgb(12, 23, 42)
        private val CYAN = Color.rgb(65, 210, 255)
        private val WHITE = Color.rgb(230, 242, 255)
        private val MUTED = Color.rgb(130, 155, 180)
    }

    // Componentes que o MainActivity precisa acessar.
    lateinit var sphere: Sphere3DView
        private set

    lateinit var status: TextView
        private set

    lateinit var geminiInput: EditText
        private set

    lateinit var groqInput: EditText
        private set

    lateinit var groqModelInput: EditText
        private set

    lateinit var msgInput: EditText
        private set

    lateinit var callButton: Button
        private set

    lateinit var micButton: Button
        private set

    lateinit var settingsPanel: LinearLayout
        private set

    lateinit var chatArea: LinearLayout
        private set

    lateinit var chatScroll: ScrollView
        private set

    fun createView(): View {

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)

            setPadding(
                dp(14),
                dp(8),
                dp(14),
                dp(8)
            )
        }

        // CABEÇALHO
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            setPadding(
                dp(3),
                dp(5),
                dp(3),
                dp(8)
            )
        }

        val titleColumn = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        titleColumn.addView(
            label("Molly", 25f, CYAN, true)
        )

        titleColumn.addView(
            label(
                "SUA ASSISTENTE INTELIGENTE",
                9f,
                MUTED,
                true
            )
        )

        header.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, wrap, 1f)
        )

        val online = label(
            "● ONLINE",
            10f,
            CYAN,
            true
        ).apply {
            background = rounded(
                Color.rgb(10, 43, 61),
                20,
                Color.rgb(35, 130, 165)
            )

            setPadding(
                dp(10),
                dp(7),
                dp(10),
                dp(7)
            )
        }

        header.addView(online)

        val configButton = styledButton(
            "⚙",
            Color.rgb(15, 37, 55)
        ).apply {
            setTextColor(CYAN)
            contentDescription = "Abrir configurações"
        }

        configButton.setOnClickListener {

            settingsPanel.visibility =
                if (settingsPanel.visibility == View.VISIBLE) {
                    View.GONE
                } else {
                    View.VISIBLE
                }

            groqModelInput.setText(
                actions.currentGroqModel()
            )
        }

        header.addView(
            configButton,
            LinearLayout.LayoutParams(dp(48), dp(44)).apply {
                marginStart = dp(8)
            }
        )

        root.addView(header)

        // PAINEL DA ESFERA 3D
        val spherePanel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER

            background = rounded(
                Color.rgb(7, 20, 38),
                23,
                Color.rgb(24, 103, 139)
            )

            setPadding(
                dp(10),
                dp(5),
                dp(10),
                dp(5)
            )
        }

        val coreLabel = label(
            "NÚCLEO HOLOGRÁFICO",
            9f,
            CYAN,
            true
        ).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
        }

        spherePanel.addView(coreLabel)

        // A esfera usa OpenGL ES e seus próprios shaders.
        sphere = Sphere3DView(activity)

        spherePanel.addView(
            sphere,
            LinearLayout.LayoutParams(match, dp(145))
        )

        val coreStatus = label(
            "MOLLY • SISTEMA ATIVO",
            9f,
            MUTED,
            true
        ).apply {
            gravity = Gravity.CENTER
        }

        spherePanel.addView(coreStatus)

        root.addView(
            spherePanel,
            LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(5)
            }
        )

        // STATUS DA MOLLY
        status = label(
            if (actions.hasKey()) {
                "Estou pronta para conversar com você."
            } else {
                "Configure uma chave de IA para começar."
            },
            11f,
            MUTED
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 1

            setPadding(
                dp(3),
                dp(3),
                dp(3),
                dp(5)
            )
        }

        root.addView(status)

        // CABEÇALHO DO CHAT
        val chatHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            setPadding(
                dp(3),
                dp(5),
                dp(3),
                dp(7)
            )
        }

        chatHeader.addView(
            label("CONVERSA", 10f, CYAN, true),
            LinearLayout.LayoutParams(0, wrap, 1f)
        )

        chatHeader.addView(
            label("MOLLY AI", 9f, MUTED, true)
        )

        root.addView(chatHeader)

        // ÁREA DE CONVERSA
        chatScroll = ScrollView(activity).apply {
            isFillViewport = true
            clipToPadding = false

            background = rounded(
                Color.rgb(7, 15, 29),
                19,
                Color.rgb(22, 53, 78)
            )

            setPadding(
                dp(10),
                dp(10),
                dp(10),
                dp(10)
            )
        }

        chatArea = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val welcome = label(
            "Molly\nOlá! Estou pronta para ajudar. O que vamos fazer hoje?",
            13f,
            WHITE
        ).apply {
            setLineSpacing(dp(3).toFloat(), 1f)

            setPadding(
                dp(14),
                dp(12),
                dp(14),
                dp(12)
            )

            background = rounded(
                Color.rgb(13, 31, 51),
                16,
                Color.rgb(25, 82, 112)
            )
        }

        chatArea.addView(
            welcome,
            LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(8)
            }
        )

        chatScroll.addView(chatArea)

        root.addView(
            chatScroll,
            LinearLayout.LayoutParams(match, 0, 1f).apply {
                bottomMargin = dp(8)
            }
        )

        // CONFIGURAÇÕES
        settingsPanel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE

            background = rounded(
                Color.rgb(10, 25, 43),
                19,
                Color.rgb(40, 145, 180)
            )

            setPadding(
                dp(12),
                dp(12),
                dp(12),
                dp(12)
            )
        }

        settingsPanel.addView(
            label(
                "CONFIGURAÇÕES DA MOLLY",
                13f,
                CYAN,
                true
            )
        )

        geminiInput = field(
            "Chave do Gemini (vazio = manter)",
            true
        )

        groqInput = field(
            "Chave da Groq (vazio = manter)",
            true
        )

        groqModelInput = field(
            "Modelo da Groq",
            false
        )

        groqModelInput.setText(
            actions.currentGroqModel()
        )

        for (input in listOf(
            geminiInput,
            groqInput,
            groqModelInput
        )) {
            settingsPanel.addView(
                input,
                LinearLayout.LayoutParams(match, wrap).apply {
                    topMargin = dp(8)
                }
            )
        }

        val saveKeysButton = styledButton(
            "SALVAR CONFIGURAÇÕES"
        )

        saveKeysButton.setOnClickListener {
            actions.saveKeys()
        }

        settingsPanel.addView(
            saveKeysButton,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(8)
            }
        )

        val pickButton = styledButton(
            "CONECTAR OBSIDIAN",
            Color.rgb(75, 170, 205)
        )

        pickButton.setOnClickListener {
            actions.pickVault()
        }

        settingsPanel.addView(
            pickButton,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(8)
            }
        )

        root.addView(
            settingsPanel,
            LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(7)
            }
        )

        // CAMPO DE MENSAGEM
        val inputPanel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            background = rounded(
                Color.rgb(11, 27, 46),
                19,
                Color.rgb(35, 115, 150)
            )

            setPadding(
                dp(6),
                dp(4),
                dp(6),
                dp(4)
            )
        }

        msgInput = EditText(activity).apply {
            hint = "Converse com a Molly..."
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 14f
            maxLines = 3

            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

            setPadding(
                dp(10),
                dp(8),
                dp(8),
                dp(8)
            )

            background = null
        }

        inputPanel.addView(
            msgInput,
            LinearLayout.LayoutParams(0, wrap, 1f)
        )

        // ESCOLHER FOTO
        val photoButton = styledButton(
            "＋",
            Color.rgb(16, 48, 70)
        ).apply {
            setTextColor(CYAN)
            contentDescription = "Selecionar foto"
        }

        photoButton.setOnClickListener {
            actions.pickPhoto()
        }

        inputPanel.addView(
            photoButton,
            LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginStart = dp(3)
            }
        )

        // MICROFONE
        micButton = styledButton("MIC")

        micButton.setOnClickListener {
            actions.manualListen()
        }

        inputPanel.addView(
            micButton,
            LinearLayout.LayoutParams(dp(58), dp(44)).apply {
                marginStart = dp(3)
            }
        )

        // ENVIAR MENSAGEM
        val sendButton = styledButton("➤")

        sendButton.setOnClickListener {
            actions.sendMessage()
        }

        inputPanel.addView(
            sendButton,
            LinearLayout.LayoutParams(dp(46), dp(44)).apply {
                marginStart = dp(3)
            }
        )

        root.addView(
            inputPanel,
            LinearLayout.LayoutParams(match, wrap)
        )

        // MODO DE VOZ
        callButton = styledButton(
            "INICIAR MODO DE VOZ",
            Color.rgb(16, 65, 91)
        ).apply {
            setTextColor(WHITE)
        }

        callButton.setOnClickListener {
            actions.toggleCallMode()
        }

        root.addView(
            callButton,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(6)
            }
        )

        // RODAPÉ
        val footer = label(
            "GEMINI  •  GROQ  •  OBSIDIAN",
            8f,
            MUTED,
            true
        ).apply {
            gravity = Gravity.CENTER

            setPadding(
                0,
                dp(5),
                0,
                0
            )
        }

        root.addView(footer)

        return root
    }

    private fun dp(value: Int): Int {
        return (
            value * activity.resources.displayMetrics.density
        ).toInt()
    }

    private fun rounded(
        color: Int,
        radius: Int = 18,
        stroke: Int = 0
    ): GradientDrawable {

        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()

            if (stroke > 0) {
                setStroke(dp(1), stroke)
            }
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int = WHITE,
        bold: Boolean = false
    ): TextView {

        return TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }
        }
    }

    private fun styledButton(
        value: String,
        color: Int = CYAN
    ): Button {

        return Button(activity).apply {
            text = value
            textSize = 13f
            setTextColor(BG)
            isAllCaps = false
            background = rounded(color, 14)
            minHeight = dp(46)

            setPadding(
                dp(12),
                0,
                dp(12),
                0
            )
        }
    }

    private fun field(
        hintText: String,
        secret: Boolean
    ): EditText {

        return EditText(activity).apply {
            hint = hintText
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            textSize = 14f
            setSingleLine(true)

            setPadding(
                dp(14),
                dp(10),
                dp(14),
                dp(10)
            )

            background = rounded(
                PANEL,
                12,
                Color.rgb(35, 65, 90)
            )

            if (secret) {
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
    }
}
