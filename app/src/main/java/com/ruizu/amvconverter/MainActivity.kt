package com.ruizu.amvconverter

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Path
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.GradientDrawable
import android.animation.ValueAnimator
import android.view.View
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*
import android.text.TextUtils
import android.provider.OpenableColumns
import android.media.MediaMetadataRetriever
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.util.Locale

class MainActivity : Activity() {

    private val pickVideoRequest = 1001
    private val saveVideoRequest = 1002

    private val outputWidth = 300
    private val outputHeight = 240

    private val prefs by lazy {
        getSharedPreferences("amv_settings", MODE_PRIVATE)
    }

    private lateinit var selectedFile: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var convertButton: ShineButton
    private lateinit var fitButton: ShineButton
    private lateinit var fillButton: ShineButton
    private lateinit var stretchButton: ShineButton

    private var selectedUri: Uri? = null
    private var selectedDisplayName = "Converted_Video"
    private var pendingOutputName = "Converted_Video.amv"
    private var pendingOutput: File? = null

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(255, 226, 155)
    private val platinum = Color.rgb(232, 236, 244)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(8, 8, 10)
        window.navigationBarColor = Color.rgb(8, 8, 10)

        val backgroundBitmap = BitmapFactory.decodeResource(
            resources, R.drawable.amv_sunlight_bg
        )

        val photoLayer = BitmapDrawable(resources, backgroundBitmap).apply {
            gravity = Gravity.FILL
        }

        val darkOverlay = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(148, 3, 5, 10),
                Color.argb(168, 9, 8, 8),
                Color.argb(178, 5, 6, 9)
            )
        )

        val layeredBackground =
            LayerDrawable(arrayOf(photoLayer, darkOverlay))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(84), dp(20), dp(28))
            background = layeredBackground
        }

        val title = TextView(this).apply {
            val titleText = android.text.SpannableString("AMV CONVERTER")

            titleText.setSpan(
                android.text.style.ForegroundColorSpan(platinum),
                0, 3,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            titleText.setSpan(
                android.text.style.ForegroundColorSpan(lightGold),
                4, titleText.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            text = titleText
            textSize = 29f
            gravity = Gravity.CENTER
            setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
            letterSpacing = 0.035f
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }

        root.addView(title, matchWidth())

        val subtitle = TextView(this).apply {
            text = "R U I Z U   E D I T I O N"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            setPadding(0, dp(7), 0, dp(22))
            setShadowLayer(6f, 0f, 1f, Color.BLACK)
        }

        root.addView(subtitle, matchWidth())

        val chooseButton = ShineButton(
            this, "▶   CHOOSE A VIDEO", gold, false, true
        ).apply {
            textSize = 17f
            setOnClickListener { chooseVideo() }
        }

        root.addView(chooseButton, buttonParams(60))

        selectedFile = TextView(this).apply {
            text = "No video selected"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 27, 31))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
            setPadding(dp(10), dp(13), dp(10), dp(13))

            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.rgb(250, 251, 255),
                    Color.rgb(180, 187, 199),
                    Color.rgb(225, 229, 237)
                )
            ).apply {
                cornerRadius = dp(12).toFloat()
                setStroke(dp(2), Color.rgb(235, 239, 247))
            }

            elevation = dp(3).toFloat()
        }

        root.addView(selectedFile, matchWidth().apply {
            setMargins(dp(2), dp(10), dp(2), dp(5))
        })

        val sizingTitle = TextView(this).apply {
            text = "—  VIDEO SIZING  —"
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.12f
            setShadowLayer(6f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(8), 0, dp(13))
        }

        root.addView(sizingTitle, matchWidth())

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fitButton = ShineButton(
            this, "FIT\nENTIRE\nVIDEO", gold, true, true
        )

        fillButton = ShineButton(
            this, "FILL\nSCREEN", gold, false, true
        )

        stretchButton = ShineButton(
            this, "STRETCH\nTO SCREEN", gold, false, true
        )

        val modeButtons = listOf(
            fitButton to "fit",
            fillButton to "fill",
            stretchButton to "stretch"
        )

        modeButtons.forEach { (button, mode) ->
            val params = LinearLayout.LayoutParams(
                0, dp(100), 1f
            ).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }

            button.textSize = 12f

            button.setOnClickListener {
                prefs.edit().putString("sizing_mode", mode).apply()
                updateModeButtons(mode)
            }

            modeRow.addView(button, params)
        }

        root.addView(modeRow, matchWidth())

        val savedMode = prefs.getString("sizing_mode", "fit") ?: "fit"
        updateModeButtons(savedMode)

        val details = TextView(this).apply {
            text = "300 × 240    •    15 FPS    •    22,050 Hz MONO"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(lightGold)
            letterSpacing = 0.03f
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(20), 0, dp(20))
        }

        root.addView(details, matchWidth())

        // Horizontal progress bar using actual FFmpeg statistics.
        progressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            progressTintList = ColorStateList.valueOf(gold)
            progressBackgroundTintList =
                ColorStateList.valueOf(Color.DKGRAY)
            visibility = View.GONE
        }

        root.addView(progressBar, matchWidth().apply {
            height = dp(12)
            setMargins(dp(4), dp(5), dp(4), dp(5))
        })

        statusText = TextView(this).apply {
            text = "READY TO CONVERT"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(lightGold)
            letterSpacing = 0.07f
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(12), 0, dp(15))
        }

        root.addView(statusText, matchWidth())

        convertButton = ShineButton(
            this, "⟳   CONVERT TO AMV", gold, false, true
        ).apply {
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setOnClickListener { startConversion() }
        }

        root.addView(convertButton, buttonParams(76))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(5, 6, 8))
            isFillViewport = true
            addView(root)
        }

        setContentView(scroll)
    }

    private fun matchWidth(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

    private fun buttonParams(height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(height)
        ).apply {
            setMargins(0, dp(3), 0, dp(3))
        }

    private fun updateModeButtons(mode: String) {
        fitButton.setSelectedStyle(mode == "fit")
        fillButton.setSelectedStyle(mode == "fill")
        stretchButton.setSelectedStyle(mode == "stretch")
    }

    private fun chooseVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }

        startActivityForResult(intent, pickVideoRequest)
    }

    private fun getDisplayName(uri: Uri): String {
        var name: String? = null

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    name = cursor.getString(index)
                }
            }
        }

        return name
            ?: uri.lastPathSegment
            ?: "Converted_Video"
    }

    private fun makeOutputName(originalName: String): String {
        val baseName = originalName
            .substringBeforeLast('.', originalName)
            .trim()
            .ifBlank { "Converted_Video" }

        val safeName = baseName.replace(
            Regex("[\\\\/:*?\"<>|]"),
            "_"
        )

        return "$safeName.amv"
    }

    private fun quotePath(path: String): String {
        return "\"" +
            path.replace("\\", "\\\\").replace("\"", "\\\"") +
            "\""
    }

    private fun showConversionError(details: String) {
        val cleanDetails = details
            .ifBlank {
                "FFmpeg did not provide additional error information."
            }
            .takeLast(5000)

        AlertDialog.Builder(this)
            .setTitle("AMV CONVERSION FAILED")
            .setMessage(cleanDetails)
            .setPositiveButton("OK", null)
            .show()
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
        progressBar.progress = 0
        progressBar.isIndeterminate = false
        progressBar.visibility = View.VISIBLE
        statusText.text = "PREPARING YOUR VIDEO..."

        Thread {
            var inputFile: File? = null
            var outputFile: File? = null

            try {
                inputFile = File(
                    cacheDir,
                    "amv_input_${System.currentTimeMillis()}"
                )

                contentResolver.openInputStream(uri)?.use { input ->
                    inputFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception(
                    "Could not read the selected video."
                )

                // Read the actual source video duration.
                var durationMs = 0L

                val retriever = MediaMetadataRetriever()

                try {
                    retriever.setDataSource(inputFile.absolutePath)

                    durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L
                } catch (_: Exception) {
                    durationMs = 0L
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }

                outputFile = File(
                    cacheDir,
                    "amv_output_${System.currentTimeMillis()}.amv"
                )

                val sizingMode =
                    prefs.getString("sizing_mode", "fit") ?: "fit"

                // Each sizing mode has its own independent behavior.
                val baseVideoFilter = when (sizingMode) {

                    // Fill: enlarge to cover the screen, cropping sides.
                    "fill" ->
                        "scale=$outputWidth:$outputHeight:" +
                        "force_original_aspect_ratio=increase," +
                        "crop=$outputWidth:$outputHeight"

                    // Stretch: use the entire display, changing proportions.
                    "stretch" ->
                        "scale=$outputWidth:$outputHeight"

                    // Fit: preserve the entire original picture.
                    else ->
                        "scale=$outputWidth:$outputHeight:" +
                        "force_original_aspect_ratio=decrease," +
                        "pad=$outputWidth:$outputHeight:" +
                        "(ow-iw)/2:(oh-ih)/2:black"
                }

                // Preserve the existing 30-pixel rightward adjustment.
                val videoFilter =
                    "$baseVideoFilter," +
                    "pad=330:240:30:0:black," +
                    "crop=300:240:0:0"

                val command =
                    "-y -i ${quotePath(inputFile.absolutePath)} " +
                    "-map 0:v:0 -map 0:a:0 " +
                    "-vf \"$videoFilter\" " +
                    "-r 15 " +
                    "-c:v amv " +
                    "-pix_fmt yuvj420p " +
                    "-c:a adpcm_ima_amv " +
                    "-ar 22050 -ac 1 " +
                    "-block_size 1470 " +
                    "-f amv ${quotePath(outputFile.absolutePath)}"

                pendingOutputName = makeOutputName(selectedDisplayName)

                runOnUiThread {
                    if (durationMs <= 0L) {
                        progressBar.isIndeterminate = true
                        statusText.text = "CONVERTING VIDEO..."
                    } else {
                        progressBar.isIndeterminate = false
                        statusText.text = "CONVERTING VIDEO... 0%"
                    }
                }

                val finalOutput = outputFile

                // Completion callback.
                // Statistics callback supplies real FFmpeg progress.
                FFmpegKit.executeAsync(
                    command,

                    { session ->
                        val success =
                            ReturnCode.isSuccess(session.returnCode)

                        val outputText =
                            session.output ?: ""

                        val stackTrace =
                            session.failStackTrace ?: ""

                        val errorDetails = buildString {
                            append("FFmpeg return code: ")
                            append(session.returnCode)
                            append("\n\n")

                            if (outputText.isNotBlank()) {
                                append(outputText)
                                append("\n\n")
                            }

                            if (stackTrace.isNotBlank()) {
                                append(stackTrace)
                            }

                            if (
                                outputText.contains(
                                    "matches no streams",
                                    ignoreCase = true
                                ) ||
                                outputText.contains(
                                    "does not contain any stream",
                                    ignoreCase = true
                                )
                            ) {
                                append(
                                    "\n\nThe selected video may not " +
                                    "contain a usable audio track."
                                )
                            }
                        }

                        runOnUiThread {
                            progressBar.isIndeterminate = false
                            progressBar.visibility = View.GONE
                            convertButton.isEnabled = true

                            if (
                                success &&
                                finalOutput.exists() &&
                                finalOutput.length() > 0
                            ) {
                                progressBar.progress = 100
                                pendingOutput = finalOutput
                                statusText.text =
                                    "CONVERSION COMPLETE — CHOOSE SAVE LOCATION"

                                saveConvertedFile()
                            } else {
                                statusText.text = "CONVERSION FAILED"
                                showConversionError(errorDetails)
                            }
                        }
                    },

                    null,

                    { statistics ->
                        if (durationMs > 0L) {
                            val processedMs = statistics.time

                            val percent = (
                                processedMs.toDouble() /
                                durationMs.toDouble() * 100.0
                            ).toInt().coerceIn(0, 99)

                            val seconds = processedMs / 1000L
                            val minutes = seconds / 60L
                            val remainingSeconds = seconds % 60L

                            runOnUiThread {
                                progressBar.progress = percent

                                statusText.text = String.format(
                                    Locale.US,
                                    "CONVERTING VIDEO... %d%%  •  %02d:%02d PROCESSED",
                                    percent,
                                    minutes,
                                    remainingSeconds
                                )
                            }
                        } else {
                            runOnUiThread {
                                statusText.text 
