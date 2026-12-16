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
import android.view.MotionEvent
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
    private lateinit var queueContainer: LinearLayout
private lateinit var clearQueueButton: ShineButton

private lateinit var sizingModeButton: ShineButton
private lateinit var sameSizeButton: ShineButton
private lateinit var individualSizeButton: ShineButton
private lateinit var sizingControls: LinearLayout

    private lateinit var drawerPanel: LinearLayout
    private lateinit var drawerContent: LinearLayout
    private lateinit var drawerScrim: View
    private lateinit var menuButton: ShineButton

    private data class QueueItem(
        val id: Long,
        val uri: Uri,
        val name: String,
        var progress: Int,
        var status: String,
        var sizingMode: String,
        var progressBar: ProgressBar? = null,
        var statusView: TextView? = null,
        var percentView: TextView? = null
    )

    private val videoQueue = ArrayList<QueueItem>()

    private var saveTreeUri: Uri? = null
    private var concurrency = 5
private var sizingSelectionMode = "all"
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

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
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

        drawerContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(28))
        }

        val drawerTitle = TextView(this).apply {
            text = "CONTROL CENTER"
            textSize = 21f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(lightGold)
            letterSpacing = 0.10f
            setShadowLayer(7f, 0f, 1f, Color.BLACK)
            setPadding(0, dp(8), 0, dp(5))
        }

        drawerContent.addView(drawerTitle, matchWidth())

        val drawerSubtitle = TextView(this).apply {
            text = "Conversion settings & app information"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(platinum)
            setPadding(0, 0, 0, dp(20))
        }

        drawerContent.addView(drawerSubtitle, matchWidth())

        val historyButton = ShineButton(
    this, "▤   CONVERSION HISTORY", gold, false, true
).apply {
    textSize = 14f
    setOnClickListener {
        closeDrawer()
        showConversionHistory()
    }
}

drawerContent.addView(historyButton, buttonParams(52))
        
        val settingsHeading = TextView(this).apply {
            text = "—  OUTPUT & CONVERSION  —"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.07f
            setPadding(0, dp(8), 0, dp(12))
        }

        drawerContent.addView(settingsHeading, matchWidth())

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

        drawerContent.addView(saveLocationButton, buttonParams(54))

        saveLocationText = TextView(this).apply {
            text = "No save folder selected"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(lightGold)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(dp(5), dp(3), dp(5), dp(8))
        }

        drawerContent.addView(saveLocationText, matchWidth())

        val notificationHeading = TextView(this).apply {
            text = "—  NOTIFICATIONS  —"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.07f
            setPadding(0, dp(16), 0, dp(8))
        }

        drawerContent.addView(notificationHeading, matchWidth())

        val notificationButton = ShineButton(
            this, "♢   NOTIFICATION SETTINGS", gold, false, true
        ).apply {
            textSize = 13f
            setOnClickListener { openNotificationSettings() }
        }

        drawerContent.addView(notificationButton, buttonParams(50))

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

        val helpHeading = TextView(this).apply {
            text = "—  HELP & ABOUT  —"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.07f
            setPadding(0, dp(24), 0, dp(10))
        }

        drawerContent.addView(helpHeading, matchWidth())

        val helpButton = ShineButton(
            this, "ⓘ   HELP & ABOUT", gold, false, true
        ).apply {
            textSize = 14f
            setOnClickListener { showHelpDialog() }
        }

        drawerContent.addView(helpButton, buttonParams(50))

        
        // VIDEO SIZING CONTROLS
        sizingSelectionMode = prefs.getString(
            "sizing_selection_mode", "all"
        ) ?: "all"

        sizingControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(12))
        }

        val sizingHeading = TextView(this).apply {
            text = "—  VIDEO SIZING  —"
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            letterSpacing = 0.08f
            setPadding(0, dp(4), 0, dp(9))
        }

        sizingControls.addView(sizingHeading, matchWidth())

        val sizingModeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        sameSizeButton = ShineButton(
            this, "SAME SIZE FOR ALL", gold, false, true
        ).apply {
            textSize = 10f
            setOnClickListener {
                sizingSelectionMode = "all"
                prefs.edit().putString(
                    "sizing_selection_mode", "all"
                ).apply()

                val currentSize = prefs.getString(
                    "sizing_mode", "fit"
                ) ?: "fit"

                store.updateAllWaitingJobsSizingMode(currentSize)
                refreshQueueFromStore()
                updateSizingControls()
            }
        }

        individualSizeButton = ShineButton(
            this, "INDIVIDUAL VIDEO SIZES", gold, false, true
        ).apply {
            textSize = 10f
            setOnClickListener {
                sizingSelectionMode = "individual"
                prefs.edit().putString(
                    "sizing_selection_mode", "individual"
                ).apply()

                updateSizingControls()
                buildQueueRows()
            }
        }

        sizingModeRow.addView(
            sameSizeButton,
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
        )

        sizingModeRow.addView(
            individualSizeButton,
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
        )

        sizingControls.addView(sizingModeRow, matchWidth())

        sizingModeButton = ShineButton(
            this, "VIDEO SIZE: FIT ENTIRE VIDEO  ▾", gold, false, true
        ).apply {
            textSize = 12f

            setOnClickListener {
                val menu = PopupMenu(this@MainActivity, this)

                menu.menu.add("Fit Entire Video")
                menu.menu.add("Fill Screen")
                menu.menu.add("Stretch To Screen")

                menu.setOnMenuItemClickListener { item ->
                    val selectedMode = when (item.title.toString()) {
                        "Fill Screen" -> "fill"
                        "Stretch To Screen" -> "stretch"
                        else -> "fit"
                    }

                    prefs.edit().putString(
                        "sizing_mode", selectedMode
                    ).apply()

                    store.updateAllWaitingJobsSizingMode(selectedMode)

                    text = "VIDEO SIZE: ${
                        item.title.toString().uppercase()
                    }  ▾"

                    refreshQueueFromStore()
                    true
                }

                menu.show()
            }
        }

        sizingControls.addView(
            sizingModeButton,
            LinearLayout.LayoutParams(
                -1, dp(44)
            ).apply {
                setMargins(dp(3), dp(8), dp(3), 0)
            }
        )

        root.addView(sizingControls, matchWidth())

        updateSizingControls()
        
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

        val screen = object : FrameLayout(this) {

    private var downX = 0f
    private var downY = 0f
    private var startTranslation = 0f
    private var drawerWasOpen = false
    private var draggingDrawer = false

    private val touchSlop =
        android.view.ViewConfiguration.get(this@MainActivity)
            .scaledTouchSlop

    override fun onInterceptTouchEvent(
        event: MotionEvent
    ): Boolean {

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                draggingDrawer = false

                drawerWasOpen =
                    ::drawerPanel.isInitialized &&
                    drawerPanel.visibility == View.VISIBLE

                if (drawerWasOpen) {
                    startTranslation = drawerPanel.translationX
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY

                if (
                    !draggingDrawer &&
                    kotlin.math.abs(dx) > touchSlop &&
                    kotlin.math.abs(dx) > kotlin.math.abs(dy)
                ) {
                    val width = if (::drawerPanel.isInitialized) {
                        drawerPanel.layoutParams.width
                    } else {
                        0
                    }

                    val shouldOpen =
                        !drawerWasOpen &&
                        downX <= dp(24) &&
                        dx > 0

                    val shouldClose =
                        drawerWasOpen &&
                        downX <= width &&
                        dx < 0

                    if (shouldOpen || shouldClose) {
                        draggingDrawer = true

                        if (!drawerWasOpen) {
                            drawerScrim.visibility = View.VISIBLE
                            drawerPanel.visibility = View.VISIBLE
                            drawerPanel.translationX = -width.toFloat()
                            drawerScrim.alpha = 0f
                            startTranslation = -width.toFloat()
                        }

                        return true
                    }
                }
            }
        }

        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {

        if (!draggingDrawer) return false

        val width = drawerPanel.layoutParams.width.toFloat()

        when (event.actionMasked) {

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX

                drawerPanel.translationX =
                    (startTranslation + dx).coerceIn(-width, 0f)

                val progress =
                    (drawerPanel.translationX + width) / width

                drawerScrim.alpha = progress * 0.72f
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {

                val shouldOpen =
                    drawerPanel.translationX > -width / 2f

                draggingDrawer = false

                if (shouldOpen) {
                    drawerPanel.animate()
                        .translationX(0f)
                        .setDuration(180L)
                        .start()

                    drawerScrim.animate()
                        .alpha(0.72f)
                        .setDuration(180L)
                        .start()

                } else {
                    drawerPanel.animate()
                        .translationX(-width)
                        .setDuration(180L)
                        .withEndAction {
                            drawerPanel.visibility = View.GONE
                        }
                        .start()

                    drawerScrim.animate()
                        .alpha(0f)
                        .setDuration(180L)
                        .withEndAction {
                            drawerScrim.visibility = View.GONE
                        }
                        .start()
                }
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

}.apply {
    setBackgroundColor(Color.rgb(5, 6, 8))
        }

        screen.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        drawerScrim = View(this).apply {
            setBackgroundColor(Color.argb(190, 0, 0, 0))
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }

        screen.addView(
            drawerScrim,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val drawerScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(drawerContent)
        }

        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.rgb(22, 22, 23),
                    Color.rgb(8, 9, 11),
                    Color.rgb(18, 17, 15)
                )
            ).apply {
                setStroke(dp(1), Color.argb(210, 218, 178, 85))
            }

            elevation = dp(18).toFloat()
            visibility = View.GONE

            translationX = -minOf(
                dp(330),
                resources.displayMetrics.widthPixels - dp(48)
            ).toFloat()

            addView(
                drawerScroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        val drawerWidth = minOf(
            dp(330),
            resources.displayMetrics.widthPixels - dp(48)
        )

        screen.addView(
            drawerPanel,
            FrameLayout.LayoutParams(
                drawerWidth,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.START
            )
        )

        menuButton = ShineButton(
            this, "☰", gold, false, true
        ).apply {
            textSize = 25f
            contentDescription = "Open settings menu"
            setOnClickListener { openDrawer() }
        }

        screen.addView(
            menuButton,
            FrameLayout.LayoutParams(
                dp(56),
                dp(50),
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(12), dp(15), 0, 0)
            }
        )

        setContentView(screen)
        refreshQueueFromStore()

        if (!prefs.getBoolean("drawer_intro_seen", false)) {
            screen.post { showDrawerIntro(screen) }
        }
    }

    private fun openDrawer() {
        if (!::drawerPanel.isInitialized) return

        drawerScrim.visibility = View.VISIBLE
        drawerPanel.visibility = View.VISIBLE
        drawerPanel.translationX =
            -drawerPanel.layoutParams.width.toFloat()

        drawerScrim.animate()
            .alpha(0.72f)
            .setDuration(220L)
            .start()

        drawerPanel.animate()
            .translationX(0f)
            .setDuration(260L)
            .start()
    }

    private fun closeDrawer() {
        if (
            !::drawerPanel.isInitialized ||
            drawerPanel.visibility != View.VISIBLE
        ) return

        drawerPanel.animate()
            .translationX(-drawerPanel.layoutParams.width.toFloat())
            .setDuration(220L)
            .withEndAction {
                drawerPanel.visibility = View.GONE
            }
            .start()

        drawerScrim.animate()
            .alpha(0f)
            .setDuration(220L)
            .withEndAction {
                drawerScrim.visibility = View.GONE
            }
            .start()
    }
    private fun openNotificationSettings() {
        closeDrawer()

        try {
            val intent = Intent(
                "android.settings.APP_NOTIFICATION_SETTINGS"
            ).apply {
                putExtra(
                    "android.provider.extra.APP_PACKAGE",
                    packageName
                )
            }

            startActivity(intent)

        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Open Android Settings to manage app notifications.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showDrawerIntro(screen: FrameLayout) {
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(218, 0, 0, 0))
            isClickable = true
            isFocusable = true
        }

        val message = TextView(this).apply {
            text = "YOUR SETTINGS HAVE A NEW HOME\n\n" +
                "Tap the menu icon to open the Control Center. " +
                "You can change video sizing, conversion speed, " +
                "save location, notification settings, and find help there."

            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(platinum)
            setPadding(dp(18), dp(18), dp(18), dp(18))

            background = GradientDrawable().apply {
                setColor(Color.rgb(20, 21, 23))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(2), gold)
            }

            setShadowLayer(10f, 0f, 0f, gold)
        }

        overlay.addView(
            message,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                setMargins(dp(82), dp(24), dp(18), 0)
            }
        )

        val arrow = TextView(this).apply {
            text = "⬆"
            textSize = 48f
            gravity = Gravity.CENTER
            setTextColor(lightGold)
            setShadowLayer(18f, 0f, 0f, gold)
        }

        overlay.addView(
            arrow,
            FrameLayout.LayoutParams(
                dp(64),
                dp(76),
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(8), dp(65), 0, 0)
            }
        )

        val tapHint = TextView(this).apply {
            text = "TAP ANYWHERE TO CONTINUE"
            textSize = 12f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(lightGold)
            letterSpacing = 0.08f
        }

        overlay.addView(
            tapHint,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(54),
                Gravity.BOTTOM
            ).apply {
                setMargins(dp(20), 0, dp(20), dp(38))
            }
        )

        val pulse = ValueAnimator.ofFloat(1f, 1.22f).apply {
            duration = 700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE

            addUpdateListener {
                val scale = it.animatedValue as Float
                arrow.scaleX = scale
                arrow.scaleY = scale
            }

            start()
        }

        overlay.setOnClickListener {
            pulse.cancel()

            prefs.edit().putBoolean(
                "drawer_intro_seen", true
            ).apply()

            screen.removeView(overlay)
        }

        screen.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun showHelpDialog() {
        closeDrawer()

        android.app.AlertDialog.Builder(this)
            .setTitle("AMV Converter — Help & About")
            .setMessage(
                "OUTPUT FORMAT\n" +
                    "Videos are converted for the Ruizu player at " +
                    "300 × 240 and 15 FPS, with 22,050 Hz mono audio.\n\n" +

                    "VIDEO SIZING\n" +
                    "Fit Entire Video keeps the full picture visible. " +
                    "Fill Screen fills the display and may crop edges. " +
                    "Stretch To Screen fills the display by stretching the picture.\n\n" +

                    "CONVERSION SPEED\n" +
                    "Choose 1, 2, 3 or more simultaneous conversions. " +
                    "More simultaneous jobs may use more memory and battery.\n\n" +

                    "QUEUE CONTROLS\n" +
                    "Use the arrows to reorder waiting videos, " +
                    "Remove to delete a waiting job, and Cancel Conversion " +
                    "to stop an active job.\n\n" +

                    "NOTIFICATIONS\n" +
                    "Use Notification Settings to manage Android notification " +
                    "permission, sound, vibration, and display options. " +
                    "Android controls these channel settings.\n\n" +

                    "SAVE LOCATION\n" +
                    "Choose a folder once. Converted AMV files are saved there automatically."
            )
            .setPositiveButton("GOT IT", null)
            .show()
    }


    private fun showConversionHistory() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            setBackgroundColor(Color.rgb(12, 13, 16))
        }

        val intro = TextView(this).apply {
            text = "Your completed and failed conversions are saved here."
            textSize = 12f
            setTextColor(platinum)
            setPadding(0, 0, 0, dp(12))
        }
        content.addView(intro)

        val cleanupHeading = TextView(this).apply {
            text = "HISTORY CLEANUP"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(gold)
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(8))
        }
        content.addView(cleanupHeading)

        val cleanupRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(cleanupRow)

        val historyList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(historyList)
        }

        content.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("CONVERSION HISTORY")
            .setView(content)
            .setPositiveButton("CLOSE", null)
            .create()

        fun renderHistory() {
            historyList.removeAllViews()

            val entries = store.getHistory()

            if (entries.isEmpty()) {
                val empty = TextView(this).apply {
                    text = "No conversion history yet."
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(lightGold)
                    setPadding(0, dp(30), 0, dp(30))
                }
                historyList.addView(empty)
                return
            }

            entries.forEach { entry ->
                val mode = when (entry.sizingMode) {
                    "fill" -> "Fill Screen"
                    "stretch" -> "Stretch To Screen"
                    else -> "Fit Entire Video"
                }

                val date = java.text.SimpleDateFormat(
                    "MMM d, yyyy  h:mm a",
                    java.util.Locale.getDefault()
                ).format(java.util.Date(entry.convertedAt))

                val successful =
                    entry.resultStatus == ConversionStore.SAVED

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(27, 28, 31))
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(1), gold)
                    }
                    isClickable = true
                    isFocusable = true
                }

                val name = TextView(this).apply {
                    text = entry.inputName
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(platinum)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                }

                val result = TextView(this).apply {
                    text = if (successful) {
                        "SUCCESSFUL"
                    } else {
                        entry.resultStatus
                    }
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(
                        if (successful) {
                            Color.rgb(130, 220, 145)
                        } else {
                            Color.rgb(255, 125, 115)
                        }
                    )
                    setPadding(0, dp(4), 0, dp(2))
                }

                val info = TextView(this).apply {
                    text = "$date\n$mode  •  ${entry.durationMs / 1000}s"
                    textSize = 11f
                    setTextColor(lightGold)
                }

                row.addView(name)
                row.addView(result)
                row.addView(info)

                row.setOnClickListener {
                    val details =
                        "INPUT VIDEO\n${entry.inputName}\n\n" +
                        "RESULT\n${entry.resultStatus}\n\n" +
                        "DATE\n$date\n\n" +
                        "VIDEO SIZING\n$mode\n\n" +
                        "DURATION\n${entry.durationMs / 1000} seconds\n\n" +
                        "OUTPUT FILE\n${entry.outputName ?: "Not available"}\n\n" +
                        "OUTPUT DETAILS\n${entry.outputDetails.ifBlank { "Not available" }}\n\n" +
                        "ERROR DETAILS\n${entry.errorMessage ?: "None"}"

                    android.app.AlertDialog.Builder(this)
                        .setTitle("CONVERSION DETAILS")
                        .setMessage(details)
                        .setPositiveButton("CLOSE", null)
                        .show()
                }

                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(4), 0, dp(4))
                }

                historyList.addView(row, params)
            }
        }

        fun addCleanupButton(
            label: String,
            days: Int
        ) {
            val button = ShineButton(
                this, label, gold, false, false
            ).apply {
                textSize = 11f
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("Clean conversion history?")
                        .setMessage(
                            "This will remove older entries and keep only the most recent $label."
                        )
                        .setNegativeButton("CANCEL", null)
                        .setPositiveButton("CONTINUE") { _, _ ->
                            val cutoff = System.currentTimeMillis() -
                                days.toLong() * 24L * 60L * 60L * 1000L

                            val removed = store.deleteHistoryBefore(cutoff)
                            renderHistory()

                            Toast.makeText(
                                this@MainActivity,
                                "$removed older history item(s) removed.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .show()
                }
            }

            cleanupRow.addView(
                button,
                buttonParams(42)
            )
        }

        addCleanupButton("KEEP LAST 24 HOURS", 1)
        addCleanupButton("KEEP LAST 7 DAYS", 7)
        addCleanupButton("KEEP LAST 30 DAYS", 30)

        val clearAllButton = ShineButton(
            this, "CLEAR ALL HISTORY", gold, false, false
        ).apply {
            textSize = 11f
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Delete all history?")
                    .setMessage(
                        "This permanently clears every conversion history entry. This cannot be undone."
                    )
                    .setNegativeButton("CANCEL", null)
                    .setPositiveButton("DELETE ALL") { _, _ ->
                        val removed = store.deleteAllHistory()
                        renderHistory()

                        Toast.makeText(
                            this@MainActivity,
                            "$removed history item(s) deleted.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .show()
            }
        }

        cleanupRow.addView(
            clearAllButton,
            buttonParams(42)
        )

        renderHistory()
        dialog.show()

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            (resources.displayMetrics.heightPixels * 0.82f).toInt()
        )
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

    
    private fun updateSizingControls() {
    val isAllMode = sizingSelectionMode == "all"

    sameSizeButton.setSelectedStyle(isAllMode)
    individualSizeButton.setSelectedStyle(!isAllMode)

    sizingModeButton.visibility = if (isAllMode) {
        View.VISIBLE
    } else {
        View.GONE
    }

    val selectedSize = prefs.getString(
        "sizing_mode", "fit"
    ) ?: "fit"

    val label = when (selectedSize) {
        "fill" -> "Fill Screen"
        "stretch" -> "Stretch To Screen"
        else -> "Fit Entire Video"
    }

    sizingModeButton.text = "VIDEO SIZE: $label  ▾"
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

val stateRow = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

state.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
stateRow.addView(state)

if (sizingSelectionMode == "individual") {

    val modeLabel = when (item.sizingMode) {
        "fill" -> "Fill Screen"
        "stretch" -> "Stretch To Screen"
        else -> "Fit Entire Video"
    }

    val sizeButton = TextView(this).apply {
        text = if (item.status == ConversionStore.WAITING) {
            "$modeLabel  ▾"
        } else {
            modeLabel
        }

        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        setTextColor(lightGold)
        gravity = Gravity.CENTER
        setPadding(dp(9), dp(6), dp(9), dp(6))
        maxLines = 1

        background = GradientDrawable().apply {
            setColor(Color.rgb(55, 45, 29))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), gold)
        }

        if (item.status == ConversionStore.WAITING) {
            setOnClickListener {
                val menu = PopupMenu(
                    this@MainActivity,
                    this
                )

                menu.menu.add("Fit Entire Video")
                menu.menu.add("Fill Screen")
                menu.menu.add("Stretch To Screen")

                menu.setOnMenuItemClickListener { selected ->
                    val newMode = when (
                        selected.title.toString()
                    ) {
                        "Fill Screen" -> "fill"
                        "Stretch To Screen" -> "stretch"
                        else -> "fit"
                    }

                    if (
                        store.updateWaitingJobSizingMode(
                            item.id,
                            newMode
                        )
                    ) {
                        refreshQueueFromStore()
                    }

                    true
                }

                menu.show()
            }
        } else {
            alpha = 0.8f
        }
    }

    stateRow.addView(
        sizeButton,
        LinearLayout.LayoutParams(
            -2,
            dp(30)
        )
    )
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
            row.addView(stateRow)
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

                actions.addView(
                    upButton,
                    LinearLayout.LayoutParams(dp(42), dp(36))
                )

                actions.addView(
                    downButton,
                    LinearLayout.LayoutParams(dp(42), dp(36))
                )

                actions.addView(
                    removeButton,
                    LinearLayout.LayoutParams(dp(100), dp(36))
                )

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
            Triple(it.id, it.status, it.sizingMode)
        }

        val newSignature = jobs.map {
            Triple(it.id, it.status, it.sizingMode)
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
                        status = job.status,
                        sizingMode = job.sizingMode
                    )
                )
            }

            buildQueueRows()

        } else {
            jobs.forEachIndexed { index, job ->
                val item = videoQueue[index]

                item.progress = job.progress
                item.status = job.status
                item.sizingMode = job.sizingMode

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

        progressBar.visibility =
            if (queueRunning) View.VISIBLE else View.GONE

        chooseButton.isEnabled = !queueRunning
        saveLocationButton.isEnabled = !queueRunning
        convertButton.isEnabled =
            !queueRunning && waitingCount > 0

        sizingModeButton.isEnabled = !queueRunning
        sameSizeButton.isEnabled = !queueRunning
        individualSizeButton.isEnabled = !queueRunning

        statusText.text = when {
            queueRunning ->
                "$activeCount CONVERSION(S) RUNNING"

            waitingCount > 0 ->
                "$waitingCount VIDEO(S) READY"

            jobs.isEmpty() ->
                "READY TO CONVERT"

            else ->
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

        
        concurrency = 5

        val serviceIntent = Intent(
            this,
            ConversionService::class.java
        ).apply {
            action = ConversionService.ACTION_START

            putExtra(
                ConversionService.EXTRA_CONCURRENCY,
                5
            )
        }
        

        try {
            if (Build.VERSION.SDK_INT >= 26) {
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
            if (
                resultCode == RESULT_OK &&
                data?.data != null
            ) {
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

    @Deprecated("Back callback used to close the settings drawer")
    override fun onBackPressed() {
        if (
            ::drawerPanel.isInitialized &&
            drawerPanel.visibility == View.VISIBLE
        ) {
            closeDrawer()
        } else {
            super.onBackPressed()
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
            Typeface.create(
                "sans-serif-medium",
                Typeface.BOLD
            )
        )

        setPadding(8, 8, 8, 8)
        background = null

        setShadowLayer(
            5f,
            0f,
            0f,
            Color.rgb(90, 55, 5)
        )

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

        val radius =
            14f * resources.displayMetrics.density

        bounds.set(
            1f,
            1f,
            w - 1f,
            h - 1f
        )

        paint.style = Paint.Style.FILL

        paint.shader = if (selectedStyle) {
            LinearGradient(
                0f,
                0f,
                0f,
                h,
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
                0f,
                0f,
                0f,
                h,
                intArrayOf(
                    Color.rgb(62, 59, 51),
                    Color.rgb(24, 24, 24),
                    Color.rgb(7, 8, 10)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }

        canvas.drawRoundRect(
            bounds,
            radius,
            radius,
            paint
        )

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
            canvas.rotate(
                -12f,
                w / 2f,
                h / 2f
            )

            canvas.drawRect(
                -w,
                -h,
                w * 2f,
                h * 2f,
                paint
            )

            canvas.restore()
            paint.shader = null
        }

        canvas.restoreToCount(save)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth =
            if (selectedStyle) 3.5f else 1.5f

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

        canvas.drawRoundRect(
            bounds,
            radius,
            radius,
            paint
        )

        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL

        super.onDraw(canvas)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (animateLight && animator == null) {
            animator = ValueAnimator.ofFloat(
                -0.5f,
                1.5f
            ).apply {
                setDuration(2800L)
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()

                addUpdateListener {
                    shinePosition =
                        it.animatedValue as Float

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
