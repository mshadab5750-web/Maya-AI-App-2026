package com.mayaassistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val worker = Executors.newSingleThreadExecutor()
    private val chatHistory = mutableListOf<Pair<String, String>>()
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var listening = false
    private var requestInFlight = false
    private var isHindi = true
    private lateinit var transcript: TextView
    private lateinit var conversation: LinearLayout
    private lateinit var conversationScroll: ScrollView
    private lateinit var languageButton: Button
    private lateinit var micOrb: MicOrbView
    private lateinit var messageInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.rgb(9, 11, 18)
        window.navigationBarColor = Color.rgb(9, 11, 18)
        textToSpeech = TextToSpeech(this, this)
        val screen = createScreen()
        screen.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(
                dp(20) + insets.systemWindowInsetLeft,
                dp(12) + insets.systemWindowInsetTop,
                dp(20) + insets.systemWindowInsetRight,
                dp(12) + insets.systemWindowInsetBottom
            )
            insets
        }
        setContentView(screen)
        addMessage(
            "Maya",
            "नमस्ते! मैं माया हूँ। बोलिए या संदेश लिखिए।\nHi! I'm Maya. Speak or type a message.",
            fromMaya = true
        )
    }

    private fun createScreen(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            setBackgroundColor(Color.rgb(9, 11, 18))
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(label("MAYA", 22f, Color.WHITE, bold = true))
        titleBlock.addView(label("PERSONAL AI ASSISTANT", 10f, 0xFF8993AA.toInt()))
        heading.addView(titleBlock, LinearLayout.LayoutParams(0, dp(52), 1f))
        languageButton = Button(this).apply {
            text = "हिंदी"
            setTextColor(0xFFCCBFFF.toInt())
            textSize = 12f
            isAllCaps = false
            background = rounded(0xFF191B2A.toInt(), 18f)
            setOnClickListener {
                isHindi = !isHindi
                text = if (isHindi) "हिंदी" else "ENGLISH"
                transcript.text = if (isHindi) "सुनने के लिए टैप करें" else "Tap to start listening"
            }
        }
        heading.addView(languageButton, LinearLayout.LayoutParams(dp(96), dp(42)))
        page.addView(heading)

        val orbPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
        }
        micOrb = MicOrbView(this).apply {
            contentDescription = "Maya microphone. Tap to start listening."
            isClickable = true
            setOnClickListener { toggleListening() }
        }
        orbPanel.addView(micOrb, LinearLayout.LayoutParams(dp(174), dp(174)))
        transcript = label("सुनने के लिए टैप करें", 13f, 0xFFB4BCD0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(4))
        }
        orbPanel.addView(transcript)
        page.addView(orbPanel)

        val quickActions = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf("YouTube", "WhatsApp", "Instagram", "Camera").forEach { app ->
            val chip = Button(this).apply {
                text = app
                textSize = 12f
                isAllCaps = false
                setTextColor(0xFFD8DDF0.toInt())
                background = rounded(0xFF171B28.toInt(), 18f)
                setOnClickListener { openApp(app) }
            }
            chips.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(42)
            ).apply { marginEnd = dp(8) })
        }
        quickActions.addView(chips)
        page.addView(quickActions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48)
        ))

        conversation = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }
        conversationScroll = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            addView(conversation)
        }
        page.addView(conversationScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(5), 0)
            background = rounded(0xFF171B28.toInt(), 24f)
        }
        messageInput = EditText(this).apply {
            hint = "Message Maya…"
            setHintTextColor(0xFF778198.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 3
            setPadding(dp(8), dp(10), dp(4), dp(10))
            background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    sendTypedMessage()
                    true
                } else false
            }
        }
        composer.addView(messageInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        val send = Button(this).apply {
            text = "↑"
            textSize = 20f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(0xFF7056D9.toInt(), 18f)
            contentDescription = "Send message"
            setOnClickListener { sendTypedMessage() }
        }
        composer.addView(send, LinearLayout.LayoutParams(dp(46), dp(42)))
        page.addView(composer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56)
        ).apply { bottomMargin = dp(5) })

        return page
    }

    private fun toggleListening() {
        if (listening) {
            speechRecognizer?.cancel()
            listening = false
            updateListening(false)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showStatus("Speech recognition is unavailable on this device.")
            return
        }
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                    it.setRecognitionListener(recognitionListener)
                }
            }
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isHindi) "hi-IN" else "en-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, if (isHindi) "hi-IN" else "en-IN")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            speechRecognizer?.startListening(speechIntent)
            listening = true
            updateListening(true)
        } catch (_: SecurityException) {
            showStatus("Microphone permission is required to listen.")
        } catch (_: RuntimeException) {
            showStatus("Could not start speech recognition. Please try again.")
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            transcript.text = if (isHindi) "सुन रही हूँ…" else "Listening…"
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            listening = false
            updateListening(false)
        }

        override fun onError(error: Int) {
            listening = false
            updateListening(false)
            transcript.text = if (isHindi) "फिर से टैप करके बोलें" else "Tap and try again"
            if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                error != SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            ) {
                showStatus("Speech recognition failed. Check your connection and try again.")
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false
            updateListening(false)
            val phrase = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (phrase.isNullOrBlank()) {
                showStatus("I didn't catch that. Please try again.")
            } else {
                handleUserMessage(phrase)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val phrase = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!phrase.isNullOrBlank()) transcript.text = phrase
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun sendTypedMessage() {
        val message = messageInput.text.toString().trim()
        if (message.isEmpty()) return
        messageInput.text.clear()
        handleUserMessage(message)
    }

    private fun handleUserMessage(rawMessage: String) {
        val message = rawMessage.trim().take(MAX_MESSAGE_LENGTH)
        if (message.isEmpty()) return
        addMessage("You", message, fromMaya = false)
        val wakePhrase = message.lowercase(Locale.ROOT).trimEnd(',', '.', '!', '?', ' ')
        if (wakePhrase == "maya" || wakePhrase == "माया" || wakePhrase == "hey maya") {
            val reply = if (isHindi) "हाँ, बताइए।" else "I'm listening. What can I do for you?"
            addMessage("Maya", reply, fromMaya = true)
            speak(reply)
            return
        }
        if (tryHandleAppCommand(message)) return

        if (BuildConfig.BACKEND_BASE_URL == DEFAULT_BACKEND_URL) {
            addMessage(
                "Maya",
                "Connect a deployed HTTPS backend by setting mayaBackendUrl in local.properties. See README.md.",
                fromMaya = true
            )
            speak("Please connect the Maya backend first.")
            return
        }
        if (!Uri.parse(BuildConfig.BACKEND_BASE_URL).scheme.equals("https", ignoreCase = true)) {
            addMessage("Maya", "The backend URL must use HTTPS.", fromMaya = true)
            return
        }
        if (requestInFlight) {
            showStatus("Please wait for Maya's current reply.")
            return
        }

        val history = chatHistory.takeLast(MAX_CONTEXT_MESSAGES)
        chatHistory.add("user" to message)
        trimChatHistory()
        requestInFlight = true
        transcript.text = if (isHindi) "सोच रही हूँ…" else "Thinking…"
        worker.execute {
            val result = requestAssistantReply(message, history)
            runOnUiThread {
                requestInFlight = false
                transcript.text = if (isHindi) "सुनने के लिए टैप करें" else "Tap to start listening"
                result.fold(
                    onSuccess = { reply ->
                        chatHistory.add("assistant" to reply)
                        trimChatHistory()
                        addMessage("Maya", reply, fromMaya = true)
                        speak(reply)
                    },
                    onFailure = { error ->
                        if (chatHistory.lastOrNull() == ("user" to message)) {
                            chatHistory.removeAt(chatHistory.lastIndex)
                        }
                        addMessage("Maya", error.message ?: "The assistant is unavailable right now.", fromMaya = true)
                    }
                )
            }
        }
    }

    private fun requestAssistantReply(
        message: String,
        history: List<Pair<String, String>>
    ): Result<String> = runCatching {
        val base = BuildConfig.BACKEND_BASE_URL.trimEnd('/')
        val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 25_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val historyJson = JSONArray()
            history.forEach { (role, content) ->
                historyJson.put(JSONObject().put("role", role).put("content", content))
            }
            val body = JSONObject()
                .put("message", message)
                .put("history", historyJson)
                .toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw IllegalStateException(
                    when (statusCode) {
                        429 -> "Maya is busy right now. Please try again shortly."
                        in 500..599 -> "The Maya service is temporarily unavailable."
                        else -> "Maya couldn't process that request. Check the backend setup."
                    }
                )
            }
            JSONObject(payload).optString("reply").trim().ifEmpty {
                throw IllegalStateException("Maya returned an empty reply.")
            }
        } finally {
            connection.disconnect()
        }
    }.recoverCatching { error ->
        if (error is IllegalStateException) throw error
        throw IllegalStateException("Couldn't reach Maya. Check your internet connection and try again.")
    }

    private fun tryHandleAppCommand(message: String): Boolean {
        val normalized = message.lowercase(Locale.ROOT).trim()
            .removePrefix("maya")
            .replace(Regex("^[,.:;\\s]+"), "")
            .trim()
        val isLaunchCommand = listOf(
            "open ", "launch ", "start ", "show ", "खोलो", "खोल ", "चालू करो"
        ).any(normalized::startsWith) ||
            listOf("खोलो", "खोल ", "खोलना", "चालू करो").any(normalized::contains)
        if (!isLaunchCommand) return false

        val apps = listOf(
            "WhatsApp" to listOf("whatsapp", "व्हाट्सएप", "व्हाट्सऐप"),
            "YouTube" to listOf("youtube", "यूट्यूब"),
            "Instagram" to listOf("instagram", "इंस्टाग्राम"),
            "Facebook" to listOf("facebook", "फेसबुक"),
            "Chrome" to listOf("chrome", "क्रोम"),
            "Camera" to listOf("camera", "कैमरा")
        )
        val app = apps.firstOrNull { (_, aliases) ->
            aliases.any(normalized::contains)
        }?.first ?: return false
        openApp(app)
        return true
    }

    private fun openApp(name: String) {
        val intent = when (name) {
            "WhatsApp" -> packageIntent("com.whatsapp")
            "YouTube" -> packageIntent("com.google.android.youtube")
            "Instagram" -> packageIntent("com.instagram.android")
            "Facebook" -> packageIntent("com.facebook.katana")
            "Chrome" -> packageIntent("com.android.chrome")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
            "Camera" -> Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
            else -> null
        }
        if (intent == null) {
            showStatus("$name is not installed.")
            addMessage("Maya", "$name isn't installed on this device.", fromMaya = true)
            return
        }
        try {
            startActivity(intent)
            addMessage("Maya", "Opening $name.", fromMaya = true)
            speak("Opening $name.")
        } catch (_: ActivityNotFoundException) {
            showStatus("Couldn't open $name. Check that the app is installed.")
        } catch (_: SecurityException) {
            showStatus("Android blocked access to $name.")
        }
    }

    private fun packageIntent(packageName: String): Intent? =
        packageManager.getLaunchIntentForPackage(packageName)

    private fun trimChatHistory() {
        while (chatHistory.size > MAX_CONTEXT_MESSAGES) chatHistory.removeAt(0)
    }

    private fun addMessage(author: String, message: String, fromMaya: Boolean) {
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = rounded(
                if (fromMaya) 0xFF171C2C.toInt() else 0xFF302653.toInt(),
                17f
            )
        }
        bubble.addView(label(author.uppercase(Locale.ROOT), 9f, 0xFF9E8BFF.toInt(), bold = true))
        bubble.addView(label(message, 14f, 0xFFF0F2F9.toInt()).apply {
            setPadding(0, dp(3), 0, 0)
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromMaya) Gravity.START else Gravity.END
            addView(bubble, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                width = ViewGroup.LayoutParams.WRAP_CONTENT
                marginStart = if (fromMaya) 0 else dp(34)
                marginEnd = if (fromMaya) dp(34) else 0
                bottomMargin = dp(9)
            })
        }
        conversation.addView(row)
        while (conversation.childCount > 40) conversation.removeViewAt(0)
        conversationScroll.post { conversationScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun updateListening(active: Boolean) {
        micOrb.setListening(active)
        transcript.text = when {
            active && isHindi -> "सुन रही हूँ…"
            active -> "Listening…"
            isHindi -> "सुनने के लिए टैप करें"
            else -> "Tap to start listening"
        }
    }

    private fun showStatus(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(Locale.forLanguageTag("hi-IN"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech?.setLanguage(Locale.US)
            }
            val femaleHindiVoice = textToSpeech?.voices?.firstOrNull {
                it.locale.language == "hi" && it.name.contains("female", ignoreCase = true)
            }
            if (femaleHindiVoice != null) textToSpeech?.voice = femaleHindiVoice
        } else {
            showStatus("Text-to-speech is unavailable on this device.")
        }
    }

    private fun speak(message: String) {
        val engine = textToSpeech ?: return
        val locale = Locale.forLanguageTag(if (isHindi) "hi-IN" else "en-IN")
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        val preferredVoice = engine.voices?.firstOrNull {
            it.locale.language == locale.language && it.name.contains("female", ignoreCase = true)
        }
        if (preferredVoice != null) engine.voice = preferredVoice
        engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "maya-${System.nanoTime()}")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                toggleListening()
            } else {
                showStatus("Allow microphone access in Settings to use voice commands.")
            }
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun rounded(color: Int, radiusDp: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp.toInt()).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private inner class MicOrbView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var pulse = 0f
        private var pulseAnimator: android.animation.ValueAnimator? = null
        private var active = false

        fun setListening(value: Boolean) {
            active = value
            pulseAnimator?.cancel()
            pulseAnimator = if (value) {
                android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1_500
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        pulse = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = width.coerceAtMost(height) * 0.30f
            val accent = if (active) 0xFF67E8F9.toInt() else 0xFFA78BFA.toInt()

            if (active) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1).toFloat()
                paint.color = 0x5567E8F9
                canvas.drawCircle(cx, cy, radius + dp(14) + pulse * dp(10), paint)
                canvas.drawCircle(cx, cy, radius + dp(24) + (1f - pulse) * dp(10), paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1).toFloat()
                paint.color = 0x338F83CF
                canvas.drawCircle(cx, cy, radius + dp(17), paint)
                canvas.drawCircle(cx, cy, radius + dp(27), paint)
            }

            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                cx, cy, radius * 1.8f,
                intArrayOf(if (active) 0x5567E8F9 else 0x55A78BFA, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius * 1.8f, paint)
            paint.shader = null
            paint.color = if (active) 0xFF152A35.toInt() else 0xFF1E1A37.toInt()
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2).toFloat()
            paint.color = accent
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.FILL
            paint.color = accent
            canvas.drawCircle(cx, cy, dp(5).toFloat(), paint)
            paint.color = 0xFFEDEBFF.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(12).toFloat()
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            canvas.drawText("MAYA", cx, cy + radius + dp(24), paint)
        }
    }

    companion object {
        private const val REQUEST_AUDIO = 101
        private const val MAX_MESSAGE_LENGTH = 2_000
        private const val MAX_CONTEXT_MESSAGES = 8
        private const val DEFAULT_BACKEND_URL = "https://api.example.com"
    }
}
