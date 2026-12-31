package com.example.epriscription

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

class Stroke(val path: Path, val paint: Paint)
class Page { val strokes = mutableListOf<Stroke>(); val redo = mutableListOf<Stroke>() }

/** Drawing page of size w x h. Writing is limited to top..bottom. */
class Pad(c: Context, val w: Float, val h: Float, val top: Float, val bottom: Float,
          val auto: Boolean, val header: List<String> = emptyList()) : View(c) {
    val pages = mutableListOf(Page())
    var index = 0
    var color = Color.BLACK
    var size = 2f
    var eraser = false
    var onPage: () -> Unit = {}
    private var current: Stroke? = null
    private var lowest = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var stylus = false
    private val scale get() = minOf(width / w, height / h)

    private val nextPage = Runnable {
        if (index == pages.lastIndex) pages.add(Page())
        go(index + 1)
    }

    fun go(i: Int) {
        removeCallbacks(nextPage)
        index = i.coerceIn(0, pages.lastIndex)
        lowest = 0f
        invalidate(); onPage()
    }
    fun undo() { removeCallbacks(nextPage); val p = pages[index]; if (p.strokes.isNotEmpty()) p.redo.add(p.strokes.removeAt(p.strokes.lastIndex)); lowest = 0f; invalidate() }
    fun redo() { val p = pages[index]; if (p.redo.isNotEmpty()) p.strokes.add(p.redo.removeAt(p.redo.lastIndex)); invalidate() }
    fun isBlank() = pages.all { p -> p.strokes.none { it.paint.color != Color.WHITE } }

    fun render(c: Canvas, i: Int) {
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f }
        header.forEachIndexed { n, s -> c.drawText(s, 24f, 28f + n * 20f, t) }
        if (header.isNotEmpty()) {
            c.drawText("Page ${i + 1}", w - 80f, 28f, t)
            c.drawLine(20f, top - 5f, w - 20f, top - 5f, t)
        }
        c.save()
        c.clipRect(0f, top, w, bottom)
        pages[i].strokes.forEach { c.drawPath(it.path, it.paint) }
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.LTGRAY)
        c.scale(scale, scale)
        c.drawRect(0f, 0f, w, h, Paint().apply { color = Color.WHITE })
        render(c, index)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val isStylus = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        if (isStylus) stylus = true
        if (stylus && !isStylus) return true // palm rejection once a stylus is used
        val x = e.x / scale
        val y = (e.y / scale).coerceIn(top, bottom)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                removeCallbacks(nextPage)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).also {
                    it.style = Paint.Style.STROKE
                    it.strokeCap = Paint.Cap.ROUND
                    it.strokeJoin = Paint.Join.ROUND
                    it.color = if (eraser) Color.WHITE else color
                    it.strokeWidth = if (eraser) size * 8 else size
                }
                val s = Stroke(Path().apply { moveTo(x, y); lineTo(x + 0.1f, y) }, paint)
                current = s
                pages[index].strokes.add(s)
                pages[index].redo.clear()
                lastX = x; lastY = y
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                current?.path?.quadTo(lastX, lastY, (x + lastX) / 2, (y + lastY) / 2)
                lastX = x; lastY = y
                if (!eraser) lowest = maxOf(lowest, y)
                // Near the bottom: wait 1.2 s after the pen lifts, then turn the page
                if (e.actionMasked == MotionEvent.ACTION_UP && auto && lowest > bottom - 60) postDelayed(nextPage, 1200)
            }
        }
        invalidate()
        return true
    }
}
