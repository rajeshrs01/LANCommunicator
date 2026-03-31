package com.lancommunicator.ui

import android.content.Context
import android.graphics.Bitmap
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.lancommunicator.R

/**
 * Dynamically manages a 2-column grid of video tiles.
 * Mirrors the behaviour of VideoGrid in the PC app.
 *
 * Each tile is an ImageView (for video frames) with a TextView label
 * shown until the first frame arrives.
 */
class VideoGridManager(
    private val grid: GridLayout,
    private val context: Context,
) {
    data class Tile(
        val imageView: ImageView,
        val label:     TextView,
        val container: FrameLayout,
    )

    private val tiles  = LinkedHashMap<String, Tile>()

    // ── public API ────────────────────────────────────────────

    fun ensureTile(key: String, title: String) {
        if (tiles.containsKey(key)) return

        val container = FrameLayout(context).apply {
            setBackgroundColor(0xFF0A0E14.toInt())
        }

        val iv = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }

        val lbl = TextView(context).apply {
            text = title
            setTextColor(0xFF8B949E.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ).also { it.gravity = Gravity.CENTER }
        }

        container.addView(iv)
        container.addView(lbl)

        val idx = tiles.size
        val spec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        val lp   = GridLayout.LayoutParams(spec, spec).apply {
            width  = 0
            height = 0
            setMargins(2, 2, 2, 2)
        }
        // Set row/col explicitly
        lp.rowSpec    = GridLayout.spec(idx / 2, 1f)
        lp.columnSpec = GridLayout.spec(idx % 2, 1f)

        grid.addView(container, lp)
        tiles[key] = Tile(iv, lbl, container)

        // Make grid rows expand
        grid.rowCount    = (tiles.size + 1) / 2
        grid.columnCount = 2
    }

    fun updateFrame(key: String, bmp: Bitmap) {
        val tile = tiles[key] ?: return
        tile.imageView.setImageBitmap(bmp)
        tile.label.visibility = android.view.View.GONE
    }

    fun removeTile(key: String) {
        val tile = tiles.remove(key) ?: return
        grid.removeView(tile.container)
        // Re-layout remaining tiles
        val keys = tiles.keys.toList()
        tiles.values.forEachIndexed { idx, t ->
            val lp = t.container.layoutParams as GridLayout.LayoutParams
            lp.rowSpec    = GridLayout.spec(idx / 2, 1f)
            lp.columnSpec = GridLayout.spec(idx % 2, 1f)
            t.container.layoutParams = lp
        }
        grid.rowCount = maxOf(1, (tiles.size + 1) / 2)
    }
}
