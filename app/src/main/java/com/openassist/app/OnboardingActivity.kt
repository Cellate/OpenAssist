package com.openassist.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class OnboardingActivity : Activity() {
    companion object {
        const val EXTRA_REPLAY = "extra_replay_onboarding"
        private const val RC_MIC = 201
        private const val RC_ROLE_ASSISTANT = 202
        private const val TOTAL_STEPS = 5
    }

    private lateinit var prefs: Prefs
    private lateinit var theme: Ui.Theme

    private lateinit var rootContainer: LinearLayout
    private lateinit var stepCounterText: TextView
    private lateinit var skipBtn: TextView
    private val progressSegments = ArrayList<View>()
    private lateinit var contentScroll: ScrollView
    private lateinit var contentCol: LinearLayout
    private lateinit var backBtn: Button
    private lateinit var primaryBtn: Button
    private lateinit var secondaryFinishBtn: Button

    private var currentStep = 0
    private var wasAssistantActive = false

    private val selectedFavorites = LinkedHashSet<String>()
    private var chosenDefaultId: String = "gemini"

    private fun dp(v: Int): Int = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        setTheme(if (prefs.isDarkMode) R.style.Theme_OpenAssist_Dark else R.style.Theme_OpenAssist_Light)
        super.onCreate(savedInstanceState)
        theme = Ui.theme(this)
        Ui.applySystemBars(this, theme)

        chosenDefaultId = prefs.defaultServiceId.ifBlank { "gemini" }
        selectedFavorites.clear()
        selectedFavorites.add(chosenDefaultId)
        for (id in prefs.getOnboardingFavoriteChipIds()) {
            selectedFavorites.add(id)
        }
        wasAssistantActive = AssistantRoleHelper.isDefaultAssistantActive(this)

        buildShell()
        setContentView(rootContainer)
        renderStep(0)
    }

    override fun onResume() {
        super.onResume()
        val nowActive = AssistantRoleHelper.isDefaultAssistantActive(this)
        if (currentStep == 2) {
            if (!wasAssistantActive && nowActive) {
                val mascot = MascotHelper.getMascot(prefs.mascotStyle)
                Ui.showMascotToast(
                    this,
                    "${mascot.name}: Default Digital Assistant is active!",
                    prefs.mascotStyle,
                    type = ToastType.ASSISTANT
                )
            }
            wasAssistantActive = nowActive
            renderStep(2)
        } else {
            wasAssistantActive = nowActive
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == RC_MIC) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            Ui.showMascotToast(
                this,
                if (granted) "Microphone ready for voice dictation!" else "Microphone skipped — you can allow it anytime in Settings.",
                prefs.mascotStyle,
                type = ToastType.SPEECH
            )
            if (currentStep == 2) renderStep(2)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_ROLE_ASSISTANT && currentStep == 2) {
            renderStep(2)
        }
    }

    private fun buildShell() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.BG)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Handle system window insets cleanly across Android 10–16
        rootContainer.setOnApplyWindowInsetsListener { v, insets ->
            val topPad = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.systemBars()).top
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            val bottomPad = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            v.setPadding(0, topPad, 0, bottomPad)
            insets
        }

        // Top Bar: Step Indicator + Skip
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        stepCounterText = TextView(this).apply {
            text = "Step 1 of $TOTAL_STEPS"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        skipBtn = TextView(this).apply {
            text = "Skip"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(theme.MUTED)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(52)
            minHeight = dp(44)
            setPadding(dp(12), dp(8), dp(4), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { completeOnboarding(openTryIt = false) }
        }

        topRow.addView(stepCounterText)
        topRow.addView(skipBtn)
        topHeader.addView(topRow)

        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        progressSegments.clear()
        for (i in 0 until TOTAL_STEPS) {
            val seg = View(this).apply {
                val lp = LinearLayout.LayoutParams(0, dp(4), 1f).apply {
                    if (i < TOTAL_STEPS - 1) rightMargin = dp(6)
                }
                layoutParams = lp
                background = Ui.rounded(theme.SURFACE_HI, dp(4).toFloat())
            }
            progressSegments.add(seg)
            progressRow.addView(seg)
        }
        topHeader.addView(progressRow)
        rootContainer.addView(topHeader)

        // Scrollable Step Content
        contentScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(20))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        contentScroll.addView(contentCol)
        rootContainer.addView(contentScroll)

        // Bottom Thumb-Zone Navigation Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.BAR)
            setPadding(dp(20), dp(12), dp(20), dp(16))
        }
        val divider = View(this).apply {
            setBackgroundColor(theme.CARD_BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(12)
            }
        }
        bottomBar.addView(divider)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        backBtn = Button(this).apply {
            text = "← Back"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(theme.MUTED)
            background = Ui.rounded(theme.SURFACE_HI, dp(12).toFloat())
            minHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply { rightMargin = dp(10) }
        }

        primaryBtn = Button(this).apply {
            text = "Get Started"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(theme.ON_ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            background = Ui.rounded(theme.ACCENT, dp(12).toFloat())
            minHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        }

        btnRow.addView(backBtn)
        btnRow.addView(primaryBtn)
        bottomBar.addView(btnRow)

        secondaryFinishBtn = Button(this).apply {
            text = "Finish & Open Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            background = Ui.rounded(Color.TRANSPARENT, dp(10).toFloat())
            minHeight = dp(44)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(6) }
            setOnClickListener { completeOnboarding(openTryIt = false) }
        }
        bottomBar.addView(secondaryFinishBtn)
        rootContainer.addView(bottomBar)
    }

    private fun renderStep(step: Int) {
        currentStep = step.coerceIn(0, TOTAL_STEPS - 1)
        contentCol.removeAllViews()
        contentScroll.scrollTo(0, 0)

        stepCounterText.text = "Step ${currentStep + 1} of $TOTAL_STEPS"
        progressSegments.forEachIndexed { idx, seg ->
            seg.background = Ui.rounded(
                if (idx <= currentStep) theme.ACCENT else theme.SURFACE_HI,
                dp(4).toFloat()
            )
        }

        when (currentStep) {
            0 -> renderWelcomeStep()
            1 -> renderMascotStep()
            2 -> renderPermissionsStep()
            3 -> renderFavoriteChipsStep()
            4 -> renderPreferencesAndTryItStep()
        }

        // Footer button bindings
        if (currentStep == 0) {
            backBtn.visibility = View.GONE
        } else {
            backBtn.visibility = View.VISIBLE
            backBtn.setOnClickListener { renderStep(currentStep - 1) }
        }

        if (currentStep < TOTAL_STEPS - 1) {
            secondaryFinishBtn.visibility = View.GONE
            primaryBtn.text = if (currentStep == 0) "Get Started" else "Continue"
            primaryBtn.setOnClickListener {
                if (currentStep == 3) {
                    persistFavoriteChips()
                }
                renderStep(currentStep + 1)
            }
        } else {
            primaryBtn.text = "Try Circle to Search Now"
            primaryBtn.setOnClickListener { completeOnboarding(openTryIt = true) }
            secondaryFinishBtn.visibility = View.VISIBLE
        }
    }

    // -------------------------------------------------------------------------
    // STEP 1: Warm Welcome & Greeting
    // -------------------------------------------------------------------------
    private fun renderWelcomeStep() {
        val mascot = MascotHelper.getMascot(prefs.mascotStyle)
        val ver = VersionManager.getVersionInfo(this)

        val heroWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(14), dp(8), dp(18))
        }

        val avatarFrame = FrameLayout(this).apply {
            val s = dp(104)
            layoutParams = LinearLayout.LayoutParams(s, s).apply { bottomMargin = dp(18) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(theme.SURFACE_HI)
                setStroke(dp(2), theme.ACCENT)
            }
        }
        val avatarImg = ImageView(this).apply {
            setImageResource(mascot.drawableRes)
            val pad = dp(16)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        avatarFrame.addView(avatarImg)
        heroWrap.addView(avatarFrame)

        heroWrap.addView(TextView(this).apply {
            text = "Hello! Meet ${mascot.name}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        heroWrap.addView(TextView(this).apply {
            text = "OpenAssist ${ver.displayName} · Your private digital assistant"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        })

        val greetingBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(this@OnboardingActivity, theme)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        greetingBox.addView(TextView(this).apply {
            text = "\"${MascotHelper.getWholesomeGreeting(prefs.mascotStyle)}\""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(theme.TEXT)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1.18f)
        })
        heroWrap.addView(greetingBox)
        contentCol.addView(heroWrap)

        // 3 Crisp Value Rows
        val highlights = listOf(
            Triple(R.drawable.ic_sparkle, "Circle to Search on any screen", "Draw around text, images, or products in any app without switching."),
            Triple(R.drawable.ic_mic, "Ask your favorite AI hands-free", "Speak or type directly into Gemini, ChatGPT, Claude, or local models."),
            Triple(R.drawable.ic_about, "100% private and free forever", "Zero telemetry, zero ads, and encrypted on-device history.")
        )

        for ((iconRes, title, desc) in highlights) {
            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.card(this@OnboardingActivity, theme)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            val iconBox = FrameLayout(this).apply {
                val s = dp(38)
                layoutParams = LinearLayout.LayoutParams(s, s).apply { rightMargin = dp(12) }
                background = Ui.rounded(theme.SURFACE_HI, dp(10).toFloat())
            }
            iconBox.addView(ImageView(this).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(theme.ACCENT)
                val p = dp(9)
                setPadding(p, p, p, p)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            })
            rowCard.addView(iconBox)

            val txtCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            txtCol.addView(TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(theme.TEXT)
                typeface = Typeface.DEFAULT_BOLD
            })
            txtCol.addView(TextView(this).apply {
                text = desc
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(theme.MUTED)
                setPadding(0, dp(2), 0, 0)
            })
            rowCard.addView(txtCol)
            contentCol.addView(rowCard)
        }
    }

    // -------------------------------------------------------------------------
    // STEP 2: Choose Your Companion Mascot
    // -------------------------------------------------------------------------
    private fun renderMascotStep() {
        val activeMascot = MascotHelper.getMascot(prefs.mascotStyle)

        contentCol.addView(TextView(this).apply {
            text = "Choose your companion"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        contentCol.addView(TextView(this).apply {
            text = "Your mascot greets you in the overlay and becomes your home screen app icon."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(4), 0, dp(14))
        })

        // Live Preview Banner
        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(theme.SURFACE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), theme.ACCENT)
            }
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        val previewImg = ImageView(this).apply {
            setImageResource(activeMascot.drawableRes)
            val s = dp(56)
            layoutParams = LinearLayout.LayoutParams(s, s).apply { rightMargin = dp(14) }
        }
        val previewTxt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        previewTxt.addView(TextView(this).apply {
            text = "${activeMascot.fullName} · Active"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(theme.ACCENT)
            typeface = Typeface.DEFAULT_BOLD
        })
        previewTxt.addView(TextView(this).apply {
            text = MascotHelper.getWholesomeGreeting(activeMascot.id)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.TEXT)
            setPadding(0, dp(3), 0, 0)
        })
        previewCard.addView(previewImg)
        previewCard.addView(previewTxt)
        contentCol.addView(previewCard)

        val companions = listOf(
            Triple("owl-orbital", "Ozzy", "Sentinel Owl (Default)"),
            Triple("owl", "Ozzy Classic", "Night-Vision Owl"),
            Triple("fox", "Pip", "Precision Fox"),
            Triple("bat", "Echo", "Sonic Whisper Bat"),
            Triple("otter", "Nova", "Cosmic Otter"),
            Triple("chameleon", "Pico", "Multi-Modal Vision"),
            Triple("tanuki", "Taro", "Local Privacy Guard"),
            Triple("kitten", "Byte", "Curious Kitten"),
            Triple("firefly", "Lumi", "Radar Firefly"),
            Triple("axolotl", "Kiko", "Cosmic Axolotl"),
            Triple("sprite", "Ollie", "System Spark"),
            Triple("orbital", "Iris", "Orbital Loop"),
            Triple("whale", "Moby", "Deep-Query Whale")
        )

        var idx = 0
        while (idx < companions.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            for (colIdx in 0..1) {
                val itemIdx = idx + colIdx
                if (itemIdx < companions.size) {
                    val (id, name, role) = companions[itemIdx]
                    val isSelected = prefs.mascotStyle == id || (id == "owl-orbital" && prefs.mascotStyle.isBlank())
                    val mData = MascotHelper.getMascot(id)

                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        background = GradientDrawable().apply {
                            setColor(if (isSelected) theme.SURFACE_HI else theme.CARD)
                            cornerRadius = dp(14).toFloat()
                            setStroke(dp(if (isSelected) 2 else 1), if (isSelected) theme.ACCENT else theme.CARD_BORDER)
                        }
                        isClickable = true
                        isFocusable = true
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (colIdx == 0) rightMargin = dp(8)
                        }
                        setOnClickListener {
                            prefs.mascotStyle = id
                            renderStep(1)
                            Ui.showMascotToast(
                                this@OnboardingActivity,
                                "$name selected! Launcher icon updates when setup finishes.",
                                id,
                                type = ToastType.GENERAL
                            )
                        }
                    }

                    card.addView(ImageView(this).apply {
                        setImageResource(mData.drawableRes)
                        val s = dp(38)
                        layoutParams = LinearLayout.LayoutParams(s, s).apply { rightMargin = dp(10) }
                    })

                    val colText = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    colText.addView(TextView(this).apply {
                        text = name
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTextColor(if (isSelected) theme.ACCENT else theme.TEXT)
                        typeface = Typeface.DEFAULT_BOLD
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    colText.addView(TextView(this).apply {
                        text = role
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        setTextColor(theme.MUTED)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    card.addView(colText)

                    if (isSelected) {
                        card.addView(TextView(this).apply {
                            text = "✓"
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                            setTextColor(theme.ACCENT)
                            typeface = Typeface.DEFAULT_BOLD
                            setPadding(dp(4), 0, 0, 0)
                        })
                    }
                    row.addView(card)
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                }
            }
            contentCol.addView(row)
            idx += 2
        }

        contentCol.addView(TextView(this).apply {
            text = "Tip: All 27 mascot variants and custom icon styles remain available anytime in Settings."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.MUTED)
            setPadding(dp(4), dp(4), dp(4), 0)
        })
    }

    // -------------------------------------------------------------------------
    // STEP 3: Permissions & Default Digital Assistant
    // -------------------------------------------------------------------------
    private fun renderPermissionsStep() {
        val isAssistantActive = AssistantRoleHelper.isDefaultAssistantActive(this)
        val isMicGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        contentCol.addView(TextView(this).apply {
            text = "Enable permissions"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        contentCol.addView(TextView(this).apply {
            text = "Allow OpenAssist to launch from your Home button or corner swipe, and listen when you tap the mic."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(4), 0, dp(16))
        })

        // Card A: Default Digital Assistant
        val greenAccent = Color.parseColor("#10B981")
        val amberAccent = Color.parseColor("#F59E0B")
        val assistCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(theme.CARD)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), if (isAssistantActive) greenAccent else theme.CARD_BORDER)
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        val assistHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        assistHeader.addView(TextView(this).apply {
            text = "Default Digital Assistant"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        assistHeader.addView(TextView(this).apply {
            text = if (isAssistantActive) "Active ✓" else "Action Needed"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (isAssistantActive) greenAccent else amberAccent)
            typeface = Typeface.DEFAULT_BOLD
        })
        assistCard.addView(assistHeader)

        assistCard.addView(TextView(this).apply {
            text = if (isAssistantActive) {
                "OpenAssist is active as your default digital assistant. Long-press Home or swipe from a bottom corner anytime."
            } else {
                "1. Tap the button below.\n2. Tap \"Default digital assistant app\" and select OpenAssist.\n3. Turn ON \"Use screenshot\" so Circle to Search can capture your screen."
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(0, dp(8), 0, dp(14))
        })

        val openAssistSettingsBtn = Button(this).apply {
            text = if (isAssistantActive) "✓ Default Assistant Active (Re-open Settings)" else "Open Default Assistant Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(if (isAssistantActive) theme.TEXT else theme.ON_ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            background = Ui.rounded(if (isAssistantActive) theme.SURFACE_HI else theme.ACCENT, dp(10).toFloat())
            minHeight = dp(46)
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    } catch (_: Exception) {}
                    Ui.showMascotToast(
                        this@OnboardingActivity,
                        "Open Settings > Apps > Default apps > Digital assistant app",
                        prefs.mascotStyle,
                        duration = Toast.LENGTH_LONG,
                        type = ToastType.ASSISTANT
                    )
                }
            }
        }
        assistCard.addView(openAssistSettingsBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        if (!isAssistantActive) {
            val roleIntent = AssistantRoleHelper.createQuickAssistantRoleIntent(this)
            if (roleIntent != null) {
                val quickPromptBtn = Button(this).apply {
                    text = "Try Quick System Assistant Prompt"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(theme.ACCENT)
                    background = Ui.rounded(theme.SURFACE_HI, dp(10).toFloat())
                    minHeight = dp(40)
                    setOnClickListener {
                        try {
                            @Suppress("DEPRECATION")
                            startActivityForResult(roleIntent, RC_ROLE_ASSISTANT)
                        } catch (_: Exception) {
                            startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                        }
                    }
                }
                assistCard.addView(quickPromptBtn, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) })
            }
        }
        contentCol.addView(assistCard)

        // Card B: Microphone Permission
        val micCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(theme.CARD)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), if (isMicGranted) greenAccent else theme.CARD_BORDER)
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val micHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        micHeader.addView(TextView(this).apply {
            text = "Microphone Access"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        micHeader.addView(TextView(this).apply {
            text = if (isMicGranted) "Granted ✓" else "Optional"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (isMicGranted) greenAccent else theme.MUTED)
            typeface = Typeface.DEFAULT_BOLD
        })
        micCard.addView(micHeader)

        micCard.addView(TextView(this).apply {
            text = if (isMicGranted) {
                "Microphone access is enabled for voice dictation and Auto-Listen."
            } else {
                "Needed to speak questions aloud or use Auto-Listen on launch. Voice audio stays private."
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(6), 0, dp(12))
        })

        val micBtn = Button(this).apply {
            text = if (isMicGranted) "✓ Microphone Ready" else "Allow Microphone"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(if (isMicGranted) theme.TEXT else theme.ON_ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            background = Ui.rounded(if (isMicGranted) theme.SURFACE_HI else theme.ACCENT, dp(10).toFloat())
            minHeight = dp(44)
            isEnabled = !isMicGranted
            setOnClickListener {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RC_MIC)
            }
        }
        micCard.addView(micBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        contentCol.addView(micCard)
    }

    // -------------------------------------------------------------------------
    // STEP 4: Favorite Chips Selection (Seeds ★ Frequent + Recent)
    // -------------------------------------------------------------------------
    private fun renderFavoriteChipsStep() {
        contentCol.addView(TextView(this).apply {
            text = "Pick your favorite chips"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        contentCol.addView(TextView(this).apply {
            text = "Tap the services you want in ★ Frequent + Recent right from launch. Tap ★ to pick your default."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(4), 0, dp(12))
        })

        val allServices = AiServices.allConfigured(prefs)
        val byId = allServices.associateBy { it.id }

        // Live Preview Strip of ★ Frequent + Recent
        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(this@OnboardingActivity, theme)
            setPadding(dp(12), dp(10), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        previewCard.addView(TextView(this).apply {
            text = "Your ★ Frequent + Recent bar (${selectedFavorites.size} selected)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.ACCENT)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
        })

        val previewScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val orderedPreviewIds = linkedSetOf(chosenDefaultId).apply { addAll(selectedFavorites) }
        for (id in orderedPreviewIds) {
            val srv = byId[id] ?: continue
            val isDef = id == chosenDefaultId
            val pill = TextView(this).apply {
                text = if (isDef) "★ ${srv.name}" else srv.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(if (isDef) theme.ON_ACCENT else theme.TEXT)
                typeface = if (isDef) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = Ui.pill(this@OnboardingActivity, if (isDef) theme.ACCENT else theme.SURFACE_HI)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(6) }
            }
            previewRow.addView(pill)
        }
        previewScroll.addView(previewRow)
        previewCard.addView(previewScroll)
        contentCol.addView(previewCard)

        val groups = listOf(
            "AI Assistants" to listOf("gemini", "chatgpt", "claude", "perplexity", "deepseek", "grok", "copilot"),
            "Search & Media" to listOf("google", "youtube", "reddit", "wikipedia", "github", "spotify", "x"),
            "Everyday Tools" to listOf("maps", "translate", "amazon", "duckduckgo")
        )

        for ((groupTitle, ids) in groups) {
            val available = ids.mapNotNull { byId[it] }
            if (available.isEmpty()) continue

            contentCol.addView(TextView(this).apply {
                text = groupTitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(theme.TEXT)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(4), 0, dp(8))
            })

            var idx = 0
            while (idx < available.size) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                for (c in 0..1) {
                    val itemIdx = idx + c
                    if (itemIdx < available.size) {
                        val srv = available[itemIdx]
                        val isFav = selectedFavorites.contains(srv.id)
                        val isDef = chosenDefaultId == srv.id

                        val chipCard = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(12), dp(10), dp(8), dp(10))
                            background = GradientDrawable().apply {
                                setColor(if (isFav) theme.SURFACE_HI else theme.CARD)
                                cornerRadius = dp(12).toFloat()
                                setStroke(dp(if (isFav) 2 else 1), if (isFav) theme.ACCENT else theme.CARD_BORDER)
                            }
                            isClickable = true
                            isFocusable = true
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (c == 0) rightMargin = dp(8)
                            }
                            setOnClickListener {
                                if (selectedFavorites.contains(srv.id)) {
                                    if (selectedFavorites.size > 1) {
                                        selectedFavorites.remove(srv.id)
                                        if (chosenDefaultId == srv.id) {
                                            chosenDefaultId = selectedFavorites.first()
                                        }
                                    } else {
                                        Ui.showMascotToast(
                                            this@OnboardingActivity,
                                            "Keep at least 1 favorite chip selected.",
                                            prefs.mascotStyle,
                                            type = ToastType.GENERAL
                                        )
                                    }
                                } else {
                                    selectedFavorites.add(srv.id)
                                }
                                persistFavoriteChips()
                                renderStep(3)
                            }
                        }

                        chipCard.addView(TextView(this).apply {
                            text = if (isFav) "✓ ${srv.name}" else srv.name
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                            setTextColor(if (isFav) theme.TEXT else theme.MUTED)
                            typeface = if (isFav) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })

                        val starBtn = TextView(this).apply {
                            text = if (isDef) "★" else "☆"
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                            setTextColor(if (isDef) Color.parseColor("#F59E0B") else theme.MUTED)
                            gravity = Gravity.CENTER
                            minWidth = dp(32)
                            minHeight = dp(32)
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                chosenDefaultId = srv.id
                                selectedFavorites.add(srv.id)
                                persistFavoriteChips()
                                renderStep(3)
                            }
                        }
                        chipCard.addView(starBtn)
                        row.addView(chipCard)
                    } else {
                        row.addView(View(this).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                        })
                    }
                }
                contentCol.addView(row)
                idx += 2
            }
        }

        contentCol.addView(TextView(this).apply {
            text = "All 35+ chips, custom websites, native app links, and drag-handle reordering stay ready in Settings."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.MUTED)
            setPadding(dp(4), dp(8), dp(4), 0)
        })
    }

    // -------------------------------------------------------------------------
    // STEP 5: Everyday Essentials (90% Setup) & Live Try-It
    // -------------------------------------------------------------------------
    private fun renderPreferencesAndTryItStep() {
        val mascot = MascotHelper.getMascot(prefs.mascotStyle)

        contentCol.addView(TextView(this).apply {
            text = "Everyday preferences"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        contentCol.addView(TextView(this).apply {
            text = "Set how OpenAssist behaves day-to-day. You can adjust anything later in Settings."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(4), 0, dp(14))
        })

        val prefsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(this@OnboardingActivity, theme)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        addPrefToggle(
            prefsCard,
            "Save Local History",
            "Keep recent queries and chat links encrypted 100% on your phone. Zero cloud tracking.",
            prefs.isHistoryEnabled
        ) { prefs.isHistoryEnabled = it }

        addPrefDivider(prefsCard)

        addPrefToggle(
            prefsCard,
            "Auto-Listen on Launch",
            "Start voice dictation automatically the moment you summon OpenAssist.",
            prefs.autoStartMic
        ) { prefs.autoStartMic = it }

        addPrefDivider(prefsCard)

        addPrefToggle(
            prefsCard,
            "Auto-Read Aloud Replies",
            "Automatically speak AI answers aloud with a minimizable playback bar.",
            prefs.isAutoSpeakEnabled
        ) { prefs.isAutoSpeakEnabled = it }

        contentCol.addView(prefsCard)

        // Live Try-It Preview Card
        val tryCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(theme.SURFACE_HI)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), theme.ACCENT)
            }
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        tryCard.addView(ImageView(this).apply {
            setImageResource(mascot.drawableRes)
            val s = dp(48)
            layoutParams = LinearLayout.LayoutParams(s, s).apply { rightMargin = dp(14) }
        })
        val tryTxt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        tryTxt.addView(TextView(this).apply {
            text = "${mascot.name} is ready!"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        tryTxt.addView(TextView(this).apply {
            text = "Tap \"Try Circle to Search Now\" below to practice drawing a circle on a sample card with your chosen chips."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(3), 0, 0)
        })
        tryCard.addView(tryTxt)
        contentCol.addView(tryCard)

        contentCol.addView(TextView(this).apply {
            text = "Power-user options — offline Whisper models, latency benchmarks, custom chip ordering, and language packs — are waiting whenever you want them in Settings."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.MUTED)
            setPadding(dp(4), dp(2), dp(4), 0)
        })
    }

    private fun addPrefDivider(parent: LinearLayout) {
        parent.addView(View(this).apply {
            setBackgroundColor(theme.CARD_BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        })
    }

    private fun addPrefToggle(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(12)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(theme.MUTED)
            setPadding(0, dp(2), 0, 0)
        })
        val sw = Switch(this).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
        row.setOnClickListener {
            sw.isChecked = !sw.isChecked
        }
        row.addView(textCol)
        row.addView(sw)
        parent.addView(row)
    }

    private fun persistFavoriteChips() {
        prefs.seedFavoriteChips(selectedFavorites.toList(), chosenDefaultId)
    }

    private fun completeOnboarding(openTryIt: Boolean) {
        persistFavoriteChips()
        prefs.firstRunDone = true
        LauncherAliasHelper.updateLauncherIcon(this, prefs.mascotStyle)

        if (openTryIt) {
            try {
                ScreenshotHolder.bitmap = createPracticeScreenshotBitmap()
                val overlayIntent = Intent(this, OverlayActivity::class.java).apply {
                    putExtra("practice_mode", true)
                }
                startActivity(overlayIntent)
                finish()
                return
            } catch (_: Throwable) {
                // Fallback safely to Settings if overlay launch fails
            }
        }

        val isReplay = intent.getBooleanExtra(EXTRA_REPLAY, false)
        if (!isReplay) {
            try {
                startActivity(Intent(this, SettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            } catch (_: Throwable) {}
        }
        finish()
    }

    private fun createPracticeScreenshotBitmap(): Bitmap {
        val w = 1080
        val h = 1920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint().apply { color = Color.parseColor("#0F172A") }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        val cardRect = RectF(64f, 340f, w - 64f, 1140f)
        canvas.drawRoundRect(cardRect, 40f, 40f, cardPaint)
        canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#60A5FA")
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 56f
            typeface = Typeface.DEFAULT_BOLD
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 38f
        }

        canvas.drawText("CIRCLE TO SEARCH PRACTICE", 116f, 430f, accentPaint)
        canvas.drawText("Topological Qubit Fidelity", 116f, 520f, titlePaint)
        canvas.drawText("Draw a circle around any text,", 116f, 620f, bodyPaint)
        canvas.drawText("equation, or card to crop and ask", 116f, 680f, bodyPaint)
        canvas.drawText("your favorite AI right away.", 116f, 740f, bodyPaint)

        val formulaBox = RectF(116f, 820f, w - 116f, 1020f)
        val formulaBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
        canvas.drawRoundRect(formulaBox, 24f, 24f, formulaBg)
        canvas.drawRoundRect(formulaBox, 24f, 24f, borderPaint)

        val formulaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#93C5FD")
            textSize = 44f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText("psi(t) = exp(-iHt) psi(0)", 160f, 910f, formulaPaint)
        canvas.drawText("Coherence gain: 14,000x", 160f, 975f, bodyPaint)

        return bmp
    }
}
