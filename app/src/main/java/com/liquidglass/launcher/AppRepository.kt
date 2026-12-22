package com.liquidglass.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Represents an installed launchable app on the device.
 */
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    var icon: Bitmap? = null
) {
    val key: String get() = "$packageName/$activityName"
}

/**
 * Represents a slot on the Home Screen grid (NO app drawer mode!).
 * Can be a single app OR a liquid-glass folder holding multiple apps.
 */
sealed class HomeItem {
    data class AppItem(val appKey: String) : HomeItem()
    data class FolderItem(
        val id: String,
        var title: String,
        val appKeys: MutableList<String>
    ) : HomeItem()
}

/**
 * Discovers ALL launchable apps via PackageManager (QUERY_ALL_PACKAGES)
 * and persists a pure home-screen-only layout (pages + dock + folders).
 */
class AppRepository(private val context: Context) {

    val allApps = mutableListOf<AppEntry>()
    val appsByKey = linkedMapOf<String, AppEntry>()
    val dockKeys = mutableListOf<String>()
    val pages = mutableListOf<MutableList<HomeItem>>()

    private val prefs get() = LiquidGlassApp.instance.prefs

    fun reloadAllApps() {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val customLabels = prefs.getCustomLabels()
        val overrides = getIconOverrides()

        val found = mutableListOf<AppEntry>()
        val seen = mutableSetOf<String>()
        for (ri in resolves) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            val cls = ai.name ?: continue
            val key = "$pkg/$cls"
            if (!seen.add(key)) continue
            val baseLabel = try { ri.loadLabel(pm).toString() } catch (_: Exception) { pkg }
            val label = customLabels[key] ?: baseLabel
            val overrideIcon = overrides[key]
            val iconBmp = LiquidGlassIconEngine.getGlassIcon(context, pm, pkg, cls, baseLabel, overrideIcon)
            found.add(AppEntry(pkg, cls, label, iconBmp))
        }

        // Put popular apps first on page 1 for an immediately stunning default layout!
        val priorityOrder = listOf(
            "photos", "maps", "camera", "chrome",
            "instagram", "calendar", "zarchiver", "calculator",
            "playstore", "mxplayer", "upi_pay", "music",
            "youtube", "gemini", "telegram", "clock",
            "drive", "gmail", "files", "settings",
            "gallery", "notes", "weather", "spotify"
        )
        found.sortWith(compareBy<AppEntry> { entry ->
            val mapped = IconPackMapper.resolveIconName(entry.packageName, entry.label)
            val idx = if (mapped != null) priorityOrder.indexOf(mapped) else -1
            if (idx >= 0) idx else 1000
        }.thenBy { it.label.lowercase() })

        allApps.clear()
        allApps.addAll(found)
        appsByKey.clear()
        found.forEach { appsByKey[it.key] = it }

        syncLayout()
    }

    fun getIconOverrides(): MutableMap<String, String> {
        val raw = prefs.appIconOverridesJson ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        return try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.getString(k) }
            map
        } catch (_: Exception) { map }
    }

    fun setIconOverride(appKey: String, assetName: String?) {
        val map = getIconOverrides()
        if (assetName.isNullOrBlank()) map.remove(appKey) else map[appKey] = assetName
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.appIconOverridesJson = obj.toString()
        LiquidGlassIconEngine.clearCache()
    }

    private fun itemsPerPage(): Int = prefs.gridColumns * prefs.gridRows

    private fun syncLayout() {
        val raw = prefs.layoutJson
        if (raw.isNullOrBlank()) {
            buildDefaultLayout()
            return
        }
        try {
            val root = JSONObject(raw)
            dockKeys.clear()
            val dArr = root.optJSONArray("dock") ?: JSONArray()
            for (i in 0 until dArr.length()) {
                val k = dArr.getString(i)
                if (appsByKey.containsKey(k)) dockKeys.add(k)
            }

            pages.clear()
            val placed = mutableSetOf<String>()
            placed.addAll(dockKeys)

            val pArr = root.optJSONArray("pages") ?: JSONArray()
            for (pi in 0 until pArr.length()) {
                val pageList = mutableListOf<HomeItem>()
                val items = pArr.getJSONArray(pi)
                for (ii in 0 until items.length()) {
                    val obj = items.getJSONObject(ii)
                    when (obj.getString("t")) {
                        "a" -> {
                            val k = obj.getString("k")
                            if (appsByKey.containsKey(k) && placed.add(k)) {
                                pageList.add(HomeItem.AppItem(k))
                            }
                        }
                        "f" -> {
                            val fArr = obj.getJSONArray("apps")
                            val list = mutableListOf<String>()
                            for (fi in 0 until fArr.length()) {
                                val fk = fArr.getString(fi)
                                if (appsByKey.containsKey(fk) && placed.add(fk)) list.add(fk)
                            }
                            if (list.isNotEmpty()) {
                                pageList.add(
                                    HomeItem.FolderItem(
                                        id = obj.getString("id"),
                                        title = obj.getString("title"),
                                        appKeys = list
                                    )
                                )
                            }
                        }
                    }
                }
                if (pageList.isNotEmpty()) pages.add(pageList)
            }

            // Ensure dock has apps if empty
            if (dockKeys.isEmpty()) pickDefaultDock()

            // Append any newly installed apps directly onto home screen pages (NO app drawer!)
            val perPage = itemsPerPage()
            for (app in allApps) {
                if (placed.add(app.key)) {
                    if (pages.isEmpty() || pages.last().size >= perPage) {
                        pages.add(mutableListOf())
                    }
                    pages.last().add(HomeItem.AppItem(app.key))
                }
            }
            // Reflow empty holes if user changed grid size smaller
            reflowIfNeeded()
            saveLayout()
        } catch (_: Exception) {
            buildDefaultLayout()
        }
    }

    private fun pickDefaultDock() {
        val wanted = listOf("phone", "whatsapp", "contacts", "messages", "camera")
        val target = prefs.dockSize
        for (iconType in wanted) {
            if (dockKeys.size >= target) break
            val match = allApps.firstOrNull { app ->
                !dockKeys.contains(app.key) &&
                    IconPackMapper.resolveIconName(app.packageName, app.label) == iconType
            }
            if (match != null) dockKeys.add(match.key)
        }
        for (app in allApps) {
            if (dockKeys.size >= target) break
            if (!dockKeys.contains(app.key)) dockKeys.add(app.key)
        }
    }

    private fun buildDefaultLayout() {
        dockKeys.clear()
        pages.clear()
        pickDefaultDock()
        val dockSet = dockKeys.toSet()
        val remaining = allApps.filter { !dockSet.contains(it.key) }
        val perPage = itemsPerPage()
        var current = mutableListOf<HomeItem>()
        for (app in remaining) {
            if (current.size >= perPage) {
                pages.add(current)
                current = mutableListOf()
            }
            current.add(HomeItem.AppItem(app.key))
        }
        if (current.isNotEmpty() || pages.isEmpty()) {
            pages.add(current)
        }
        saveLayout()
    }

    fun reflowIfNeeded() {
        val perPage = itemsPerPage()
        val flat = mutableListOf<HomeItem>()
        pages.forEach { flat.addAll(it) }
        pages.clear()
        var cur = mutableListOf<HomeItem>()
        for (item in flat) {
            if (cur.size >= perPage) {
                pages.add(cur)
                cur = mutableListOf()
            }
            cur.add(item)
        }
        if (cur.isNotEmpty() || pages.isEmpty()) pages.add(cur)
    }

    fun pinToDock(appKey: String): Boolean {
        if (dockKeys.contains(appKey)) return true
        val maxDock = prefs.dockSize
        if (dockKeys.size >= maxDock) {
            // Move last dock app back to first page
            val bumped = dockKeys.removeAt(dockKeys.size - 1)
            if (pages.isEmpty()) pages.add(mutableListOf())
            pages[0].add(0, HomeItem.AppItem(bumped))
        }
        removeFromPages(appKey)
        dockKeys.add(appKey)
        reflowIfNeeded()
        saveLayout()
        return true
    }

    fun unpinFromDock(appKey: String) {
        if (dockKeys.remove(appKey)) {
            if (pages.isEmpty()) pages.add(mutableListOf())
            pages[0].add(0, HomeItem.AppItem(appKey))
            reflowIfNeeded()
            saveLayout()
        }
    }

    private fun removeFromPages(appKey: String) {
        for (page in pages) {
            val it = page.iterator()
            while (it.hasNext()) {
                val item = it.next()
                if (item is HomeItem.AppItem && item.appKey == appKey) {
                    it.remove()
                } else if (item is HomeItem.FolderItem) {
                    item.appKeys.remove(appKey)
                    if (item.appKeys.isEmpty()) it.remove()
                }
            }
        }
    }

    fun swapItems(pageIdx: Int, fromPos: Int, toPos: Int) {
        if (pageIdx !in pages.indices) return
        val list = pages[pageIdx]
        if (fromPos !in list.indices || toPos !in list.indices || fromPos == toPos) return
        val item = list.removeAt(fromPos)
        list.add(toPos, item)
        saveLayout()
    }

    fun moveAppToPage(appKey: String, targetPageIdx: Int) {
        removeFromPages(appKey)
        dockKeys.remove(appKey)
        while (pages.size <= targetPageIdx) pages.add(mutableListOf())
        pages[targetPageIdx].add(HomeItem.AppItem(appKey))
        reflowIfNeeded()
        saveLayout()
    }

    fun mergeIntoFolder(pageIdx: Int, sourcePos: Int, targetPos: Int, title: String = "Folder") {
        if (pageIdx !in pages.indices) return
        val list = pages[pageIdx]
        if (sourcePos !in list.indices || targetPos !in list.indices || sourcePos == targetPos) return
        val src = list[sourcePos]
        val dst = list[targetPos]
        if (src is HomeItem.AppItem && dst is HomeItem.AppItem) {
            val folder = HomeItem.FolderItem(
                id = "f_${System.currentTimeMillis()}",
                title = title,
                appKeys = mutableListOf(dst.appKey, src.appKey)
            )
            list[targetPos] = folder
            list.removeAt(sourcePos)
            saveLayout()
        } else if (src is HomeItem.AppItem && dst is HomeItem.FolderItem) {
            dst.appKeys.add(src.appKey)
            list.removeAt(sourcePos)
            saveLayout()
        }
    }

    fun removeAppFromFolder(folder: HomeItem.FolderItem, appKey: String) {
        folder.appKeys.remove(appKey)
        if (pages.isEmpty()) pages.add(mutableListOf())
        pages.last().add(HomeItem.AppItem(appKey))
        if (folder.appKeys.isEmpty()) {
            pages.forEach { it.remove(folder) }
        }
        reflowIfNeeded()
        saveLayout()
    }

    fun saveLayout() {
        val root = JSONObject()
        val dArr = JSONArray()
        dockKeys.forEach { dArr.put(it) }
        root.put("dock", dArr)
        val pArr = JSONArray()
        for (page in pages) {
            val items = JSONArray()
            for (item in page) {
                val obj = JSONObject()
                when (item) {
                    is HomeItem.AppItem -> {
                        obj.put("t", "a")
                        obj.put("k", item.appKey)
                    }
                    is HomeItem.FolderItem -> {
                        obj.put("t", "f")
                        obj.put("id", item.id)
                        obj.put("title", item.title)
                        val fa = JSONArray()
                        item.appKeys.forEach { fa.put(it) }
                        obj.put("apps", fa)
                    }
                }
                items.put(obj)
            }
            pArr.put(items)
        }
        root.put("pages", pArr)
        prefs.layoutJson = root.toString()
    }
}
