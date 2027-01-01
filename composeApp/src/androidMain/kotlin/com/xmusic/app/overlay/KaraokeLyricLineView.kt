package com.xmusic.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View

/**
 * 桌面悬浮歌词单行渲染视图：
 * - 双层绘制（外描边 + 实色填充），确保在浅色/深色任意壁纸上均清晰锐利；
 * - 原生支持卡拉 OK 逐字染色（代理对安全、差值测宽消除 kerning 偏差）；
 * - `onDraw` 零对象分配，支持 60fps `Choreographer` 丝滑驱动。
 */
internal class KaraokeLyricLineView(context: Context) : View(context) {

    private var rawText: String = ""
    private var displayText: String = ""
    private var isHighlightLine: Boolean = true
    private var isWordByWord: Boolean = false
    private var sungCharCount: Float = 0f
    private var colorAnimator: android.animation.ValueAnimator? = null
    private var highlightColor: Int = DEFAULT_HIGHLIGHT_COLOR
    private var baseColor: Int = Color.WHITE
    private var textSizeSp: Float = 18f

    private val density = resources.displayMetrics.density

    private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = STROKE_COLOR
        typeface = Typeface.DEFAULT_BOLD
    }

    private val baseFillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
    }

    private val highlightFillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = DEFAULT_HIGHLIGHT_COLOR
        typeface = Typeface.DEFAULT_BOLD
    }

    private var cachedTextWidth: Float = 0f

    init {
        applyTypography()
    }

    fun configureStyle(
        textSizeSp: Float,
        highlightColor: Int,
        isHighlightLine: Boolean
    ) {
        val sizeChanged = this.textSizeSp != textSizeSp || this.isHighlightLine != isHighlightLine
        val colorChanged = this.highlightColor != highlightColor
        this.textSizeSp = textSizeSp
        this.highlightColor = highlightColor
        this.isHighlightLine = isHighlightLine
        if (sizeChanged) {
            applyTypography()
            recomputeDisplayText(width - paddingLeft - paddingRight)
            requestLayout()
            invalidate()
        }
        if (colorChanged) {
            colorAnimator?.cancel()
            if (isHighlightLine && isShown && isLaidOut && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                // 切歌或手动选色都从当前帧续接，只改画笔色，不重新测量歌词。
                colorAnimator = android.animation.ValueAnimator.ofArgb(highlightFillPaint.color, highlightColor).apply {
                    duration = 260L
                    addUpdateListener {
                        highlightFillPaint.color = it.animatedValue as Int
                        invalidate()
                    }
                    start()
                }
            } else {
                highlightFillPaint.color = highlightColor
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        colorAnimator?.cancel()
        colorAnimator = null
        highlightFillPaint.color = highlightColor
        super.onDetachedFromWindow()
    }

    fun setLineContent(
        text: String,
        isWordByWord: Boolean = false,
        sungCharCount: Float = text.length.toFloat()
    ) {
        val textChanged = rawText != text
        val modeChanged = this.isWordByWord != isWordByWord
        val progressChanged = kotlin.math.abs(this.sungCharCount - sungCharCount) > 0.005f
        if (!textChanged && !modeChanged && !progressChanged) return

        rawText = text
        this.isWordByWord = isWordByWord
        this.sungCharCount = sungCharCount
        if (textChanged || modeChanged) {
            recomputeDisplayText(width - paddingLeft - paddingRight)
            requestLayout()
        }
        invalidate()
    }

    private fun applyTypography() {
        val effectiveSp = if (isHighlightLine) textSizeSp else (textSizeSp * 0.88f).coerceAtLeast(12f)
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, effectiveSp, resources.displayMetrics)
        val strokeWidth = (px * 0.11f).coerceIn(1.6f * density, 3.6f * density)
        val tf = if (isHighlightLine) Typeface.DEFAULT_BOLD else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

        strokePaint.textSize = px
        strokePaint.strokeWidth = strokeWidth
        strokePaint.typeface = tf

        baseFillPaint.textSize = px
        baseFillPaint.color = baseColor
        baseFillPaint.typeface = tf

        highlightFillPaint.textSize = px
        highlightFillPaint.typeface = tf
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeDisplayText(w - paddingLeft - paddingRight)
    }

    private fun recomputeDisplayText(availableWidth: Int) {
        if (rawText.isEmpty()) {
            displayText = ""
            cachedTextWidth = 0f
            return
        }
        if (availableWidth <= 0) {
            displayText = rawText
            cachedTextWidth = baseFillPaint.measureText(displayText)
            return
        }
        val measured = baseFillPaint.measureText(rawText)
        if (measured <= availableWidth || isWordByWord) {
            displayText = rawText
            cachedTextWidth = measured
        } else {
            displayText = TextUtils.ellipsize(
                rawText,
                baseFillPaint,
                availableWidth.toFloat(),
                TextUtils.TruncateAt.END
            ).toString()
            cachedTextWidth = baseFillPaint.measureText(displayText)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fm = baseFillPaint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent + strokePaint.strokeWidth * 2f + 4f * density).toInt()
        val desiredHeight = lineHeight + paddingTop + paddingBottom
        val width = resolveSize(suggestedMinimumWidth, widthMeasureSpec)
        val height = resolveSize(desiredHeight, heightMeasureSpec)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (displayText.isEmpty()) return

        val contentLeft = paddingLeft.toFloat()
        val contentRight = (width - paddingRight).coerceAtLeast(paddingLeft + 1).toFloat()
        val availableWidth = (contentRight - contentLeft).coerceAtLeast(1f)
        val fm = baseFillPaint.fontMetrics
        val baselineY = height / 2f - (fm.ascent + fm.descent) / 2f

        val highlightWidthPx = if (isHighlightLine && isWordByWord) {
            measureSungWidthPx(displayText, sungCharCount)
        } else {
            cachedTextWidth
        }

        // 逐字长句若超出屏幕宽度，平滑横向跟随当前演唱字，并在可见内容区内裁剪防溢出左右 padding
        val needsClipBounds = cachedTextWidth > availableWidth
        val startX = if (!needsClipBounds) {
            contentLeft + (availableWidth - cachedTextWidth) / 2f
        } else if (isHighlightLine && isWordByWord) {
            val maxShift = cachedTextWidth - availableWidth
            val targetShift = (highlightWidthPx - availableWidth * 0.45f).coerceIn(0f, maxShift)
            contentLeft - targetShift
        } else {
            contentLeft
        }

        val outerSave = if (needsClipBounds) {
            canvas.save().also {
                canvas.clipRect(contentLeft, 0f, contentRight, height.toFloat())
            }
        } else {
            -1
        }

        // 第 1 层：深色外描边
        canvas.drawText(displayText, startX, baselineY, strokePaint)

        // 第 2 层：填充色（普通高亮行直接整行高亮；逐字模式先白底再裁剪高亮）
        if (!isHighlightLine) {
            canvas.drawText(displayText, startX, baselineY, baseFillPaint)
        } else if (!isWordByWord) {
            canvas.drawText(displayText, startX, baselineY, highlightFillPaint)
        } else {
            canvas.drawText(displayText, startX, baselineY, baseFillPaint)
            if (highlightWidthPx > 0.5f) {
                val save = canvas.save()
                canvas.clipRect(startX, 0f, startX + highlightWidthPx, height.toFloat())
                canvas.drawText(displayText, startX, baselineY, highlightFillPaint)
                canvas.restoreToCount(save)
            }
        }

        if (outerSave >= 0) {
            canvas.restoreToCount(outerSave)
        }
    }

    /**
     * 安全测量已唱字符像素宽度：
     * - 完整识别 UTF-16 代理对（Emoji / 生僻字），不劈开高低代理项；
     * - 通过前缀差值 `measureText(0, nextEnd) - measureText(0, unitStart)` 消除 kerning/连字误差。
     */
    private fun measureSungWidthPx(text: String, sungChars: Float): Float {
        if (text.isEmpty() || sungChars <= 0f) return 0f
        if (sungChars >= text.length) return cachedTextWidth
        var unitStart = sungChars.toInt().coerceIn(0, text.length - 1)
        if (unitStart > 0 && Character.isLowSurrogate(text[unitStart]) && Character.isHighSurrogate(text[unitStart - 1])) {
            unitStart -= 1
        }
        val unitLen = if (
            Character.isHighSurrogate(text[unitStart]) &&
            unitStart + 1 < text.length &&
            Character.isLowSurrogate(text[unitStart + 1])
        ) 2 else 1
        val nextEnd = (unitStart + unitLen).coerceAtMost(text.length)
        val frac = ((sungChars - unitStart) / unitLen.toFloat()).coerceIn(0f, 1f)
        val baseWidth = if (unitStart > 0) highlightFillPaint.measureText(text, 0, unitStart) else 0f
        if (frac <= 0f) return baseWidth
        val nextWidth = highlightFillPaint.measureText(text, 0, nextEnd)
        return baseWidth + (nextWidth - baseWidth) * frac
    }

    private companion object {
        const val DEFAULT_HIGHLIGHT_COLOR: Int = 0xFFF5B73B.toInt()
        const val STROKE_COLOR: Int = 0xB8000000.toInt()
    }
}
