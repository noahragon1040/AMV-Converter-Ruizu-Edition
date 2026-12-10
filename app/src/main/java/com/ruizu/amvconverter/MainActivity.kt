
package com.ruizu.amvconverter

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.net.Uri
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.view.View
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*
import android.text.TextUtils
import android.provider.OpenableColumns
import android.animation.ValueAnimator
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.util.Locale
import kotlin.math.*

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
    private var conversionInProgress = false
    private var activityDestroyed = false

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(255, 226, 155)
    private val platinum = Color.rgb(232, 236, 244)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(8, 8, 10)
        window.navigationBarColor = Color.rgb(8, 8, 10)

        val rootFrame = FrameLayout(this)

        val animatedBackground = SunsetBackgroundView(this)
        rootFrame.addView(
            animatedBackground,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(84), dp(20), dp(28))
        }

        val title = TextView(this).apply {
            val titleText =
                android.text.SpannableString("AMV CONVERTER")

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
            setTypeface(
                Typeface.create("serif", Typeface.BOLD)
            )
            letterSpacing = 0.025f
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        root.addView(title, matchWidth())

        val subtitle = TextView(this).apply {
            text = "R U I Z U   E D I T I O N"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(Typeface.create("serif", Typeface.BOLD))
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
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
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
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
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
            this, "FIT\nENTIRE\nVIDEO", gold, true, true, true
        )
        fillButton = ShineButton(
            this, "FILL\nSCREEN", gold, false, true, true
        )
        stretchButton = ShineButton(
            this, "STRETCH\nTO SCREEN", gold, false, true, true
        )

        val modes = listOf(
            fitButton to "fit",
            fillButton to "fill",
            stretchButton to "stretch"
        )

        modes.forEach { (button, mode) ->
            button.textSize = 12f
            button.setOnClickListener {
                if (!conversionInProgress) {
                    prefs.edit()
                        .putString("sizing_mode", mode)
                        .apply()
                    updateModeButtons(mode)
                }
            }

            modeRow.addView(
                button,
                LinearLayout.LayoutParams(
                    0, dp(100), 1f
                ).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            )
        }

        root.addView(modeRow, matchWidth())

        val savedMode =
            prefs.getString("sizing_mode", "fit") ?: "fit"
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
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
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
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setOnClickListener { startConversion() }
        }
        root.addView(convertButton, buttonParams(76))

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.TRANSPARENT)
            addView(root)
        }

        rootFrame.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(rootFrame)
    }

    private fun matchWidth(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

    private fun buttonParams(height: Int) =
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
        if (conversionInProgress) return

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
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )
                if (index >= 0) name = cursor.getString(index)
            }
        }

        return name ?: uri.lastPathSegment ?: "Converted_Video"
    }

    private fun makeOutputName(originalName: String): String {
        val baseName = originalName
            .substringBeforeLast('.', originalName)
            .trim()
            .ifBlank { "Converted_Video" }

        val safeName = baseName.replace(
            Regex("[\\\\/:*?\"<>|]"), "_"
        )

        return "$safeName.amv"
    }

    private fun quotePath(path: String): String =
        "\"" + path.replace("\\", "\\\\")
            .replace("\"", "\\\"") + "\""

    private fun showConversionError(details: String) {
        AlertDialog.Builder(this)
            .setTitle("AMV CONVERSION FAILED")
            .setMessage(
                details.ifBlank {
                    "FFmpeg did not provide additional error information."
                }.takeLast(5000)
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun startConversion() {
        if (conversionInProgress) return

        val uri = selectedUri

        if (uri == null) {
            Toast.makeText(
                this,
                "Please choose a video first.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        conversionInProgress = true
        convertButton.isEnabled = false
        progressBar.progress = 0
        progressBar.isIndeterminate = false
        progressBar.visibility = View.VISIBLE
        statusText.text = "PREPARING YOUR VIDEO..."

        val sourceName = selectedDisplayName
        val sizingMode =
            prefs.getString("sizing_mode", "fit") ?: "fit"

        pendingOutputName = makeOutputName(sourceName)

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

                val baseVideoFilter = when (sizingMode) {
                    "fill" ->
                        "scale=300:240:force_original_aspect_ratio=increase," +
                        "crop=300:240"

                    "stretch" ->
                        "scale=300:240"

                    else ->
                        "scale=300:240:force_original_aspect_ratio=decrease," +
                        "pad=300:240:(ow-iw)/2:(oh-ih)/2:black"
                }

                val videoFilter =
                    "$baseVideoFilter,pad=330:240:30:0:black," +
                    "crop=300:240:0:0"

                val command =
                    "-y -i ${quotePath(inputFile.absolutePath)} " +
                    "-map 0:v:0 -map 0:a:0 " +
                    "-vf \"$videoFilter\" " +
                    "-r 15 -c:v amv -pix_fmt yuvj420p " +
                    "-c:a adpcm_ima_amv -ar 22050 -ac 1 " +
                    "-block_size 1470 " +
                    "-f amv ${quotePath(outputFile.absolutePath)}"

                val finalInputFile = inputFile
                val finalOutputFile = outputFile


                runOnUiThread {
                    if (!activityDestroyed && !isFinishing) {
                        statusText.text = "CONVERTING VIDEO..."
                        progressBar.isIndeterminate = durationMs <= 0L
                    }
                }

                if (activityDestroyed || isFinishing) {
                    finalInputFile.delete()
                    finalOutputFile.delete()
                    throw Exception("Activity was closed.")
                }

                // Start FFmpeg on the background thread.
                FFmpegKit.executeAsync(
                    command,
                    { session ->
                        val success =
                            ReturnCode.isSuccess(session.returnCode)

                        val outputText = session.output ?: ""
                        val errorDetails =
                            "FFmpeg return code: ${session.returnCode}\n\n$outputText"

                        runOnUiThread {
                            if (activityDestroyed || isFinishing) {
                                finalInputFile.delete()
                                finalOutputFile.delete()
                                return@runOnUiThread
                            }

                            progressBar.isIndeterminate = false
                            progressBar.visibility = View.GONE
                            convertButton.isEnabled = true
                            conversionInProgress = false

                            if (
                                success &&
                                finalOutputFile.exists() &&
                                finalOutputFile.length() > 0
                            ) {
                                progressBar.progress = 100
                                pendingOutput = finalOutputFile
                                statusText.text =
                                    "CONVERSION COMPLETE — CHOOSE SAVE LOCATION"
                                saveConvertedFile()
                            } else {
                                finalOutputFile.delete()
                                statusText.text = "CONVERSION FAILED"
                                showConversionError(errorDetails)
                            }

                            finalInputFile.delete()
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
                                if (
                                    !activityDestroyed &&
                                    !isFinishing &&
                                    conversionInProgress
                                ) {
                                    progressBar.progress = percent
                                    statusText.text = String.format(
                                        Locale.US,
                                        "CONVERTING VIDEO... %d%%  •  %02d:%02d PROCESSED",
                                        percent,
                                        minutes,
                                        remainingSeconds
                                    )
                                }
                            }
                        }
                    }
                )

            } catch (e: Throwable) {
                inputFile?.delete()
                outputFile?.delete()

                runOnUiThread {
                    if (!activityDestroyed && !isFinishing) {
                        progressBar.isIndeterminate = false
                        progressBar.visibility = View.GONE
                        convertButton.isEnabled = true
                        conversionInProgress = false
                        statusText.text = "CONVERSION FAILED"
                        showConversionError(
                            e.message ?: e.javaClass.simpleName
                        )
                    }
                }
            }
        }.start()
    }

    private fun saveConvertedFile() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, pendingOutputName)
        }

        startActivityForResult(intent, saveVideoRequest)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            requestCode == pickVideoRequest &&
            resultCode == Activity.RESULT_OK
        ) {
            val uri = data?.data ?: return
            selectedUri = uri
            selectedDisplayName = getDisplayName(uri)
            selectedFile.text = selectedDisplayName
            statusText.text = "READY TO CONVERT"
            progressBar.progress = 0
        }

        if (requestCode == saveVideoRequest) {
            if (resultCode == Activity.RESULT_OK) {
                val destination = data?.data
                val source = pendingOutput

                if (destination != null && source != null) {
                    try {
                        contentResolver.openOutputStream(destination)?.use {
                            output ->
                            source.inputStream().use { input ->
                                input.copyTo(output)
                            }
                        } ?: throw Exception(
                            "Could not create output file."
                        )

                        statusText.text = "AMV FILE SAVED SUCCESSFULLY"

                        Toast.makeText(
                            this,
                            "Your AMV video has been saved.",
                            Toast.LENGTH_LONG
                        ).show()

                    } catch (e: Exception) {
                        statusText.text = "SAVE FAILED"
                        showConversionError(
                            e.message ?: "Could not save the AMV file."
                        )
                    }
                }
            } else {
                statusText.text =
                    "CONVERSION COMPLETE — FILE NOT SAVED"
            }
        }
    }

    override fun onDestroy() {
        activityDestroyed = true
        super.onDestroy()
    }
}

/*
 * Animated sunset background.
 * The original image supplies the scenery.
 * Drawing effects add drifting clouds, sunlight,
 * ocean movement, and one central reflection.
 */
class SunsetBackgroundView(
    context: android.content.Context
) : View(context) {

    private val bitmap = BitmapFactory.decodeResource(
        resources,
        R.drawable.amv_sunlight_bg
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val handler = Handler(Looper.getMainLooper())
    private var phase = 0f
    private var lastTime = System.currentTimeMillis()

    private val animation = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val delta = (now - lastTime).coerceAtMost(100L)
            lastTime = now

            phase += delta / 1000f
            invalidate()
            handler.postDelayed(this, 40L)
        }
    }

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastTime = System.currentTimeMillis()
        handler.removeCallbacks(animation)
        handler.post(animation)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(animation)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        if (w <= 0f || h <= 0f) return

        // Draw the original sunset photograph.
        bitmap?.let {
            val scale = max(
                w / it.width,
                h / it.height
            )

            val drawWidth = it.width * scale
            val drawHeight = it.height * scale

            val left = (w - drawWidth) / 2f
            val top = (h - drawHeight) / 2f

            val destination = RectF(
                left, top,
                left + drawWidth,
                top + drawHeight
            )

            canvas.drawBitmap(it, null, destination, paint)
        } ?: canvas.drawColor(Color.BLACK)

        // Dark cinematic overlay for readable controls.
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(115, 0, 0, 0),
                Color.argb(125, 0, 0, 0),
                Color.argb(165, 0, 0, 0)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // Cover the old second horizon sun.
        val horizon = h * 0.49f

        paint.shader = LinearGradient(
            0f, horizon - h * 0.035f,
            0f, horizon + h * 0.055f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(180, 8, 6, 4),
                Color.argb(220, 5, 5, 6),
                Color.argb(80, 5, 5, 6)
            ),
            floatArrayOf(0f, 0.35f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(
            0f, horizon - h * 0.04f,
            w, horizon + h * 0.07f,
            paint
        )
        paint.shader = null

        drawCloudMotion(canvas, w, h)
        drawSunGlow(canvas, w, h)
        drawOceanReflection(canvas, w, h, horizon)
    }

    private fun drawCloudMotion(
        canvas: Canvas,
        w: Float,
        h: Float
    ) {
        val positions = listOf(
            0.12f to 0.18f,
            0.36f to 0.27f,
            0.70f to 0.22f,
            0.88f to 0.34f
        )

        positions.forEachIndexed { index, pair ->
            val speed = 0.004f + index * 0.0015f
            val drift = (phase * speed * w) % (w * 0.22f)
            val x = (pair.first * w + drift) % (w + 100f)
            val y = pair.second * h

            paint.shader = RadialGradient(
                x, y,
                w * 0.16f,
                intArrayOf(
                    Color.argb(28, 255, 180, 65),
                    Color.argb(12, 255, 155, 45),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, w * 0.16f, paint)
        }

        paint.shader = null
    }

    private fun drawSunGlow(
        canvas: Canvas,
        w: Float,
        h: Float
    ) {
        // The original sky sun remains the only sun.
        // A gentle animated glow is drawn over it.
        val sunX = w * 0.76f
        val sunY = h * 0.13f
        val pulse = 0.94f + 0.06f * sin(phase * 1.2f)
        val radius = w * 0.29f * pulse

        paint.shader = RadialGradient(
            sunX, sunY,
            radius,
            intArrayOf(
                Color.argb(42, 255, 245, 180),
                Color.argb(25, 255, 185, 65),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        canvas.drawCircle(sunX, sunY, radius, paint)
        paint.shader = null

        // Slow, subtle rotating sun rays.
        paint.strokeWidth = 2f
        paint.color = Color.argb(28, 255, 220, 135)

        for (i in 0 until 12) {
            val angle =
                i * PI / 6.0 + sin(phase * 0.35f) * 0.025

            val inner = w * 0.11f
            val outer = w * 0.38f

            canvas.drawLine(
                sunX + cos(angle).toFloat() * inner,
                sunY + sin(angle).toFloat() * inner,
                sunX + cos(angle).toFloat() * outer,
                sunY + sin(angle).toFloat() * outer,
                paint
            )
        }
    }

    private fun drawOceanReflection(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizon: Float
    ) {
        val centerX = w * 0.50f

        // One central reflection only.
        val shimmer = 0.85f +
            0.15f * sin(phase * 2.2f)

        paint.shader = LinearGradient(
            centerX, horizon,
            centerX, h,
            intArrayOf(
                Color.argb(130, 255, 225, 130),
                Color.argb(65, 255, 180, 55),
                Color.argb(18, 255, 150, 35),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )

        canvas.drawRect(
            centerX - w * 0.065f,
            horizon,
            centerX + w * 0.065f,
            h,
            paint
        )
        paint.shader = null

        // Moving horizontal wave highlights.
        for (i in 0 until 34) {
            val progress = i / 34f
            val y = horizon + progress * (h - horizon)
            val spread = w * (0.025f + progress * 0.35f)

            val wave = sin(
                phase * 2.1f + i * 0.75f
            )

            val lineWidth = spread *
                (0.35f + abs(wave) * 0.65f)

            val alpha = (
                (65f * shimmer) *
                (1f - progress * 0.45f)
            ).toInt().coerceIn(0, 75)

            wavePaint.color = Color.argb(
                alpha,
                255,
                202,
                105
            )

            wavePaint.strokeWidth =
                1f + progress * 2f

            val offset = wave * w * 0.018f
            val x1 = centerX - lineWidth + offset
            val x2 = centerX + lineWidth + offset

            canvas.drawLine(
                x1, y, x2, y + sin(phase + i) * 2f,
                wavePaint
            )
        }
    }
}

/*
 * Gold buttons and dark unselected sizing buttons.
 */
class ShineButton(
    context: android.content.Context,
    label: String,
    private val accent: Int,
    selected: Boolean,
    private val rounded: Boolean,
    private val isSizingMode: Boolean = false
) : TextView(context) {

    private val shinePaint =
        Paint(Paint.ANTI_ALIAS_FLAG)

    private val rect = RectF()
    private var shinePosition = -1f

    private val shineAnimator =
        ValueAnimator.ofFloat(-1f, 1.5f).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()

            addUpdateListener {
                shinePosition = it.animatedValue as Float
                invalidate()
            }
        }

    init {
        text = label
        gravity = Gravity.CENTER
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(8, 8, 8, 8)
        isAllCaps = false
        elevation = dpValue(4).toFloat()
        setSelectedStyle(selected)
    }

    private fun dpValue(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    fun setSelectedStyle(selected: Boolean) {
        val useGoldStyle = !isSizingMode || selected

        val top = if (useGoldStyle) {
            Color.rgb(255, 229, 165)
        } else {
            Color.rgb(48, 48, 52)
        }

        val middle = if (useGoldStyle) {
            accent
        } else {
            Color.rgb(34, 34, 38)
        }

        val bottom = if (useGoldStyle) {
            Color.rgb(178, 126, 39)
        } else {
            Color.rgb(20, 20, 23)
        }

        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(top, middle, bottom)
        ).apply {
            cornerRadius =
                if (rounded) dpValue(14).toFloat() else 0f

            setStroke(
                dpValue(if (selected || !isSizingMode) 2 else 1),
                if (useGoldStyle) {
                    Color.rgb(238, 207, 135)
                } else {
                    Color.rgb(130, 105, 62)
                }
            )
        }

        setTextColor(
            if (useGoldStyle) {
                Color.rgb(28, 25, 18)
            } else {
                Color.rgb(232, 198, 119)
            }
        )

        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!shineAnimator.isStarted) shineAnimator.start()
    }

    override fun onDetachedFromWindow() {
        shineAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!isEnabled || !shineAnimator.isStarted) return

        val save = canvas.save()
        rect.set(
            0f, 0f,
            width.toFloat(),
            height.toFloat()
        )

        val shineWidth = width * 0.22f
        val center = shinePosition * width
        val left = center - shineWidth
        val right = center + shineWidth

        shinePaint.shader = LinearGradient(
            left, 0f, right, height.toFloat(),
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(85, 255, 255, 255),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        canvas.clipRect(rect)
        canvas.drawRoundRect(
            rect,
            dpValue(14).toFloat(),
            dpValue(14).toFloat(),
            shinePaint
        )

        shinePaint.shader = null
        canvas.restoreToCount(save)
    }
}
