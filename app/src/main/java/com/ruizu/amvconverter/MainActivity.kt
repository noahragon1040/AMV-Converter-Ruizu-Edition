package com.ruizu.amvconverter

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.*
import android.graphics.Typeface

class MainActivity : Activity() {
    private val pickVideoRequest = 1001
    private val prefs by lazy { getSharedPreferences("amv_settings", MODE_PRIVATE) }
    private lateinit var selectedFile: TextView
    private lateinit var modeGroup: RadioGroup
    private var selectedUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            setBackgroundColor(0xFFF5F5F5.toInt())
        }

        val title = TextView(this).apply {
            text = "AMV Converter"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF202020.toInt())
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Ruizu Edition"
            textSize = 16f
            setTextColor(0xFF555555.toInt())
        }
        root.addView(subtitle)

        val choose = Button(this).apply {
            text = "Choose a video"
            setOnClickListener { chooseVideo() }
        }
        root.addView(choose)

        selectedFile = TextView(this).apply {
            text = "No video selected"
            textSize = 14f
            setPadding(0, 12, 0, 20)
        }
        root.addView(selectedFile)

        val modeTitle = TextView(this).apply {
            text = "Video sizing"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(modeTitle)

        modeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val modes = listOf(
            "Fit Entire Video" to "fit",
            "Fill Screen" to "fill",
            "Stretch to Screen" to "stretch"
        )
        modes.forEach { (label, value) ->
            val radio = RadioButton(this).apply {
                text = label
                tag = value
                textSize = 16f
                id = ViewId.next()
            }
            modeGroup.addView(radio)
            if (prefs.getString("sizing_mode", "fit") == value) {
                modeGroup.check(radio.id)
            }
        }
        modeGroup.setOnCheckedChangeListener { group, checkedId ->
            val radio = group.findViewById<RadioButton>(checkedId)
            if (radio != null) prefs.edit().putString("sizing_mode", radio.tag as String).apply()
        }
        root.addView(modeGroup)

        val details = TextView(this).apply {
            text = "Target player profile: 300 × 240, 15 FPS, 22,050 Hz mono audio."
            textSize = 13f
            setTextColor(0xFF555555.toInt())
            setPadding(0, 18, 0, 12)
        }
        root.addView(details)

        val convert = Button(this).apply {
            text = "Convert to AMV"
            setOnClickListener {
                Toast.makeText(
                    this@MainActivity,
                    "The AMV encoding engine is not connected yet. This preview confirms the app interface and saved sizing preference.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        root.addView(convert)

        val note = TextView(this).apply {
            text = "Preview build: video selection and sizing preference are ready. AMV conversion will be enabled after the encoder is integrated and tested."
            textSize = 12f
            setTextColor(0xFF666666.toInt())
            setPadding(0, 20, 0, 0)
        }
        root.addView(note)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun chooseVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(intent, pickVideoRequest)
    }

    @Deprecated("Legacy result callback kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideoRequest && resultCode == RESULT_OK) {
            selectedUri = data?.data
            selectedFile.text = selectedUri?.lastPathSegment ?: "Video selected"
        }
    }
}

private object ViewId {
    private var current = 2000
    fun next(): Int = ++current
}
