package com.zyvora.aihub

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val bg = Color.rgb(7, 17, 32)
    private val panel = Color.rgb(15, 30, 50)
    private val cyan = Color.rgb(0, 200, 255)
    private lateinit var root: LinearLayout
    private lateinit var page: LinearLayout
    private lateinit var status: TextView
    private lateinit var chat: TextView
    private lateinit var thinkingView: TextView
    private lateinit var input: EditText
    private lateinit var logsView: TextView
    private lateinit var modelInfo: TextView
    private var loaded = false
    private var generating = false
    private var modelName = "No model selected"
    private var mode = "Fast"
    private var contextSize = 2048
    private var maxTokens = 96
    private var showThinking = true
    private var inThinking = false
    private val streamBuffer = StringBuilder()
    private val logLines = mutableListOf<String>()

    private val callbacks = object : NativeCallbacks {
        override fun onToken(token: String) {
            runOnUiThread { consumeToken(token) }
        }
        override fun onLog(message: String) { addLog(message) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        root = LinearLayout(this).apply { orientation = 1; setBackgroundColor(bg) }
        val header = LinearLayout(this).apply {
            orientation = 1
            setPadding(20, 16, 20, 12)
        }
        val brandRow = LinearLayout(this).apply {
            orientation = 0
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_zyvora)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(54), dp(54)))
        val brandText = LinearLayout(this).apply {
            orientation = 1
            setPadding(dp(12), 0, 0, 0)
        }
        brandText.addView(TextView(this).apply {
            text = "ZYVORA"
            textSize = 24f
            letterSpacing = 0.12f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        })
        brandText.addView(TextView(this).apply {
            text = "AI HUB  •  LOCAL INTELLIGENCE"
            textSize = 10f
            letterSpacing = 0.08f
            setTextColor(cyan)
        })
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(brandRow)
        header.addView(TextView(this).apply {
            text = "OFFLINE AI WORKSPACE"
            textSize = 9f
            letterSpacing = 0.16f
            setTextColor(Color.rgb(116, 145, 172))
            setPadding(dp(4), dp(5), 0, dp(8))
        })
        status = TextView(this).apply {
            text = "No model loaded"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(12, 10, 12, 10)
            setBackgroundColor(panel)
        }
        header.addView(status)
        root.addView(header)
        page = LinearLayout(this).apply {
            orientation = 1
            setPadding(16, 8, 16, 8)
        }
        root.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(panel)
        }
        listOf("Chat", "Models", "Logs", "Settings").forEach { label ->
            nav.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(Color.WHITE)
                setOnClickListener { showPage(label) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
        setContentView(root)
        showPage("Chat")
        addLog("Application started.")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun title(value: String, subtitle: String? = null) {
        page.removeAllViews()
        page.addView(TextView(this).apply {
            text = value
            textSize = 21f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 4, 0, 4)
        })
        if (subtitle != null) page.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(cyan)
            setPadding(0, 0, 0, 12)
        })
    }

    private fun showPage(name: String) {
        when (name) {
            "Chat" -> {
                title("Chat", "Private  •  Local  •  Offline")
                val sc = ScrollView(this)
                val transcript = LinearLayout(this).apply { orientation = 1 }
                thinkingView = TextView(this).apply {
                    text = ""
                    textSize = 12f
                    setTextColor(Color.rgb(130, 180, 205))
                    setPadding(12, 10, 12, 10)
                    setBackgroundColor(panel)
                    visibility = View.GONE
                }
                chat = TextView(this).apply {
                    text = "Welcome to ZYVORA AI Hub. Select a GGUF model to begin."
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    setPadding(12, 14, 12, 14)
                }
                transcript.addView(thinkingView)
                transcript.addView(chat)
                sc.addView(transcript)
                page.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
                input = EditText(this).apply {
                    hint = "Message your local model"
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.GRAY)
                    setSingleLine(false)
                }
                page.addView(input)
                val actions = LinearLayout(this).apply { orientation = 0 }
                actions.addView(Button(this).apply {
                    text = "SEND"
                    setOnClickListener { sendMessage() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                actions.addView(Button(this).apply {
                    text = "STOP"
                    setOnClickListener { stopGeneration() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                page.addView(actions)
            }
            "Models" -> {
                title("Model Library", "Load a local GGUF model")
                modelInfo = TextView(this).apply {
                    text = modelName
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    setPadding(12, 16, 12, 16)
                    setBackgroundColor(panel)
                }
                page.addView(modelInfo)
                page.addView(Button(this).apply {
                    text = "SELECT GGUF MODEL"
                    setOnClickListener {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }, 41)
                    }
                })
                page.addView(Button(this).apply {
                    text = "OPEN CHAT"
                    setOnClickListener { showPage("Chat") }
                })
                page.addView(TextView(this).apply {
                    text = "Models stay on this device. The selected file is copied into the app cache before loading."
                    textSize = 12f
                    setTextColor(Color.LTGRAY)
                    setPadding(4, 16, 4, 4)
                })
            }
            "Logs" -> {
                title("Runtime Logs", "Kotlin  •  JNI  •  llama.cpp")
                logsView = TextView(this).apply {
                    text = logLines.joinToString("\n")
                    textSize = 12f
                    setTextColor(Color.rgb(190, 220, 235))
                    setPadding(12, 12, 12, 12)
                }
                val sc = ScrollView(this)
                sc.addView(logsView)
                page.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
                page.addView(Button(this).apply {
                    text = "CLEAR LOGS"
                    setOnClickListener { logLines.clear(); logsView.text = "" }
                })
            }
            "Settings" -> settings()
        }
    }

    private fun settings() {
        title("Settings", "Inference controls")
        page.addView(TextView(this).apply {
            text = "Performance mode"
            setTextColor(Color.WHITE)
            textSize = 16f
        })
        val modes = listOf("Fast", "Balanced", "Deep", "Auto")
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modes)
        spinner.setSelection(modes.indexOf(mode).coerceAtLeast(0))
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                mode = modes[position]
                maxTokens = when (mode) { "Fast" -> 96; "Balanced" -> 192; "Deep" -> 384; else -> 192 }
                addLog("Mode changed: $mode; output limit=$maxTokens")
            }
        }
        page.addView(spinner)
        page.addView(TextView(this).apply {
            text = "Context: $contextSize tokens (current device profile)"
            setTextColor(Color.LTGRAY)
            setPadding(0, 14, 0, 8)
        })
        page.addView(CheckBox(this).apply {
            text = "Show model Thinking"
            setTextColor(Color.WHITE)
            isChecked = showThinking
            setOnCheckedChangeListener { _, checked ->
                showThinking = checked
                if (!checked) thinkingViewIfAvailable()?.visibility = View.GONE
                addLog("Thinking display: $checked")
            }
        })
        page.addView(TextView(this).apply {
            text = "Advanced sampler and hardware tuning will be exposed after device validation."
            setTextColor(Color.GRAY)
            textSize = 12f
            setPadding(0, 18, 0, 0)
        })
    }

    private fun thinkingViewIfAvailable(): TextView? = if (::thinkingView.isInitialized) thinkingView else null

    private fun addLog(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$stamp] $message"
        runOnUiThread {
            logLines.add(line)
            if (logLines.size > 500) logLines.removeAt(0)
            if (::logsView.isInitialized) logsView.text = logLines.joinToString("\n")
        }
    }

    private fun consumeToken(token: String) {
        streamBuffer.append(token)
        while (streamBuffer.isNotEmpty()) {
            val text = streamBuffer.toString()
            val marker = if (inThinking) "</think>" else "<think>"
            val idx = text.indexOf(marker)
            if (idx >= 0) {
                appendVisible(text.substring(0, idx), inThinking)
                streamBuffer.delete(0, idx + marker.length)
                inThinking = !inThinking
                addLog(if (inThinking) "Thinking section detected." else "Thinking section completed.")
                continue
            }
            val keep = marker.length - 1
            if (streamBuffer.length > keep) {
                val count = streamBuffer.length - keep
                appendVisible(streamBuffer.substring(0, count), inThinking)
                streamBuffer.delete(0, count)
            }
            break
        }
    }

    private fun appendVisible(value: String, thinking: Boolean) {
        if (value.isEmpty()) return
        if (thinking) {
            if (showThinking && ::thinkingView.isInitialized) {
                thinkingView.visibility = View.VISIBLE
                thinkingView.append(value)
            }
        } else if (::chat.isInitialized) chat.append(value)
    }

    private fun flushStream() {
        if (streamBuffer.isNotEmpty()) {
            appendVisible(streamBuffer.toString(), inThinking)
            streamBuffer.setLength(0)
        }
        inThinking = false
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) return
        if (!loaded) { status.text = "Load a GGUF model first"; return }
        if (generating) { status.text = "A response is already running"; return }
        input.setText("")
        chat.append("\n\nYou: $question\n\nZYVORA: ")
        thinkingView.text = ""
        thinkingView.visibility = View.GONE
        streamBuffer.setLength(0)
        inThinking = false
        generating = true
        status.text = "Generating locally..."
        addLog("Prompt submitted. Mode=$mode")
        val userText = if (mode == "Fast") "$question /no_think" else question
        val prompt = "<|im_start|>user\n$userText<|im_end|>\n<|im_start|>assistant\n"
        worker.execute {
            try {
                val result = NativeEngine.generate(prompt, maxTokens, callbacks)
                runOnUiThread {
                    flushStream()
                    generating = false
                    status.text = "Ready • Local inference"
                    if (result.isBlank()) chat.append("\n[No text returned]")
                }
            } catch (error: Exception) {
                addLog("Generation exception: ${error.message}")
                runOnUiThread { flushStream(); generating = false; status.text = "Generation error" }
            }
        }
    }

    private fun stopGeneration() {
        if (!generating) return
        NativeEngine.stop()
        status.text = "Stopping generation..."
        addLog("Stop requested by user.")
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 41 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        status.text = "Copying model..."
        addLog("Model import started.")
        worker.execute {
            try {
                val target = File(filesDir, "active-model.gguf")
                contentResolver.openInputStream(uri)?.use { source ->
                    target.outputStream().use { destination -> source.copyTo(destination) }
                } ?: throw IllegalStateException("Cannot open selected file")
                addLog("Model copied: ${target.length() / 1024 / 1024} MB")
                runOnUiThread { status.text = "Loading model..." }
                val success = NativeEngine.loadModel(target.absolutePath, contextSize, callbacks)
                runOnUiThread {
                    loaded = success
                    modelName = if (success) "active-model.gguf • ${target.length() / 1024 / 1024} MB" else "Load failed"
                    status.text = if (success) "Model ready • offline" else "Model load failed"
                    if (::modelInfo.isInitialized) modelInfo.text = modelName
                    if (::chat.isInitialized && success) chat.append("\n\n[System] Model loaded and ready.")
                }
                addLog(if (success) "Model load successful." else "Model load failed.")
            } catch (error: Exception) {
                addLog("Model import error: ${error.message}")
                runOnUiThread { status.text = "Model error: ${error.message}" }
            }
        }
    }

    override fun onDestroy() {
        if (generating) NativeEngine.stop()
        worker.execute { if (loaded) NativeEngine.release() }
        worker.shutdown()
        super.onDestroy()
    }
}