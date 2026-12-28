package com.nayan.wweanswer

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
    companion object {
        const val REQ_PROJECTION = 1001
        const val REQ_OVERLAY = 1002
    }

    private val prefs by lazy { getSharedPreferences("wwe_answer", Context.MODE_PRIVATE) }
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var provider: Spinner

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        createChannel()
        setContentView(buildUi())
    }

    private fun buildUi(): ScrollView {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(30))
            setBackgroundColor(Color.rgb(14, 18, 24))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "⚡"
            textSize = 25f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(229, 57, 53))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        })
        header.addView(TextView(this).apply {
            text = "WWE Quick Answer"
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), 0, 0, 0)
        })
        root.addView(header)

        status = TextView(this).apply {
            text = "Ready"
            setTextColor(Color.rgb(190, 205, 190))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.rgb(25, 35, 31))
        }
        root.addView(card(status, "STATUS"))

        provider = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Gemini", "OpenAI", "Anthropic", "Custom"))
            val name = prefs.getString("provider", "Gemini").orEmpty()
            setSelection(maxOf(0, (adapter as ArrayAdapter<String>).getPosition(name)))
        }
        val apiKey = input("API key", "api_key",
            prefs.getString("api_key", "").orEmpty(), true)
        val model = input("Model", "model",
            prefs.getString("model", "gemini-2.5-flash-lite").orEmpty())
        val baseUrl = input("Base URL", "base_url",
            prefs.getString("base_url", "https://generativelanguage.googleapis.com/v1beta").orEmpty())
        val search = CheckBox(this).apply {
            text = "Google Search"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("google_search", false)
            tag = "google_search"
        }
        val wiki = CheckBox(this).apply {
            text = "Wikipedia"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("wiki", true)
            tag = "wiki"
        }
        val checks = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            tag = "options"
            addView(search)
            addView(wiki)
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val save = Button(this).apply {
            text = "SAVE"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(47, 122, 231))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        }
        val test = Button(this).apply {
            text = "TEST"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(57, 65, 74))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        }
        save.setOnClickListener { saveSettings(apiKey, model, baseUrl, search, wiki) }
        test.setOnClickListener { testConnection(apiKey, model, baseUrl, search, wiki) }
        buttons.addView(save)
        buttons.addView(test)
        root.addView(card(provider, "CONNECTION"))
        val connection = root.getChildAt(root.childCount - 1) as LinearLayout
        connection.addView(apiKey)
        connection.addView(model)
        connection.addView(baseUrl)
        connection.addView(checks)
        connection.addView(buttons)

        val formats = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val chips = buildFormatChips()
        val customRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val custom = EditText(this).apply {
            hint = "Add custom format"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(140, 150, 160))
            setBackgroundColor(Color.rgb(35, 43, 53))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
            setPadding(dp(12), 0, dp(12), 0)
        }
        val add = Button(this).apply {
            text = "ADD"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(47, 122, 231))
        }
        customRow.addView(custom)
        customRow.addView(add)
        formats.addView(chips)
        formats.addView(customRow)
        add.setOnClickListener {
            val name = custom.text.toString().trim()
            if (name.isNotBlank()) {
                val old = prefs.getString("custom_formats", "").orEmpty()
                prefs.edit().putString("custom_formats",
                    if (old.isBlank()) name else "$old|$name").apply()
                status.text = "Format added"
            }
        }
        root.addView(card(formats, "ANSWER FORMAT"))

        root.addView(card(TextView(this).apply {
            text = "1 Allow screen capture\n2 Allow screen overlay\n" +
                "3 Open WhatsApp\n4 Tap GO and copy the answer"
            setTextColor(Color.rgb(205, 210, 216))
            textSize = 15f
        }, "GET STARTED"))

        val start = Button(this).apply {
            text = "START WWE QUICK ANSWER"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(Color.rgb(229, 57, 53))
        }
        start.setOnClickListener { startCapture() }
        root.addView(start)

        provider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                when (provider.selectedItem.toString()) {
                    "Gemini" -> {
                        model.setText("gemini-2.5-flash-lite")
                        baseUrl.setText("https://generativelanguage.googleapis.com/v1beta")
                    }
                    "OpenAI" -> {
                        model.setText("gpt-4o-mini")
                        baseUrl.setText("https://api.openai.com/v1")
                    }
                    "Anthropic" -> {
                        model.setText("claude-3-5-sonnet-latest")
                        baseUrl.setText("https://api.anthropic.com/v1")
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        return ScrollView(this).apply {
            setBackgroundColor(Color.rgb(14, 18, 24))
            addView(root)
        }
    }

    private fun input(labelText: String, key: String, value: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = labelText
            setText(value)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(140, 150, 160))
            setBackgroundColor(Color.rgb(35, 43, 53))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            tag = key
            if (password) inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(8)
            }
        }

    private fun buildFormatChips(): HorizontalScrollView {
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val formats = listOf(
            "AUTO" to "Auto",
            "abc" to "abc",
            "ABC" to "ABC",
            "BOLD_SMALL" to "*abc*",
            "BOLD_CAPS" to "*ABC*",
            "REVERSE" to "Reverse",
            "REVERSE_SMALL_BOLD" to "*back small*",
            "REVERSE_CAPS_BOLD" to "*BACKWARD*",
            "REVERSE_CAPS" to "BACKWARD",
            "NO_SPACE" to "No space"
        )
        val selected = prefs.getString("format", "AUTO")
        formats.forEach { (id, labelText) ->
            val chip = TextView(this).apply {
                text = labelText
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(9), dp(12), dp(9))
                setBackgroundColor(
                    if (id == selected) Color.rgb(229, 57, 53)
                    else Color.rgb(48, 58, 68)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply {
                    marginEnd = dp(8)
                }
            }
            chip.setOnClickListener {
                prefs.edit().putString("format", id).apply()
                status.text = "Answer format: $labelText"
            }
            chips.addView(chip)
        }
        return HorizontalScrollView(this).apply { addView(chips) }
    }

    private fun saveSettings(
        apiKey: EditText,
        model: EditText,
        baseUrl: EditText,
        search: CheckBox,
        wiki: CheckBox
    ) {
        prefs.edit()
            .putString("provider", provider.selectedItem.toString())
            .putString("api_key", apiKey.text.toString().trim())
            .putString("model", model.text.toString().trim())
            .putString("base_url", baseUrl.text.toString().trim())
            .putBoolean("google_search", search.isChecked)
            .putBoolean("wiki", wiki.isChecked)
            .apply()
        status.text = "Settings saved"
    }

    private fun testConnection(
        apiKey: EditText,
        model: EditText,
        baseUrl: EditText,
        search: CheckBox,
        wiki: CheckBox
    ) {
        saveSettings(apiKey, model, baseUrl, search, wiki)
        status.text = "Testing connection"
        worker.execute {
            val result = GeminiClient.testConnection(
                prefs.getString("provider", "Gemini").orEmpty(),
                prefs.getString("api_key", "").orEmpty(),
                prefs.getString("model", "").orEmpty(),
                prefs.getString("base_url", "").orEmpty()
            )
            runOnUiThread { status.text = result }
        }
    }

    private fun startCapture() {
        if (!Settings.canDrawOverlays(this)) {
            startActivityForResult(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ), REQ_OVERLAY)
            status.text = "Allow screen overlay"
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_PROJECTION && resultCode == RESULT_OK && data != null) {
            OverlayService.start(this, resultCode, data)
            status.text = "Overlay running"
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun card(view: View, titleText: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            setBackgroundColor(Color.rgb(27, 33, 42))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
            addView(TextView(this@MainActivity).apply {
                text = titleText
                setTextColor(Color.rgb(150, 160, 172))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, dp(8))
            })
            addView(view)
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "wwe_answer", "WWE Quick Answer",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
