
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
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.GradientDrawable
import android.animation.ValueAnimator
import android.media.MediaMetadataRetriever
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import android.view.View
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*
import android.text.TextUtils
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File

class MainActivity : Activity() {

    private val pickVideoRequest = 1001
    private val saveFolderRequest = 1003

    private val prefs by lazy {
        getSharedPreferences("amv_settings", MODE_PRIVATE)
    }

    private lateinit var selectedFile: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var convertButton: ShineButton
    private lateinit var chooseButton: ShineButton
    private lateinit var saveLocationButton: ShineButton
    private lateinit var saveLocationText: TextView
    private lateinit var fitButton: ShineButton
    private lateinit var fillButton: ShineButton
    private lateinit var stretchButton: ShineButton
    private lateinit var queueContainer: LinearLayout

    private data class QueueItem(
        val uri: Uri,
        val name: String,
        var durationMs: Long = 0L,
        var progress: Int = 0,
        var status: String = "WAITING",
        var progressBar: ProgressBar? = null,
        var statusView: TextView? = null,
        var percentView: TextView? = null
    )

    private val videoQueue = ArrayList<QueueItem>()
    private var currentIndex = 0
    private var queueRunning = false
    private var currentInput: File? = null
    private var saveTreeUri: Uri? = null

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
        val layeredBackground = LayerDrawable(arrayOf(photoLayer, darkOverlay))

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
                0, 3, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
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

        chooseButton = ShineButton(
            this, "▶   CHOOSE VIDEOS", gold, false, true
        ).apply {
            textSize = 17f
            setOnClickListener { chooseVideos() }
        }
        root.addView(chooseButton, buttonParams(60))

        saveLocationButton = ShineButton(
            this, "▣   SAVE LOCATION", gold, false, true
        ).apply {
            textSize = 16f
            setOnClickListener { chooseSaveLocation() }
        }
        root.addView(saveLocationButton, buttonParams(54))

        saveLocationText = TextView(this).apply {
            text = "No save folder selected"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(lightGold)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(dp(5), dp(3), dp(5), dp(8))
        }
        root.addView(saveLocationText, matchWidth())

        saveTreeUri = prefs.getString("save_tree_uri", null)?.let {
            Uri.parse(it)
        }
        updateSaveLocationLabel()

        selectedFile = TextView(this).apply {
            text = "No videos selected"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 27, 31))
            maxLines = 2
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

        listOf(
            fitButton to "fit",
            fillButton to "fill",
            stretchButton to "stretch"
        ).forEach { (button, mode) ->
            val params = LinearLayout.LayoutParams(0, dp(100), 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
            button.textSize = 12f
            button.setOnClickListener {
                if (queueRunning) return@setOnClickListener
                prefs.edit().putString("sizing_mode", mode).apply()
                updateModeButtons(mode)
            }
            modeRow.addView(button, params)
        }
        root.addView(modeRow, matchWidth())

        updateModeButtons(
            prefs.getString("sizing_mode", "fit") ?: "fit"
        )

        val details = TextView(this).apply {
            text = "300 × 240    •    15 FPS    •    22,050 Hz MONO"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(lightGold)
            letterSpacing = 0.03f
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(20), 0, dp(12))
        }
        root.addView(details, matchWidth())

        val queueTitle = TextView(this).apply {
            text = "—  CONVERSION QUEUE  —"
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.10f
            setPadding(0, dp(7), 0, dp(8))
        }
        root.addView(queueTitle, matchWidth())

        queueContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.argb(145, 5, 6, 8))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.argb(150, 218, 178, 85))
            }
        }
        root.addView(queueContainer, matchWidth())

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
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(12), 0, dp(15))
        }
        root.addView(statusText, matchWidth())

        convertButton = ShineButton(
            this, "⟳   CONVERT TO AMV", gold, false, true
        ).apply {
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setOnClickListener { startQueue() }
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

    private fun chooseSaveLocation() {
        if (queueRunning) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, saveFolderRequest)
    }

    private fun updateSaveLocationLabel() {
        val folder = saveTreeUri
        saveLocationText.text = if (folder == null) {
            "No save folder selected — tap SAVE LOCATION"
        } else {
            val name = try {
                DocumentsContract.getTreeDocumentId(folder)
                    .substringAfterLast("/")
                    .ifBlank { "Selected folder" }
            } catch (_: Exception) {
                "Selected folder"
            }
            "Saving to: $name"
        }
    }

    private fun chooseVideos() {
        if (queueRunning) return

        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, pickVideoRequest)
    }

    private fun getDisplayName(uri: Uri): String {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index)
            }
        }
        return name ?: uri.lastPathSegment ?: "Selected video"
    }

    private fun addVideosFromResult(data: Intent?) {
        val newItems = ArrayList<QueueItem>()
        val clip = data?.clipData

        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri
                newItems.add(QueueItem(uri, getDisplayName(uri)))
            }
        } else {
            data?.data?.let {
                newItems.add(QueueItem(it, getDisplayName(it)))
            }
        }

        if (newItems.isEmpty()) return

        videoQueue.clear()
        videoQueue.addAll(newItems)

        selectedFile.text = if (newItems.size == 1) {
            newItems.first().name
        } else {
            "${newItems.size} videos selected"
        }

        currentIndex = 0
        buildQueueRows()
        statusText.text = "${newItems.size} VIDEO(S) READY"
    }

    private fun buildQueueRows() {
        queueContainer.removeAllViews()

        if (videoQueue.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Your selected videos will appear here."
                setTextColor(lightGold)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
            }
            queueContainer.addView(empty)
            return
        }

        videoQueue.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(3), dp(7), dp(3), dp(7))
            }

            val heading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val name = TextView(this).apply {
                text = "${index + 1}. ${item.name}"
                textSize = 12f
                setTextColor(platinum)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }

            val percent = TextView(this).apply {
                text = "0%"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(lightGold)
            }

            val state = TextView(this).apply {
                text = item.status
                textSize = 10f
                setTextColor(gold)
                setPadding(0, dp(2), 0, dp(3))
            }

            val bar = ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = 100
                progress = 0
                progressTintList = ColorStateList.valueOf(gold)
                progressBackgroundTintList =
                    ColorStateList.valueOf(Color.rgb(55, 55, 55))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(7)
                )
            }

            heading.addView(name)
            heading.addView(percent)
            row.addView(heading)
            row.addView(state)
            row.addView(bar)
            queueContainer.addView(row)

            item.progressBar = bar
            item.statusView = state
            item.percentView = percent
        }
    }


    private fun updateQueueItem(index: Int, progress: Int, state: String) {
        if (index !in videoQueue.indices) return

        val item = videoQueue[index]
        item.progress = progress.coerceIn(0, 100)
        item.status = state
        item.progressBar?.progress = item.progress
        item.statusView?.text = state
        item.percentView?.text = "${item.progress}%"
    }

    private fun startQueue() {
        if (queueRunning) return

        if (videoQueue.isEmpty()) {
            Toast.makeText(
                this, "Please choose one or more videos first.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (saveTreeUri == null) {
            Toast.makeText(
                this, "Choose a save location before converting.",
                Toast.LENGTH_LONG
            ).show()
            chooseSaveLocation()
            return
        }

        queueRunning = true
        currentIndex = 0

        chooseButton.isEnabled = false
        saveLocationButton.isEnabled = false
        convertButton.isEnabled = false
        fitButton.isEnabled = false
        fillButton.isEnabled = false
        stretchButton.isEnabled = false
        progressBar.visibility = View.VISIBLE

        videoQueue.forEach {
            it.progress = 0
            it.status = "WAITING"
        }

        buildQueueRows()
        processNextVideo()
    }

    private fun processNextVideo() {
        if (currentIndex >= videoQueue.size) {
            finishQueue()
            return
        }

        val itemIndex = currentIndex
        val item = videoQueue[itemIndex]

        updateQueueItem(itemIndex, 0, "PREPARING")
        statusText.text =
            "PREPARING VIDEO ${itemIndex + 1} OF ${videoQueue.size}"

        Thread {
            var inputFile: File? = null

            try {
                inputFile = File(
                    cacheDir,
                    "amv_input_${System.currentTimeMillis()}_$itemIndex"
                )

                contentResolver.openInputStream(item.uri)?.use { input ->
                    inputFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("Could not read ${item.name}")

                val preparedInput = inputFile
                    ?: throw Exception("Could not prepare input video.")

                currentInput = preparedInput

                val retriever = MediaMetadataRetriever()
                val hasAudio: Boolean
                val duration: Long

                try {
                    retriever.setDataSource(preparedInput.absolutePath)

                    hasAudio = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
                    ) == "yes"

                    duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L
                } finally {
                    retriever.release()
                }

                item.durationMs = duration

                val outputFile = File(
                    cacheDir,
                    "amv_output_${System.currentTimeMillis()}_$itemIndex.amv"
                )

                val sizingMode = prefs.getString("sizing_mode", "fit")

                val videoFilter = when (sizingMode) {
                    "fill" ->
                        "scale=300:240:force_original_aspect_ratio=increase," +
                        "crop=300:240," +
                        "pad=330:240:30:0:black,crop=300:240:0:0"

                    "stretch" ->
                        "scale=300:240," +
                        "pad=330:240:30:0:black,crop=300:240:0:0"

                    else ->
                        "scale=270:240:force_original_aspect_ratio=decrease," +
                        "pad=270:240:(ow-iw)/2:(oh-ih)/2:black," +
                        "pad=350:240:50:0:black,crop=300:240:0:0"
                }

                val inputPath = preparedInput.absolutePath
                val outputPath = outputFile.absolutePath

                val command = if (hasAudio) {
                    "-y -i \"$inputPath\" " +
                    "-map 0:v:0 -map 0:a:0 " +
                    "-vf \"$videoFilter\" " +
                    "-r 15 -c:v amv -pix_fmt yuvj420p " +
                    "-c:a adpcm_ima_amv -ar 22050 -ac 1 " +
                    "-block_size 1470 -shortest " +
                    "-f amv \"$outputPath\""
                } else {
                    "-y -i \"$inputPath\" " +
                    "-f lavfi -i anullsrc=channel_layout=mono:sample_rate=22050 " +
                    "-map 0:v:0 -map 1:a:0 " +
                    "-vf \"$videoFilter\" " +
                    "-r 15 -c:v amv -pix_fmt yuvj420p " +
                    "-c:a adpcm_ima_amv -ar 22050 -ac 1 " +
                    "-block_size 1470 -shortest " +
                    "-f amv \"$outputPath\""
                }

                runOnUiThread {
                    updateQueueItem(itemIndex, 0, "CONVERTING")
                    statusText.text =
                        "CONVERTING ${itemIndex + 1} OF ${videoQueue.size}"
                    progressBar.isIndeterminate = false
                }

                FFmpegKit.executeAsync(
                    command,
                    { session ->
                        val success = ReturnCode.isSuccess(session.returnCode)

                        runOnUiThread {
                            preparedInput.delete()
                            currentInput = null
                            progressBar.isIndeterminate = true

                            if (success && outputFile.exists() &&
                                outputFile.length() > 0
                            ) {
                                saveOutputToFolder(
                                    item.name, outputFile, itemIndex
                                )
                            } else {
                                outputFile.delete()
                                updateQueueItem(itemIndex, 0, "FAILED")

                                val error = session.failStackTrace
                                    ?: "Unknown FFmpeg error"

                                Toast.makeText(
                                    this, error.take(250), Toast.LENGTH_LONG
                                ).show()

                                currentIndex = itemIndex + 1
                                processNextVideo()
                            }
                        }
                    },
                    null,
                    { statistics: Statistics ->
                        if (duration > 0L) {
                            val percent = (
                                statistics.time.toDouble() /
                                duration.toDouble() * 100.0
                            ).toInt().coerceIn(0, 99)

                            runOnUiThread {
                                updateQueueItem(
                                    itemIndex, percent, "CONVERTING"
                                )
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                inputFile?.delete()

                runOnUiThread {
                    currentInput = null
                    updateQueueItem(itemIndex, 0, "FAILED")

                    Toast.makeText(
                        this,
                        e.message ?: "Could not prepare video.",
                        Toast.LENGTH_LONG
                    ).show()

                    currentIndex = itemIndex + 1
                    processNextVideo()
                }
            }
        }.start()
    }

    private fun saveOutputToFolder(
        originalName: String,
        outputFile: File,
        itemIndex: Int
    ) {
        val folderUri = saveTreeUri

        if (folderUri == null) {
            outputFile.delete()
            updateQueueItem(itemIndex, 0, "SAVE FAILED")
            currentIndex = itemIndex + 1
            processNextVideo()
            return
        }

        val baseName = originalName.substringBeforeLast(
            ".", originalName
        ).ifBlank { "Converted_Video" }

        val outputName = "$baseName.amv"

        updateQueueItem(itemIndex, 99, "SAVING")
        statusText.text =
            "SAVING VIDEO ${itemIndex + 1} OF ${videoQueue.size}"

        Thread {
            try {
                val treeId = DocumentsContract.getTreeDocumentId(folderUri)

                val parentDocumentUri =
                    DocumentsContract.buildDocumentUriUsingTree(
                        folderUri, treeId
                    )

                val destinationUri = DocumentsContract.createDocument(
                    contentResolver,
                    parentDocumentUri,
                    "application/octet-stream",
                    outputName
                ) ?: throw Exception(
                    "Could not create the AMV file in that folder."
                )

                contentResolver.openOutputStream(
                    destinationUri, "w"
                )?.use { output ->
                    outputFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                } ?: throw Exception(
                    "Could not write to the selected folder."
                )

                runOnUiThread {
                    outputFile.delete()
                    updateQueueItem(itemIndex, 100, "SAVED")

                    statusText.text =
                        "SAVED ${itemIndex + 1} OF ${videoQueue.size}"

                    currentIndex = itemIndex + 1
                    processNextVideo()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    outputFile.delete()
                    updateQueueItem(itemIndex, 0, "SAVE FAILED")

                    Toast.makeText(
                        this,
                        e.message ?: "Could not save the converted video.",
                        Toast.LENGTH_LONG
                    ).show()

                    currentIndex = itemIndex + 1
                    processNextVideo()
                }
            }
        }.start()
    }


    private fun finishQueue() {
        queueRunning = false
        currentInput?.delete()
        currentInput = null

        progressBar.visibility = View.GONE
        progressBar.isIndeterminate = true

        chooseButton.isEnabled = true
        saveLocationButton.isEnabled = true
        convertButton.isEnabled = true
        fitButton.isEnabled = true
        fillButton.isEnabled = true
        stretchButton.isEnabled = true

        val completed = videoQueue.count { it.status == "SAVED" }
        val failed = videoQueue.count {
            it.status == "FAILED" || it.status == "SAVE FAILED"
        }

        statusText.text = "QUEUE FINISHED — $completed SAVED"

        Toast.makeText(
            this,
            "Queue finished!\nSaved: $completed   Failed: $failed",
            Toast.LENGTH_LONG
        ).show()
    }

    @Deprecated("Legacy result callback kept for broad Android compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == pickVideoRequest && resultCode == RESULT_OK) {
            addVideosFromResult(data)
            return
        }

        if (requestCode == saveFolderRequest) {
            if (resultCode == RESULT_OK && data?.data != null) {
                val uri = data.data!!

                val flags = data.flags and (
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )

                try {
                    contentResolver.takePersistableUriPermission(uri, flags)

                    saveTreeUri = uri
                    prefs.edit().putString(
                        "save_tree_uri", uri.toString()
                    ).apply()

                    updateSaveLocationLabel()
                    statusText.text = "SAVE LOCATION READY"

                    Toast.makeText(
                        this,
                        "Automatic save location selected.",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this,
                        "Could not remember that folder. Please choose another.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            return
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
        background = null
        setShadowLayer(5f, 0f, 0f, Color.rgb(90, 55, 5))
        setSelectedStyle(selected)
    }

    fun setSelectedStyle(selected: Boolean) {
        selectedStyle = selected

        setTextColor(
            if (selected) Color.rgb(27, 29, 34)
            else Color.rgb(255, 226, 155)
        )

        setShadowLayer(
            if (selected) 2f else 5f,
            0f,
            1f,
            if (selected) Color.WHITE else Color.rgb(90, 55, 5)
        )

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

        paint.shader = if (selectedStyle) {
            LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.rgb(255, 255, 255),
                    Color.rgb(191, 199, 211),
                    Color.rgb(116, 125, 139)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.rgb(62, 59, 51),
                    Color.rgb(24, 24, 24),
                    Color.rgb(7, 8, 10)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }

        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null

        val save = canvas.save()

        val clipPath = Path().apply {
            addRoundRect(
                bounds, radius, radius, Path.Direction.CW
            )
        }

        canvas.clipPath(clipPath)

        if (animateLight) {
            val shineX = shinePosition * w
            val shineWidth = w * 0.30f

            paint.shader = LinearGradient(
                shineX - shineWidth, 0f,
                shineX + shineWidth, 0f,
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
            Color.rgb(250, 252, 255)
        } else {
            accent
        }

        paint.setShadowLayer(
            if (selectedStyle) 13f else 3f,
            0f,
            0f,
            if (selectedStyle) {
                Color.rgb(220, 229, 245)
            } else {
                Color.TRANSPARENT
            }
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
                setDuration(2800L)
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
