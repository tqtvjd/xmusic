package com.xmusic.app.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.xmusic.core.model.DesktopLyricPreferences
import kotlin.math.abs

/**
 * 桌面悬浮歌词交互回调契约。
 */
internal interface DesktopLyricCallbacks {
    fun onOpenPlayer()
    fun onCloseDesktopLyric()
    fun onLockDesktopLyric()
    fun onPrevious()
    fun onTogglePlayPause()
    fun onNext()
    fun onFollowCover()
    fun onSelectColor(colorArgb: Long)
    fun onStepFontSize(deltaSp: Int)
    fun onDragStarted()
    fun onDragBy(deltaYPx: Int)
    fun onDragFinished()
    fun onLayoutOrConfigChanged()
}

/**
 * 原生桌面悬浮歌词容器视图（严格对齐 H5 原型与网易云四态体验）：
 * - 顶部锚定 + 顶栏固定占位仅做 `alpha` 动画，展开/收起任意控制栏时歌词位置纹丝不动；
 * - 一级播控栏与二级样式栏采用 `ValueAnimator` 高度 + 透明度平滑向下展开；
 * - 未锁定态支持单指上下拖动定位，4 秒无操作自动淡出回静默透明态。
 */
internal class DesktopLyricOverlayView(
    context: Context,
    private val callbacks: DesktopLyricCallbacks
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val mainHandler = Handler(Looper.getMainLooper())
    private val interpolator = DecelerateInterpolator(1.6f)

    private var isLocked: Boolean = false
    private var isPanelOpen: Boolean = false
    private var isStyleOpen: Boolean = false
    private var isPlaying: Boolean = false
    private var currentColorArgb: Long = DesktopLyricPreferences.DEFAULT_HIGHLIGHT_COLOR_ARGB
    private var currentFontSizeSp: Int = DesktopLyricPreferences.DEFAULT_FONT_SIZE_SP

    private var bgAnimator: ValueAnimator? = null
    private var controlsAnimator: ValueAnimator? = null
    private var styleAnimator: ValueAnimator? = null
    private var currentBgAlpha: Int = 0

    private val autoHideRunnable = Runnable {
        if (isPanelOpen) setPanelOpen(open = false, animate = true)
    }

    private val topBar: FrameLayout
    private val linesContainer: LinearLayout
    private var lastLineIndex: Int? = null
    private var switchAnimation = true
    private val primaryLineView: KaraokeLyricLineView
    private val secondaryLineView: KaraokeLyricLineView
    private val controlsDrawer: FrameLayout
    private val controlsRow: LinearLayout
    private val playPauseIcon: OverlayVectorIconView
    private val styleGearIcon: OverlayVectorIconView
    private val styleDrawer: FrameLayout
    private val styleRow: LinearLayout
    private val autoDot = TextView(context).apply {
        text = "✦"
        gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
        textSize = 14f
    }
    private var lastAccent: Long? = null
    private var lastFollow: Boolean? = null
    private val colorDotViews = mutableListOf<Pair<Long, ColorDotView>>()
    private val sizeIncBtn: TextView
    private val sizeDecBtn: TextView

    // 拖拽手势状态
    private var dragTracking = false
    private var isDragging = false
    private var downRawY = 0f
    private var lastRawY = 0f

    init {
        orientation = VERTICAL
        setPadding(dp(12), dp(4), dp(12), dp(8))
        setBackgroundColor(Color.TRANSPARENT)

        // 1. 顶部角标行（固定 44dp 占位提供充足触控热区，静默态 alpha = 0，确保展开时歌词零跳动）
        topBar = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(44))
            alpha = 0f
        }
        val appBtn = createCornerIconButton(OverlayIconType.APP_LOGO, "返回 XMusic 播放页") {
            resetAutoHideTimer()
            callbacks.onOpenPlayer()
        }
        topBar.addView(appBtn, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL))

        val closeBtn = createCornerIconButton(OverlayIconType.CLOSE, "关闭桌面歌词") {
            callbacks.onCloseDesktopLyric()
        }
        topBar.addView(closeBtn, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END or Gravity.CENTER_VERTICAL))
        addView(topBar)

        // 2. 双行歌词区（居中描边 + 卡拉 OK 裁剪就绪）
        linesContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), 0, dp(8), dp(4))
        }
        primaryLineView = KaraokeLyricLineView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        secondaryLineView = KaraokeLyricLineView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            }
        }
        linesContainer.addView(primaryLineView)
        linesContainer.addView(secondaryLineView)
        addView(linesContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 3. 一级播控抽屉（初始高度 0，仅向下展开）
        controlsDrawer = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0)
            alpha = 0f
            visibility = GONE
        }
        controlsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(4))
        }
        controlsRow.addView(createControlSlot(OverlayIconType.LOCK, "锁定桌面歌词", ringed = false) {
            callbacks.onLockDesktopLyric()
        })
        controlsRow.addView(createControlSlot(OverlayIconType.PREVIOUS, "上一首", ringed = false) {
            resetAutoHideTimer()
            callbacks.onPrevious()
        })
        // 初始 isPlaying = false，图标与状态严格一致为 PLAY
        val playSlot = createControlSlot(OverlayIconType.PLAY, "播放或暂停", ringed = true) {
            resetAutoHideTimer()
            callbacks.onTogglePlayPause()
        }
        playPauseIcon = playSlot.getChildAt(0) as OverlayVectorIconView
        controlsRow.addView(playSlot)
        controlsRow.addView(createControlSlot(OverlayIconType.NEXT, "下一首", ringed = false) {
            resetAutoHideTimer()
            callbacks.onNext()
        })
        val gearSlot = createControlSlot(OverlayIconType.SETTINGS, "样式设置", ringed = false) {
            resetAutoHideTimer()
            setStyleOpen(!isStyleOpen, animate = true)
        }
        styleGearIcon = gearSlot.getChildAt(0) as OverlayVectorIconView
        controlsRow.addView(gearSlot)
        controlsDrawer.addView(
            controlsRow,
            FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(controlsDrawer)

        // 4. 二级快捷样式抽屉（5 色圆点 + T+ / T−，仅向下展开）
        styleDrawer = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0)
            alpha = 0f
            visibility = GONE
        }
        val styleWrapper = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        val divider = View(context).apply {
            setBackgroundColor(0x22FFFFFF)
        }
        styleWrapper.addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, 1))

        styleRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val dotsContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        dotsContainer.addView(FrameLayout(context).apply {
            contentDescription = "跟随封面强调色"
            setOnClickListener {
                resetAutoHideTimer()
                callbacks.onFollowCover()
            }
            addView(autoDot, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, LayoutParams(0, dp(44), 1f))
        PRESET_COLORS.forEach { (argb, label) ->
            val dot = ColorDotView(context, argb.toInt())
            val slot = FrameLayout(context).apply {
                contentDescription = "切换高亮配色为$label"
                setOnClickListener {
                    resetAutoHideTimer()
                    callbacks.onSelectColor(argb)
                }
                addView(dot, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
            }
            dotsContainer.addView(slot, LayoutParams(0, dp(44), 1f))
            colorDotViews.add(argb to dot)
        }
        styleRow.addView(dotsContainer)

        sizeIncBtn = createSizeButton("T+", "增大桌面歌词字号") {
            resetAutoHideTimer()
            callbacks.onStepFontSize(DesktopLyricPreferences.FONT_SIZE_STEP_SP)
        }
        sizeDecBtn = createSizeButton("T−", "减小桌面歌词字号") {
            resetAutoHideTimer()
            callbacks.onStepFontSize(-DesktopLyricPreferences.FONT_SIZE_STEP_SP)
        }
        styleRow.addView(sizeIncBtn, LayoutParams(dp(44), dp(40)).apply { marginStart = dp(4) })
        styleRow.addView(sizeDecBtn, LayoutParams(dp(44), dp(40)).apply { marginStart = dp(6) })
        styleWrapper.addView(styleRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        styleDrawer.addView(
            styleWrapper,
            FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(styleDrawer)

        // 必须在 setOnClickListener 之后禁用顶栏可点击性，避免首次静默态左右上角吞掉触摸事件
        setTopBarClickable(false)
    }

    fun applyPreferences(prefs: DesktopLyricPreferences, coverAccent: Long?) {
        if (lastAccent != coverAccent || lastFollow != prefs.followCover) {
            lastAccent = coverAccent
            lastFollow = prefs.followCover
            autoDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (coverAccent != null) {
                    setColor(coverAccent.toInt())
                } else {
                    setGradientType(GradientDrawable.SWEEP_GRADIENT)
                    setColors((PRESET_COLORS + PRESET_COLORS.first()).map { it.first.toInt() }.toIntArray())
                }
                if (prefs.followCover) setStroke(dp(2), Color.WHITE)
            }
            (autoDot.parent as View).isSelected = prefs.followCover
        }
        switchAnimation = prefs.switchAnimation
        if (!switchAnimation) resetLineAnimation()
        isLocked = prefs.locked
        currentColorArgb = prefs.effectiveHighlight(coverAccent)
        currentFontSizeSp = prefs.fontSizeSp

        primaryLineView.configureStyle(
            textSizeSp = prefs.fontSizeSp.toFloat(),
            highlightColor = currentColorArgb.toInt(),
            isHighlightLine = true
        )
        secondaryLineView.configureStyle(
            textSizeSp = prefs.fontSizeSp.toFloat(),
            highlightColor = currentColorArgb.toInt(),
            isHighlightLine = false
        )
        secondaryLineView.visibility = if (prefs.doubleLine) VISIBLE else GONE

        colorDotViews.forEach { (argb, dot) ->
            dot.setSelectedState(!prefs.followCover && argb == currentColorArgb)
        }
        sizeIncBtn.isEnabled = currentFontSizeSp < DesktopLyricPreferences.MAX_FONT_SIZE_SP
        sizeIncBtn.alpha = if (sizeIncBtn.isEnabled) 1f else 0.38f
        sizeDecBtn.isEnabled = currentFontSizeSp > DesktopLyricPreferences.MIN_FONT_SIZE_SP
        sizeDecBtn.alpha = if (sizeDecBtn.isEnabled) 1f else 0.38f

        if (isLocked && isPanelOpen) {
            setPanelOpen(open = false, animate = false)
        }
    }

    fun updatePlayingState(playing: Boolean) {
        if (isPlaying == playing) return
        isPlaying = playing
        playPauseIcon.setIconType(if (playing) OverlayIconType.PAUSE else OverlayIconType.PLAY)
    }

    private fun resetLineAnimation() {
        linesContainer.animate().cancel()
        linesContainer.alpha = 1f
        linesContainer.translationY = 0f
    }

    fun updateLyrics(
        primaryText: String,
        secondaryText: String?,
        isWordByWord: Boolean,
        sungCharCount: Float,
        showDoubleLine: Boolean,
        lineIndex: Int? = null
    ) {
        // 逐字进度每帧刷新，只有行号变化才重新播放动画。
        if (lastLineIndex != lineIndex) {
            resetLineAnimation()
            if (lastLineIndex != null && lineIndex != null && switchAnimation && ValueAnimator.areAnimatorsEnabled()) {
                linesContainer.alpha = .24f
                linesContainer.translationY = dp(8).toFloat()
                linesContainer.animate().alpha(1f).translationY(0f)
                    .setDuration(220L)
                    .setInterpolator(android.view.animation.PathInterpolator(.2f, .8f, .2f, 1f))
                    .start()
            }
            lastLineIndex = lineIndex
        }
        primaryLineView.setLineContent(primaryText, isWordByWord, sungCharCount)
        if (showDoubleLine) {
            secondaryLineView.visibility = VISIBLE
            secondaryLineView.setLineContent(secondaryText.orEmpty(), isWordByWord = false)
        } else {
            secondaryLineView.visibility = GONE
        }
    }

    fun releaseAnimations() {
        mainHandler.removeCallbacks(autoHideRunnable)
        topBar.animate().cancel()
        styleGearIcon.animate().cancel()
        bgAnimator?.cancel()
        controlsAnimator?.cancel()
        styleAnimator?.cancel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h != oldh && h > 0) {
            callbacks.onLayoutOrConfigChanged()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        callbacks.onLayoutOrConfigChanged()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isLocked) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragTracking = true
                isDragging = false
                downRawY = ev.rawY
                lastRawY = ev.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragTracking && !isDragging && abs(ev.rawY - downRawY) >= touchSlop) {
                    isDragging = true
                    callbacks.onDragStarted()
                    resetAutoHideTimer()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragTracking = false
                isDragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isLocked) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragTracking = true
                isDragging = false
                downRawY = event.rawY
                lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragTracking) return false
                val rawY = event.rawY
                if (!isDragging && abs(rawY - downRawY) >= touchSlop) {
                    isDragging = true
                    callbacks.onDragStarted()
                }
                if (isDragging) {
                    val dy = (rawY - lastRawY).toInt()
                    if (dy != 0) {
                        callbacks.onDragBy(dy)
                        lastRawY = rawY
                    }
                    resetAutoHideTimer()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val wasDragging = isDragging
                dragTracking = false
                isDragging = false
                if (wasDragging) {
                    callbacks.onDragFinished()
                } else {
                    setPanelOpen(open = !isPanelOpen, animate = true)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasDragging = isDragging
                dragTracking = false
                isDragging = false
                if (wasDragging) callbacks.onDragFinished()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun setPanelOpen(open: Boolean, animate: Boolean) {
        if (isPanelOpen == open) {
            if (!open && isStyleOpen) setStyleOpen(open = false, animate = animate)
            return
        }
        isPanelOpen = open
        mainHandler.removeCallbacks(autoHideRunnable)
        if (open) {
            resetAutoHideTimer()
        } else if (isStyleOpen) {
            setStyleOpen(open = false, animate = animate)
        }

        // 顶栏始终占位，仅动画透明度与交互可用性
        topBar.animate().cancel()
        setTopBarClickable(open)
        if (animate) {
            topBar.animate()
                .alpha(if (open) 1f else 0f)
                .setDuration(200L)
                .setInterpolator(interpolator)
                .start()
        } else {
            topBar.alpha = if (open) 1f else 0f
        }

        // 背景背板平滑淡入淡出
        animateBackgroundAlpha(targetAlpha = if (open) PANEL_BG_ALPHA else 0, animate = animate)

        // 一级播控栏向下展开/收起
        animateDrawer(
            drawer = controlsDrawer,
            content = controlsRow,
            expand = open,
            animate = animate,
            holder = { controlsAnimator },
            setter = { controlsAnimator = it }
        )
    }

    private fun setStyleOpen(open: Boolean, animate: Boolean) {
        if (isStyleOpen == open) return
        isStyleOpen = open
        styleGearIcon.setTintColor(if (open) 0xFFF5B73B.toInt() else 0xEBFFFFFF.toInt())
        styleGearIcon.animate().cancel()
        if (animate) {
            styleGearIcon.animate().rotation(if (open) 45f else 0f).setDuration(200L).start()
        } else {
            styleGearIcon.rotation = if (open) 45f else 0f
        }
        animateDrawer(
            drawer = styleDrawer,
            content = styleDrawer.getChildAt(0),
            expand = open,
            animate = animate,
            holder = { styleAnimator },
            setter = { styleAnimator = it }
        )
    }

    private fun setTopBarClickable(enabled: Boolean) {
        topBar.isEnabled = enabled
        for (i in 0 until topBar.childCount) {
            val child = topBar.getChildAt(i)
            child.isEnabled = enabled
            child.isClickable = enabled
        }
    }

    private fun animateBackgroundAlpha(targetAlpha: Int, animate: Boolean) {
        bgAnimator?.cancel()
        if (!animate) {
            currentBgAlpha = targetAlpha
            setBackgroundColor(Color.argb(targetAlpha, 28, 26, 24))
            return
        }
        val start = currentBgAlpha
        bgAnimator = ValueAnimator.ofInt(start, targetAlpha).apply {
            duration = 220L
            interpolator = this@DesktopLyricOverlayView.interpolator
            addUpdateListener { anim ->
                currentBgAlpha = anim.animatedValue as Int
                setBackgroundColor(Color.argb(currentBgAlpha, 28, 26, 24))
            }
            start()
        }
    }

    private fun animateDrawer(
        drawer: FrameLayout,
        content: View,
        expand: Boolean,
        animate: Boolean,
        holder: () -> ValueAnimator?,
        setter: (ValueAnimator?) -> Unit
    ) {
        holder()?.cancel()
        val contentWidth = (width - paddingLeft - paddingRight).takeIf { it > 0 }
            ?: (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(1)
        val widthSpec = MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY)
        val heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        content.measure(widthSpec, heightSpec)
        val targetHeight = if (expand) content.measuredHeight.coerceAtLeast(dp(48)) else 0
        val startHeight = if (drawer.visibility == GONE) 0 else drawer.layoutParams.height.coerceAtLeast(0)

        if (!animate) {
            drawer.layoutParams = drawer.layoutParams.apply { height = targetHeight }
            drawer.alpha = if (expand) 1f else 0f
            drawer.visibility = if (expand) VISIBLE else GONE
            drawer.requestLayout()
            return
        }

        if (expand) drawer.visibility = VISIBLE
        var cancelled = false
        val animator = ValueAnimator.ofInt(startHeight, targetHeight).apply {
            duration = DRAWER_ANIM_DURATION_MS
            interpolator = this@DesktopLyricOverlayView.interpolator
            addUpdateListener { anim ->
                val h = anim.animatedValue as Int
                drawer.layoutParams = drawer.layoutParams.apply { height = h }
                val frac = anim.animatedFraction
                drawer.alpha = if (expand) frac else (1f - frac)
                drawer.requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled) return
                    if (!expand) {
                        drawer.visibility = GONE
                        drawer.alpha = 0f
                    } else {
                        drawer.alpha = 1f
                    }
                    setter(null)
                }
            })
        }
        setter(animator)
        animator.start()
    }

    private fun resetAutoHideTimer() {
        mainHandler.removeCallbacks(autoHideRunnable)
        if (isPanelOpen && !isLocked) {
            mainHandler.postDelayed(autoHideRunnable, AUTO_HIDE_DELAY_MS)
        }
    }

    private fun createCornerIconButton(
        iconType: OverlayIconType,
        description: String,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(context).apply {
            contentDescription = description
            setOnClickListener { onClick() }
            addView(
                OverlayVectorIconView(context, iconType, ringed = false),
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            )
        }
    }

    private fun createControlSlot(
        iconType: OverlayIconType,
        description: String,
        ringed: Boolean,
        onClick: () -> Unit
    ): FrameLayout {
        val iconSize = if (ringed) dp(46) else dp(24)
        return FrameLayout(context).apply {
            layoutParams = LayoutParams(0, dp(48), 1f)
            contentDescription = description
            setOnClickListener { onClick() }
            addView(
                OverlayVectorIconView(context, iconType, ringed = ringed),
                FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
            )
        }
    }

    private fun createSizeButton(label: String, description: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            contentDescription = description
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            paint.isFakeBoldText = true
            background = GradientDrawable().apply {
                setColor(0x26FFFFFF)
                cornerRadius = dp(8).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int = (value * density + 0.5f).toInt()

    private companion object {
        const val PANEL_BG_ALPHA = 142
        const val AUTO_HIDE_DELAY_MS = 4_000L
        const val DRAWER_ANIM_DURATION_MS = 240L
        val PRESET_COLORS = listOf(
            DesktopLyricPreferences.COLOR_CORAL_ARGB to "珊瑚红",
            DesktopLyricPreferences.COLOR_SKY_ARGB to "天空蓝",
            DesktopLyricPreferences.COLOR_MINT_ARGB to "翡翠绿",
            DesktopLyricPreferences.COLOR_AMBER_ARGB to "琥珀金",
            DesktopLyricPreferences.COLOR_VIOLET_ARGB to "星云紫"
        )
    }
}

private enum class OverlayIconType {
    APP_LOGO, CLOSE, LOCK, PREVIOUS, PLAY, PAUSE, NEXT, SETTINGS
}

/**
 * 悬浮窗专用轻量矢量自绘图标，零外部 drawable 依赖且任意 DPI 锐利。
 */
private class OverlayVectorIconView(
    context: Context,
    private var type: OverlayIconType,
    private val ringed: Boolean
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xEBFFFFFF.toInt()
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xEBFFFFFF.toInt()
    }
    private val path = Path()

    fun setIconType(newType: OverlayIconType) {
        if (type == newType) return
        type = newType
        invalidate()
    }

    fun setTintColor(color: Int) {
        strokePaint.color = color
        fillPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val s = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        strokePaint.strokeWidth = (if (ringed) s * 0.042f else s * 0.085f).coerceAtLeast(1.8f)

        when (type) {
            OverlayIconType.APP_LOGO -> {
                canvas.drawCircle(cx, cy, s * 0.42f, strokePaint)
                canvas.drawLine(cx - s * 0.12f, cy + s * 0.14f, cx - s * 0.12f, cy - s * 0.14f, strokePaint)
                canvas.drawLine(cx - s * 0.12f, cy - s * 0.14f, cx + s * 0.16f, cy - s * 0.20f, strokePaint)
                canvas.drawLine(cx + s * 0.16f, cy - s * 0.20f, cx + s * 0.16f, cy + s * 0.10f, strokePaint)
                canvas.drawCircle(cx - s * 0.16f, cy + s * 0.16f, s * 0.07f, fillPaint)
                canvas.drawCircle(cx + s * 0.12f, cy + s * 0.12f, s * 0.07f, fillPaint)
            }
            OverlayIconType.CLOSE -> {
                val r = s * 0.30f
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, strokePaint)
                canvas.drawLine(cx + r, cy - r, cx - r, cy + r, strokePaint)
            }
            OverlayIconType.LOCK -> {
                val bw = s * 0.56f
                val bh = s * 0.38f
                val left = cx - bw / 2f
                val top = cy - bh * 0.08f
                canvas.drawRoundRect(left, top, left + bw, top + bh, s * 0.09f, s * 0.09f, strokePaint)
                val arcR = bw * 0.29f
                canvas.drawArc(cx - arcR, top - arcR * 1.45f, cx + arcR, top + arcR * 0.55f, 180f, 180f, false, strokePaint)
            }
            OverlayIconType.PREVIOUS -> {
                val barX = cx - s * 0.28f
                val topY = cy - s * 0.26f
                val botY = cy + s * 0.26f
                canvas.drawLine(barX, topY, barX, botY, strokePaint)
                path.reset()
                path.moveTo(cx + s * 0.26f, topY)
                path.lineTo(barX + s * 0.12f, cy)
                path.lineTo(cx + s * 0.26f, botY)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            OverlayIconType.NEXT -> {
                val barX = cx + s * 0.28f
                val topY = cy - s * 0.26f
                val botY = cy + s * 0.26f
                canvas.drawLine(barX, topY, barX, botY, strokePaint)
                path.reset()
                path.moveTo(cx - s * 0.26f, topY)
                path.lineTo(barX - s * 0.12f, cy)
                path.lineTo(cx - s * 0.26f, botY)
                path.close()
                canvas.drawPath(path, strokePaint)
            }
            OverlayIconType.PAUSE -> {
                if (ringed) canvas.drawCircle(cx, cy, s * 0.45f, strokePaint)
                val barW = s * 0.085f
                val barH = s * 0.32f
                val gap = s * 0.09f
                canvas.drawRoundRect(cx - gap - barW, cy - barH / 2f, cx - gap, cy + barH / 2f, barW / 2f, barW / 2f, fillPaint)
                canvas.drawRoundRect(cx + gap, cy - barH / 2f, cx + gap + barW, cy + barH / 2f, barW / 2f, barW / 2f, fillPaint)
            }
            OverlayIconType.PLAY -> {
                if (ringed) canvas.drawCircle(cx, cy, s * 0.45f, strokePaint)
                path.reset()
                path.moveTo(cx - s * 0.10f, cy - s * 0.17f)
                path.lineTo(cx + s * 0.19f, cy)
                path.lineTo(cx - s * 0.10f, cy + s * 0.17f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            OverlayIconType.SETTINGS -> {
                canvas.drawCircle(cx, cy, s * 0.15f, strokePaint)
                canvas.drawCircle(cx, cy, s * 0.31f, strokePaint)
                val inner = s * 0.32f
                val outer = s * 0.42f
                for (i in 0 until 8) {
                    val rad = Math.toRadians(i * 45.0)
                    val cos = kotlin.math.cos(rad).toFloat()
                    val sin = kotlin.math.sin(rad).toFloat()
                    canvas.drawLine(cx + cos * inner, cy + sin * inner, cx + cos * outer, cy + sin * outer, strokePaint)
                }
            }
        }
    }
}

/**
 * 5 色预设高亮圆点（选中态带白环与对勾）。
 */
private class ColorDotView(
    context: Context,
    private val dotColor: Int
) : View(context) {

    private var selected: Boolean = false
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = dotColor
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2f * resources.displayMetrics.density
    }

    fun setSelectedState(isSelected: Boolean) {
        if (selected == isSelected) return
        selected = isSelected
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f - 2f * resources.displayMetrics.density
        canvas.drawCircle(cx, cy, r, fillPaint)
        if (selected) {
            canvas.drawCircle(cx, cy, r, ringPaint)
            canvas.drawLine(cx - r * 0.34f, cy + r * 0.02f, cx - r * 0.08f, cy + r * 0.28f, checkPaint)
            canvas.drawLine(cx - r * 0.08f, cy + r * 0.28f, cx + r * 0.38f, cy - r * 0.24f, checkPaint)
        }
    }
}
