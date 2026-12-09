
package com.ruizu.amvconverter

import android.app.Activity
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
import android.graphics.drawable.GradientDrawable
import android.animation.ValueAnimator
import android.view.View
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*
import android.text.TextUtils
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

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
    private var pendingOutput: File? = null

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(255, 226, 155)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(8, 8, 10)
        window.navigationBarColor = Color.rgb(8, 8, 10)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(48), dp(20), dp(28))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.rgb(5, 6, 9),
                    Color.rgb(31, 27, 20),
                    Color.rgb(13, 13, 15),
                    Color.rgb(4, 5, 7)
                )
            )
        }

        val title = TextView(this).apply {
            text = "AMV CONVERTER"
            textSize = 29f
            gravity = Gravity.CENTER
            setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
            setTextColor(lightGold)
            letterSpacing = 0.06f
        }
        root.addView(title, matchWidth())

        val subtitle = TextView(this).apply {
            text = "R U I Z U   E D I T I O N"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            setPadding(0, dp(7), 0, dp(22))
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
            setTextColor(lightGold)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(dp(8), dp(14), dp(8), dp(18))
        }
        root.addView(selectedFile, matchWidth())

        val sizingTitle = TextView(this).apply {
            text = "—  VIDEO SIZING  —"
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.12f
            setPadding(0, dp(5), 0, dp(13))
        }
        root.addView(sizingTitle, matchWidth())

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fitButton = ShineButton(
            this, "FIT\nENTIRE\nVIDEO", gold, true, false
        )

        fillButton = ShineButton(
            this, "FILL\nSCREEN", gold, false, false
        )

        stretchButton = ShineButton(
            this, "STRETCH\nTO SCREEN", gold, false, false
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
            setPadding(0, dp(20), 0, dp(20))
        }
        root.addView(details, matchWidth())

        progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(gold)
            visibility = View.GONE
        }
        root.addView(progressBar)

        statusText = TextView(this).apply {
            text = "READY TO CONVERT"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(lightGold)
            letterSpacing = 0.07f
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
        statusText.text = "PREPARING YOUR VIDEO..."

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
                    statusText.text = "CONVERTING VIDEO..."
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
                                "CONVERSION COMPLETE — CHOOSE SAVE LOCATION"
                            saveConvertedFile()
                        } else {
                            statusText.text = "CONVERSION FAILED"
                            Toast.makeText(
                                this,
                                "AMV conversion failed. Try another video with an audio track.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    progressBar.visibility = View.GONE
                    convertButton.isEnabled = true
                    statusText.text = "COULD NOT PREPARE VIDEO"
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
                    statusText.text = "CONVERTED FILE NOT FOUND"
                    return
                }

                statusText.text = "SAVING AMV FILE..."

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
                            statusText.text = "AMV FILE SAVED SUCCESSFULLY"
                            Toast.makeText(
                                this,
                                "AMV file saved successfully!",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            statusText.text = "COULD NOT SAVE AMV FILE"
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
                    "SAVE CANCELLED — FILE TEMPORARILY RETAINED"
            }
        }
    }
}

class ShineButton(
    context: android.content.Context,
    label: String,
    private val accent: Int,
    selected: Boolean,
    private val animateLight: Boolean
) : TextView(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private var shinePosition = -0.5f
    private var selectedStyle = selected
    private var animator: ValueAnimator? = null

    init {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(255, 226, 155))
        setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
        setPadding(8, 8, 8, 8)
        isAllCaps = false
        background = null
        setShadowLayer(5f, 0f, 0f, Color.rgb(90, 55, 5))
        setSelectedStyle(selected)
    }

    fun setSelectedStyle(selected: Boolean) {
        selectedStyle = selected
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()

        if (w <= 0f || h <= 0f) {
            super.onDraw(canvas)
            return
        }

        val radius = 14f * resources.displayMetrics.density
        bounds.set(1f, 1f, w - 1f, h - 1f)

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.rgb(62, 59, 51),
                Color.rgb(24, 24, 24),
                Color.rgb(7, 8, 10)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null

        val save = canvas.save()
        val clipPath = Path().apply {
            addRoundRect(bounds, radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        if (animateLight) {
            val shineX = shinePosition * w
            val shineWidth = w * 0.30f

            paint.shader = LinearGradient(
                shineX - shineWidth,
                0f,
                shineX + shineWidth,
                0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(35, 255, 210, 100),
                    Color.argb(150, 255, 235, 175),
                    Color.argb(35, 255, 210, 100),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )

            canvas.save()
            canvas.rotate(-12f, w / 2f, h / 2f)
            canvas.drawRect(-w, -h, w * 2f, h * 2f, paint)
            canvas.restore()
            paint.shader = null
        }

        canvas.restoreToCount(save)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (selectedStyle) 3.5f else 1.5f
        paint.color = if (selectedStyle) {
            Color.rgb(255, 207, 93)
        } else {
            accent
        }
        paint.setShadowLayer(
            if (selectedStyle) 12f else 3f,
            0f, 0f,
            if (selectedStyle) accent else Color.TRANSPARENT
        )
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL

        super.onDraw(canvas)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (animateLight && animator == null) {
            animator = ValueAnimator.ofFloat(-0.5f, 1.5f).apply {
                duration = 2800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    shinePosition = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
