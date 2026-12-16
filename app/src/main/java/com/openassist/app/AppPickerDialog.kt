package com.openassist.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

object AppPickerDialog {
    fun show(
        activity: Activity,
        theme: Ui.Theme,
        onPicked: (AiServices.InstalledAppInfo) -> Unit
    ) {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(activity, theme)
            val pad = Ui.dp(activity, 16)
            setPadding(pad, pad, pad, pad)
        }

        root.addView(TextView(activity).apply {
            text = "Choose Installed App"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(theme.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(activity).apply {
            text = "Tap any app on your phone to link it to this chip"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(theme.MUTED)
            setPadding(0, Ui.dp(activity, 2), 0, Ui.dp(activity, 10))
        })

        val searchInput = EditText(activity).apply {
            hint = "Search installed apps (e.g. Gemini, ChatGPT, YouTube)..."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(theme.TEXT)
            setHintTextColor(theme.MUTED)
            val p = Ui.dp(activity, 10)
            setPadding(p, p, p, p)
            background = Ui.rounded(theme.INPUT_BG, Ui.dp(activity, 8).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = Ui.dp(activity, 8)
            }
        }
        root.addView(searchInput)

        val listLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val loadingRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val p = Ui.dp(activity, 20)
            setPadding(p, p, p, p)
            addView(ProgressBar(activity).apply {
                val s = Ui.dp(activity, 24)
                layoutParams = LinearLayout.LayoutParams(s, s).apply {
                    rightMargin = Ui.dp(activity, 10)
                }
            })
            addView(TextView(activity).apply {
                text = "Loading installed apps..."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(theme.MUTED)
            })
        }
        listLayout.addView(loadingRow)

        val scroll = ScrollView(activity).apply {
            addView(listLayout)
            isFillViewport = true
            val maxH = (activity.resources.displayMetrics.heightPixels * 0.48).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH)
        }
        root.addView(scroll)

        var dialog: AlertDialog? = null
        val closeBtn = Button(activity).apply {
            text = "Cancel"
            textSize = 12f
            background = Ui.rounded(theme.SURFACE_HI, Ui.dp(activity, 8).toFloat())
            setTextColor(theme.MUTED)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(activity, 10)
            }
            setOnClickListener { dialog?.dismiss() }
        }
        root.addView(closeBtn)

        dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.show()
        dialog.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.decorView.setBackgroundColor(Color.TRANSPARENT)
            val dm = activity.resources.displayMetrics
            win.setLayout(
                (dm.widthPixels * 0.92).toInt().coerceAtMost(Ui.dp(activity, 440)),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        var allApps: List<AiServices.InstalledAppInfo> = emptyList()

        fun renderApps(filter: String) {
            listLayout.removeAllViews()
            val q = filter.trim().lowercase()
            val matches = if (q.isEmpty()) {
                allApps
            } else {
                allApps.filter {
                    it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }

            if (matches.isEmpty()) {
                listLayout.addView(TextView(activity).apply {
                    text = if (allApps.isEmpty()) {
                        "No launchable apps detected on this device."
                    } else {
                        "No installed apps match \"$filter\"."
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(theme.MUTED)
                    gravity = Gravity.CENTER
                    val p = Ui.dp(activity, 16)
                    setPadding(p, p, p, p)
                })
                return
            }

            for (app in matches) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val padH = Ui.dp(activity, 10)
                    val padV = Ui.dp(activity, 8)
                    setPadding(padH, padV, padH, padV)
                    background = Ui.rounded(theme.SURFACE_HI, Ui.dp(activity, 10).toFloat())
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = Ui.dp(activity, 6)
                    }
                    setOnClickListener {
                        dialog?.dismiss()
                        onPicked(app)
                    }
                }

                if (app.icon != null) {
                    row.addView(ImageView(activity).apply {
                        setImageDrawable(app.icon)
                        val s = Ui.dp(activity, 32)
                        layoutParams = LinearLayout.LayoutParams(s, s).apply {
                            rightMargin = Ui.dp(activity, 10)
                        }
                    })
                }

                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(activity).apply {
                    text = app.name
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(theme.TEXT)
                    typeface = Typeface.DEFAULT_BOLD
                    isSingleLine = true
                })
                col.addView(TextView(activity).apply {
                    text = app.packageName
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    setTextColor(theme.MUTED)
                    isSingleLine = true
                })
                row.addView(col)

                row.addView(TextView(activity).apply {
                    text = "Select"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(theme.ACCENT)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(Ui.dp(activity, 8), 0, 0, 0)
                })

                listLayout.addView(row)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (allApps.isNotEmpty()) {
                    renderApps(s?.toString() ?: "")
                }
            }
        })

        Thread {
            val loaded = AiServices.getLaunchableApps(activity)
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    allApps = loaded
                    renderApps(searchInput.text?.toString() ?: "")
                }
            }
        }.start()
    }
}
