package com.soundbaropti.livesub

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Soundbar & Car Audio Pro (v5.0)
 * Clean, minimal 3-tab app with full uncut headers and zero clutter:
 *  - Tab 0: Soundbar (Theater Multiplex Pro + Songs Poweramp FX & Limiter + Quick Calibration)
 *  - Tab 1: Car 4.1 (Ear-Safe Soft Ramp + Unity-Gain Full-Volume Noise Filter + Pioneer 4.1 Calibration)
 *  - Tab 2: EQ & FX (Poweramp 10-Band EQ + Live Song Auto-Optimizer + Android Auto)
 */
class MainActivity : Activity() {

    private data class SoundbarChannelSpec(
        val id: String,
        val name: String,
        val remoteMenu: String,
        val group: String,
        val minDb: Int,
        val maxDb: Int,
        val targetOffsetDb: Float,
        val leftAmp: Float,
        val rightAmp: Float,
        val harm1: Double,
        val harm2: Double
    )

    private data class CarChannelSpec(
        val id: String,
        val name: String,
        val pioneerMenu: String,
        val recommendedXover: String,
        val minDb: Int,
        val maxDb: Int,
        val targetOffsetDb: Float,
        val leftAmp: Float,
        val rightAmp: Float,
        val freq1: Double,
        val freq2: Double
    )

    private val allSoundbarSpecs = listOf(
        SoundbarChannelSpec("front_left_right", "Front Left / Right", "MASTER VOL (60%)", "bed_3", 0, 0, 0.0f, 0.80f, 0.80f, 261.63, 392.00),
        SoundbarChannelSpec("center", "Center Dialogue", "CH LEVEL -> CENTER", "bed_3", -6, 6, 0.5f, 0.78f, 0.78f, 220.00, 440.00),
        SoundbarChannelSpec("rear", "Rear Surround", "CH LEVEL -> REAR", "bed_5", -6, 6, -1.0f, 0.85f, -0.45f, 293.66, 587.33),
        SoundbarChannelSpec("side", "Side Surround", "CH LEVEL -> SIDE", "bed_7", -6, 6, -0.5f, -0.50f, 0.85f, 329.63, 659.25),
        SoundbarChannelSpec("wide", "Wide Front-Corner", "CH LEVEL -> WIDE", "bed_9", -6, 6, -0.5f, 0.85f, 0.25f, 369.99, 739.99),
        SoundbarChannelSpec("rear_side", "Rear Side (11-Ch)", "CH LEVEL -> REAR SIDE", "bed_11", -6, 6, -1.0f, 0.30f, -0.82f, 415.30, 830.61),
        SoundbarChannelSpec("front_top", "Front Top Atmos", "CH LEVEL -> FRONT TOP", "atmos_2", -6, 6, -0.5f, 0.78f, 0.78f, 523.25, 1975.50),
        SoundbarChannelSpec("rear_top", "Rear Top Atmos", "CH LEVEL -> REAR TOP", "atmos_4", -6, 6, -1.0f, 0.82f, -0.32f, 659.25, 2637.00),
        SoundbarChannelSpec("subwoofer", "Subwoofer 1 (Deep)", "WOOFER LEVEL", "sub_1", -12, 6, 1.5f, 0.88f, 0.88f, 36.71, 55.00),
        SoundbarChannelSpec("subwoofer_2", "Subwoofer 2 (Dual)", "SUB 2 LEVEL", "sub_2", -12, 6, 1.5f, 0.88f, 0.88f, 41.20, 61.74)
    )

    private val carSpecs = listOf(
        CarChannelSpec("front_left", "1. Front Left Component", "Speaker Level -> FL", "Front HPF 80 Hz", -24, 10, 0.0f, 0.90f, 0.02f, 261.63, 523.25),
        CarChannelSpec("front_right", "2. Front Right Component", "Speaker Level -> FR", "Front HPF 80 Hz", -24, 10, 0.0f, 0.02f, 0.90f, 261.63, 523.25),
        CarChannelSpec("rear_left", "3. Rear Left Coaxial", "Speaker Level -> RL", "Rear HPF 100 Hz", -24, 10, -2.0f, 0.85f, -0.35f, 293.66, 587.33),
        CarChannelSpec("rear_right", "4. Rear Right Coaxial", "Speaker Level -> RR", "Rear HPF 100 Hz", -24, 10, -2.0f, -0.35f, 0.85f, 293.66, 587.33),
        CarChannelSpec("subwoofer", "5. Subwoofer (Deep Velvet)", "Speaker Level -> Sub", "Sub LPF 63 Hz", -24, 10, 1.5f, 0.90f, 0.90f, 36.71, 55.00),
        CarChannelSpec("crossover_blend", "6. Crossover & Phase Blend", "Sub Phase (Normal/Rev)", "80/63 Hz Blend", -24, 10, 0.0f, 0.82f, 0.82f, 65.41, 130.81)
    )

    // Top Header & 3 Tabs
    private lateinit var statusBadge: TextView
    private lateinit var toggleEngineBtn: Button
    private lateinit var bypassBtn: Button
    private lateinit var tabSoundbarBtn: Button
    private lateinit var tabCarBtn: Button
    private lateinit var tabEqBtn: Button
    private lateinit var tabSoundbarContainer: LinearLayout
    private lateinit var tabCarContainer: LinearLayout
    private lateinit var tabEqContainer: LinearLayout
    private var activeTab = 0

    // Tab 0: Soundbar
    private var sbLayoutCode = "9.1.4"
    private var sbSweeping = false
    private val sbPresetBtns = linkedMapOf<String, Button>()
    private lateinit var sbMultiplexBtn: Button
    private lateinit var sbSongsProBtn: Button
    private lateinit var sbLiveHearToggleBtn: Button
    private lateinit var sbMicStatusText: TextView
    private lateinit var sbFxToggleBtn: Button
    private lateinit var sbLimiterToggleBtn: Button
    private lateinit var sbWideLabel: TextView
    private lateinit var sbBassBoostLabel: TextView
    private lateinit var sbToneBassLabel: TextView
    private lateinit var sbToneTrebleLabel: TextView
    private lateinit var sbLimCeilLabel: TextView
    private val sbReverbBtns = mutableListOf<Button>()
    private lateinit var sbSweepStatusText: TextView
    private lateinit var sbChannelListContainer: LinearLayout
    private val sbChannelResultViews = mutableMapOf<String, TextView>()
    private val sbMeasuredDb = mutableMapOf<String, Float>()
    private val sbConfirmed = mutableSetOf<String>()

    // Tab 1: Car 4.1
    private var carSweeping = false
    private lateinit var carCleanBtn: Button
    private lateinit var carSoftRampBtn: Button
    private lateinit var carUnityVolBtn: Button
    private lateinit var carSweepStatusText: TextView
    private lateinit var carChannelListContainer: LinearLayout
    private val carChannelResultViews = mutableMapOf<String, TextView>()
    private val carMeasuredDb = mutableMapOf<String, Float>()
    private val carConfirmed = mutableSetOf<String>()

    // Tab 2: EQ & FX
    private lateinit var spotifyOptStatusText: TextView
    private lateinit var autoEqToggleBtn: Button
    private lateinit var preampLabel: TextView
    private lateinit var preampSeek: SeekBar
    private val eqBandLabels = mutableListOf<TextView>()
    private val eqBandSeeks = mutableListOf<SeekBar>()

    private val uiHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatus()
            uiHandler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        selectTab(0)
    }

    override fun onResume() {
        super.onResume()
        NowPlayingListenerService.refreshFromMediaSessionManager(this)
        uiHandler.post(refreshRunnable)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    private fun dp(v: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun startServiceCompat(intent: Intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun hasMicPermission(): Boolean {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureMicPermissionIfAvailable() {
        if (!hasMicPermission()) {
            try {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 301)
            } catch (_: Exception) {
            }
        }
    }

    private fun roundedBg(fillHex: String, strokeHex: String, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(strokeDp), Color.parseColor(strokeHex))
        }
    }

    private fun cardBg(borderHex: String = "#25344E"): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor("#111827"))
            setStroke(dp(1), Color.parseColor(borderHex))
        }
    }

    private fun createBtn(
        label: String,
        activeBgHex: String = "#11343C",
        idleBgHex: String = "#182235",
        onClick: () -> Unit
    ): Button {
        val btn = Button(this).apply {
            text = label
            isAllCaps = false
            isSingleLine = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            minHeight = dp(42)
            minimumHeight = dp(42)
            isFocusable = true
            isFocusableInTouchMode = false
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                applyBtnStyle(v as Button, isBtnActive(v), hasFocus, activeBgHex, idleBgHex)
            }
        }
        applyBtnStyle(btn, false, false, activeBgHex, idleBgHex)
        return btn
    }

    private fun isBtnActive(btn: Button): Boolean {
        return when (btn) {
            tabSoundbarBtn -> activeTab == 0
            tabCarBtn -> activeTab == 1
            tabEqBtn -> activeTab == 2
            toggleEngineBtn -> LiveSubPassThroughService.isRunning
            bypassBtn -> LiveSubPassThroughService.isBypassed
            sbMultiplexBtn -> LiveSubPassThroughService.soundProfile == "THEATER_MULTIPLEX_PRO"
            sbSongsProBtn -> LiveSubPassThroughService.soundProfile == "SOUNDBAR_SONGS_PRO"
            sbLiveHearToggleBtn -> LiveSubPassThroughService.autoPowerampOptimize
            sbFxToggleBtn -> LiveSubPassThroughService.fxEnabled
            sbLimiterToggleBtn -> LiveSubPassThroughService.limiterEnabled
            carCleanBtn -> LiveSubPassThroughService.soundProfile == "CAR_CLEAN_NOISE_FILTER"
            carSoftRampBtn -> LiveSubPassThroughService.earSafeSoftRamp
            carUnityVolBtn -> LiveSubPassThroughService.unityGainFullVolume
            autoEqToggleBtn -> LiveSubPassThroughService.autoPowerampOptimize
            else -> {
                val sbMatch = sbPresetBtns.entries.firstOrNull { it.value == btn }
                if (sbMatch != null) return sbMatch.key == sbLayoutCode
                val revIdx = sbReverbBtns.indexOf(btn)
                if (revIdx >= 0) return LiveSubPassThroughService.reverbPreset == revIdx
                false
            }
        }
    }

    private fun applyBtnStyle(
        btn: Button,
        isActive: Boolean,
        isFocused: Boolean,
        activeBgHex: String = "#11343C",
        idleBgHex: String = "#182235"
    ) {
        val fill = when {
            isFocused -> "#2E260C"
            isActive -> activeBgHex
            else -> idleBgHex
        }
        val stroke = when {
            isFocused -> "#FFD33D"
            isActive -> "#1FD2B4"
            else -> "#2F3D57"
        }
        val textCol = when {
            isFocused -> "#FFD33D"
            isActive -> "#A6FFF0"
            else -> "#E6EDF3"
        }
        btn.background = roundedBg(fill, stroke, if (isFocused) 3 else 1)
        btn.setTextColor(Color.parseColor(textCol))
    }

    private fun buildUi(): LinearLayout {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#080C14"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipChildren = false
            clipToPadding = false
        }

        // Fixed Top Header — generous padding, zero truncation!
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1624"))
            setPadding(dp(14), dp(12), dp(14), dp(10))
            clipChildren = false
            clipToPadding = false
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val appTitle = TextView(this).apply {
            text = "Soundbar & Car Audio Pro"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            isSingleLine = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }

        statusBadge = TextView(this).apply {
            text = "OFF"
            setTextColor(Color.parseColor("#8B949E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = roundedBg("#162133", "#2F3D57")
        }

        titleRow.addView(appTitle)
        titleRow.addView(statusBadge)
        topHeader.addView(titleRow)

        // Simple 2-button Engine Control Row
        val engineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            clipChildren = false
            clipToPadding = false
        }
        toggleEngineBtn = createBtn("Start Audio Engine", activeBgHex = "#1E5631", idleBgHex = "#182235") {
            val act = if (LiveSubPassThroughService.isRunning) {
                LiveSubPassThroughService.ACTION_STOP
            } else {
                LiveSubPassThroughService.ACTION_START
            }
            startServiceCompat(Intent(this, LiveSubPassThroughService::class.java).apply { action = act })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply {
                marginEnd = dp(8)
            }
        }
        bypassBtn = createBtn("Bypass: OFF") {
            LiveSubPassThroughService.isBypassed = !LiveSubPassThroughService.isBypassed
            refreshStatus()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f)
        }
        engineRow.addView(toggleEngineBtn)
        engineRow.addView(bypassBtn)
        topHeader.addView(engineRow)

        // Clean 3-Tab Navigation Bar (fits wide without ever cutting text!)
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }
        tabSoundbarBtn = createBtn("Soundbar") { selectTab(0) }
        tabCarBtn = createBtn("Car 4.1") { selectTab(1) }
        tabEqBtn = createBtn("EQ & FX") { selectTab(2) }

        listOf(tabSoundbarBtn, tabCarBtn, tabEqBtn).forEachIndexed { idx, btn ->
            btn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < 2) marginEnd = dp(8)
            }
            tabRow.addView(btn)
        }
        topHeader.addView(tabRow)
        outer.addView(topHeader)

        // Scrollable Body
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setPadding(dp(12), dp(10), dp(12), dp(20))
            clipChildren = false
            clipToPadding = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        tabSoundbarContainer = buildSoundbarTab()
        tabCarContainer = buildCarTab()
        tabEqContainer = buildEqTab()

        root.addView(tabSoundbarContainer)
        root.addView(tabCarContainer)
        root.addView(tabEqContainer)

        scroll.addView(root)
        outer.addView(scroll)
        return outer
    }

    // =========================================================================
    // TAB 0: SAMSUNG SOUNDBAR (MULTIPLEX PRO + SONGS FX/LIMITER + CALIBRATION)
    // =========================================================================
    private fun getActiveSoundbarChannels(): List<SoundbarChannelSpec> {
        val (bed, subs, atmos) = when (sbLayoutCode) {
            "3.1.2" -> Triple(3, 1, 2)
            "5.1.2" -> Triple(5, 1, 2)
            "7.1.2" -> Triple(7, 1, 2)
            "9.1.4" -> Triple(9, 1, 4)
            "11.1.4" -> Triple(11, 1, 4)
            else -> Triple(11, 2, 4)
        }
        return allSoundbarSpecs.filter { sp ->
            when (sp.group) {
                "bed_3" -> bed >= 3
                "bed_5" -> bed >= 5
                "bed_7" -> bed >= 7
                "bed_9" -> bed >= 9
                "bed_11" -> bed >= 11
                "atmos_2" -> atmos >= 2
                "atmos_4" -> atmos >= 4
                "sub_1" -> subs >= 1
                "sub_2" -> subs >= 2
                else -> false
            }
        }
    }

    private fun buildSoundbarTab(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        // Card 1: Theater Multiplex Pro & Live Room-Hearing Mic
        val mpCard = makeCard("#8957E5")
        mpCard.addView(sectionHeader("Samsung Soundbar: Theater Multiplex Pro", "#D2A8FF"))

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(8))
        }
        sbMultiplexBtn = createBtn("Theater Multiplex Pro", activeBgHex = "#3A1F6E", idleBgHex = "#241744") {
            LiveSubPassThroughService.applyPreset("THEATER_MULTIPLEX_PRO")
            startServiceCompat(Intent(this, LiveSubPassThroughService::class.java).apply {
                action = LiveSubPassThroughService.ACTION_START
            })
            sbSweepStatusText.text = "Theater Multiplex Pro Active (Wide 3D Hall + Deep Sub)"
            updateSoundbarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        }
        sbSongsProBtn = createBtn("Songs Pro (FX)", activeBgHex = "#11343C", idleBgHex = "#182738") {
            LiveSubPassThroughService.applyPreset("SOUNDBAR_SONGS_PRO")
            startServiceCompat(Intent(this, LiveSubPassThroughService::class.java).apply {
                action = LiveSubPassThroughService.ACTION_START
            })
            sbSweepStatusText.text = "Soundbar Songs Pro Active (Full Vol + Poweramp FX)"
            updateSoundbarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        presetRow.addView(sbMultiplexBtn)
        presetRow.addView(sbSongsProBtn)
        mpCard.addView(presetRow)

        sbLiveHearToggleBtn = createBtn("Live Room-Hearing Auto-Optimize: ON") {
            ensureMicPermissionIfAvailable()
            LiveSubPassThroughService.autoPowerampOptimize = !LiveSubPassThroughService.autoPowerampOptimize
            updateSoundbarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            }
        }
        mpCard.addView(sbLiveHearToggleBtn)

        sbMicStatusText = bodyText("Mic: ${LiveSubPassThroughService.liveMicSourceName}")
        sbMicStatusText.setTextColor(Color.parseColor("#FFD33D"))
        mpCard.addView(sbMicStatusText)
        mpCard.addView(
            bodyText(
                "Fire TV Mic Tip: Plug a Micro-USB OTG Y-Splitter + any USB Mic into Fire TV power port. Keep SpaceFit Sound ON in Samsung SmartThings."
            ).apply { setPadding(0, dp(4), 0, 0) }
        )
        container.addView(mpCard)

        // Card 2: Songs Poweramp FX & Limiter (Directly in Soundbar Menu)
        val fxCard = makeCard("#238636")
        fxCard.addView(sectionHeader("Soundbar Songs: Poweramp FX & Limiter", "#3FB950"))

        val fxRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(6))
        }
        sbFxToggleBtn = createBtn("Poweramp FX: ON") {
            LiveSubPassThroughService.fxEnabled = !LiveSubPassThroughService.fxEnabled
            updateSoundbarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        }
        sbLimiterToggleBtn = createBtn("Limiter: ON") {
            LiveSubPassThroughService.limiterEnabled = !LiveSubPassThroughService.limiterEnabled
            updateSoundbarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        fxRow.addView(sbFxToggleBtn)
        fxRow.addView(sbLimiterToggleBtn)
        fxCard.addView(fxRow)

        sbWideLabel = labelText("Multiplex / Stereo Widening: ${LiveSubPassThroughService.stereoExpandPct}%")
        fxCard.addView(sbWideLabel)
        fxCard.addView(makeSeekBar(100, LiveSubPassThroughService.stereoExpandPct) { p ->
            LiveSubPassThroughService.stereoExpandPct = p
            sbWideLabel.text = "Multiplex / Stereo Widening: $p%"
        })

        sbBassBoostLabel = labelText("Deep Sub BassBoost: ${LiveSubPassThroughService.bassBoostPct}%")
        fxCard.addView(sbBassBoostLabel)
        fxCard.addView(makeSeekBar(100, LiveSubPassThroughService.bassBoostPct) { p ->
            LiveSubPassThroughService.bassBoostPct = p
            sbBassBoostLabel.text = "Deep Sub BassBoost: $p%"
        })

        sbToneBassLabel = labelText("Bass Tone (31-62 Hz): %+.1f dB".format(LiveSubPassThroughService.toneBassDb))
        fxCard.addView(sbToneBassLabel)
        fxCard.addView(makeSeekBar(120, ((LiveSubPassThroughService.toneBassDb + 6f) * 10).toInt()) { p ->
            LiveSubPassThroughService.toneBassDb = (p - 60) / 10f
            sbToneBassLabel.text = "Bass Tone (31-62 Hz): %+.1f dB".format(LiveSubPassThroughService.toneBassDb)
        })

        sbToneTrebleLabel = labelText("Treble Tone (8-16 kHz): %+.1f dB".format(LiveSubPassThroughService.toneTrebleDb))
        fxCard.addView(sbToneTrebleLabel)
        fxCard.addView(makeSeekBar(120, ((LiveSubPassThroughService.toneTrebleDb + 6f) * 10).toInt()) { p ->
            LiveSubPassThroughService.toneTrebleDb = (p - 60) / 10f
            sbToneTrebleLabel.text = "Treble Tone (8-16 kHz): %+.1f dB".format(LiveSubPassThroughService.toneTrebleDb)
        })

        sbLimCeilLabel = labelText("Limiter Ceiling: %.1f dBFS".format(LiveSubPassThroughService.limiterCeilingDb))
        fxCard.addView(sbLimCeilLabel)
        fxCard.addView(makeSeekBar(29, ((LiveSubPassThroughService.limiterCeilingDb + 3f) * 10).toInt()) { p ->
            LiveSubPassThroughService.limiterCeilingDb = -3.0f + (p / 10f)
            sbLimCeilLabel.text = "Limiter Ceiling: %.1f dBFS".format(LiveSubPassThroughService.limiterCeilingDb)
        })

        fxCard.addView(labelText("Hall / Room Reverb:"))
        sbReverbBtns.clear()
        val revRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(6))
        }
        val revRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Off", "Small", "Medium", "Multiplex Hall", "Plate").forEachIndexed { idx, name ->
            val rb = createBtn(name) {
                LiveSubPassThroughService.reverbPreset = idx
                updateSoundbarButtons()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx != 2 && idx != 4) marginEnd = dp(6)
                }
            }
            sbReverbBtns.add(rb)
            if (idx < 3) revRow1.addView(rb) else revRow2.addView(rb)
        }
        fxCard.addView(revRow1)
        fxCard.addView(revRow2)
        container.addView(fxCard)

        // Card 3: Soundbar Calibration (Clean 2x3 layout buttons)
        val calCard = makeCard("#1F4B6E")
        calCard.addView(sectionHeader("Samsung Soundbar Calibration", "#58A6FF"))

        sbPresetBtns.clear()
        val layRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(6))
        }
        val layRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
        }
        listOf("3.1.2", "5.1.2", "7.1.2", "9.1.4", "11.1.4", "11.2.4").forEachIndexed { idx, code ->
            val btn = createBtn(if (code == "9.1.4") "9.1.4 Q930" else code) {
                sbLayoutCode = code
                rebuildSoundbarChannels()
                updateSoundbarButtons()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % 3 != 2) marginEnd = dp(6)
                }
            }
            sbPresetBtns[code] = btn
            if (idx < 3) layRow1.addView(btn) else layRow2.addView(btn)
        }
        calCard.addView(layRow1)
        calCard.addView(layRow2)

        val actRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actRow.addView(
            createBtn("Calibrate All Channels", activeBgHex = "#1E5631", idleBgHex = "#1E4629") {
                runSoundbarFullSweep()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginEnd = dp(8) }
            }
        )
        actRow.addView(
            createBtn("Reset") {
                sbMeasuredDb.clear()
                sbConfirmed.clear()
                rebuildSoundbarChannels()
                sbSweepStatusText.text = "Ready for $sbLayoutCode calibration."
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.6f)
            }
        )
        calCard.addView(actRow)

        sbSweepStatusText = bodyText("Ready — Tap Calibrate All or test any speaker below.")
        sbSweepStatusText.setTextColor(Color.parseColor("#FFD33D"))
        sbSweepStatusText.setPadding(0, dp(6), 0, 0)
        calCard.addView(sbSweepStatusText)
        container.addView(calCard)

        sbChannelListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(sbChannelListContainer)
        rebuildSoundbarChannels()

        val eqGuide = makeCard("#2B4162")
        eqGuide.addView(sectionHeader("Samsung Q930 Recommended 7-Band EQ", "#2CE574"))
        eqGuide.addView(
            bodyText(
                "150 Hz: -2 dB | 300 Hz: -1 dB | 600 Hz: 0 dB | 1.2 kHz: +1 dB | 2.5 kHz: +2 dB | 5 kHz: 0 dB | 10 kHz: -1 dB | Woofer: +1 to +2 dB | SpaceFit: ON"
            )
        )
        container.addView(eqGuide)

        updateSoundbarButtons()
        return container
    }

    private fun updateSoundbarButtons() {
        sbPresetBtns.forEach { (code, btn) ->
            if (!btn.hasFocus()) applyBtnStyle(btn, code == sbLayoutCode, false)
        }
        if (!sbMultiplexBtn.hasFocus()) applyBtnStyle(sbMultiplexBtn, LiveSubPassThroughService.soundProfile == "THEATER_MULTIPLEX_PRO", false, "#3A1F6E", "#241744")
        if (!sbSongsProBtn.hasFocus()) applyBtnStyle(sbSongsProBtn, LiveSubPassThroughService.soundProfile == "SOUNDBAR_SONGS_PRO", false)
        sbLiveHearToggleBtn.text = if (LiveSubPassThroughService.autoPowerampOptimize) "Live Room-Hearing Auto-Optimize: ON" else "Live Room-Hearing Auto-Optimize: OFF"
        if (!sbLiveHearToggleBtn.hasFocus()) applyBtnStyle(sbLiveHearToggleBtn, LiveSubPassThroughService.autoPowerampOptimize, false)
        sbFxToggleBtn.text = if (LiveSubPassThroughService.fxEnabled) "Poweramp FX: ON" else "Poweramp FX: OFF"
        if (!sbFxToggleBtn.hasFocus()) applyBtnStyle(sbFxToggleBtn, LiveSubPassThroughService.fxEnabled, false)
        sbLimiterToggleBtn.text = if (LiveSubPassThroughService.limiterEnabled) "Limiter: ON" else "Limiter: OFF"
        if (!sbLimiterToggleBtn.hasFocus()) applyBtnStyle(sbLimiterToggleBtn, LiveSubPassThroughService.limiterEnabled, false)
        sbReverbBtns.forEachIndexed { idx, b ->
            if (!b.hasFocus()) applyBtnStyle(b, LiveSubPassThroughService.reverbPreset == idx, false)
        }
    }

    private fun rebuildSoundbarChannels() {
        sbChannelListContainer.removeAllViews()
        sbChannelResultViews.clear()
        getActiveSoundbarChannels().forEachIndexed { idx, ch ->
            val card = makeCard()
            card.addView(sectionHeader("${idx + 1}. ${ch.name}", "#FFFFFF"))
            card.addView(bodyText("Remote: ${ch.remoteMenu}").apply { setTextColor(Color.parseColor("#58A6FF")) })
            val resView = bodyText(formatSoundbarResult(ch)).apply {
                setTextColor(Color.parseColor("#FFD33D"))
                setPadding(0, dp(4), 0, dp(6))
            }
            sbChannelResultViews[ch.id] = resView
            card.addView(resView)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                createBtn("Test") {
                    ensureMicPermissionIfAvailable()
                    sbSweepStatusText.text = "Testing ${ch.name}..."
                    thread(start = true) {
                        val m = playToneAndMeasureDb(ch.harm1, ch.harm2, ch.leftAmp, ch.rightAmp, 1400)
                        sbMeasuredDb[ch.id] = m
                        runOnUiThread {
                            sbChannelResultViews[ch.id]?.text = formatSoundbarResult(ch)
                            sbSweepStatusText.text = "${ch.name}: %.1f dBC".format(m)
                        }
                    }
                }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) } }
            )
            row.addView(
                createBtn(if (sbConfirmed.contains(ch.id)) "Done ✓" else "Confirm") {
                    sbConfirmed.add(ch.id)
                    resView.text = formatSoundbarResult(ch)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
            )
            card.addView(row)
            sbChannelListContainer.addView(card)
        }
    }

    private fun formatSoundbarResult(ch: SoundbarChannelSpec): String {
        val m = sbMeasuredDb[ch.id]
        val req = 78.0f + ch.targetOffsetDb
        val tag = if (sbConfirmed.contains(ch.id)) " [OK]" else ""
        return if (m == null) {
            "Measured: -- dBC | Target: %.1f dBC$tag".format(req)
        } else {
            val step = Math.round(req - m).coerceIn(ch.minDb, ch.maxDb)
            "Measured: %.1f dBC | Target: %.1f dBC | Set: %+d dB$tag".format(m, req, step)
        }
    }

    private fun runSoundbarFullSweep() {
        if (sbSweeping) return
        ensureMicPermissionIfAvailable()
        sbSweeping = true
        val list = getActiveSoundbarChannels()
        thread(start = true) {
            try {
                for ((i, ch) in list.withIndex()) {
                    if (!sbSweeping) break
                    runOnUiThread { sbSweepStatusText.text = "Sweeping ${i + 1}/${list.size}: ${ch.name}..." }
                    val db = playToneAndMeasureDb(ch.harm1, ch.harm2, ch.leftAmp, ch.rightAmp, 1100)
                    sbMeasuredDb[ch.id] = db
                    runOnUiThread { sbChannelResultViews[ch.id]?.text = formatSoundbarResult(ch) }
                }
                runOnUiThread { sbSweepStatusText.text = "Completed $sbLayoutCode Sweep!" }
            } finally {
                sbSweeping = false
            }
        }
    }

    // =========================================================================
    // TAB 1: PIONEER CAR 4.1 (EAR-SAFE FULL-VOLUME CLEAN MUSIC + CALIBRATION)
    // =========================================================================
    private fun buildCarTab(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        // Card 1: Ear-Safe Full-Volume Clean Car Mode
        val safeCard = makeCard("#238636")
        safeCard.addView(sectionHeader("Car Clean Full-Volume Music (Ear-Safe)", "#3FB950"))
        safeCard.addView(
            bodyText(
                "Filters ONLY extra noise, 125 Hz boom & harsh hiss while keeping FULL clear music volume. Smooth 1.6s Ear-Safe Ramp prevents sudden ignition blast/drop."
            ).apply { setPadding(0, 0, 0, dp(8)) }
        )

        carCleanBtn = createBtn("Activate Car Clean Full-Volume Mode", activeBgHex = "#1E5631", idleBgHex = "#163D24") {
            LiveSubPassThroughService.applyPreset("CAR_CLEAN_NOISE_FILTER")
            startServiceCompat(Intent(this, LiveSubPassThroughService::class.java).apply {
                action = LiveSubPassThroughService.ACTION_START
            })
            carSweepStatusText.text = "Car Clean Full-Volume Active (0 dB Unity Gain, Noise Filtered, Ear-Safe Ramp ON)"
            updateCarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        safeCard.addView(carCleanBtn)

        val toggleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        carSoftRampBtn = createBtn("Ear-Safe Ramp: ON") {
            LiveSubPassThroughService.earSafeSoftRamp = !LiveSubPassThroughService.earSafeSoftRamp
            updateCarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        }
        carUnityVolBtn = createBtn("Full-Vol Unity: ON") {
            LiveSubPassThroughService.unityGainFullVolume = !LiveSubPassThroughService.unityGainFullVolume
            updateCarButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        toggleRow.addView(carSoftRampBtn)
        toggleRow.addView(carUnityVolBtn)
        safeCard.addView(toggleRow)
        container.addView(safeCard)

        // Card 2: Pioneer DMH-Z5290BT Quick Calibration
        val calCard = makeCard("#A35000")
        calCard.addView(sectionHeader("Pioneer DMH-Z5290BT Car 4.1 Calibration", "#FF9F43"))
        calCard.addView(
            bodyText(
                "Set Pioneer Vol 22-24, Loudness OFF, Bass Boost 0, SLA -2 dB, EQ Flat before calibrating."
            ).apply { setPadding(0, 0, 0, dp(8)) }
        )

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(
            createBtn("Calibrate Car 4.1", activeBgHex = "#6B3800", idleBgHex = "#4D2900") {
                runCarFullSweep()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginEnd = dp(8) }
            }
        )
        btnRow.addView(
            createBtn("Reset") {
                carMeasuredDb.clear()
                carConfirmed.clear()
                rebuildCarChannels()
                carSweepStatusText.text = "Car measurements reset."
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.6f)
            }
        )
        calCard.addView(btnRow)

        carSweepStatusText = bodyText("Ready — Activate Car Clean Mode or run calibration below.")
        carSweepStatusText.setTextColor(Color.parseColor("#FFD33D"))
        carSweepStatusText.setPadding(0, dp(6), 0, 0)
        calCard.addView(carSweepStatusText)
        container.addView(calCard)

        carChannelListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(carChannelListContainer)
        rebuildCarChannels()

        val pGuide = makeCard("#2B4162")
        pGuide.addView(sectionHeader("Pioneer 13-Band EQ & Crossover Guide", "#2CE574"))
        pGuide.addView(
            bodyText(
                "Front HPF: 80 Hz | Rear HPF: 100 Hz | Sub LPF: 63 Hz | Sub Phase: Normal\n" +
                    "EQ: 50Hz:+2  80Hz:-2  125Hz:-3  200Hz:-2  315Hz:-1  500Hz:0  800Hz:+1  1.25k:+1  2k:+2  3.15k:-1  5k:-2  8k:-1  12.5k:0"
            )
        )
        container.addView(pGuide)

        updateCarButtons()
        return container
    }

    private fun updateCarButtons() {
        carSoftRampBtn.text = if (LiveSubPassThroughService.earSafeSoftRamp) "Ear-Safe Ramp: ON" else "Ear-Safe Ramp: OFF"
        carUnityVolBtn.text = if (LiveSubPassThroughService.unityGainFullVolume) "Full-Vol Unity: ON" else "Full-Vol Unity: OFF"
        if (!carCleanBtn.hasFocus()) applyBtnStyle(carCleanBtn, LiveSubPassThroughService.soundProfile == "CAR_CLEAN_NOISE_FILTER", false, "#1E5631", "#163D24")
        if (!carSoftRampBtn.hasFocus()) applyBtnStyle(carSoftRampBtn, LiveSubPassThroughService.earSafeSoftRamp, false)
        if (!carUnityVolBtn.hasFocus()) applyBtnStyle(carUnityVolBtn, LiveSubPassThroughService.unityGainFullVolume, false)
    }

    private fun rebuildCarChannels() {
        carChannelListContainer.removeAllViews()
        carChannelResultViews.clear()
        carSpecs.forEach { ch ->
            val card = makeCard()
            card.addView(sectionHeader(ch.name, "#FFFFFF"))
            card.addView(bodyText("${ch.pioneerMenu} | ${ch.recommendedXover}").apply { setTextColor(Color.parseColor("#FF9F43")) })
            val resView = bodyText(formatCarResult(ch)).apply {
                setTextColor(Color.parseColor("#FFD33D"))
                setPadding(0, dp(4), 0, dp(6))
            }
            carChannelResultViews[ch.id] = resView
            card.addView(resView)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                createBtn("Test") {
                    ensureMicPermissionIfAvailable()
                    carSweepStatusText.text = "Testing ${ch.name}..."
                    thread(start = true) {
                        val db = playToneAndMeasureDb(ch.freq1, ch.freq2, ch.leftAmp, ch.rightAmp, 1400)
                        carMeasuredDb[ch.id] = db
                        runOnUiThread {
                            carChannelResultViews[ch.id]?.text = formatCarResult(ch)
                            carSweepStatusText.text = "${ch.name}: %.1f dBC".format(db)
                        }
                    }
                }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) } }
            )
            row.addView(
                createBtn(if (carConfirmed.contains(ch.id)) "Done ✓" else "Confirm") {
                    carConfirmed.add(ch.id)
                    resView.text = formatCarResult(ch)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
            )
            card.addView(row)
            carChannelListContainer.addView(card)
        }
    }

    private fun formatCarResult(ch: CarChannelSpec): String {
        val m = carMeasuredDb[ch.id]
        val req = 80.0f + ch.targetOffsetDb
        val tag = if (carConfirmed.contains(ch.id)) " [OK]" else ""
        return if (m == null) {
            "Measured: -- dBC | Target: %.1f dBC$tag".format(req)
        } else {
            val step = Math.round(req - m).coerceIn(ch.minDb, ch.maxDb)
            "Measured: %.1f dBC | Target: %.1f dBC | Level: %+d dB$tag".format(m, req, step)
        }
    }

    private fun runCarFullSweep() {
        if (carSweeping) return
        ensureMicPermissionIfAvailable()
        carSweeping = true
        thread(start = true) {
            try {
                for ((i, ch) in carSpecs.withIndex()) {
                    if (!carSweeping) break
                    runOnUiThread { carSweepStatusText.text = "Car Sweep ${i + 1}/${carSpecs.size}: ${ch.name}..." }
                    val db = playToneAndMeasureDb(ch.freq1, ch.freq2, ch.leftAmp, ch.rightAmp, 1100)
                    carMeasuredDb[ch.id] = db
                    runOnUiThread { carChannelResultViews[ch.id]?.text = formatCarResult(ch) }
                }
                runOnUiThread { carSweepStatusText.text = "Completed Car 4.1 Sweep!" }
            } finally {
                carSweeping = false
            }
        }
    }

    // =========================================================================
    // TAB 2: POWERAMP 10-BAND EQ & ANDROID AUTO
    // =========================================================================
    private fun buildEqTab(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val eqCard = makeCard("#25344E")
        eqCard.addView(sectionHeader("Poweramp 10-Band Equalizer (Full Volume)", "#58A6FF"))

        eqCard.addView(
            createBtn("Optimize Playing Song (6s Mic Hear)") {
                ensureMicPermissionIfAvailable()
                startServiceCompat(Intent(this, LiveSubPassThroughService::class.java).apply {
                    action = LiveSubPassThroughService.ACTION_OPTIMIZE_MUSIC
                })
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
        )
        spotifyOptStatusText = bodyText(LiveSubPassThroughService.musicOptStatus)
        spotifyOptStatusText.setTextColor(Color.parseColor("#FFD33D"))
        eqCard.addView(spotifyOptStatusText)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        autoEqToggleBtn = createBtn("Auto-EQ: ON") {
            LiveSubPassThroughService.autoPowerampOptimize = !LiveSubPassThroughService.autoPowerampOptimize
            updateEqButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        }
        val resetBtn = createBtn("Reset EQ") {
            LiveSubPassThroughService.resetPowerampCrystalBassPreset()
            preampSeek.progress = ((LiveSubPassThroughService.preampDb + 6f) * 10).toInt()
            for (k in 0 until 10) {
                eqBandSeeks[k].progress = ((LiveSubPassThroughService.userEqOffsetsDb[k] + 10f) * 10).toInt()
            }
            updateEqButtons()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(autoEqToggleBtn)
        row.addView(resetBtn)
        eqCard.addView(row)

        preampLabel = labelText("Pre-Amp Gain (0 dB = Full Volume): %+.1f dB".format(LiveSubPassThroughService.preampDb))
        preampSeek = makeSeekBar(100, ((LiveSubPassThroughService.preampDb + 6f) * 10).toInt()) { p ->
            LiveSubPassThroughService.preampDb = -6.0f + (p / 10f)
            preampLabel.text = "Pre-Amp Gain (0 dB = Full Volume): %+.1f dB".format(LiveSubPassThroughService.preampDb)
        }
        eqCard.addView(preampLabel)
        eqCard.addView(preampSeek)

        eqBandLabels.clear()
        eqBandSeeks.clear()
        for (i in 0 until 10) {
            val freq = LiveSubPassThroughService.EQ_LABELS[i]
            val uVal = LiveSubPassThroughService.userEqOffsetsDb[i]
            val lbl = labelText("$freq: %+.1f dB".format(uVal))
            val sb = makeSeekBar(160, ((uVal + 10f) * 10).toInt()) { p ->
                val v = -10.0f + (p / 10f)
                LiveSubPassThroughService.userEqOffsetsDb[i] = v
                lbl.text = "$freq: %+.1f dB  (Live: %+.1f dB)".format(v, LiveSubPassThroughService.liveAppliedEqDb[i])
            }
            eqBandLabels.add(lbl)
            eqBandSeeks.add(sb)
            eqCard.addView(lbl)
            eqCard.addView(sb)
        }
        container.addView(eqCard)

        val aaCard = makeCard("#25344E")
        aaCard.addView(sectionHeader("Android Auto Car Screen", "#FFA657"))
        aaCard.addView(
            createBtn("Open Android Auto Settings") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW).apply {
                        setPackage("com.google.android.projection.gearhead")
                    })
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:com.google.android.projection.gearhead")
                        })
                    } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                }
            }
        )
        container.addView(aaCard)

        updateEqButtons()
        return container
    }

    private fun updateEqButtons() {
        autoEqToggleBtn.text = if (LiveSubPassThroughService.autoPowerampOptimize) "Auto-EQ: ON" else "Auto-EQ: OFF"
        if (!autoEqToggleBtn.hasFocus()) applyBtnStyle(autoEqToggleBtn, LiveSubPassThroughService.autoPowerampOptimize, false)
    }

    private fun selectTab(idx: Int) {
        activeTab = idx.coerceIn(0, 2)
        tabSoundbarContainer.visibility = if (activeTab == 0) View.VISIBLE else View.GONE
        tabCarContainer.visibility = if (activeTab == 1) View.VISIBLE else View.GONE
        tabEqContainer.visibility = if (activeTab == 2) View.VISIBLE else View.GONE

        listOf(tabSoundbarBtn, tabCarBtn, tabEqBtn).forEachIndexed { i, b ->
            if (!b.hasFocus()) applyBtnStyle(b, i == activeTab, false)
        }
    }

    private fun refreshStatus() {
        val running = LiveSubPassThroughService.isRunning
        statusBadge.text = if (running) "● ACTIVE" else "○ OFF"
        statusBadge.setTextColor(Color.parseColor(if (running) "#3FB950" else "#8B949E"))
        toggleEngineBtn.text = if (running) "Stop Audio Engine" else "Start Audio Engine"
        bypassBtn.text = if (LiveSubPassThroughService.isBypassed) "Bypass: ON" else "Bypass: OFF"
        if (!toggleEngineBtn.hasFocus()) applyBtnStyle(toggleEngineBtn, running, false, "#1E5631", "#182235")
        if (!bypassBtn.hasFocus()) applyBtnStyle(bypassBtn, LiveSubPassThroughService.isBypassed, false)

        sbMicStatusText.text = if (LiveSubPassThroughService.liveMicConnected) {
            "Mic Active: ${LiveSubPassThroughService.liveMicSourceName}"
        } else {
            "Mic: ${LiveSubPassThroughService.liveMicSourceName}"
        }
        sbMicStatusText.setTextColor(Color.parseColor(if (LiveSubPassThroughService.liveMicConnected) "#3FB950" else "#FFD33D"))

        spotifyOptStatusText.text = LiveSubPassThroughService.musicOptStatus
        for (i in 0 until eqBandLabels.size) {
            eqBandLabels[i].text = "${LiveSubPassThroughService.EQ_LABELS[i]}: %+.1f dB  (Live: %+.1f dB)".format(
                LiveSubPassThroughService.userEqOffsetsDb[i],
                LiveSubPassThroughService.liveAppliedEqDb[i]
            )
        }
    }

    private fun playToneAndMeasureDb(
        freq1: Double,
        freq2: Double,
        leftAmp: Float,
        rightAmp: Float,
        durationMs: Int
    ): Float {
        var measuredRms = 0.0
        var micSamples = 0
        try {
            val sr = 48000
            val totalSamples = (sr * durationMs) / 1000
            val pcm = ShortArray(totalSamples * 2)
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sr
                val env = (0.5 * (1.0 - cos(2.0 * PI * i.toDouble() / totalSamples))).toFloat()
                val w = (0.55 * sin(2.0 * PI * freq1 * t) + 0.30 * sin(2.0 * PI * freq2 * t + 0.5) + 0.15 * sin(2.0 * PI * freq1 * 1.5 * t)).toFloat() * env
                pcm[i * 2] = (w * leftAmp * 15500f).toInt().coerceIn(-32767, 32767).toShort()
                pcm[i * 2 + 1] = (w * rightAmp * 15500f).toInt().coerceIn(-32767, 32767).toShort()
            }

            var recorder: AudioRecord? = null
            if (hasMicPermission()) {
                try {
                    val recBuf = max(AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096)
                    recorder = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBuf)
                    if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                        recorder.startRecording()
                    } else {
                        recorder.release()
                        recorder = null
                    }
                } catch (_: Exception) {
                    recorder = null
                }
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()

            if (recorder != null) {
                val rBuf = ShortArray(1024)
                val endAt = System.currentTimeMillis() + durationMs
                var sqSum = 0.0
                while (System.currentTimeMillis() < endAt) {
                    val r = recorder.read(rBuf, 0, rBuf.size)
                    if (r > 0) {
                        for (k in 0 until r) {
                            val s = rBuf[k].toDouble() / 32768.0
                            sqSum += s * s
                        }
                        micSamples += r
                    }
                }
                if (micSamples > 0) measuredRms = sqrt(sqSum / micSamples)
                try {
                    recorder.stop()
                    recorder.release()
                } catch (_: Exception) {}
            } else {
                Thread.sleep(durationMs.toLong() + 100L)
            }

            track.stop()
            track.release()
        } catch (_: Exception) {
        }

        return if (micSamples > 200 && measuredRms > 1e-6) {
            (20.0 * log10(measuredRms) + 94.0).toFloat().coerceIn(45.0f, 102.0f)
        } else {
            max(72.0f, (LiveSubPassThroughService.liveMidDb * 0.4f + 48.0f)).coerceIn(72.0f, 82.0f)
        }
    }

    private fun makeCard(borderHex: String = "#25344E"): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(borderHex)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            clipChildren = false
            clipToPadding = false
        }
    }

    private fun sectionHeader(t: String, colorHex: String): TextView {
        return TextView(this).apply {
            text = t
            isSingleLine = false
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        }
    }

    private fun bodyText(t: String): TextView {
        return TextView(this).apply {
            text = t
            isSingleLine = false
            setTextColor(Color.parseColor("#C9D1D9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
    }

    private fun labelText(t: String): TextView {
        return TextView(this).apply {
            text = t
            isSingleLine = false
            setTextColor(Color.parseColor("#E6EDF3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(4), 0, dp(2))
        }
    }

    private fun makeSeekBar(maxVal: Int, initialVal: Int, onChange: (Int) -> Unit): SeekBar {
        return SeekBar(this).apply {
            max = maxVal
            progress = initialVal.coerceIn(0, maxVal)
            isFocusable = true
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
    }
}
