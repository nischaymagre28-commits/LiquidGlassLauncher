package com.liquidglass.launcher

import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var depthWallpaper: DepthWallpaperView
    private lateinit var ambientView: AmbientEffectsView
    private lateinit var workspace: GlassPagedWorkspace
    private lateinit var pageIndicator: GlassPageIndicator
    private lateinit var searchPill: GlassSearchPillView
    private lateinit var dockView: GlassDockView
    private lateinit var bottomChrome: LinearLayout
    private lateinit var waterOverlay: WaterDropOverlayView

    private lateinit var tiltController: TiltParallaxController
    private lateinit var appRepo: AppRepository

    private var clockPageView: GlassClockView? = null
    private var widgetsPageView: GlassWidgetsPageView? = null
    private var foregroundCutoutView: ImageView? = null
    private val gridIconViews = mutableListOf<Pair<Int, GlassIconView>>()

    private var topInsetPx = 0
    private var bottomInsetPx = 0
    private var animRunning = false
    private var elapsedSec = 0f
    private var lastFrameNs = 0L
    private var lastPrefsVersion = -1
    private var lastWallVersion = -1

    private val prefs get() = LiquidGlassApp.instance.prefs

    private val liveTick = object : Runnable {
        override fun run() {
            if (!animRunning) return
            val now = System.nanoTime()
            val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastFrameNs = now
            elapsedSec += dt

            val tSens = (prefs.tiltSensitivity / 100f)
            val wpFactor = (prefs.wallpaperParallax / 100f) * 28f * resources.displayMetrics.density
            val px = tiltController.tiltX * wpFactor * tSens
            val py = tiltController.tiltY * wpFactor * 0.65f * tSens

            depthWallpaper.parallaxX = px
            depthWallpaper.parallaxY = py
            depthWallpaper.invalidate()

            ambientView.tiltX = tiltController.tiltX * tSens
            ambientView.tiltY = tiltController.tiltY * tSens

            clockPageView?.let { cv ->
                cv.tiltX = tiltController.tiltX
                cv.tiltY = tiltController.tiltY
                cv.screenParallaxX = px + depthWallpaper.pageParallaxOffset
                cv.screenParallaxY = py
            }

            // Optional true foreground subject cutout moves slightly faster than clock for 3D depth sandwich!
            foregroundCutoutView?.let { fg ->
                val fgFactor = 1.38f
                fg.translationX = -px * 0.45f * fgFactor
                fg.translationY = -py * 0.40f * fgFactor
            }

            dockView.screenParallaxX = px + depthWallpaper.pageParallaxOffset
            dockView.screenParallaxY = py
            dockView.tiltAngleDeg = (tiltController.tiltX * 38f + elapsedSec * 12f) % 360f
            dockView.tickLive(elapsedSec)

            // Drive live icon bobbing & shine sweep only on visible/adjacent pages (silky 120Hz/144Hz!)
            val curPage = workspace.currentPage
            val pageOffset = if (prefs.showWidgetsPage) 2 else 1
            gridIconViews.forEach { (wsPageIdx, iv) ->
                if (kotlin.math.abs(wsPageIdx - curPage) <= 1) {
                    iv.screenParallaxX = px + depthWallpaper.pageParallaxOffset
                    iv.screenParallaxY = py
                    if (prefs.liveAnimations) {
                        iv.updateLiveAnimation(elapsedSec)
                    }
                }
            }
            @Suppress("UNUSED_VARIABLE")
            val ignored = pageOffset

            val intervalMs = when (prefs.perfQuality) {
                LauncherPrefs.PERF_ULTRA -> 16L
                LauncherPrefs.PERF_BALANCED -> 24L
                else -> 50L
            }
            if (prefs.liveAnimations || prefs.tiltParallax) {
                rootLayout.postDelayed(this, intervalMs)
            } else {
                animRunning = false
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_PACKAGE_ADDED ||
                action == Intent.ACTION_PACKAGE_REMOVED ||
                action == Intent.ACTION_PACKAGE_CHANGED
            ) {
                reloadAppsAndPages(keepCurrentPage = true)
            }
        }
    }

    private val prefsListener = {
        runOnUiThread {
            lastPrefsVersion++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        tiltController = TiltParallaxController(this)
        appRepo = AppRepository(this)
        prefs.addListener(prefsListener)

        buildHierarchy()

        // Safe back press on home launcher stays home (or returns to Hero Clock page!)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val heroIdx = heroPageIndex()
                if (workspace.currentPage != heroIdx) {
                    workspace.snapToPage(heroIdx, smooth = true)
                }
            }
        })

        // Register live package install/uninstall watcher
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageReceiver, pkgFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(packageReceiver, pkgFilter)
        }

        WallpaperManagerHelper.ensureLoaded(this)
        lastWallVersion = WallpaperManagerHelper.version
        reloadAppsAndPages(keepCurrentPage = false)
    }

    private fun buildHierarchy() {
        val d = resources.displayMetrics.density
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        // Layer 1: Depth Wallpaper + AGSL water-wave refraction shader
        depthWallpaper = DepthWallpaperView(this)
        rootLayout.addView(depthWallpaper, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Layer 2: Ambient Live Particles (Sakura petals + floating crystal bubbles!)
        ambientView = AmbientEffectsView(this)
        rootLayout.addView(ambientView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Layer 3: Paged Workspace (Widgets | Hero Depth Clock | ALL Apps pages — NO App Drawer!)
        workspace = GlassPagedWorkspace(this).apply {
            onPageProgress = { pos -> updatePageProgress(pos) }
            onPageSelected = { idx ->
                val isWidgets = prefs.showWidgetsPage && idx == 0
                if (isWidgets) widgetsPageView?.startClock() else widgetsPageView?.stopClock()
            }
            onSwipeDownShade = { expandNotificationShade() }
        }
        rootLayout.addView(workspace, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Layer 4: Persistent floating chrome (Page Indicator Dots + Search Pill + Glass Dock Capsule!)
        bottomChrome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }

        pageIndicator = GlassPageIndicator(this)
        bottomChrome.addView(pageIndicator, LinearLayout.LayoutParams(LayoutParamsMatch(), (18 * d).toInt()).apply {
            bottomMargin = (6 * d).toInt()
        })

        searchPill = GlassSearchPillView(this).apply {
            setOnClickListener {
                GlassSearchOverlay.show(this@MainActivity, appRepo.allApps) { app -> launchApp(app) }
            }
        }
        bottomChrome.addView(searchPill, LinearLayout.LayoutParams((108 * d).toInt(), (36 * d).toInt()).apply {
            bottomMargin = (10 * d).toInt()
        })

        dockView = GlassDockView(this)
        val dockLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (84 * d).toInt()).apply {
            marginStart = (18 * d).toInt()
            marginEnd = (18 * d).toInt()
            bottomMargin = (12 * d).toInt()
        }
        bottomChrome.addView(dockView, dockLp)

        rootLayout.addView(
            bottomChrome,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )

        // Layer 5: Full-screen non-blocking Water Drop & Liquid Ripple Touch Overlay!
        waterOverlay = WaterDropOverlayView(this).apply {
            isClickable = false
            isFocusable = false
            onWaterTap = { x, y, strength ->
                depthWallpaper.triggerWaveRipple(x, y, strength)
            }
        }
        rootLayout.addView(waterOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(rootLayout)

        // Edge-to-edge WindowInsets (handles Pixel 10a punch-hole AND Realme C83 dewdrop notch cleanly!)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            topInsetPx = bars.top
            bottomInsetPx = bars.bottom
            applyInsets()
            insets
        }
    }

    private fun LayoutParamsMatch() = ViewGroup.LayoutParams.MATCH_PARENT

    private fun applyInsets() {
        val d = resources.displayMetrics.density
        bottomChrome.setPadding(0, 0, 0, bottomInsetPx)
        widgetsPageView?.topInsetPx = topInsetPx
        widgetsPageView?.bottomInsetPx = bottomInsetPx
        // Adjust status bar icon brightness to match top wallpaper luminance
        WindowCompat.getInsetsController(window, rootLayout).isAppearanceLightStatusBars =
            WallpaperManagerHelper.isTopBright && workspace.currentPage > (if (prefs.showWidgetsPage) 0 else -1)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Feed every touch globally to WaterDropOverlayView WITHOUT consuming or blocking taps/swipes!
        waterOverlay.observeTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home button smoothly returns straight to the Hero Depth Clock page!
        val heroIdx = heroPageIndex()
        workspace.snapToPage(heroIdx, smooth = true)
    }

    override fun onResume() {
        super.onResume()
        WallpaperManagerHelper.ensureLoaded(this)
        if (lastWallVersion != WallpaperManagerHelper.version || lastPrefsVersion > 0) {
            lastWallVersion = WallpaperManagerHelper.version
            lastPrefsVersion = 0
            LiquidGlassIconEngine.clearCache()
            reloadAppsAndPages(keepCurrentPage = true)
            ambientView.refreshMode()
        }
        applyChromeVisibility()
        tiltController.start()
        ambientView.start()
        clockPageView?.start()
        if (prefs.showWidgetsPage && workspace.currentPage == 0) widgetsPageView?.startClock()
        startLiveLoop()
    }

    override fun onPause() {
        super.onPause()
        animRunning = false
        rootLayout.removeCallbacks(liveTick)
        tiltController.stop()
        ambientView.stop()
        clockPageView?.stop()
        widgetsPageView?.stopClock()
    }

    override fun onDestroy() {
        super.onDestroy()
        prefs.removeListener(prefsListener)
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {}
    }

    private fun startLiveLoop() {
        if (!animRunning) {
            animRunning = true
            lastFrameNs = 0L
            rootLayout.post(liveTick)
        }
    }

    private fun heroPageIndex(): Int = if (prefs.showWidgetsPage) 1 else 0

    private fun applyChromeVisibility() {
        searchPill.visibility = if (prefs.showSearchPill) View.VISIBLE else View.GONE
        dockView.visibility = if (prefs.showDock) View.VISIBLE else View.GONE
    }

    private fun reloadAppsAndPages(keepCurrentPage: Boolean) {
        val prevPage = workspace.currentPage
        appRepo.reloadAllApps()
        workspace.removeAllViews()
        gridIconViews.clear()
        foregroundCutoutView = null

        val d = resources.displayMetrics.density

        // 1. Optional Minus-One Widgets page (exact match to l3j5ju.png)
        if (prefs.showWidgetsPage) {
            widgetsPageView = GlassWidgetsPageView(
                this,
                onOpenSettings = { openSettings() },
                onOpenSearch = { GlassSearchOverlay.show(this, appRepo.allApps) { launchApp(it) } }
            ).apply {
                topInsetPx = this@MainActivity.topInsetPx
                bottomInsetPx = this@MainActivity.bottomInsetPx
            }
            workspace.addView(widgetsPageView)
        } else {
            widgetsPageView = null
        }

        // 2. Hero Depth Clock Page (exact match to pfsk58.png!)
        val heroContainer = FrameLayout(this)
        val cv = GlassClockView(this).apply {
            onClockTap = {
                try { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            }
        }
        clockPageView = cv
        heroContainer.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // True Depth Sandwich: if user imported a foreground subject cutout PNG, draw it RIGHT OVER the lower clock edge!
        val fgBmp = WallpaperManagerHelper.foregroundCutout
        if (fgBmp != null) {
            val fgIv = ImageView(this).apply {
                setImageBitmap(fgBmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                val sc = prefs.foregroundDepthScale / 100f
                scaleX = sc
                scaleY = sc
                isClickable = false
                isFocusable = false
            }
            foregroundCutoutView = fgIv
            heroContainer.addView(fgIv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        // Subtle long-press + double-tap gestures on empty wallpaper to customize!
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                openSettings()
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                showHomeMenu()
            }
        })
        heroContainer.setOnTouchListener { _, ev -> gd.onTouchEvent(ev); false }
        workspace.addView(heroContainer)

        // 3. Pages 1..N: ALL installed apps directly on Home Screen (NO app drawer mode!)
        val cols = prefs.gridColumns
        val rows = prefs.gridRows
        val bottomClear = bottomInsetPx + (if (prefs.showDock) 114 else 24) * d + (if (prefs.showSearchPill) 48 else 0) * d + 20 * d

        for ((pageIdx, items) in appRepo.pages.withIndex()) {
            val pageWrap = FrameLayout(this).apply {
                setPadding(
                    (12 * d).toInt(),
                    topInsetPx + (14 * d).toInt(),
                    (12 * d).toInt(),
                    bottomClear.toInt()
                )
                setOnLongClickListener { showHomeMenu(); true }
            }

            val grid = GridLayout(this).apply {
                columnCount = cols
                rowCount = rows
                clipChildren = false
                clipToPadding = false
            }
            val availW = resources.displayMetrics.widthPixels - (24 * d).toInt()
            val availH = resources.displayMetrics.heightPixels - topInsetPx - (14 * d).toInt() - bottomClear.toInt()
            val cellW = (availW / cols).coerceAtLeast(1)
            val cellH = (availH / rows).coerceAtLeast((82 * d).toInt())

            for ((slotIdx, item) in items.withIndex()) {
                val iconView = GlassIconView(this).apply {
                    animPhaseOffset = (slotIdx % cols) * 0.55f + (slotIdx / cols) * 0.75f
                    when (item) {
                        is HomeItem.AppItem -> {
                            val app = appRepo.appsByKey[item.appKey]
                            appEntry = app
                            isClockIcon = app != null && IconPackMapper.resolveIconName(app.packageName, app.label) == "clock"
                            setOnClickListener { if (app != null) launchApp(app) }
                            setOnLongClickListener {
                                if (app != null) showAppActionMenu(app, pageIdx, slotIdx, isDock = false)
                                true
                            }
                        }
                        is HomeItem.FolderItem -> {
                            folderItem = item
                            folderPreviewBitmaps = item.appKeys.take(4).mapNotNull { appRepo.appsByKey[it]?.icon }
                            setOnClickListener {
                                GlassFolderDialog.show(this@MainActivity, item, appRepo, { launchApp(it) }) {
                                    reloadAppsAndPages(keepCurrentPage = true)
                                }
                            }
                            setOnLongClickListener {
                                showFolderMenu(item)
                                true
                            }
                        }
                    }
                }
                val glp = GridLayout.LayoutParams(
                    GridLayout.spec(slotIdx / cols),
                    GridLayout.spec(slotIdx % cols)
                ).apply {
                    width = cellW
                    height = cellH
                }
                grid.addView(iconView, glp)
                val wsPageIdx = pageIdx + (if (prefs.showWidgetsPage) 2 else 1)
                gridIconViews.add(wsPageIdx to iconView)
            }
            pageWrap.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            workspace.addView(pageWrap)
        }

        // Bind floating Dock capsule
        val dockApps = appRepo.dockKeys.mapNotNull { appRepo.appsByKey[it] }
        dockView.bindApps(
            dockApps,
            onLaunch = { app -> launchApp(app) },
            onLongPress = { app, _ -> showAppActionMenu(app, -1, -1, isDock = true) }
        )

        pageIndicator.pageCount = workspace.childCount
        val target = if (keepCurrentPage) prevPage.coerceIn(0, workspace.childCount - 1) else heroPageIndex()
        workspace.snapToPage(target, smooth = false)
        updatePageProgress(target.toFloat())
        applyChromeVisibility()
        applyInsets()
        clockPageView?.start()
    }

    private fun updatePageProgress(pos: Float) {
        pageIndicator.currentPos = pos
        val totalPages = workspace.childCount.coerceAtLeast(1)
        val norm = if (totalPages > 1) pos / (totalPages - 1) else 0.5f
        depthWallpaper.pageParallaxOffset = (0.5f - norm) * 44f * resources.displayMetrics.density

        // Smooth blur + hide bottom dock chrome when sliding onto the Widgets screen (exact match to l3j5ju.png!)
        if (prefs.showWidgetsPage) {
            val blur = (1f - pos).coerceIn(0f, 1f)
            depthWallpaper.blurBlend = blur
            bottomChrome.alpha = (1f - blur * 1.15f).coerceIn(0f, 1f)
            bottomChrome.translationY = blur * 36f * resources.displayMetrics.density
            bottomChrome.visibility = if (blur > 0.96f) View.INVISIBLE else View.VISIBLE
        } else {
            depthWallpaper.blurBlend = 0f
            bottomChrome.alpha = 1f
            bottomChrome.translationY = 0f
            bottomChrome.visibility = View.VISIBLE
        }
        depthWallpaper.invalidate()
        WindowCompat.getInsetsController(window, rootLayout).isAppearanceLightStatusBars =
            WallpaperManagerHelper.isTopBright && (!prefs.showWidgetsPage || pos > 0.4f)
    }

    private fun launchApp(app: AppEntry) {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setClassName(app.packageName, app.activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                packageManager.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) }
            } catch (_: Exception) {
                Toast.makeText(this, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun expandNotificationShade() {
        try {
            val service = getSystemService("statusbar")
            val clazz = Class.forName("android.app.StatusBarManager")
            val method = clazz.getMethod("expandNotificationsPanel")
            method.invoke(service)
        } catch (_: Exception) {}
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun showHomeMenu() {
        val items = arrayOf(
            "⚙  Liquid Glass Settings",
            "🎨  Switch Icon Style (Colorful / Frosted / Bubble)",
            "✨  Switch Page Transition Effect",
            "🖼  Change Wallpaper / Depth Photo",
            "🏠  Set as Default Home Launcher",
            "🔄  Reset Home Icon Layout"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Liquid Glass Launcher")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> openSettings()
                    1 -> showIconStyleQuickPicker()
                    2 -> showTransitionQuickPicker()
                    3 -> startActivity(Intent(this, SettingsActivity::class.java).putExtra("scroll_to", "wallpaper"))
                    4 -> requestDefaultLauncher()
                    5 -> {
                        prefs.resetLayout()
                        reloadAppsAndPages(keepCurrentPage = false)
                        Toast.makeText(this, "Layout reset!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun showIconStyleQuickPicker() {
        val names = arrayOf("Colorful Liquid Glass (Default)", "Crystal Frosted Glass (White)", "Bubble Lens Glass (Round)")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Icon Theme Style")
            .setSingleChoiceItems(names, prefs.iconStyle) { d, which ->
                prefs.iconStyle = which
                LiquidGlassIconEngine.clearCache()
                reloadAppsAndPages(keepCurrentPage = true)
                d.dismiss()
            }
            .show()
    }

    private fun showTransitionQuickPicker() {
        val names = arrayOf("Liquid Depth", "3D Cube Glass", "Crystal Stack", "Carousel Wave", "Accordion Fold", "Smooth Slide")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Page Transition Animation")
            .setSingleChoiceItems(names, prefs.transitionStyle) { d, which ->
                prefs.transitionStyle = which
                d.dismiss()
            }
            .show()
    }

    private fun showFolderMenu(folder: HomeItem.FolderItem) {
        val opts = arrayOf("Rename Folder", "Ungroup Apps")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(folder.title)
            .setItems(opts) { _, which ->
                if (which == 0) {
                    val et = EditText(this).apply { setText(folder.title); setTextColor(Color.WHITE) }
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Rename Folder")
                        .setView(et)
                        .setPositiveButton("Save") { _, _ ->
                            folder.title = et.text.toString().trim().ifEmpty { "Folder" }
                            appRepo.saveLayout()
                            reloadAppsAndPages(keepCurrentPage = true)
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    folder.appKeys.toList().forEach { appRepo.removeAppFromFolder(folder, it) }
                    reloadAppsAndPages(keepCurrentPage = true)
                }
            }
            .show()
    }

    private fun showAppActionMenu(app: AppEntry, pageIdx: Int, slotIdx: Int, isDock: Boolean) {
        val options = mutableListOf(
            "Open ${app.label}",
            if (isDock) "Unpin from Dock" else "Pin to Dock",
            "Change Liquid Glass Icon",
            "Rename Label"
        )
        if (!isDock) {
            options.add("Move Earlier on Page")
            options.add("Move Later on Page")
            options.add("Merge with Next into Folder")
            options.add("Move to Next Page")
        }
        options.add("App Info")
        options.add("Uninstall")

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(app.label)
            .setItems(options.toTypedArray()) { _, which ->
                val choice = options[which]
                when {
                    choice.startsWith("Open") -> launchApp(app)
                    choice == "Pin to Dock" -> { appRepo.pinToDock(app.key); reloadAppsAndPages(true) }
                    choice == "Unpin from Dock" -> { appRepo.unpinFromDock(app.key); reloadAppsAndPages(true) }
                    choice == "Change Liquid Glass Icon" -> showIconOverridePicker(app)
                    choice == "Rename Label" -> showRenameDialog(app)
                    choice == "Move Earlier on Page" && slotIdx > 0 -> { appRepo.swapItems(pageIdx, slotIdx, slotIdx - 1); reloadAppsAndPages(true) }
                    choice == "Move Later on Page" -> {
                        val list = appRepo.pages.getOrNull(pageIdx)
                        if (list != null && slotIdx < list.size - 1) {
                            appRepo.swapItems(pageIdx, slotIdx, slotIdx + 1)
                            reloadAppsAndPages(true)
                        }
                    }
                    choice == "Merge with Next into Folder" -> {
                        val list = appRepo.pages.getOrNull(pageIdx)
                        if (list != null && slotIdx < list.size - 1) {
                            appRepo.mergeIntoFolder(pageIdx, slotIdx, slotIdx + 1, "Folder")
                            reloadAppsAndPages(true)
                        } else if (list != null && slotIdx > 0) {
                            appRepo.mergeIntoFolder(pageIdx, slotIdx, slotIdx - 1, "Folder")
                            reloadAppsAndPages(true)
                        }
                    }
                    choice == "Move to Next Page" -> {
                        appRepo.moveAppToPage(app.key, (pageIdx + 1))
                        reloadAppsAndPages(true)
                    }
                    choice == "App Info" -> {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                        try { startActivity(intent) } catch (_: Exception) {}
                    }
                    choice == "Uninstall" -> {
                        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                        try { startActivity(intent) } catch (_: Exception) {}
                    }
                }
            }
            .show()
    }

    private fun showRenameDialog(app: AppEntry) {
        val et = EditText(this).apply {
            setText(app.label)
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rename ${app.label}")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                prefs.setCustomLabel(app.key, et.text.toString().trim())
                reloadAppsAndPages(true)
            }
            .setNeutralButton("Reset") { _, _ ->
                prefs.setCustomLabel(app.key, null)
                reloadAppsAndPages(true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showIconOverridePicker(app: AppEntry) {
        val names = LiquidGlassIconEngine.getAvailableIconNames(this)
        val d = resources.displayMetrics.density
        val scroll = ScrollView(this)
        val grid = GridLayout(this).apply {
            columnCount = 4
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
        }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Pick Liquid Glass Icon")
            .setView(scroll)
            .setNeutralButton("Auto Default") { _, _ ->
                appRepo.setIconOverride(app.key, null)
                reloadAppsAndPages(true)
            }
            .setNegativeButton("Cancel", null)
            .create()

        for (n in names) {
            val bmp = try {
                assets.open("icons/$n.webp").use { android.graphics.BitmapFactory.decodeStream(it) }
            } catch (_: Exception) { null } ?: continue
            val iv = ImageView(this).apply {
                setImageBitmap(bmp)
                setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
                setOnClickListener {
                    appRepo.setIconOverride(app.key, n)
                    dlg.dismiss()
                    reloadAppsAndPages(true)
                }
            }
            grid.addView(iv, GridLayout.LayoutParams().apply {
                width = (68 * d).toInt()
                height = (68 * d).toInt()
            })
        }
        scroll.addView(grid)
        dlg.show()
    }

    fun requestDefaultLauncher() {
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
            Toast.makeText(this, "Open Settings → Apps → Default apps → Home app → Liquid Glass", Toast.LENGTH_LONG).show()
        }
    }
}
