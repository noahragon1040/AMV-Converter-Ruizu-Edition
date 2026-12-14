
package com.ruizu.amvconverter

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import android.view.View
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*
import android.text.TextUtils
import java.io.File

class MainActivity : Activity() {

    private val pickVideoRequest = 1001
    private val saveFolderRequest = 1003

    private val prefs by lazy {
        getSharedPreferences("amv_settings", MODE_PRIVATE)
    }

    private lateinit var store: ConversionStore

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
    private lateinit var clearQueueButton: ShineButton
    
    private lateinit var concurrencyOne: ShineButton
    private lateinit var concurrencyTwo: ShineButton
    private lateinit var concurrencyThree: ShineButton

    private data class QueueItem(
        val id: Long,
        val uri: Uri,
        val name: String,
        var progress: Int,
        var status: String,
        var progressBar: ProgressBar? = null,
        var statusView: TextView? = null,
        var percentView: TextView? = null
    )

    private val videoQueue = ArrayList<QueueItem>()

    private var saveTreeUri: Uri? = null
    private var concurrency = 2
    private var queueRunning = false

    private val handler = Handler(Looper.getMainLooper())

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!isFinishing && ::store.isInitialized) {
                refreshQueueFromStore()
                handler.postDelayed(this, 750L)
            }
        }
    }

    private val gold = Color.rgb(218, 178, 85)
    private val lightGold = Color.rgb(255, 226, 155)
    private val platinum = Color.rgb(232, 236, 244)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
) {
    requestPermissions(
        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
        2001
    )
        }
        
        store = ConversionStore(this)
        store.deleteSavedJobs()
        
        window.statusBarColor = Color.rgb(8, 8, 10)
        window.navigationBarColor = Color.rgb(8, 8, 10)

        val backgroundBitmap = BitmapFactory.decodeResource(
            resources, R.drawable.amv_sunlight_bg
        )

        val photoLayer = BitmapDrawable(
            resources, backgroundBitmap
        ).apply {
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

        val layeredBackground = LayerDrawable(
            arrayOf(photoLayer, darkOverlay)
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(84), dp(20), dp(28))
            background = layeredBackground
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
                Typeface.create("sans-serif", Typeface.BOLD)
            )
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

        saveTreeUri = prefs.getString(
            "save_tree_uri", null
        )?.let {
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
            setTypeface(
                Typeface.create("sans-serif", Typeface.BOLD)
            )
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

            val params = LinearLayout.LayoutParams(
                0, dp(100), 1f
            ).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }

            button.textSize = 12f

            button.setOnClickListener {
                prefs.edit().putString(
                    "sizing_mode", mode
                ).apply()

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

        val concurrencyTitle = TextView(this).apply {
            text = "—  SIMULTANEOUS CONVERSIONS  —"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.06f
            setPadding(0, dp(7), 0, dp(7))
        }

        root.addView(concurrencyTitle, matchWidth())

        val concurrencyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        concurrencyOne = ShineButton(
            this, "1 VIDEO", gold, false, true
        )

        concurrencyTwo = ShineButton(
            this, "2 VIDEOS", gold, true, true
        )

        concurrencyThree = ShineButton(
            this, "3 VIDEOS", gold, false, true
        )

        listOf(
            concurrencyOne to 1,
            concurrencyTwo to 2,
            concurrencyThree to 3
        ).forEach { (button, count) ->

            button.textSize = 11f

            button.setOnClickListener {
                concurrency = count
                prefs.edit().putInt(
                    "conversion_concurrency", count
                ).apply()
                updateConcurrencyButtons()
            }

            concurrencyRow.addView(
                button,
                LinearLayout.LayoutParams(
                    0, dp(48), 1f
                ).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            )
        }

        concurrency = prefs.getInt(
            "conversion_concurrency", 2
        ).coerceIn(1, 3)

        updateConcurrencyButtons()

        root.addView(concurrencyRow, matchWidth())

        val queueTitle = TextView(this).apply {
            text = "—  CONVERSION QUEUE  —"
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.10f
            setPadding(0, dp(12), 0, dp(8))
        }

        root.addView(queueTitle, matchWidth())

        queueContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(5), dp(9), dp(5))

            background = GradientDrawable().apply {
                setColor(Color.argb(145, 5, 6, 8))
                cornerRadius = dp(12).toFloat()
                setStroke(
                    dp(1),
                    Color.argb(150, 218, 178, 85)
                )
            }
        }

        root.addView(queueContainer, matchWidth())
        clearQueueButton = ShineButton(
    this, "✕   CLEAR QUEUE", gold, false, true
).apply {
    textSize = 13f
    visibility = View.GONE

    setOnClickListener {
        val removed = store.deleteFinishedJobs()

        refreshQueueFromStore()

        Toast.makeText(
            this@MainActivity,
            "$removed finished video(s) cleared.",
            Toast.LENGTH_SHORT
        ).show()
    }
}

root.addView(clearQueueButton, buttonParams(46))
        
        progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList =
                ColorStateList.valueOf(gold)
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

        refreshQueueFromStore()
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

    private fun updateConcurrencyButtons() {
        concurrencyOne.setSelectedStyle(concurrency == 1)
        concurrencyTwo.setSelectedStyle(concurrency == 2)
        concurrencyThree.setSelectedStyle(concurrency == 3)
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
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }

        startActivityForResult(intent, pickVideoRequest)
    }

    private fun getDisplayName(uri: Uri): String {
        var name: String? = null

        contentResolver.query(
            uri, null, null, null, null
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

        return name ?: uri.lastPathSegment ?: "Selected video"
    }

    private fun addVideosFromResult(data: Intent?) {
        if (data == null) return

        val selectedUris = mutableListOf<Uri>()
        val clip = data.clipData

        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                selectedUris.add(clip.getItemAt(i).uri)
            }
        } else {
            data.data?.let {
                selectedUris.add(it)
            }
        }

        if (selectedUris.isEmpty()) return

        val permissionFlags = data.flags and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )

        val newJobs = selectedUris.map { uri ->
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    permissionFlags
                )
            } catch (_: Exception) {
                // Some providers do not offer persistent URI grants.
            }

            NewConversionJob(
                inputUri = uri,
                name = getDisplayName(uri),
                outputTreeUri = saveTreeUri,
                sizingMode = prefs.getString(
                    "sizing_mode", "fit"
                ) ?: "fit"
            )
        }

        try {
            store.addJobs(newJobs)
            refreshQueueFromStore()

            statusText.text =
                "${newJobs.size} VIDEO(S) ADDED TO QUEUE"

            Toast.makeText(
                this,
                "${newJobs.size} video(s) saved to the queue.",
                Toast.LENGTH_SHORT
            ).show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not save the selected videos: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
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
                text = "${item.progress}%"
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
                this,
                null,
                android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = 100
                progress = item.progress
                progressTintList = ColorStateList.valueOf(gold)
                progressBackgroundTintList =
                    ColorStateList.valueOf(Color.rgb(55, 55, 55))

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(7)
                )
            }

            heading.addView(name)
            heading.addView(percent)

            row.addView(heading)
row.addView(state)
row.addView(bar)

val actions = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.END or Gravity.CENTER_VERTICAL
    setPadding(0, dp(6), 0, 0)
}

if (item.status == ConversionStore.WAITING) {

    val waitingItems = videoQueue.filter {
        it.status == ConversionStore.WAITING
    }

    val waitingIndex = waitingItems.indexOfFirst {
        it.id == item.id
    }

    val upButton = ShineButton(
        this, "↑", gold, false, false
    ).apply {
        textSize = 17f
        isEnabled = waitingIndex > 0
        setOnClickListener {
            store.moveWaitingJob(item.id, -1)
            refreshQueueFromStore()
        }
    }

    val downButton = ShineButton(
        this, "↓", gold, false, false
    ).apply {
        textSize = 17f
        isEnabled = waitingIndex < waitingItems.lastIndex
        setOnClickListener {
            store.moveWaitingJob(item.id, 1)
            refreshQueueFromStore()
        }
    }

    val removeButton = ShineButton(
        this, "✕ REMOVE", gold, false, false
    ).apply {
        textSize = 10f
        setOnClickListener {
            if (store.deleteWaitingJob(item.id)) {
                refreshQueueFromStore()
                Toast.makeText(
                    this@MainActivity,
                    "Video removed from queue.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    actions.addView(upButton, LinearLayout.LayoutParams(dp(42), dp(36)))
    actions.addView(downButton, LinearLayout.LayoutParams(dp(42), dp(36)))
    actions.addView(removeButton, LinearLayout.LayoutParams(dp(100), dp(36)))

} else if (
    item.status == ConversionStore.PREPARING ||
    item.status == ConversionStore.CONVERTING ||
    item.status == ConversionStore.SAVING
) {

    val cancelButton = ShineButton(
        this, "✕ CANCEL CONVERSION", gold, false, false
    ).apply {
        textSize = 11f
        setOnClickListener {
            val cancelIntent = Intent(
                this@MainActivity,
                ConversionService::class.java
            ).apply {
                action = ConversionService.ACTION_CANCEL_JOB
                putExtra(
                    ConversionService.EXTRA_JOB_ID,
                    item.id
                )
            }

            startService(cancelIntent)

            Toast.makeText(
                this@MainActivity,
                "Cancellation requested.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    actions.addView(
        cancelButton,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(38)
        )
    )
}

if (actions.childCount > 0) {
    row.addView(actions)
}

queueContainer.addView(row)

            item.progressBar = bar
            item.statusView = state
            item.percentView = percent
        }
    }

    private fun refreshQueueFromStore() {
        if (!::store.isInitialized) return

        val jobs = try {
            store.getAllJobs()
        } catch (_: Exception) {
            return
        }

        val oldSignature = videoQueue.map {
    it.id to it.status
}

val newSignature = jobs.map {
    it.id to it.status
}

if (oldSignature != newSignature) {
            videoQueue.clear()

            jobs.forEach { job ->
                videoQueue.add(
                    QueueItem(
                        id = job.id,
                        uri = Uri.parse(job.inputUri),
                        name = job.name,
                        progress = job.progress,
                        status = job.status
                    )
                )
            }

            buildQueueRows()
        } else {
            jobs.forEachIndexed { index, job ->
                val item = videoQueue[index]

                item.progress = job.progress
                item.status = job.status

                item.progressBar?.progress = job.progress
                item.statusView?.text = job.status
                item.percentView?.text = "${job.progress}%"
            }
        }

        val activeStatuses = listOf(
            ConversionStore.PREPARING,
            ConversionStore.CONVERTING,
            ConversionStore.SAVING
        )

        val activeCount = jobs.count {
            it.status in activeStatuses
        }

        val waitingCount = jobs.count {
            it.status == ConversionStore.WAITING
        }

        val savedCount = jobs.count {
            it.status == ConversionStore.SAVED
        }

        val failedCount = jobs.count {
            it.status == ConversionStore.FAILED ||
                it.status == ConversionStore.SAVE_FAILED
        }

        queueRunning = activeCount > 0

        val unfinishedJobs = jobs.filter {
    it.status == ConversionStore.WAITING ||
        it.status == ConversionStore.PREPARING ||
        it.status == ConversionStore.CONVERTING ||
        it.status == ConversionStore.SAVING
}

selectedFile.text = when (unfinishedJobs.size) {
    0 -> "No videos selected"
    1 -> unfinishedJobs.first().name
    else -> "${unfinishedJobs.size} videos in queue"
}

val finishedStatuses = listOf(
    ConversionStore.SAVED,
    ConversionStore.FAILED,
    ConversionStore.SAVE_FAILED,
    ConversionStore.CANCELLED
)

clearQueueButton.visibility =
    if (jobs.any { it.status in finishedStatuses }) {
        View.VISIBLE
    } else {
        View.GONE
    }

        progressBar.visibility = if (queueRunning) {
            View.VISIBLE
        } else {
            View.GONE
        }

        chooseButton.isEnabled = !queueRunning
        saveLocationButton.isEnabled = !queueRunning
        convertButton.isEnabled = !queueRunning && waitingCount > 0

        fitButton.isEnabled = !queueRunning
        fillButton.isEnabled = !queueRunning
        stretchButton.isEnabled = !queueRunning

        concurrencyOne.isEnabled = !queueRunning
        concurrencyTwo.isEnabled = !queueRunning
        concurrencyThree.isEnabled = !queueRunning

        if (queueRunning) {
            statusText.text =
                "$activeCount CONVERSION(S) RUNNING"
        } else if (waitingCount > 0) {
            statusText.text =
                "$waitingCount VIDEO(S) READY"
        } else if (jobs.isEmpty()) {
            statusText.text = "READY TO CONVERT"
        } else {
            statusText.text =
                "QUEUE COMPLETE — $savedCount SAVED, $failedCount FAILED"
        }
    }

    private fun startQueue() {
        if (queueRunning) return

        val jobs = store.getAllJobs()
        val waitingCount = jobs.count {
            it.status == ConversionStore.WAITING
        }

        if (waitingCount == 0) {
            Toast.makeText(
                this,
                "There are no waiting videos to convert.",
                Toast.LENGTH_SHORT
            ).show()
            refreshQueueFromStore()
            return
        }

        if (saveTreeUri == null) {
            Toast.makeText(
                this,
                "Choose a save location before converting.",
                Toast.LENGTH_LONG
            ).show()

            chooseSaveLocation()
            return
        }

        store.setOutputFolderForWaitingJobs(saveTreeUri!!)

        concurrency = prefs.getInt(
            "conversion_concurrency", 2
        ).coerceIn(1, 3)

        val serviceIntent = Intent(
            this,
            ConversionService::class.java
        ).apply {
            action = ConversionService.ACTION_START
            putExtra(
                ConversionService.EXTRA_CONCURRENCY,
                concurrency
            )
        }

        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            statusText.text =
                "STARTING $waitingCount VIDEO(S)..."

            refreshQueueFromStore()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not start conversions: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }


    @Deprecated("Legacy result callback kept for Android compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            requestCode == pickVideoRequest &&
            resultCode == RESULT_OK
        ) {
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
                    contentResolver.takePersistableUriPermission(
                        uri,
                        flags
                    )

                    saveTreeUri = uri

                    prefs.edit().putString(
                        "save_tree_uri",
                        uri.toString()
                    ).apply()

                    store.setOutputFolderForWaitingJobs(uri)

                    updateSaveLocationLabel()
                    refreshQueueFromStore()

                    statusText.text = "SAVE LOCATION READY"

                    Toast.makeText(
                        this,
                        "Automatic save location selected.",
                        Toast.LENGTH_SHORT
                    ).show()

                } catch (_: Exception) {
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

    override fun onResume() {
        super.onResume()

        if (::store.isInitialized) {
            refreshQueueFromStore()
            handler.removeCallbacks(refreshRunnable)
            handler.post(refreshRunnable)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshRunnable)

        if (::store.isInitialized) {
            store.close()
        }

        super.onDestroy()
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
        setTypeface(
            Typeface.create("sans-serif-medium", Typeface.BOLD)
        )
        setPadding(8, 8, 8, 8)
        background = null
        setShadowLayer(5f, 0f, 0f, Color.rgb(90, 55, 5))
        setSelectedStyle(selected)
    }

    fun setSelectedStyle(selected: Boolean) {
        selectedStyle = selected

        setTextColor(
            if (selected) {
                Color.rgb(27, 29, 34)
            } else {
                Color.rgb(255, 226, 155)
            }
        )

        setShadowLayer(
            if (selected) 2f else 5f,
            0f,
            1f,
            if (selected) {
                Color.WHITE
            } else {
                Color.rgb(90, 55, 5)
            }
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
                bounds,
                radius,
                radius,
                Path.Direction.CW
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
