package com.example

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.view.WindowInsets
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kotha — Lightweight native Android AI voice assistant (English & Bangla).
 * Pure XML + android.app.Activity with zero Firebase, Play Services, or Compose bloat.
 */
class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var rootContainer: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var tvLangLabel: TextView
    private lateinit var btnLangToggle: View
    private lateinit var btnAccessibilityStatus: View
    private lateinit var viewA11yDot: View
    private lateinit var tvA11yStatus: TextView
    private lateinit var btnClearChat: ImageButton
    private lateinit var lvChat: ListView
    private lateinit var micHaloOuter: View
    private lateinit var micHaloInner: View
    private lateinit var btnMic: ImageButton
    private lateinit var btnStopTts: ImageButton
    private lateinit var tvMicHint: TextView
    private lateinit var etCommand: EditText
    private lateinit var btnSend: ImageButton

    private lateinit var chatAdapter: ChatAdapter
    private val geminiClient = GeminiClient()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isListening = false
    private var useBanglaInput = false
    private var pendingCallTarget: String? = null
    private var pendingFlashlightState: Boolean? = null
    private var pulseAnimator: AnimatorSet? = null

    private val timeFormatter = SimpleDateFormat("hh:mm a", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        applyEdgeToEdgeInsets()
        setupChatList()
        setupListeners()
        initTextToSpeech()
        initSpeechRecognizer()
        updateAccessibilityBadge()
    }

    override fun onResume() {
        super.onResume()
        updateAccessibilityBadge()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        tvStatus = findViewById(R.id.tvStatus)
        tvLangLabel = findViewById(R.id.tvLangLabel)
        btnLangToggle = findViewById(R.id.btnLangToggle)
        btnAccessibilityStatus = findViewById(R.id.btnAccessibilityStatus)
        viewA11yDot = findViewById(R.id.viewA11yDot)
        tvA11yStatus = findViewById(R.id.tvA11yStatus)
        btnClearChat = findViewById(R.id.btnClearChat)
        lvChat = findViewById(R.id.lvChat)
        micHaloOuter = findViewById(R.id.micHaloOuter)
        micHaloInner = findViewById(R.id.micHaloInner)
        btnMic = findViewById(R.id.btnMic)
        btnStopTts = findViewById(R.id.btnStopTts)
        tvMicHint = findViewById(R.id.tvMicHint)
        etCommand = findViewById(R.id.etCommand)
        btnSend = findViewById(R.id.btnSend)
    }

    /**
     * Handles edge-to-edge system bars and soft keyboard insets on Android 7 through Android 14+.
     */
    private fun applyEdgeToEdgeInsets() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        rootContainer.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sysBars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                val bottom = maxOf(sysBars.bottom, ime.bottom)
                view.setPadding(sysBars.left, sysBars.top, sysBars.right, bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    private fun setupChatList() {
        chatAdapter = ChatAdapter(this, mutableListOf())
        lvChat.adapter = chatAdapter
        addAssistantMessage(getString(R.string.welcome_message), speak = false)
    }

    private fun setupListeners() {
        btnMic.setOnClickListener {
            if (isListening) {
                stopListening()
            } else {
                stopSpeaking()
                startVoiceFlow()
            }
        }

        btnStopTts.setOnClickListener {
            stopSpeaking()
        }

        btnLangToggle.setOnClickListener {
            useBanglaInput = !useBanglaInput
            tvLangLabel.text = if (useBanglaInput) getString(R.string.lang_bn) else getString(R.string.lang_en)
            val label = if (useBanglaInput) "Voice set to Bangla (বাংলা)" else "Voice set to English"
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
        }

        btnAccessibilityStatus.setOnClickListener {
            openAccessibilitySettings()
        }

        btnClearChat.setOnClickListener {
            stopSpeaking()
            chatAdapter.clearAll()
            addAssistantMessage(getString(R.string.welcome_message), speak = false)
        }

        btnSend.setOnClickListener {
            submitTypedCommand()
        }

        etCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTypedCommand()
                true
            } else {
                false
            }
        }

        // Quick command chips
        val chipMap = mapOf(
            R.id.chipFlashOn to R.string.chip_flash_on,
            R.id.chipFlashOff to R.string.chip_flash_off,
            R.id.chipBattery to R.string.chip_battery,
            R.id.chipTime to R.string.chip_time,
            R.id.chipDate to R.string.chip_date,
            R.id.chipCamera to R.string.chip_camera,
            R.id.chipScrollDown to R.string.chip_scroll_down,
            R.id.chipNotifications to R.string.chip_notifications
        )
        chipMap.forEach { (viewId, textResId) ->
            findViewById<View>(viewId).setOnClickListener {
                handleCommand(getString(textResId))
            }
        }
    }

    private fun submitTypedCommand() {
        val text = etCommand.text.toString().trim()
        if (text.isEmpty()) return
        etCommand.setText("")
        hideKeyboard()
        stopSpeaking()
        handleCommand(text)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etCommand.windowToken, 0)
    }

    private fun initTextToSpeech() {
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnUiThread {
                        tvStatus.text = getString(R.string.header_subtitle_speaking)
                        btnStopTts.visibility = View.VISIBLE
                    }
                }

                override fun onDone(utteranceId: String?) {
                    runOnUiThread {
                        tvStatus.text = getString(R.string.header_subtitle_ready)
                        btnStopTts.visibility = View.GONE
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runOnUiThread {
                        tvStatus.text = getString(R.string.header_subtitle_ready)
                        btnStopTts.visibility = View.GONE
                    }
                }
            })
        } else {
            isTtsReady = false
        }
    }

    private fun speak(text: String) {
        if (!isTtsReady || text.isBlank()) return
        val engine = tts ?: return

        val wantBangla = CommandParser.isBangla(text)
        if (wantBangla) {
            val bnBd = Locale("bn", "BD")
            val resultBd = engine.setLanguage(bnBd)
            if (resultBd == TextToSpeech.LANG_MISSING_DATA ||
                resultBd == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                val bnIn = Locale("bn", "IN")
                val resultIn = engine.setLanguage(bnIn)
                if (resultIn == TextToSpeech.LANG_MISSING_DATA ||
                    resultIn == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine.setLanguage(Locale.US)
                }
            }
        } else {
            engine.setLanguage(Locale.US)
        }

        val cleanForSpeech = text
            .replace(Regex("[*_#`•]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        engine.setSpeechRate(1.0f)
        engine.speak(cleanForSpeech, TextToSpeech.QUEUE_FLUSH, null, "kotha_${System.currentTimeMillis()}")
    }

    private fun stopSpeaking() {
        tts?.stop()
        btnStopTts.visibility = View.GONE
        if (!isListening) {
            tvStatus.text = getString(R.string.header_subtitle_ready)
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvMicHint.text = getString(R.string.mic_hint_no_speech)
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    setListeningUi(true)
                }

                override fun onBeginningOfSpeech() {
                    tvMicHint.text = if (useBanglaInput) "শুনছি… এখন বলুন" else "Listening… speak now"
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Subtle live reaction to microphone loudness
                    val scale = (1.0f + (rmsdB.coerceIn(0f, 10f) * 0.025f)).coerceIn(1.0f, 1.25f)
                    btnMic.scaleX = scale
                    btnMic.scaleY = scale
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    tvStatus.text = getString(R.string.header_subtitle_thinking)
                }

                override fun onError(error: Int) {
                    setListeningUi(false)
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH ->
                            if (useBanglaInput) "কথা বুঝতে পারিনি, আবার চেষ্টা করুন।" else "Didn't catch that. Please try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "No speech detected. Tap the mic or type below."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech service needs internet. You can also type your command below."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "Microphone permission is required for voice commands."
                        SpeechRecognizer.ERROR_AUDIO ->
                            "Microphone error. Please try again or use the text box."
                        else ->
                            "Voice recognition unavailable right now. Use the text box below."
                    }
                    tvMicHint.text = message
                }

                override fun onResults(results: Bundle?) {
                    setListeningUi(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim()
                    if (!spoken.isNullOrEmpty()) {
                        handleCommand(spoken)
                    } else {
                        tvMicHint.text = getString(R.string.mic_hint_idle)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (!partial.isNullOrBlank()) {
                        tvMicHint.text = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startVoiceFlow() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC_PERMISSION)
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvMicHint.text = getString(R.string.mic_hint_no_speech)
            addAssistantMessage(
                "No built-in speech recognizer was found on this phone. Please type your command in the box below.",
                speak = true
            )
            etCommand.requestFocus()
            return
        }

        if (speechRecognizer == null) {
            initSpeechRecognizer()
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (useBanglaInput) "bn-BD" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            setListeningUi(true)
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            setListeningUi(false)
            tvMicHint.text = getString(R.string.mic_hint_no_speech)
        }
    }

    private fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        setListeningUi(false)
    }

    private fun setListeningUi(listening: Boolean) {
        isListening = listening
        if (listening) {
            btnMic.setBackgroundResource(R.drawable.bg_mic_button_listening)
            btnMic.setImageResource(R.drawable.ic_stop)
            micHaloInner.setBackgroundResource(R.drawable.bg_mic_ring_listening)
            micHaloOuter.setBackgroundResource(R.drawable.bg_mic_ring_listening)
            tvStatus.text = getString(R.string.header_subtitle_listening)
            tvMicHint.text = getString(R.string.mic_hint_listening)
            startPulseAnimation()
        } else {
            btnMic.setBackgroundResource(R.drawable.bg_mic_button_idle)
            btnMic.setImageResource(R.drawable.ic_mic)
            btnMic.scaleX = 1f
            btnMic.scaleY = 1f
            micHaloInner.setBackgroundResource(R.drawable.bg_mic_ring)
            micHaloOuter.setBackgroundResource(R.drawable.bg_mic_ring)
            tvStatus.text = getString(R.string.header_subtitle_ready)
            tvMicHint.text = getString(R.string.mic_hint_idle)
            stopPulseAnimation()
        }
    }

    private fun startPulseAnimation() {
        stopPulseAnimation()
        val innerX = ObjectAnimator.ofFloat(micHaloInner, View.SCALE_X, 1f, 1.24f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            duration = 650
        }
        val innerY = ObjectAnimator.ofFloat(micHaloInner, View.SCALE_Y, 1f, 1.24f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            duration = 650
        }
        val outerX = ObjectAnimator.ofFloat(micHaloOuter, View.SCALE_X, 1f, 1.38f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            duration = 820
        }
        val outerY = ObjectAnimator.ofFloat(micHaloOuter, View.SCALE_Y, 1f, 1.38f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            duration = 820
        }
        val outerAlpha = ObjectAnimator.ofFloat(micHaloOuter, View.ALPHA, 0.55f, 0.12f).apply {
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            duration = 820
        }

        pulseAnimator = AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            playTogether(innerX, innerY, outerX, outerY, outerAlpha)
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        micHaloInner.scaleX = 1f
        micHaloInner.scaleY = 1f
        micHaloOuter.scaleX = 1f
        micHaloOuter.scaleY = 1f
        micHaloOuter.alpha = 0.45f
    }

    private fun handleCommand(input: String) {
        addUserMessage(input)
        val banglaMode = useBanglaInput || CommandParser.isBangla(input)

        when (val cmd = CommandParser.parse(input)) {
            is VoiceCommand.Flashlight -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M &&
                    checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingFlashlightState = cmd.turnOn
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA_PERMISSION)
                } else {
                    val reply = SystemActions.setFlashlight(this, cmd.turnOn)
                    addAssistantMessage(reply, speak = true)
                }
            }

            is VoiceCommand.TellTime -> {
                addAssistantMessage(SystemActions.getTimeReply(banglaMode), speak = true)
            }

            is VoiceCommand.TellDate -> {
                addAssistantMessage(SystemActions.getDateReply(banglaMode), speak = true)
            }

            is VoiceCommand.TellBattery -> {
                addAssistantMessage(SystemActions.getBatteryReply(this, banglaMode), speak = true)
            }

            is VoiceCommand.OpenApp -> {
                val reply = SystemActions.openAppByName(this, cmd.appName)
                addAssistantMessage(reply, speak = true)
            }

            is VoiceCommand.Call -> {
                handleCallCommand(cmd.target)
            }

            is VoiceCommand.ScrollDown -> {
                runAccessibilityAction(
                    action = { it.scrollDown() },
                    successText = if (banglaMode) "নিচে স্ক্রল করছি।" else "Scrolling down."
                )
            }

            is VoiceCommand.ScrollUp -> {
                runAccessibilityAction(
                    action = { it.scrollUp() },
                    successText = if (banglaMode) "উপরে স্ক্রল করছি।" else "Scrolling up."
                )
            }

            is VoiceCommand.GoBack -> {
                runAccessibilityAction(
                    action = { it.performBack() },
                    successText = if (banglaMode) "পিছনে যাচ্ছি।" else "Going back."
                )
            }

            is VoiceCommand.GoHome -> {
                runAccessibilityAction(
                    action = { it.performHome() },
                    successText = if (banglaMode) "হোম স্ক্রিনে যাচ্ছি।" else "Going home."
                )
            }

            is VoiceCommand.OpenNotifications -> {
                runAccessibilityAction(
                    action = { it.openNotifications() },
                    successText = if (banglaMode) "নোটিফিকেশন খুলছি।" else "Opening notifications."
                )
            }

            is VoiceCommand.ShowHelp -> {
                addAssistantMessage(getString(R.string.welcome_message), speak = false)
            }

            is VoiceCommand.AskGemini -> {
                askGemini(cmd.prompt, banglaMode)
            }
        }
    }

    private fun handleCallCommand(target: String) {
        val hasCallPerm = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val hasContactsPerm = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val looksLikeNumber = target.replace(Regex("[\\s\\-()]+"), "")
            .matches(Regex("^\\+?[0-9*#]{3,}$"))

        val needed = mutableListOf<String>()
        if (!hasCallPerm) needed.add(Manifest.permission.CALL_PHONE)
        if (!looksLikeNumber && !hasContactsPerm) needed.add(Manifest.permission.READ_CONTACTS)

        if (needed.isNotEmpty()) {
            pendingCallTarget = target
            requestPermissions(needed.toTypedArray(), REQ_CALL_PERMISSION)
            return
        }

        val number = SystemActions.resolvePhoneNumber(this, target, hasContactsPerm)
        if (number == null) {
            addAssistantMessage(
                "I could not find a phone number for \"$target\". Try saying the full number.",
                speak = true
            )
            return
        }

        val placed = SystemActions.placeCall(this, number, useDirectCall = hasCallPerm)
        if (placed) {
            addAssistantMessage("Calling $target…", speak = true)
        } else {
            addAssistantMessage("Could not start a phone call on this device.", speak = true)
        }
    }

    private fun runAccessibilityAction(
        action: (MyAccessibilityService) -> Boolean,
        successText: String
    ) {
        val service = MyAccessibilityService.instance
        if (service == null) {
            addAssistantMessage(
                "Please turn on \"Kotha Screen Control\" in Settings → Accessibility first. Opening settings now.",
                speak = true
            )
            openAccessibilitySettings()
            return
        }
        val ok = action(service)
        if (ok) {
            addAssistantMessage(successText, speak = true)
        } else {
            addAssistantMessage("Could not perform that screen action right now.", speak = true)
        }
    }

    private fun askGemini(prompt: String, preferBangla: Boolean) {
        tvStatus.text = getString(R.string.header_subtitle_thinking)
        addAssistantMessage(if (preferBangla) "ভাবছি…" else "Thinking…", speak = false)

        geminiClient.ask(prompt, preferBangla) { reply, _ ->
            tvStatus.text = getString(R.string.header_subtitle_ready)
            chatAdapter.replaceLastAssistant(reply, currentTimeLabel())
            scrollChatToBottom()
            speak(reply)
        }
    }

    private fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            startActivity(intent)
            Toast.makeText(
                this,
                "Turn ON \"Kotha Screen Control\"",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Cannot open Accessibility Settings", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateAccessibilityBadge() {
        val enabled = MyAccessibilityService.isServiceEnabled(this)
        viewA11yDot.setBackgroundResource(
            if (enabled) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off
        )
        tvA11yStatus.text = getString(if (enabled) R.string.a11y_on else R.string.a11y_off)
        tvA11yStatus.setTextColor(
            getColor(if (enabled) R.color.status_online else R.color.text_secondary)
        )
    }

    private fun addUserMessage(text: String) {
        chatAdapter.addMessage(ChatMessage(text, isUser = true, timestamp = currentTimeLabel()))
        scrollChatToBottom()
    }

    private fun addAssistantMessage(text: String, speak: Boolean) {
        chatAdapter.addMessage(ChatMessage(text, isUser = false, timestamp = currentTimeLabel()))
        scrollChatToBottom()
        if (speak) {
            speak(text)
        }
    }

    private fun scrollChatToBottom() {
        lvChat.post {
            if (chatAdapter.count > 0) {
                lvChat.setSelection(chatAdapter.count - 1)
            }
        }
    }

    private fun currentTimeLabel(): String = timeFormatter.format(Date())

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_MIC_PERMISSION -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    startVoiceFlow()
                } else {
                    addAssistantMessage(
                        "Microphone permission denied. You can still type commands in the box below.",
                        speak = false
                    )
                }
            }

            REQ_CALL_PERMISSION -> {
                val target = pendingCallTarget ?: return
                pendingCallTarget = null
                val hasCallPerm = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                val hasContactsPerm = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                val number = SystemActions.resolvePhoneNumber(this, target, hasContactsPerm)
                if (number != null) {
                    val ok = SystemActions.placeCall(this, number, useDirectCall = hasCallPerm)
                    if (ok) {
                        val msg = if (hasCallPerm) "Calling $target…" else "Opening dialer for $target."
                        addAssistantMessage(msg, speak = true)
                    }
                } else {
                    addAssistantMessage(
                        "Could not look up \"$target\". Allow Contacts permission or say the phone number.",
                        speak = true
                    )
                }
            }

            REQ_CAMERA_PERMISSION -> {
                val turnOn = pendingFlashlightState ?: return
                pendingFlashlightState = null
                val reply = SystemActions.setFlashlight(this, turnOn)
                addAssistantMessage(reply, speak = true)
            }
        }
    }

    override fun onDestroy() {
        stopPulseAnimation()
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        geminiClient.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val REQ_MIC_PERMISSION = 1001
        private const val REQ_CALL_PERMISSION = 1002
        private const val REQ_CAMERA_PERMISSION = 1003
    }
}
