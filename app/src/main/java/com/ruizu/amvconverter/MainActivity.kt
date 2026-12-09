
package com.ruizu.amvconverter

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.*
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

class MainActivity : Activity() {

    private val pickVideoRequest = 1001
    private val saveVideoRequest = 1002

    private val outputWidth = 288
    private val outputHeight = 240

    private val prefs by lazy {
        getSharedPreferences("amv_settings", MODE_PRIVATE)
    }

    private lateinit var selectedFile: TextView
    private lateinit var modeGroup: RadioGroup
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var convertButton: Button

    private var selectedUri: Uri? = null
    private var pendingOutput: File? = null

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(245, 218, 151)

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
            text = "Test output profile: 288 × 240, 15 FPS, 22,050 Hz mono audio."
            textSize = 13f
            setTextColor(lightGold)
            setPadding(0, 20, 0, 16)
        }
        root.addView(details)

        progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(gold)
            visibility = View.GONE
        }
        root.addView(progressBar)

        statusText = TextView(this).apply {
            text = "Ready to convert."
            textSize = 13f
            setTextColor(lightGold)
            setPadding(0, 12, 0, 12)
        }
        root.addView(statusText)

        convertButton = Button(this).apply {
            text = "Convert to AMV"
            setTextColor(lightGold)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            background = metallicButton()
            setOnClickListener { startConversion() }
        }
        root.addView(convertButton)

        val note = TextView(this).apply {
            text = "AMV output: 288 × 240, 15 FPS, IMA ADPCM audio. Choose a video with an audio track."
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

    private fun startConversion() {
        val uri = selectedUri

        if (uri == null) {
            Toast.makeText(
                this,
                "Please choose a video first.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        convertButton.isEnabled = false
        progressBar.visibility = View.VISIBLE
        statusText.text = "Preparing your video..."

        Thread {
            try {
                val inputFile = File(
                    cacheDir,
                    "amv_input_${System.currentTimeMillis()}"
                )

                contentResolver.openInputStream(uri)?.use { input ->
                    inputFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("Could not read selected video.")

                val outputFile = File(
                    cacheDir,
                    "amv_output_${System.currentTimeMillis()}.amv"
                )

                val sizingMode = prefs.getString("sizing_mode", "fit")

                val videoFilter = when (sizingMode) {
                    "fill" ->
                        "scale=$outputWidth:$outputHeight:force_original_aspect_ratio=increase,crop=$outputWidth:$outputHeight"

                    "stretch" ->
                        "scale=$outputWidth:$outputHeight"

                    else ->
                        "scale=$outputWidth:$outputHeight:force_original_aspect_ratio=decrease,pad=$outputWidth:$outputHeight:(ow-iw)/2:(oh-ih)/2:black"
                }

                val command =
                    "-y -i ${inputFile.absolutePath} " +
                    "-map 0:v:0 -map 0:a:0 " +
                    "-vf \"$videoFilter\" " +
                    "-r 15 " +
                    "-c:v amv " +
                    "-pix_fmt yuvj420p " +
                    "-c:a adpcm_ima_amv " +
                    "-ar 22050 -ac 1 " +
                    "-block_size 1470 " +
                    "-f amv ${outputFile.absolutePath}"

                runOnUiThread {
                    statusText.text = "Converting video to AMV..."
                }

                FFmpegKit.executeAsync(command) { session ->
                    val success = ReturnCode.isSuccess(session.returnCode)

                    runOnUiThread {
                        progressBar.visibility = View.GONE
                        convertButton.isEnabled = true

                        if (success && outputFile.exists() &&
                            outputFile.length() > 0
                        ) {
                            pendingOutput = outputFile
                            statusText.text =
                                "Conversion finished! Choose where to save your AMV file."
                            saveConvertedFile()
                        } else {
                            statusText.text =
                                "Conversion failed. Try another video with an audio track."
                            Toast.makeText(
                                this,
                                "AMV conversion failed. We'll investigate the error.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    progressBar.visibility = View.GONE
                    convertButton.isEnabled = true
                    statusText.text = "Could not prepare the selected video."
                    Toast.makeText(
                        this,
                        e.message ?: "An error occurred.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun saveConvertedFile() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "Converted_Video.amv")
        }

        startActivityForResult(intent, saveVideoRequest)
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

        if (requestCode == saveVideoRequest) {
            val destination = data?.data

            if (resultCode == RESULT_OK && destination != null) {
                val source = pendingOutput

                if (source == null) {
                    statusText.text = "The converted file could not be found."
                    return
                }

                statusText.text = "Saving AMV file..."

                Thread {
                    try {
                        contentResolver.openOutputStream(destination)?.use { output ->
                            source.inputStream().use { input ->
                                input.copyTo(output)
                            }
                        } ?: throw Exception("Could not save the file.")

                        source.delete()

                        runOnUiThread {
                            pendingOutput = null
                            statusText.text = "Your AMV file has been saved!"
                            Toast.makeText(
                                this,
                                "AMV file saved successfully!",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            statusText.text = "Could not save the AMV file."
                            Toast.makeText(
                                this,
                                e.message ?: "Save failed.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }.start()

            } else {
                statusText.text =
                    "Saving cancelled. Your converted file is still available in the app temporarily."
            }
        }
    }
}

private object ViewId {
    private var current = 2000
    fun next(): Int = ++current
}
