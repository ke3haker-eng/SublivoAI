package com.sublivo.ai.overlay

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.sublivo.ai.R
import com.sublivo.ai.data.model.MascotDoubleTapAction
import com.sublivo.ai.data.model.MascotSettings
import com.sublivo.ai.data.model.SessionRunState
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.data.model.SubtitleStyle
import com.sublivo.ai.service.SubtitleForegroundService
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight native WindowManager floating subtitle overlay featuring the interactive
 * Sublivo AI cartoon mascot companion right above YouTube and other Android apps.
 */
class FloatingSubtitleWindow(
    private val context: Context,
    private val onToggleMic: () -> Unit,
    private val onSwapLanguages: () -> Unit,
    private val onToggleMinimize: () -> Unit,
    private val onToggleLock: () -> Unit,
    private val onToggleTouchThrough: () -> Unit,
    private val onPositionChanged: (Int, Int) -> Unit,
    private val onToggleHide: () -> Unit,
    private val onClose: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: LinearLayout? = null
    private var headerRowView: LinearLayout? = null
    private var mascotView: ImageView? = null
    private var bubbleTipView: TextView? = null
    private var sleepBadgeView: TextView? = null
    private var controlsRowView: LinearLayout? = null
    private var micButtonView: ImageButton? = null
    private var translatedView: TextView? = null
    private var originalView: TextView? = null
    private var noticeView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lastState: OverlayState? = null
    private var isAttached = false
    private var currentLocked = false
    private var isTextOnlyMode = false
    private var lastRenderMs = 0L
    private var lastMascotRes = 0
    private var lastTransText = ""
    private var lastBubbleSeq = 0L
    private var lastCueSignature = ""
    private var lastActivityMs = System.currentTimeMillis()
    private var isSleeping = false
    private var isDragging = false

    private var breathingAnimator: ObjectAnimator? = null
    private var edgeSnapAnimator: ValueAnimator? = null
    private var lastTapUpMs = 0L

    private val singleTapRunnable = Runnable {
        onToggleMinimize()
    }

    private val hideBubbleRunnable = Runnable {
        val bubble = bubbleTipView ?: return@Runnable
        bubble.animate()
            .alpha(0f)
            .setDuration(220)
            .withEndAction { bubble.visibility = View.GONE }
            .start()
    }

    private val sleepCheckRunnable = object : Runnable {
        override fun run() {
            val state = lastState
            if (isAttached && state != null) {
                val settings = state.mascotSettings
                val shouldSleep = settings.sleepModeEnabled &&
                    !isDragging &&
                    (System.currentTimeMillis() - lastActivityMs >= IDLE_SLEEP_TIMEOUT_MS)
                if (shouldSleep != isSleeping) {
                    isSleeping = shouldSleep
                    render(state, force = true)
                }
            }
            mainHandler.postDelayed(this, SLEEP_CHECK_INTERVAL_MS)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(initialState: OverlayState) {
        if (isAttached) {
            render(initialState)
            return
        }

        val dm = context.resources.displayMetrics
        val density = dm.density
        val widthPx = (dm.widthPixels * initialState.style.widthFraction).roundToInt()

        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = initialState.savedX ?: 0
            y = (initialState.savedY ?: (dm.heightPixels * initialState.style.positionPreset.biasY).roundToInt()).coerceAtLeast(0)
        }
        layoutParams = params
        lastActivityMs = System.currentTimeMillis()
        isSleeping = false

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            clipChildren = false
            clipToPadding = false
        }

        // Cute floating speech-bubble tip above the mascot/header
        val tvBubble = TextView(context).apply {
            visibility = View.GONE
            alpha = 0f
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(
                (10 * density).roundToInt(),
                (4 * density).roundToInt(),
                (10 * density).roundToInt(),
                (4 * density).roundToInt()
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (4 * density).roundToInt()
            }
            background = GradientDrawable().apply {
                setColor(Color.argb(232, 15, 23, 42))
                cornerRadius = 14 * density
                setStroke((1 * density).roundToInt(), Color.parseColor("#00D4AA"))
            }
        }
        bubbleTipView = tvBubble

        // Subtle zZz sleep badge when mascot enters idle rest mode
        val tvSleep = TextView(context).apply {
            text = "zZz"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#93C5FD"))
            visibility = View.GONE
            gravity = Gravity.CENTER
            setPadding(
                (6 * density).roundToInt(),
                (1 * density).roundToInt(),
                (6 * density).roundToInt(),
                (1 * density).roundToInt()
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (2 * density).roundToInt()
            }
            background = GradientDrawable().apply {
                setColor(Color.argb(200, 15, 23, 42))
                cornerRadius = 10 * density
            }
        }
        sleepBadgeView = tvSleep

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(4, 0, 4, 4)
        }

        val mascotSizePx = (38 * density * initialState.mascotSettings.sizeScale.coerceIn(0.75f, 1.5f)).roundToInt()
        var mStartX = 0
        var mStartY = 0
        var mTouchX = 0f
        var mTouchY = 0f
        var mMoved = false
        val mTapSlop = 10f * density

        val ivMascot = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(mascotSizePx, mascotSizePx).apply {
                marginEnd = (6 * density).roundToInt()
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.mascot_happy)
            contentDescription = "Sublivo mascot"
            setOnTouchListener { v, event ->
                val settings = lastState?.mascotSettings ?: MascotSettings()
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        wakeUp()
                        stopBreathingAnimation(v)
                        edgeSnapAnimator?.cancel()
                        isDragging = true
                        mStartX = params.x
                        mStartY = params.y
                        mTouchX = event.rawX
                        mTouchY = event.rawY
                        mMoved = false
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        if (settings.liftEffectEnabled) {
                            v.animate().cancel()
                            v.animate()
                                .scaleX(1.24f)
                                .scaleY(1.24f)
                                .rotation(6f)
                                .translationY(-6f * density)
                                .setDuration(110)
                                .start()
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - mTouchX
                        val dy = event.rawY - mTouchY
                        if (abs(dx) > mTapSlop || abs(dy) > mTapSlop) {
                            mMoved = true
                            if (settings.liftEffectEnabled) {
                                val tilt = (dx * 0.08f).coerceIn(-18f, 18f)
                                v.rotation = tilt
                            }
                            if (!currentLocked) {
                                params.x = mStartX + dx.roundToInt()
                                params.y = (mStartY + dy.roundToInt()).coerceAtLeast(0)
                                runCatching { windowManager.updateViewLayout(container, params) }
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDragging = false
                        if (settings.liftEffectEnabled) {
                            v.animate().cancel()
                            v.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .rotation(0f)
                                .translationY(0f)
                                .setDuration(260)
                                .setInterpolator(OvershootInterpolator(2.6f))
                                .start()
                        }
                        if (mMoved && !currentLocked) {
                            if (settings.edgeSnapEnabled) snapToNearestEdge(container, params)
                            else onPositionChanged(params.x, params.y)
                        }
                        if (!mMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                            handleMascotTap(v, settings)
                        }
                        lastState?.let { updateBreathingState(v, it) }
                        true
                    }
                    else -> false
                }
            }
        }
        mascotView = ivMascot

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fun makeBtn(desc: String, resId: Int, tint: Int = Color.WHITE, onClick: () -> Unit): ImageButton =
            ImageButton(context).apply {
                contentDescription = desc
                setBackgroundColor(Color.TRANSPARENT)
                setImageResource(resId)
                setColorFilter(tint)
                minimumWidth = (36 * density).roundToInt()
                minimumHeight = (30 * density).roundToInt()
                setOnClickListener {
                    wakeUp()
                    onClick()
                }
            }

        val micBtn = makeBtn("Toggle Microphone", android.R.drawable.ic_btn_speak_now, Color.parseColor("#00D4AA")) {
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onToggleMic()
        }
        micButtonView = micBtn
        controls.addView(micBtn)
        controls.addView(makeBtn("Swap languages", android.R.drawable.ic_popup_sync, Color.parseColor("#38BDF8")) {
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onSwapLanguages()
        })
        controls.addView(makeBtn("Text only mode", android.R.drawable.ic_menu_crop, Color.parseColor("#00D4AA")) {
            isTextOnlyMode = !isTextOnlyMode
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (isTextOnlyMode) showLocalBubbleTip("وضع النص فقط — اضغط على النص للعودة")
            lastState?.let { render(it, force = true) }
        })
        controls.addView(makeBtn("Hide subtitles", android.R.drawable.ic_menu_view) { onToggleHide() })
        controls.addView(makeBtn("Touch through", android.R.drawable.ic_menu_compass, Color.parseColor("#A78BFA")) {
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onToggleTouchThrough()
        })
        controls.addView(makeBtn("Lock position", android.R.drawable.ic_lock_lock) { onToggleLock() })
        controls.addView(makeBtn("Minimize", android.R.drawable.ic_menu_sort_by_size) { onToggleMinimize() })
        controls.addView(makeBtn("Close overlay", android.R.drawable.ic_menu_close_clear_cancel, Color.parseColor("#FF6B6B")) { onClose() })

        controlsRowView = controls
        headerRow.addView(ivMascot)
        headerRow.addView(controls)

        val tvTranslated = TextView(context).apply {
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_ANY_RTL
            ellipsize = TextUtils.TruncateAt.START
            setPadding((6 * density).roundToInt(), 0, (6 * density).roundToInt(), 0)
        }
        val tvOriginal = TextView(context).apply {
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.START
            setPadding((6 * density).roundToInt(), (3 * density).roundToInt(), (6 * density).roundToInt(), 0)
        }
        val tvNotice = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.parseColor("#FBBF24"))
            visibility = View.GONE
        }

        container.addView(tvBubble)
        container.addView(tvSleep)
        container.addView(headerRow)
        container.addView(tvTranslated)
        container.addView(tvOriginal)
        container.addView(tvNotice)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val tapSlopPx = 10f * density
        currentLocked = initialState.isLocked

        container.setOnTouchListener { v, event ->
            if (currentLocked && !isTextOnlyMode) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    wakeUp()
                    edgeSnapAnimator?.cancel()
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (!currentLocked && (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx)) {
                        moved = true
                        params.x = startX + dx.roundToInt()
                        params.y = (startY + dy.roundToInt()).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && !currentLocked) {
                        if (lastState?.mascotSettings?.edgeSnapEnabled == true) snapToNearestEdge(container, params)
                        else onPositionChanged(params.x, params.y)
                    } else if (!moved && isTextOnlyMode) {
                        isTextOnlyMode = false
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        lastState?.let { render(it, force = true) }
                    }
                    true
                }
                else -> false
            }
        }

        rootView = container
        headerRowView = headerRow
        translatedView = tvTranslated
        originalView = tvOriginal
        noticeView = tvNotice

        runCatching {
            windowManager.addView(container, params)
            isAttached = true
            mainHandler.removeCallbacks(sleepCheckRunnable)
            mainHandler.postDelayed(sleepCheckRunnable, SLEEP_CHECK_INTERVAL_MS)
            render(initialState, force = true)
        }
    }

    private fun handleMascotTap(v: View, settings: MascotSettings) {
        val action = settings.doubleTapAction
        if (action == MascotDoubleTapAction.NONE) {
            onToggleMinimize()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastTapUpMs <= DOUBLE_TAP_WINDOW_MS) {
            mainHandler.removeCallbacks(singleTapRunnable)
            lastTapUpMs = 0L
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            when (action) {
                MascotDoubleTapAction.TOGGLE_MIC -> onToggleMic()
                MascotDoubleTapAction.TOGGLE_TEXT_ONLY -> {
                    isTextOnlyMode = !isTextOnlyMode
                    showLocalBubbleTip(if (isTextOnlyMode) "وضع النص فقط" else "إظهار الأزرار")
                    lastState?.let { render(it, force = true) }
                }
                MascotDoubleTapAction.NONE -> Unit
            }
        } else {
            lastTapUpMs = now
            mainHandler.removeCallbacks(singleTapRunnable)
            mainHandler.postDelayed(singleTapRunnable, DOUBLE_TAP_WINDOW_MS)
        }
    }

    private fun snapToNearestEdge(container: View, params: WindowManager.LayoutParams) {
        val dm = context.resources.displayMetrics
        val viewWidth = if (container.width > 0) container.width else params.width.coerceAtLeast(0)
        val marginPx = (8 * dm.density).roundToInt()
        val maxOffset = ((dm.widthPixels - viewWidth) / 2 - marginPx).coerceAtLeast(0)
        val targetX = if (params.x >= 0) maxOffset else -maxOffset
        val startX = params.x
        if (startX == targetX) return

        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 260L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                if (isAttached) {
                    runCatching { windowManager.updateViewLayout(container, params) }
                }
                if (anim.animatedFraction >= 1f) {
                    onPositionChanged(params.x, params.y)
                }
            }
            start()
        }
    }

    private fun updateBreathingState(ivMascot: View, state: OverlayState) {
        val shouldBreathe = state.mascotSettings.idleBreathingEnabled &&
            !isDragging &&
            (state.isMinimized || state.currentCue == null || isSleeping)
        if (shouldBreathe) {
            if (breathingAnimator?.isRunning != true) {
                val density = context.resources.displayMetrics.density
                breathingAnimator?.cancel()
                val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.055f)
                val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.055f)
                val bobY = PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -3.5f * density)
                breathingAnimator = ObjectAnimator.ofPropertyValuesHolder(ivMascot, scaleX, scaleY, bobY).apply {
                    duration = 1750L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    interpolator = AccelerateDecelerateInterpolator()
                    start()
                }
            }
        } else {
            stopBreathingAnimation(ivMascot)
        }
    }

    private fun stopBreathingAnimation(ivMascot: View) {
        breathingAnimator?.cancel()
        breathingAnimator = null
        ivMascot.translationY = 0f
    }

    private fun wakeUp() {
        lastActivityMs = System.currentTimeMillis()
        if (isSleeping) {
            isSleeping = false
            lastState?.let { render(it, force = true) }
        }
    }

    private fun showLocalBubbleTip(message: String) {
        val settings = lastState?.mascotSettings ?: MascotSettings()
        if (!settings.bubbleTipsEnabled || message.isBlank()) return
        val bubble = bubbleTipView ?: return
        bubble.text = message
        bubble.visibility = View.VISIBLE
        bubble.animate().cancel()
        bubble.animate().alpha(1f).setDuration(180).start()
        mainHandler.removeCallbacks(hideBubbleRunnable)
        mainHandler.postDelayed(hideBubbleRunnable, BUBBLE_TIP_DURATION_MS)
    }

    /**
     * Rolling tail window: keeps the newest spoken words on screen so fast speech
     * NEVER truncates the end with "..."!
     */
    private fun tailSubtitleText(text: String, maxChars: Int): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= maxChars) return clean
        val startIdx = clean.length - maxChars
        val nextSpace = clean.indexOf(' ', startIdx)
        val sliced = if (nextSpace in startIdx until clean.length - 4) {
            clean.substring(nextSpace + 1)
        } else {
            clean.substring(startIdx)
        }
        return "… $sliced"
    }

    fun render(state: OverlayState, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && state.currentCue?.isPartial == true && now - lastRenderMs < 30L) return
        lastRenderMs = now

        val root = rootView ?: return
        val headerRow = headerRowView ?: return
        val params = layoutParams ?: return
        val ivMascot = mascotView ?: return
        val tvTrans = translatedView ?: return
        val tvOrig = originalView ?: return
        val tvNotice = noticeView ?: return
        val tvBubble = bubbleTipView
        val tvSleep = sleepBadgeView

        lastState = state
        currentLocked = state.isLocked
        val settings = state.mascotSettings
        val style: SubtitleStyle = state.style
        val glowColor = state.mascotSkin.glowColorHex.toInt()

        val cueSignature = "${state.currentCue?.originalText}|${state.currentCue?.translatedText}"
        if (state.currentCue != null && cueSignature != lastCueSignature) {
            lastCueSignature = cueSignature
            lastActivityMs = now
            isSleeping = false
        }

        // Update speech-bubble border color to match Mascot Skin
        tvBubble?.background = GradientDrawable().apply {
            setColor(Color.argb(232, 15, 23, 42))
            cornerRadius = 14 * context.resources.displayMetrics.density
            setStroke((1 * context.resources.displayMetrics.density).roundToInt(), glowColor)
        }

        // Trigger incoming speech-bubble tip if enabled
        if (state.bubbleTipSeq != lastBubbleSeq) {
            lastBubbleSeq = state.bubbleTipSeq
            val msg = state.bubbleTip
            if (!msg.isNullOrBlank() && settings.bubbleTipsEnabled) {
                showLocalBubbleTip(msg)
            }
        }
        if (!settings.bubbleTipsEnabled && tvBubble?.visibility == View.VISIBLE) {
            mainHandler.removeCallbacks(hideBubbleRunnable)
            tvBubble.visibility = View.GONE
        }

        val isMicActive = SubtitleForegroundService.runState.value == SessionRunState.LISTENING
        micButtonView?.setColorFilter(if (isMicActive) glowColor else Color.parseColor("#94A3B8"))

        val density = context.resources.displayMetrics.density
        val pad = (style.paddingDp * density).roundToInt()
        val scale = settings.sizeScale.coerceIn(0.75f, 1.5f)
        val ctrlRow = controlsRowView

        if (state.isMinimized) {
            // Collapsed buddy mode: ONLY the cute mascot floats freely, centered inside safe bounds (never clipped!)
            headerRow.visibility = View.VISIBLE
            headerRow.gravity = Gravity.CENTER
            ctrlRow?.visibility = View.GONE
            root.background = null
            val bubblePad = (8 * density).roundToInt()
            root.setPadding(bubblePad, bubblePad, bubblePad, bubblePad)
            val bigPx = (56 * density * scale).roundToInt()
            if (ivMascot.layoutParams.width != bigPx || (ivMascot.layoutParams as? LinearLayout.LayoutParams)?.marginEnd != 0) {
                ivMascot.layoutParams = LinearLayout.LayoutParams(bigPx, bigPx).apply {
                    marginEnd = 0
                }
            }
        } else if (isTextOnlyMode) {
            headerRow.visibility = View.GONE
            ctrlRow?.visibility = View.VISIBLE
            root.background = null
            val thinPad = (6 * density).roundToInt()
            root.setPadding(thinPad, thinPad / 2, thinPad, thinPad / 2)
        } else {
            headerRow.visibility = View.VISIBLE
            headerRow.gravity = Gravity.CENTER_VERTICAL
            ctrlRow?.visibility = View.VISIBLE
            val smallPx = (38 * density * scale).roundToInt()
            if (ivMascot.layoutParams.width != smallPx || (ivMascot.layoutParams as? LinearLayout.LayoutParams)?.marginEnd == 0) {
                ivMascot.layoutParams = LinearLayout.LayoutParams(smallPx, smallPx).apply {
                    marginEnd = (6 * density).roundToInt()
                }
            }
            val bgAlpha = (style.backgroundOpacity.coerceIn(0f, 1f) * 255).roundToInt()
            val baseColor = style.backgroundColorHex.toInt()
            val argbBg = Color.argb(bgAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            root.background = GradientDrawable().apply {
                setColor(argbBg)
                cornerRadius = style.cornerRadiusDp * density
                setStroke((1 * density).roundToInt(), Color.argb(95, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)))
            }
            root.setPadding(pad, (pad * 0.45f).roundToInt(), pad, (pad * 0.85f).roundToInt())
        }

        // Sleep zZz indicator
        val showSleepVisual = isSleeping && settings.sleepModeEnabled
        tvSleep?.visibility = if (showSleepVisual && !isTextOnlyMode) View.VISIBLE else View.GONE
        if (!isDragging) {
            ivMascot.rotation = if (showSleepVisual) -6f else 0f
        }

        // Update interactive mascot mood right above other apps
        val mascotRes = when {
            !state.statusNotice.isNullOrBlank() && state.statusNotice.contains("فشل") -> R.drawable.mascot_oops
            !state.statusNotice.isNullOrBlank() -> R.drawable.mascot_alert
            state.isSubtitleHidden -> R.drawable.mascot_paused
            showSleepVisual || state.isMinimized -> R.drawable.mascot_sleeping
            state.currentCue?.isPartial == true -> R.drawable.mascot_listening
            state.currentCue != null -> R.drawable.mascot_translating
            else -> R.drawable.mascot_happy
        }
        if (lastMascotRes != mascotRes) {
            if (lastMascotRes == 0) {
                ivMascot.setImageResource(mascotRes)
            } else {
                ivMascot.animate().cancel()
                ivMascot.animate()
                    .alpha(0.25f)
                    .scaleX(0.82f)
                    .scaleY(0.82f)
                    .setDuration(110)
                    .withEndAction {
                        ivMascot.setImageResource(mascotRes)
                        ivMascot.animate()
                            .alpha(1f)
                            .scaleX(1.12f)
                            .scaleY(1.12f)
                            .setDuration(160)
                            .setInterpolator(OvershootInterpolator(2.2f))
                            .withEndAction {
                                ivMascot.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                            }
                            .start()
                    }
                    .start()
            }
            lastMascotRes = mascotRes
        }

        updateBreathingState(ivMascot, state)

        val desiredFlags = if (state.isTouchThrough) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        if (params.flags != desiredFlags) {
            params.flags = desiredFlags
            if (isAttached) runCatching { windowManager.updateViewLayout(root, params) }
        }

        val cue = state.currentCue
        val hideText = state.isMinimized || state.isSubtitleHidden

        if (hideText) {
            tvTrans.visibility = View.GONE
            tvOrig.visibility = View.GONE
        } else {
            val rawTrans = cue?.translatedText?.ifBlank { cue.originalText } ?: "سوبليفو AI — جاهز أستمع معك!"
            val rawOrig = cue?.originalText.orEmpty()

            val effectiveMaxLines = style.maxLines.coerceIn(2, 5)
            // Compute generous rolling character window based on font size & max lines
            val charsPerLineTrans = ((style.widthFraction * 360f) / (style.fontSizeSp * 0.56f)).roundToInt().coerceIn(22, 60)
            val maxCharsTrans = charsPerLineTrans * effectiveMaxLines
            val maxCharsOrig = 84

            val transText = if (settings.rollingTextEnabled) tailSubtitleText(rawTrans, maxCharsTrans) else rawTrans
            val origText = if (settings.rollingTextEnabled) tailSubtitleText(rawOrig, maxCharsOrig) else rawOrig

            tvTrans.ellipsize = if (settings.rollingTextEnabled) TextUtils.TruncateAt.START else TextUtils.TruncateAt.END
            tvOrig.ellipsize = if (settings.rollingTextEnabled) TextUtils.TruncateAt.START else TextUtils.TruncateAt.END

            tvTrans.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSizeSp)
            // Subtle alternating tint per sentence turn so back-to-back sentences pop cleanly
            val turnColor = if (cue != null && cue.id % 2L == 1L && style.textColorHex == 0xFFFFFFFFL) {
                Color.parseColor("#CCFBF1")
            } else {
                style.textColorHex.toInt()
            }
            tvTrans.setTextColor(turnColor)
            tvTrans.maxLines = effectiveMaxLines
            tvTrans.setLineSpacing(0f, style.lineSpacingMultiplier)
            tvTrans.typeface = when {
                style.isBold && style.isItalic -> Typeface.defaultFromStyle(Typeface.BOLD_ITALIC)
                style.isBold -> Typeface.DEFAULT_BOLD
                style.isItalic -> Typeface.defaultFromStyle(Typeface.ITALIC)
                else -> Typeface.DEFAULT
            }
            if (style.textShadowEnabled || isTextOnlyMode) {
                tvTrans.setShadowLayer(if (isTextOnlyMode) 8f else 4f, 0f, 2f, Color.BLACK)
                tvOrig.setShadowLayer(if (isTextOnlyMode) 6f else 2f, 0f, 1f, Color.BLACK)
            } else {
                tvTrans.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                tvOrig.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }

            if (transText != lastTransText) {
                lastTransText = transText
                if (cue?.isPartial == false) {
                    tvTrans.alpha = 0.72f
                    tvTrans.animate().alpha(1f).setDuration(110).start()
                } else {
                    tvTrans.alpha = 1f
                }
            }

            when (style.displayMode) {
                SubtitleDisplayMode.BILINGUAL -> {
                    tvTrans.visibility = View.VISIBLE
                    tvTrans.text = transText
                    tvOrig.visibility = if (origText.isNotBlank() && rawOrig != rawTrans) View.VISIBLE else View.GONE
                    tvOrig.text = origText
                    tvOrig.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.originalFontSizeSp)
                    tvOrig.setTextColor(style.originalTextColorHex.toInt())
                }
                SubtitleDisplayMode.TRANSLATION_ONLY -> {
                    tvTrans.visibility = View.VISIBLE
                    tvTrans.text = transText
                    tvOrig.visibility = View.GONE
                }
                SubtitleDisplayMode.ORIGINAL_ONLY -> {
                    tvTrans.visibility = View.VISIBLE
                    tvTrans.text = origText.ifBlank { transText }
                    tvOrig.visibility = View.GONE
                }
            }
        }

        if (!state.statusNotice.isNullOrBlank() && !state.isMinimized && !isTextOnlyMode) {
            tvNotice.visibility = View.VISIBLE
            tvNotice.text = state.statusNotice
        } else {
            tvNotice.visibility = View.GONE
        }

        val dm = context.resources.displayMetrics
        // Use explicit safe pixel width when minimized so scale/rotation/sleep badge NEVER clip half the mascot
        val collapsedSafeWidth = ((56f * scale + 32f) * density).roundToInt()
        val targetWidth = if (state.isMinimized) collapsedSafeWidth else (dm.widthPixels * style.widthFraction).roundToInt()
        val marginPx = (6 * density).roundToInt()
        val maxOffset = ((dm.widthPixels - targetWidth) / 2 - marginPx).coerceAtLeast(0)
        val clampedX = params.x.coerceIn(-maxOffset, maxOffset)
        if (params.width != targetWidth || params.x != clampedX) {
            params.width = targetWidth
            params.x = clampedX
            if (isAttached) runCatching { windowManager.updateViewLayout(root, params) }
        }
    }

    fun detach() {
        mainHandler.removeCallbacks(singleTapRunnable)
        mainHandler.removeCallbacks(hideBubbleRunnable)
        mainHandler.removeCallbacks(sleepCheckRunnable)
        breathingAnimator?.cancel()
        breathingAnimator = null
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        if (isAttached && rootView != null) {
            runCatching { windowManager.removeView(rootView) }
        }
        isAttached = false
        rootView = null
    }

    companion object {
        private const val DOUBLE_TAP_WINDOW_MS = 250L
        private const val BUBBLE_TIP_DURATION_MS = 3500L
        private const val IDLE_SLEEP_TIMEOUT_MS = 25_000L
        private const val SLEEP_CHECK_INTERVAL_MS = 4_000L
    }
}
