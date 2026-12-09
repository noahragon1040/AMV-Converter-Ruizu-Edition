
package com.ruizu.amvconverter

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private val pickVideoRequest = 1001
    private val prefs by lazy {
        getSharedPreferences("amv_settings", MODE_PRIVATE)
    }

    private lateinit var selectedFile: TextView
    private lateinit var modeGroup: RadioGroup
    private var selectedUri: Uri? = null

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(245, 218, 151)
    private val darkGold = Color.rgb(130, 94, 35)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(10, 10, 11)
        window.navigationBarColor = Color.rgb(10, 10, 11)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.rgb(12, 13, 15),
                    Color.rgb(43, 44, 46),
                    Color.rgb(19, 20, 22),
                    Color.rgb(7, 8, 9)
                )
            )
        }

        val title = TextView(this).apply {
            text = "AMV Converter"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(lightGold)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "RUIZU EDITION"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.15f
            setPadding(0, 4, 0, 24)
        }
        root.addView(subtitle)

        val choose = Button(this).apply {
            text = "Choose a video"
            setTextColor(lightGold)
            textSize = 16f
            background = metallicButton()
            setOnClickListener { chooseVideo() }
        }
        root.addView(choose)

        selectedFile = TextView(this).apply {
            text = "No video selected"
            textSize = 14f
            setTextColor(lightGold)
            setPadding(0, 16, 0, 24)
        }
        root.addView(selectedFile)

        val modeTitle = TextView(this).apply {
            text = "Video sizing"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
        }
        root.addView(modeTitle)

        modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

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
                setTextColor(lightGold)
                buttonTintList = ColorStateList.valueOf(gold)
                id = ViewId.next()
                setPadding(4, 8, 4, 8)
            }

            modeGroup.addView(radio)

            if (prefs.getString("sizing_mode", "fit") == value) {
                modeGroup.check(radio.id)
            }
        }

        modeGroup.setOnCheckedChangeListener { group, checkedId ->
            val radio = group.findViewById<RadioButton>(checkedId)
            if (radio != null) {
                prefs.edit()
                    .putString("sizing_mode", radio.tag as String)
                    .apply()
            }
        }

        root.addView(modeGroup)

        val details = TextView(this).apply {
            text = "Target player profile: 300 × 240, 15 FPS, 22,050 Hz mono audio."
            textSize = 13f
            setTextColor(lightGold)
            setPadding(0, 20, 0, 16)
        }
        root.addView(details)

        val convert = Button(this).apply {
            text = "Convert to AMV"
            setTextColor(lightGold)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            background = metallicButton()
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
            setTextColor(Color.rgb(190, 169, 125))
            setPadding(0, 22, 0, 0)
        }
        root.addView(note)

        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(Color.rgb(10, 10, 11))
                addView(root)
            }
        )
    }

    private fun metallicButton(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(65, 66, 68),
                Color.rgb(27, 28, 30),
                Color.rgb(12, 13, 15)
            )
        ).apply {
            cornerRadius = 14f
            setStroke(2, gold)
        }
    }

    private fun chooseVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(intent, pickVideoRequest)
    }

    @Deprecated("Legacy result callback kept for broad Android compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == pickVideoRequest && resultCode == RESULT_OK) {
            selectedUri = data?.data
            selectedFile.text =
                selectedUri?.lastPathSegment ?: "Video selected"
        }
    }
}

private object ViewId {
    private var current = 2000
    fun next(): Int = ++current
}
