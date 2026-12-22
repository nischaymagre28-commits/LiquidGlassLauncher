package com.liquidglass.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Minus-One Widgets Screen (matching reference image l3j5ju.png!):
 * - Top '+' glass circle button (add/remove/manage widgets) & 'Widgets' header + Settings icon
 * - Glass Music / Now Playing card with live Play/Pause/Prev/Next controls
 * - Large Glass Analog Clock square widget (bold 1-12 numerals, live red second hand, chromatic rim!)
 * - Glass Calendar widget (full month grid, highlighted today circle, year badge pill!)
 * - Glass Battery & Device Quick Controls (real Flashlight torch toggle, Wi-Fi, Bluetooth, Settings!)
 */
class GlassWidgetsPageView(
    context: Context,
    private val onOpenSettings: () -> Unit,
    private val onOpenSearch: () -> Unit
) : FrameLayout(context) {

    private val scrollView = ScrollView(context)
    private val listContainer = LinearLayout(context)
    private var analogClockView: AnalogGlassWidgetView? = null
    private var musicTitleView: TextView? = null
    private var musicArtistView: TextView? = null
    private var torchOn = false
    private var running = false

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            analogClockView?.invalidate()
            postDelayed(this, 100L)
        }
    }

    var topInsetPx: Int = 0
        set(v) { field = v; updatePaddingInsets() }
    var bottomInsetPx: Int = 0
        set(v) { field = v; updatePaddingInsets() }

    init {
        scrollView.isVerticalScrollBarEnabled = false
        scrollView.overScrollMode = View.OVER_SCROLL_ALWAYS
        listContainer.orientation = LinearLayout.VERTICAL
        listContainer.clipChildren = false
        listContainer.clipToPadding = false
        scrollView.addView(listContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        GlassNotificationListener.onMediaUpdated = { post { refreshMediaText() } }
        rebuildWidgets()
    }

    private fun updatePaddingInsets() {
        val d = resources.displayMetrics.density
        listContainer.setPadding(
            (18 * d).toInt(),
            topInsetPx + (14 * d).toInt(),
            (18 * d).toInt(),
            bottomInsetPx + (120 * d).toInt()
        )
    }

    fun startClock() {
        if (!running) {
            running = true
            post(ticker)
        }
        refreshMediaText()
    }

    fun stopClock() {
        running = false
        removeCallbacks(ticker)
    }

    private fun refreshMediaText() {
        musicTitleView?.text = GlassNotificationListener.activeTitle
        musicArtistView?.text = GlassNotificationListener.activeArtist
    }

    fun rebuildWidgets() {
        listContainer.removeAllViews()
        updatePaddingInsets()
        val d = resources.displayMetrics.density

        // Header row: [+] glass circle  |  "Widgets"  |  [⚙] glass circle
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (16 * d).toInt())
        }
        val addBtn = GlassCircleButtonView(context, "+").apply {
            setOnClickListener { showWidgetPicker() }
        }
        val title = TextView(context).apply {
            text = "Widgets"
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setShadowLayer(8f * d, 0f, 2f * d, Color.argb(120, 0, 0, 0))
        }
        val gearBtn = GlassCircleButtonView(context, "⚙").apply {
            setOnClickListener { onOpenSettings() }
        }
        header.addView(addBtn, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()))
        header.addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(gearBtn, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()))
        listContainer.addView(header)

        val enabled = LiquidGlassApp.instance.prefs.enabledWidgets
        for (id in enabled) {
            when (id) {
                "music" -> listContainer.addView(buildMusicWidget(), cardLp(14))
                "analog_clock" -> {
                    val wrap = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                    val av = AnalogGlassWidgetView(context).apply {
                        setOnClickListener {
                            try { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                        }
                    }
                    analogClockView = av
                    wrap.addView(av, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, (272 * d).toInt()))
                    wrap.addView(makeWidgetLabel("Clock"))
                    listContainer.addView(wrap, cardLp(16))
                }
                "calendar" -> {
                    val wrap = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                    val calView = CalendarGlassWidgetView(context).apply {
                        setOnClickListener {
                            try {
                                val builder = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                                builder.appendPath(System.currentTimeMillis().toString())
                                context.startActivity(Intent(Intent.ACTION_VIEW, builder.build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (_: Exception) {}
                        }
                    }
                    wrap.addView(calView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, (176 * d).toInt()))
                    wrap.addView(makeWidgetLabel("Calendar"))
                    listContainer.addView(wrap, cardLp(16))
                }
                "device_controls" -> {
                    listContainer.addView(buildDeviceControlsWidget(), cardLp(16))
                }
                "quick_greeting" -> {
                    listContainer.addView(buildGreetingCard(), cardLp(16))
                }
            }
        }
    }

    private fun cardLp(bottomDp: Int): LinearLayout.LayoutParams {
        val d = resources.displayMetrics.density
        return LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (bottomDp * d).toInt()
        }
    }

    private fun makeWidgetLabel(text: String): TextView {
        val d = resources.displayMetrics.density
        return TextView(context).apply {
            this.text = text
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, (6 * d).toInt(), 0, 0)
            setShadowLayer(5f * d, 0f, 1f * d, Color.argb(160, 0, 0, 0))
        }
    }

    private fun buildMusicWidget(): View {
        val d = resources.displayMetrics.density
        val card = GlassCardFrame(context, cornerRadiusDp = 28f).apply {
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // Colorful music orb badge
        val art = TextView(context).apply {
            text = "♫"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF38BDF8.toInt(), 0xFFA855F7.toInt(), 0xFFF472B6.toInt())
            ).apply { cornerRadius = 22 * d }
        }
        row.addView(art, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()))

        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), 0, (8 * d).toInt(), 0)
        }
        musicTitleView = TextView(context).apply {
            text = GlassNotificationListener.activeTitle
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(20, 26, 38))
            maxLines = 1
        }
        musicArtistView = TextView(context).apply {
            text = GlassNotificationListener.activeArtist
            textSize = 12f
            setTextColor(Color.argb(190, 30, 41, 59))
            maxLines = 1
        }
        texts.addView(musicTitleView)
        texts.addView(musicArtistView)
        row.addView(texts, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        fun mediaBtn(sym: String, keyCode: Int): TextView = TextView(context).apply {
            text = sym
            textSize = 15f
            setTextColor(Color.rgb(20, 26, 38))
            gravity = Gravity.CENTER
            setOnClickListener { sendMediaKey(keyCode) }
        }
        row.addView(mediaBtn("⏮", KeyEvent.KEYCODE_MEDIA_PREVIOUS), LinearLayout.LayoutParams((32 * d).toInt(), (36 * d).toInt()))
        row.addView(mediaBtn("⏯", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), LinearLayout.LayoutParams((36 * d).toInt(), (36 * d).toInt()))
        row.addView(mediaBtn("⏭", KeyEvent.KEYCODE_MEDIA_NEXT), LinearLayout.LayoutParams((32 * d).toInt(), (36 * d).toInt()))

        card.addView(row)
        card.setOnClickListener {
            val pkg = GlassNotificationListener.activePackage
            if (pkg != null) {
                context.packageManager.getLaunchIntentForPackage(pkg)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        return card
    }

    private fun sendMediaKey(keyCode: Int) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {}
    }

    private fun buildDeviceControlsWidget(): View {
        val d = resources.displayMetrics.density
        val card = GlassCardFrame(context, cornerRadiusDp = 26f).apply {
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // Battery & Storage readout
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / (1024L * 1024L * 1024L)
        val totalGb = (stat.totalBytes / (1024L * 1024L * 1024L)).coerceAtLeast(1L)

        val info = TextView(context).apply {
            text = "Battery $pct%   •   Storage ${freeGb}GB free / ${totalGb}GB"
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, (12 * d).toInt())
            setShadowLayer(4f * d, 0f, 1f * d, Color.argb(140, 0, 0, 0))
        }
        col.addView(info)

        val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun quickChip(label: String, action: () -> Unit): TextView = TextView(context).apply {
            text = label
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(72, 255, 255, 255))
                cornerRadius = 18 * d
                setStroke((1 * d).toInt(), Color.argb(140, 255, 255, 255))
            }
            setPadding((6 * d).toInt(), (10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt())
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * d).toInt() }
        val lpLast = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        btnRow.addView(quickChip("Wi-Fi") { openSafe(Intent(Settings.ACTION_WIFI_SETTINGS)) }, lp)
        btnRow.addView(quickChip("BT") { openSafe(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, lp)
        btnRow.addView(quickChip("Torch") { toggleTorch() }, lp)
        btnRow.addView(quickChip("Customize") { onOpenSettings() }, lpLast)
        col.addView(btnRow)
        card.addView(col)
        return card
    }

    private fun buildGreetingCard(): View {
        val d = resources.displayMetrics.density
        val card = GlassCardFrame(context, cornerRadiusDp = 24f).apply {
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            setOnClickListener { onOpenSearch() }
        }
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when {
            hr < 12 -> "Good Morning"
            hr < 17 -> "Good Afternoon"
            hr < 21 -> "Good Evening"
            else -> "Good Night"
        }
        val dateStr = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Calendar.getInstance().time)
        val tv = TextView(context).apply {
            text = "$greet\n$dateStr"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setLineSpacing(4f * d, 1f)
            setShadowLayer(4f * d, 0f, 1f * d, Color.argb(140, 0, 0, 0))
        }
        card.addView(tv)
        return card
    }

    private fun toggleTorch() {
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            Toast.makeText(context, if (torchOn) "Flashlight ON" else "Flashlight OFF", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSafe(intent: Intent) {
        try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    private fun showWidgetPicker() {
        val options = arrayOf(
            "Music Player" to "music",
            "Analog Glass Clock" to "analog_clock",
            "Glass Calendar" to "calendar",
            "Device Controls & Battery" to "device_controls",
            "Daily Greeting Card" to "quick_greeting",
        )
        val prefs = LiquidGlassApp.instance.prefs
        val active = prefs.enabledWidgets.toMutableSet()
        val labels = options.map { it.first }.toTypedArray()
        val checked = BooleanArray(options.size) { active.contains(options[it].second) }

        AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Customize Widgets")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) active.add(options[which].second) else active.remove(options[which].second)
            }
            .setPositiveButton("Apply") { _, _ ->
                prefs.enabledWidgets = options.map { it.second }.filter { active.contains(it) }
                rebuildWidgets()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

/** Frosted translucent card frame with chromatic prism bevel rim. */
class GlassCardFrame(context: Context, private val cornerRadiusDp: Float = 26f) : FrameLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    init { setWillNotDraw(false) }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        rect.set(1.5f * d, 1.5f * d, width - 1.5f * d, height - 1.5f * d)
        val r = cornerRadiusDp * d
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(Color.argb(122, 245, 248, 255), Color.argb(72, 210, 224, 242), Color.argb(88, 20, 28, 44)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        val prism = LiquidGlassApp.instance.prefs.chromaticIntensity / 100f
        GlassDrawUtils.drawPrismaticRim(canvas, rect, path, 2.2f * d, prism.coerceAtLeast(0.45f), 25f, paint)
    }
}

/** Circular liquid glass button (+ / ⚙) matching Widgets header. */
class GlassCircleButtonView(context: Context, private val symbol: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val pad = 2f * d
        rect.set(pad, pad, width - pad, height - pad)
        path.reset()
        path.addOval(rect, Path.Direction.CW)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(112, 235, 240, 248)
        canvas.drawPath(path, paint)
        GlassDrawUtils.drawPrismaticRim(canvas, rect, path, 1.8f * d, 0.65f, 15f, paint)

        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.rgb(30, 38, 52)
        paint.textSize = if (symbol == "+") 24f * d else 18f * d
        paint.textAlign = Paint.Align.CENTER
        val fm = paint.fontMetrics
        canvas.drawText(symbol, width * 0.5f, height * 0.5f - (fm.ascent + fm.descent) * 0.5f, paint)
    }
}

/**
 * Large translucent Glass Analog Clock widget matching reference screenshot l3j5ju.png:
 * bold black numerals 1-12, minute tick marks, chunky black hour & minute hands,
 * crisp live red second hand, floating inside a chromatic pink/silver squircle glass frame!
 */
class AnalogGlassWidgetView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val size = minOf(width.toFloat(), height.toFloat())
        val ox = (width - size) * 0.5f
        rect.set(ox + 3 * d, 3 * d, ox + size - 3 * d, size - 3 * d)
        path.reset()
        val cr = size * 0.22f
        path.addRoundRect(rect, cr, cr, Path.Direction.CW)

        // Glass squircle backing
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(54, 240, 244, 252)
        canvas.drawPath(path, paint)

        // Inner circular translucent dial face
        val cx = rect.centerX()
        val cy = rect.centerY()
        val dialR = size * 0.43f
        paint.color = Color.argb(95, 255, 255, 255)
        canvas.drawCircle(cx, cy, dialR, paint)

        // Tick marks
        for (i in 0 until 60) {
            val a = Math.toRadians((i * 6 - 90).toDouble())
            val isMajor = i % 5 == 0
            val r0 = dialR * (if (isMajor) 0.88f else 0.92f)
            val r1 = dialR * 0.96f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (if (isMajor) 2.4f else 1.1f) * d
            paint.color = Color.rgb(18, 22, 32)
            canvas.drawLine(
                cx + (cos(a) * r0).toFloat(), cy + (sin(a) * r0).toFloat(),
                cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(), paint
            )
        }

        // Bold 1-12 numerals
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(14, 18, 28)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        paint.textSize = dialR * 0.20f
        for (i in 1..12) {
            val a = Math.toRadians((i * 30 - 90).toDouble())
            val tx = cx + (cos(a) * dialR * 0.74f).toFloat()
            val ty = cy + (sin(a) * dialR * 0.74f).toFloat() + dialR * 0.068f
            canvas.drawText(i.toString(), tx, ty, paint)
        }

        // Live hands
        val cal = Calendar.getInstance()
        val hr = cal.get(Calendar.HOUR)
        val min = cal.get(Calendar.MINUTE)
        val sec = cal.get(Calendar.SECOND)
        val ms = cal.get(Calendar.MILLISECOND)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.rgb(12, 16, 22)

        val hAng = Math.toRadians(((hr + min / 60f) * 30f - 90f).toDouble())
        paint.strokeWidth = 9.5f * d
        canvas.drawLine(cx, cy, cx + (cos(hAng) * dialR * 0.48f).toFloat(), cy + (sin(hAng) * dialR * 0.48f).toFloat(), paint)

        val mAng = Math.toRadians(((min + sec / 60f) * 6f - 90f).toDouble())
        paint.strokeWidth = 7.2f * d
        canvas.drawLine(cx, cy, cx + (cos(mAng) * dialR * 0.76f).toFloat(), cy + (sin(mAng) * dialR * 0.76f).toFloat(), paint)

        // Vibrant red sweeping second hand
        val sAng = Math.toRadians(((sec + ms / 1000f) * 6f - 90f).toDouble())
        paint.color = Color.rgb(239, 35, 35)
        paint.strokeWidth = 2.6f * d
        canvas.drawLine(
            cx - (cos(sAng) * dialR * 0.16f).toFloat(), cy - (sin(sAng) * dialR * 0.16f).toFloat(),
            cx + (cos(sAng) * dialR * 0.86f).toFloat(), cy + (sin(sAng) * dialR * 0.86f).toFloat(), paint
        )

        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        canvas.drawCircle(cx, cy, 8f * d, paint)
        paint.color = Color.rgb(239, 35, 35)
        canvas.drawCircle(cx, cy, 4.8f * d, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 2.1f * d, paint)

        // Chromatic glass rim
        GlassDrawUtils.drawPrismaticRim(canvas, rect, path, 2.8f * d, 0.78f, 220f, paint)
    }
}

/**
 * Full-month translucent Glass Calendar widget matching reference screenshot l3j5ju.png:
 * month name header, year pill badge, day headers, glowing green/cyan circle on today!
 */
class CalendarGlassWidgetView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        rect.set(2 * d, 2 * d, width - 2 * d, height - 2 * d)
        val r = 24f * d
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(Color.argb(100, 15, 23, 42), Color.argb(58, 255, 255, 255), Color.argb(95, 45, 22, 34)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val year = cal.get(Calendar.YEAR)
        val monthName = SimpleDateFormat("MMMM", Locale.getDefault()).format(cal.time).uppercase(Locale.getDefault())

        // Month Title
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        paint.textSize = 15.5f * d
        canvas.drawText(monthName, rect.left + 20 * d, rect.top + 28 * d, paint)

        // Year pill badge top-right
        val yp = RectF(rect.right - 68 * d, rect.top + 13 * d, rect.right - 18 * d, rect.top + 33 * d)
        paint.color = Color.argb(120, 10, 15, 26)
        canvas.drawRoundRect(yp, 10 * d, 10 * d, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 11.5f * d
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(year.toString(), yp.centerX(), yp.centerY() + 4 * d, paint)

        // Day headers
        val days = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val colW = (rect.width() - 32 * d) / 7f
        val startX = rect.left + 16 * d
        val headerY = rect.top + 48 * d
        paint.textSize = 10.5f * d
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = Color.argb(235, 255, 255, 255)
        for (i in 0..6) {
            canvas.drawText(days[i], startX + colW * (i + 0.5f), headerY, paint)
        }

        // Day grid
        val tmp = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
        val firstDow = tmp.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun
        val daysInMonth = tmp.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rowH = (rect.height() - 62 * d) / 6f
        paint.textSize = 11f * d
        for (day in 1..daysInMonth) {
            val slot = firstDow + day - 1
            val row = slot / 7
            val col = slot % 7
            val cx = startX + colW * (col + 0.5f)
            val cy = headerY + 14 * d + rowH * (row + 0.35f)
            if (day == today) {
                paint.color = Color.rgb(101, 163, 13) // exact vibrant olive-emerald badge matching screenshot!
                canvas.drawCircle(cx, cy - 3.5f * d, 10.5f * d, paint)
                paint.color = Color.WHITE
                paint.typeface = Typeface.DEFAULT_BOLD
            } else {
                paint.color = Color.argb(230, 248, 250, 252)
                paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            }
            canvas.drawText(day.toString(), cx, cy, paint)
        }

        GlassDrawUtils.drawPrismaticRim(canvas, rect, path, 2.5f * d, 0.85f, 340f, paint)
    }
}
