package com.liquidglass.launcher

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Instant frosted-glass App Search overlay + Web/Play Store fallback
 * (remember: NO app drawer mode — this opens strictly from the Search pill!).
 */
object GlassSearchOverlay {

    fun show(
        context: Context,
        apps: List<AppEntry>,
        onLaunch: (AppEntry) -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.argb(185, 8, 12, 24)))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (54 * d).toInt(), (18 * d).toInt(), (24 * d).toInt())
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(105, 255, 255, 255))
                cornerRadius = 26 * d
                setStroke((1.5f * d).toInt(), Color.argb(180, 255, 255, 255))
            }
            setPadding((18 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
        }

        val input = EditText(context).apply {
            hint = "Search apps or web..."
            setHintTextColor(Color.argb(195, 240, 248, 255))
            setTextColor(Color.WHITE)
            textSize = 16f
            background = null
            isSingleLine = true
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        }
        bar.addView(input, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f))
        bar.addView(closeBtn)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val grid = GridLayout(context).apply {
            columnCount = 4
            setPadding(0, (20 * d).toInt(), 0, (20 * d).toInt())
        }
        val webBtn = TextView(context).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.argb(85, 56, 189, 248))
                cornerRadius = 22 * d
                setStroke((1 * d).toInt(), Color.argb(175, 255, 255, 255))
            }
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
        }

        val resultsWrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        resultsWrap.addView(grid)
        resultsWrap.addView(webBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.addView(resultsWrap)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        fun renderMatches(q: String) {
            grid.removeAllViews()
            val trimmed = q.trim().lowercase()
            val matches = if (trimmed.isEmpty()) apps.take(20) else apps.filter {
                it.label.lowercase().contains(trimmed) || it.packageName.lowercase().contains(trimmed)
            }.take(32)
            val screenW = context.resources.displayMetrics.widthPixels
            val cellW = (screenW - (36 * d).toInt()) / 4
            for (app in matches) {
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding((4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt())
                    setOnClickListener {
                        dialog.dismiss()
                        onLaunch(app)
                    }
                }
                val iv = ImageView(context).apply {
                    setImageBitmap(app.icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val tv = TextView(context).apply {
                    text = app.label
                    textSize = 11.5f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, (6 * d).toInt(), 0, 0)
                }
                cell.addView(iv, LinearLayout.LayoutParams((56 * d).toInt(), (56 * d).toInt()))
                cell.addView(tv)
                grid.addView(cell, GridLayout.LayoutParams().apply { width = cellW })
            }
            if (trimmed.isNotEmpty()) {
                webBtn.visibility = View.VISIBLE
                webBtn.text = "Search Web for \"$q\""
                webBtn.setOnClickListener {
                    dialog.dismiss()
                    try {
                        val uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
            } else {
                webBtn.visibility = View.GONE
            }
        }

        renderMatches("")
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { renderMatches(s?.toString() ?: "") }
            override fun afterTextChanged(s: Editable?) {}
        })

        root.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(root)
        dialog.show()
    }
}

/**
 * Frosted Liquid Glass Folder bloom dialog.
 */
object GlassFolderDialog {

    fun show(
        context: Context,
        folder: HomeItem.FolderItem,
        repo: AppRepository,
        onLaunch: (AppEntry) -> Unit,
        onChanged: () -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        val dialog = Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.argb(145, 6, 10, 22)))

        val overlay = FrameLayout(context).apply {
            setOnClickListener { dialog.dismiss() }
        }
        val card = GlassCardFrame(context, cornerRadiusDp = 30f).apply {
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
            isClickable = true
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val titleEdit = EditText(context).apply {
            setText(folder.title)
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = null
            isSingleLine = true
            setOnEditorActionListener { _, _, _ ->
                folder.title = text.toString().trim().ifEmpty { "Folder" }
                repo.saveLayout()
                onChanged()
                true
            }
        }
        col.addView(titleEdit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val grid = GridLayout(context).apply {
            columnCount = 3
            setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
        }
        for (k in folder.appKeys.toList()) {
            val app = repo.appsByKey[k] ?: continue
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                setOnClickListener {
                    dialog.dismiss()
                    onLaunch(app)
                }
                setOnLongClickListener {
                    repo.removeAppFromFolder(folder, app.key)
                    dialog.dismiss()
                    onChanged()
                    true
                }
            }
            val iv = ImageView(context).apply { setImageBitmap(app.icon) }
            val tv = TextView(context).apply {
                text = app.label
                textSize = 11.5f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, (6 * d).toInt(), 0, 0)
            }
            cell.addView(iv, LinearLayout.LayoutParams((58 * d).toInt(), (58 * d).toInt()))
            cell.addView(tv)
            grid.addView(cell, GridLayout.LayoutParams().apply { width = (92 * d).toInt() })
        }
        col.addView(grid)
        card.addView(col)

        val clp = FrameLayout.LayoutParams((320 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        overlay.addView(card, clp)
        dialog.setOnDismissListener {
            val nt = titleEdit.text.toString().trim()
            if (nt.isNotEmpty() && nt != folder.title) {
                folder.title = nt
                repo.saveLayout()
                onChanged()
            }
        }
        dialog.setContentView(overlay)
        dialog.show()
    }
}
