package com.liquidglass.launcher

import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Full-featured Liquid Glass Customization Studio with 40+ settings covering:
 * Default Launcher setup, Icons & Glass Theme, Live Animations & 6 Transitions,
 * Water Drop Touch Effects, Depth Clock (6 styles!), Wallpaper & Foreground Subject
 * Cutout (for true Depth Sandwich!), Widgets, Performance Presets, and Backup/Reset.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var contentCol: LinearLayout
    private lateinit var scrollView: ScrollView
    private val prefs get() = LiquidGlassApp.instance.prefs

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            Toast.makeText(this, "Applying depth wallpaper...", Toast.LENGTH_SHORT).show()
            Thread {
                val ok = WallpaperManagerHelper.saveCustomWallpaper(this, uri)
                runOnUiThread {
                    Toast.makeText(this, if (ok) "Wallpaper updated!" else "Failed to load image", Toast.LENGTH_SHORT).show()
                    buildUi()
                }
            }.start()
        }
    }

    private val pickCutout = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            Toast.makeText(this, "Applying depth foreground PNG...", Toast.LENGTH_SHORT).show()
            Thread {
                val ok = WallpaperManagerHelper.saveForegroundCutout(this, uri)
                runOnUiThread {
                    Toast.makeText(this, if (ok) "Depth cutout applied over clock!" else "Failed to load cutout PNG", Toast.LENGTH_SHORT).show()
                    buildUi()
                }
            }.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val root = FrameLayout(this)
        // Rich liquid-glass blurred background preview
        val bg = DepthWallpaperView(this).apply { blurBlend = 0.88f }
        root.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Subtle dark veil for ultra-crisp settings legibility
        val veil = View(this).apply { setBackgroundColor(Color.argb(128, 6, 12, 26)) }
        root.addView(veil, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        scrollView = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        contentCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollView.addView(contentCol, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scrollView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val d = resources.displayMetrics.density
            contentCol.setPadding((16 * d).toInt(), bars.top + (14 * d).toInt(), (16 * d).toInt(), bars.bottom + (36 * d).toInt())
            insets
        }
        WindowCompat.getInsetsController(window, root).isAppearanceLightStatusBars = false
        WallpaperManagerHelper.ensureLoaded(this)
        buildUi()
    }

    private fun buildUi() {
        contentCol.removeAllViews()
        val d = resources.displayMetrics.density

        // Header Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (14 * d).toInt())
        }
        val backBtn = GlassCircleButtonView(this, "‹").apply { setOnClickListener { finish() } }
        val title = TextView(this).apply {
            text = "Liquid Glass Studio"
            textSize = 22f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding((14 * d).toInt(), 0, 0, 0)
        }
        header.addView(backBtn, LinearLayout.LayoutParams((42 * d).toInt(), (42 * d).toInt()))
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        contentCol.addView(header)

        // Default Launcher Hero Banner
        val isDefault = isDefaultHome()
        val banner = makeGlassSection(if (isDefault) "Active Home Launcher" else "Quick Setup")
        banner.addView(makeActionButton(
            if (isDefault) "✓  Liquid Glass is your Default Launcher" else "🏠  Set as Default Home Launcher",
            accent = !isDefault
        ) { requestDefaultLauncher() })
        banner.addView(makeHint("Works on Android 7–17 including Google Pixel 10a & Realme C83. All changes apply instantly when you return home."))
        contentCol.addView(banner, sectionLp())

        // 1. Icons & Liquid Glass Theme
        val iconSec = makeGlassSection("Colorful Glass Icons & Home Grid")
        iconSec.addView(makeChoiceRow(
            "Icon Theme Style",
            listOf("Colorful Glass", "Crystal Frosted", "Bubble Lens"),
            prefs.iconStyle
        ) { prefs.iconStyle = it; LiquidGlassIconEngine.clearCache(); buildUi() })
        iconSec.addView(makeChoiceRow(
            "Icon Shape",
            listOf("Squircle", "Circle", "Rounded"),
            prefs.iconShape
        ) { prefs.iconShape = it; LiquidGlassIconEngine.clearCache(); buildUi() })
        iconSec.addView(makeSliderRow("Icon Size", prefs.iconSizeDp, 44, 84, "dp") { prefs.iconSizeDp = it })
        iconSec.addView(makeSliderRow("Grid Columns", prefs.gridColumns, 3, 6, "") { prefs.gridColumns = it })
        iconSec.addView(makeSliderRow("Grid Rows", prefs.gridRows, 4, 7, "") { prefs.gridRows = it })
        iconSec.addView(makeSwitchRow("Show App Labels", prefs.showLabels) { prefs.showLabels = it })
        iconSec.addView(makeSliderRow("Label Size", prefs.labelSizeSp, 9, 16, "sp") { prefs.labelSizeSp = it })
        iconSec.addView(makeSwitchRow("Water Droplets on Icons", prefs.iconDroplets) { prefs.iconDroplets = it; LiquidGlassIconEngine.clearCache() })
        iconSec.addView(makeSliderRow("Rainbow Prism Rim", prefs.chromaticIntensity, 0, 100, "%") { prefs.chromaticIntensity = it; LiquidGlassIconEngine.clearCache() })
        iconSec.addView(makeSliderRow("Glass Body Opacity", prefs.glassTransparency, 20, 100, "%") { prefs.glassTransparency = it; LiquidGlassIconEngine.clearCache() })
        iconSec.addView(makeSwitchRow("Show Glass Dock Capsule", prefs.showDock) { prefs.showDock = it })
        iconSec.addView(makeSliderRow("Dock App Slots", prefs.dockSize, 3, 5, "") { prefs.dockSize = it })
        iconSec.addView(makeSwitchRow("Show Floating Search Pill", prefs.showSearchPill) { prefs.showSearchPill = it })
        iconSec.addView(makeHint("Every installed app automatically receives the liquid glass effect — 69+ bespoke colorful icons + live dynamic shader wrapping! No App Drawer mode: all apps live directly on your home pages."))
        contentCol.addView(iconSec, sectionLp())

        // 2. Live Animations & Transitions
        val animSec = makeGlassSection("Live Animations & Transitions")
        animSec.addView(makeSwitchRow("Master Live Animations", prefs.liveAnimations) { prefs.liveAnimations = it })
        animSec.addView(makeSliderRow("Icon Floating Wave", prefs.iconFloatIntensity, 0, 100, "%") { prefs.iconFloatIntensity = it })
        animSec.addView(makeSwitchRow("Specular Shine Sweep on Icons", prefs.iconShineSweep) { prefs.iconShineSweep = it })
        animSec.addView(makeSwitchRow("Live Ticking Clock Icon Hands", prefs.liveClockIcon) { prefs.liveClockIcon = it })
        animSec.addView(makeSwitchRow("3D Gyroscope Depth Parallax", prefs.tiltParallax) { prefs.tiltParallax = it })
        animSec.addView(makeSliderRow("Parallax Sensitivity", prefs.tiltSensitivity, 0, 100, "%") { prefs.tiltSensitivity = it })
        animSec.addView(makeChoiceRow(
            "Page Transition Effect",
            listOf("Liquid Depth", "3D Cube", "Crystal Stack", "Carousel", "Accordion", "Slide"),
            prefs.transitionStyle
        ) { prefs.transitionStyle = it; buildUi() })
        animSec.addView(makeSliderRow("Transition Speed", prefs.transitionSpeed, 30, 100, "%") { prefs.transitionSpeed = it })
        contentCol.addView(animSec, sectionLp())

        // 3. Water Drop Touch Effects
        val waterSec = makeGlassSection("Water Drop Touch Effects")
        waterSec.addView(makeSwitchRow("Enable Water Drop Ripples", prefs.waterDropEnabled) { prefs.waterDropEnabled = it })
        waterSec.addView(makeChoiceRow(
            "Ripple Style",
            listOf("Real Water Drop", "Crystal Splash", "Prism Ring", "Soft Mist"),
            prefs.waterDropStyle
        ) { prefs.waterDropStyle = it; buildUi() })
        waterSec.addView(makeSliderRow("Ripple Size & Strength", prefs.waterDropIntensity, 15, 100, "%") { prefs.waterDropIntensity = it })
        waterSec.addView(makeSliderRow("Splash Droplet Count", prefs.waterDropCount, 0, 20, "") { prefs.waterDropCount = it })
        waterSec.addView(makeSwitchRow("Finger Drag Water Wake Trail", prefs.waterDropTrail) { prefs.waterDropTrail = it })
        waterSec.addView(makeSwitchRow("Water Tap Haptic Pulse", prefs.waterDropHaptics) { prefs.waterDropHaptics = it })
        if (Build.VERSION.SDK_INT >= 33) {
            waterSec.addView(makeSwitchRow("AGSL Real-Time Wave Distortion (Android 13+)", prefs.agslShaderEnabled) { prefs.agslShaderEnabled = it })
        }
        contentCol.addView(waterSec, sectionLp())

        // 4. Depth Clock Studio
        val clockSec = makeGlassSection("Depth Clock")
        clockSec.addView(makeChoiceRow(
            "Clock Style",
            listOf("Prismatic Glass", "Liquid Bubble", "Crystal Neon", "Frosted Minimal", "Bold Stack", "Analog Hero"),
            prefs.clockStyle
        ) { prefs.clockStyle = it; buildUi() })
        clockSec.addView(makeSliderRow("Clock Size", prefs.clockSizePercent, 60, 130, "%") { prefs.clockSizePercent = it })
        clockSec.addView(makeSliderRow("Top Vertical Position", prefs.clockTopOffsetPercent, 4, 48, "%") { prefs.clockTopOffsetPercent = it })
        clockSec.addView(makeSwitchRow("24-Hour Time Format", prefs.clock24Hour) { prefs.clock24Hour = it })
        clockSec.addView(makeSwitchRow("Show Seconds", prefs.clockShowSeconds) { prefs.clockShowSeconds = it })
        clockSec.addView(makeSwitchRow("Show Date & Battery Pill", prefs.clockShowDate) { prefs.clockShowDate = it })
        clockSec.addView(makeSliderRow("Rainbow Prism Intensity", prefs.clockPrismIntensity, 0, 100, "%") { prefs.clockPrismIntensity = it })
        clockSec.addView(makeSliderRow("3D Depth Cast Shadow", prefs.clockDepthShadow, 0, 100, "%") { prefs.clockDepthShadow = it })
        clockSec.addView(makeSwitchRow("Animated Prism Shimmer", prefs.clockAnimatedShimmer) { prefs.clockAnimatedShimmer = it })
        contentCol.addView(clockSec, sectionLp())

        // 5. Wallpaper & Depth Cutout
        val wallSec = makeGlassSection("Depth Wallpaper & Atmosphere")
        wallSec.addView(buildBuiltInWallpaperStrip())
        wallSec.addView(makeActionButton("📷  Choose Photo / Couple Photo from Gallery", accent = true) {
            pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        wallSec.addView(makeActionButton(
            if (prefs.hasForegroundCutout) "✨  Replace Foreground Subject Cutout PNG" else "✨  Add Subject Cutout PNG (Behind-Clock Depth!)",
            accent = false
        ) {
            pickCutout.launch(arrayOf("image/png"))
        })
        if (prefs.hasForegroundCutout) {
            wallSec.addView(makeSliderRow("Foreground Cutout Scale", prefs.foregroundDepthScale, 85, 118, "%") { prefs.foregroundDepthScale = it })
            wallSec.addView(makeActionButton("Remove Foreground Cutout", accent = false) {
                WallpaperManagerHelper.clearForegroundCutout(this)
                buildUi()
            })
        }
        wallSec.addView(makeChoiceRow(
            "Live Ambient Effect",
            listOf("None", "Water Bubbles", "Sakura Petals", "Prism Dust", "Fireflies", "Sakura + Bubbles"),
            prefs.ambientEffect
        ) { prefs.ambientEffect = it; buildUi() })
        wallSec.addView(makeSliderRow("Wallpaper Blur (Home)", prefs.wallpaperBlur, 0, 100, "%") { prefs.wallpaperBlur = it })
        wallSec.addView(makeSliderRow("Widgets Page Frosted Blur", prefs.widgetsBlur, 10, 100, "%") { prefs.widgetsBlur = it })
        wallSec.addView(makeSliderRow("Background Dim Overlay", prefs.wallpaperDim, 0, 65, "%") { prefs.wallpaperDim = it })
        wallSec.addView(makeSliderRow("Wallpaper Parallax Strength", prefs.wallpaperParallax, 0, 100, "%") { prefs.wallpaperParallax = it })
        contentCol.addView(wallSec, sectionLp())

        // 6. Widgets Page
        val widSec = makeGlassSection("Widgets Screen (Left Page)")
        widSec.addView(makeSwitchRow("Enable Widgets Page", prefs.showWidgetsPage) { prefs.showWidgetsPage = it })
        widSec.addView(makeActionButton("🎵  Enable Live Song Info (Notification Access)", accent = false) {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
        })
        widSec.addView(makeHint(
            if (GlassNotificationListener.isEnabled(this)) "Music widget live song detection is ACTIVE."
            else "Optional: grant Notification Access so the glass Music card shows your currently playing song."
        ))
        contentCol.addView(widSec, sectionLp())

        // 7. Performance & Backup
        val perfSec = makeGlassSection("Performance, Device & Backup")
        perfSec.addView(makeChoiceRow(
            "Quality Preset",
            listOf("Ultra 120Hz", "Smooth Balanced", "Battery Saver"),
            prefs.perfQuality
        ) { prefs.perfQuality = it; buildUi() })
        perfSec.addView(makeActionButton("Export Settings Backup (Copy JSON)", accent = false) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("LiquidGlassBackup", prefs.exportJson()))
            Toast.makeText(this, "Settings backup copied to clipboard!", Toast.LENGTH_SHORT).show()
        })
        perfSec.addView(makeActionButton("Import Settings Backup (Paste JSON)", accent = false) { showImportDialog() })
        perfSec.addView(makeActionButton("Reset Home Screen Layout", accent = false) {
            prefs.resetLayout()
            Toast.makeText(this, "Icon layout reset!", Toast.LENGTH_SHORT).show()
        })
        perfSec.addView(makeActionButton("Reset All Settings to Default", accent = false) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Reset Everything?")
                .setMessage("This restores all Liquid Glass settings and layout to defaults.")
                .setPositiveButton("Reset") { _, _ ->
                    prefs.resetAllDefaults()
                    LiquidGlassIconEngine.clearCache()
                    buildUi()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        perfSec.addView(makeHint("Liquid Glass Launcher v1.0.0 • Pure Android hardware-accelerated build • 16KB page-size safe • Compatible with Android 7–17 (Pixel 10a, Realme C83 & all devices)."))
        contentCol.addView(perfSec, sectionLp())
    }

    private fun buildBuiltInWallpaperStrip(): View {
        val d = resources.displayMetrics.density
        val hsv = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, (4 * d).toInt(), 0, (12 * d).toInt())
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (w in WallpaperManagerHelper.builtIns) {
            val selected = prefs.wallpaperSource == w.id
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 16 * d
                    setColor(if (selected) Color.argb(120, 56, 189, 248) else Color.argb(38, 255, 255, 255))
                    setStroke((if (selected) 2.2f else 1f).toInt(), if (selected) Color.CYAN else Color.argb(90, 255, 255, 255))
                }
                setOnClickListener {
                    prefs.wallpaperSource = w.id
                    WallpaperManagerHelper.ensureLoaded(this@SettingsActivity, forceReload = true)
                    buildUi()
                }
            }
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(WallpaperManagerHelper.loadThumb(this@SettingsActivity, w.fileName))
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, 12 * d)
                    }
                }
            }
            val lbl = TextView(this).apply {
                text = w.title
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(0, (4 * d).toInt(), 0, (2 * d).toInt())
            }
            card.addView(iv, LinearLayout.LayoutParams((86 * d).toInt(), (138 * d).toInt()))
            card.addView(lbl)
            row.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (10 * d).toInt()
            })
        }
        hsv.addView(row)
        return hsv
    }

    private fun makeGlassSection(titleText: String): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(72, 255, 255, 255))
                cornerRadius = 24 * d
                setStroke((1.2f * d).toInt(), Color.argb(120, 255, 255, 255))
            }
            addView(TextView(this@SettingsActivity).apply {
                text = titleText
                textSize = 15.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(186, 230, 253))
                setPadding(0, 0, 0, (10 * d).toInt())
            })
        }
    }

    private fun sectionLp(): LinearLayout.LayoutParams {
        val d = resources.displayMetrics.density
        return LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (14 * d).toInt()
        }
    }

    private fun makeSwitchRow(label: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        val sw = Switch(this).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(sw)
        return row
    }

    private fun makeSliderRow(label: String, value: Int, min: Int, max: Int, suffix: String, onChange: (Int) -> Unit): View {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (5 * d).toInt(), 0, (5 * d).toInt())
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tv = TextView(this).apply {
            text = label
            textSize = 13.5f
            setTextColor(Color.WHITE)
        }
        val valTv = TextView(this).apply {
            text = "$value$suffix"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(125, 211, 252))
        }
        top.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(valTv)

        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val actual = min + p
                    valTv.text = "$actual$suffix"
                    if (fromUser) onChange(actual)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        col.addView(top)
        col.addView(sb)
        return col
    }

    private fun makeChoiceRow(label: String, options: List<String>, selectedIdx: Int, onPick: (Int) -> Unit): View {
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (6 * d).toInt(), 0, (8 * d).toInt())
        }
        col.addView(TextView(this).apply {
            text = label
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, (6 * d).toInt())
        })
        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        options.forEachIndexed { i, opt ->
            val sel = i == selectedIdx
            val chip = TextView(this).apply {
                text = opt
                textSize = 12.5f
                typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (sel) Color.rgb(12, 18, 34) else Color.WHITE)
                setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 18 * d
                    setColor(if (sel) Color.rgb(186, 230, 253) else Color.argb(65, 255, 255, 255))
                    setStroke((1 * d).toInt(), Color.argb(if (sel) 255 else 115, 255, 255, 255))
                }
                setOnClickListener { onPick(i) }
            }
            row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (8 * d).toInt()
            })
        }
        hsv.addView(row)
        col.addView(hsv)
        return col
    }

    private fun makeActionButton(label: String, accent: Boolean, onClick: () -> Unit): View {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 18 * d
                if (accent) {
                    colors = intArrayOf(Color.argb(185, 56, 189, 248), Color.argb(185, 168, 85, 247))
                    orientation = GradientDrawable.Orientation.LEFT_RIGHT
                } else {
                    setColor(Color.argb(68, 255, 255, 255))
                }
                setStroke((1.2f * d).toInt(), Color.argb(165, 255, 255, 255))
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
    }

    private fun makeHint(textStr: String): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = textStr
            textSize = 11.5f
            setTextColor(Color.argb(190, 226, 232, 240))
            setPadding(0, (4 * d).toInt(), 0, 0)
        }
    }

    private fun showImportDialog() {
        val et = EditText(this).apply {
            hint = "Paste exported JSON here"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Import Backup")
            .setView(et)
            .setPositiveButton("Import") { _, _ ->
                val ok = prefs.importJson(et.text.toString())
                Toast.makeText(this, if (ok) "Backup imported!" else "Invalid JSON", Toast.LENGTH_SHORT).show()
                if (ok) { LiquidGlassIconEngine.clearCache(); buildUi() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun isDefaultHome(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = packageManager.resolveActivity(intent, 0)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 1001)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Settings → Apps → Default apps → Home app → Liquid Glass", Toast.LENGTH_LONG).show()
        }
    }
}
