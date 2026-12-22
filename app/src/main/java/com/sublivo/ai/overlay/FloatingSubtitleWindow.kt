package com.sublivo.ai.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.sublivo.ai.R
import com.sublivo.ai.data.model.SubtitleDisplayMode
import com.sublivo.ai.data.model.SubtitleStyle
import kotlin.math.roundToInt

/**
 * Lightweight native WindowManager floating subtitle overlay featuring the interactive
 * Sublivo AI cartoon mascot companion right above YouTube and other Android apps.
 */
class FloatingSubtitleWindow(
    private val context: Context,
    private val onToggleMic: () -> Unit,
    private val onToggleMinimize: () -> Unit,
    private val onToggleLock: () -> Unit,
    private val onToggleHide: () -> Unit,
    private val onClose: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var headerRowView: LinearLayout? = null
    private var mascotView: ImageView? = null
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
            x = 0
            y = (dm.heightPixels * initialState.style.positionPreset.biasY).roundToInt()
        }
        layoutParams = params

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 4)
        }

        // Interactive cartoon mascot buddy on the floating overlay
        val mascotSizePx = (38 * density).roundToInt()
        val ivMascot = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(mascotSizePx, mascotSizePx).apply {
                marginEnd = (6 * density).roundToInt()
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.mascot_happy)
            contentDescription = "Sublivo mascot"
            setOnClickListener {
                // Playful bounce tap interaction & toggles minimize/expand
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                animate().scaleX(1.2f).scaleY(1.2f).setDuration(110).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }.start()
                onToggleMinimize()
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
                setOnClickListener { onClick() }
            }

        val micBtn = makeBtn("Toggle Microphone", android.R.drawable.ic_btn_speak_now, Color.parseColor("#00D4AA")) {
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onToggleMic()
        }
        micButtonView = micBtn
        controls.addView(micBtn)
        controls.addView(makeBtn("Text only mode", android.R.drawable.ic_menu_crop, Color.parseColor("#00D4AA")) {
            isTextOnlyMode = !isTextOnlyMode
            container.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            lastState?.let { render(it) }
        })
        controls.addView(makeBtn("Hide subtitles", android.R.drawable.ic_menu_view) { onToggleHide() })
        controls.addView(makeBtn("Lock position", android.R.drawable.ic_lock_lock) { onToggleLock() })
        controls.addView(makeBtn("Minimize", android.R.drawable.ic_menu_sort_by_size) { onToggleMinimize() })
        controls.addView(makeBtn("Close overlay", android.R.drawable.ic_menu_close_clear_cancel, Color.parseColor("#FF6B6B")) { onClose() })

        headerRow.addView(ivMascot)
        headerRow.addView(controls)

        val tvTranslated = TextView(context).apply {
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_ANY_RTL
            ellipsize = TextUtils.TruncateAt.END
            setPadding((6 * density).roundToInt(), 0, (6 * density).roundToInt(), 0)
        }
        val tvOriginal = TextView(context).apply {
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding((6 * density).roundToInt(), (3 * density).roundToInt(), (6 * density).roundToInt(), 0)
        }
        val tvNotice = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.parseColor("#FBBF24"))
            visibility = View.GONE
        }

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
                    if (!currentLocked && (kotlin.math.abs(dx) > tapSlopPx || kotlin.math.abs(dy) > tapSlopPx)) {
                        moved = true
                        params.x = startX + dx.roundToInt()
                        params.y = (startY + dy.roundToInt()).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && isTextOnlyMode) {
                        // Single quick tap on floating text restores full widget controls smoothly
                        isTextOnlyMode = false
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        lastState?.let { render(it) }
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
            render(initialState)
        }
    }

    fun render(state: OverlayState) {
        val now = System.currentTimeMillis()
        // Throttle rapid partial updates to ~12Hz max so WindowManager stays silky smooth at 60/120 FPS
        if (state.currentCue?.isPartial == true && now - lastRenderMs < 60L) return
        lastRenderMs = now
        val root = rootView ?: return
        val headerRow = headerRowView ?: return
        val params = layoutParams ?: return
        val ivMascot = mascotView ?: return
        val tvTrans = translatedView ?: return
        val tvOrig = originalView ?: return
        val tvNotice = noticeView ?: return
        lastState = state
        currentLocked = state.isLocked
        val isMicActive = com.sublivo.ai.service.SubtitleForegroundService.runState.value == com.sublivo.ai.data.model.SessionRunState.LISTENING
        micButtonView?.setColorFilter(if (isMicActive) Color.parseColor("#00D4AA") else Color.parseColor("#94A3B8"))
        val style: SubtitleStyle = state.style

        val density = context.resources.displayMetrics.density
        val pad = (style.paddingDp * density).roundToInt()

        if (isTextOnlyMode && !state.isMinimized) {
            headerRow.visibility = View.GONE
            root.background = null
            val thinPad = (6 * density).roundToInt()
            root.setPadding(thinPad, thinPad / 2, thinPad, thinPad / 2)
        } else {
            headerRow.visibility = View.VISIBLE
            val bgAlpha = (style.backgroundOpacity.coerceIn(0f, 1f) * 255).roundToInt()
            val baseColor = style.backgroundColorHex.toInt()
            val argbBg = Color.argb(bgAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            root.background = GradientDrawable().apply {
                setColor(argbBg)
                cornerRadius = style.cornerRadiusDp * density
                setStroke((1 * density).roundToInt(), Color.argb(75, 0, 212, 170))
            }
            root.setPadding(pad, (pad * 0.45f).roundToInt(), pad, (pad * 0.85f).roundToInt())
        }

        // Update interactive mascot mood right above other apps
        val mascotRes = when {
            !state.statusNotice.isNullOrBlank() && state.statusNotice.contains("فشل") -> R.drawable.mascot_oops
            !state.statusNotice.isNullOrBlank() -> R.drawable.mascot_alert
            state.isSubtitleHidden -> R.drawable.mascot_paused
            state.isMinimized -> R.drawable.mascot_sleeping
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
            val transText = cue?.translatedText?.ifBlank { cue.originalText } ?: "سوبليفو AI — جاهز أستمع معك!"
            val origText = cue?.originalText.orEmpty()

            tvTrans.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSizeSp)
            tvTrans.setTextColor(style.textColorHex.toInt())
            tvTrans.maxLines = style.maxLines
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
                tvTrans.alpha = 0.25f
                tvTrans.animate().alpha(1f).setDuration(140).start()
            }

            when (style.displayMode) {
                SubtitleDisplayMode.BILINGUAL -> {
                    tvTrans.visibility = View.VISIBLE
                    tvTrans.text = transText
                    tvOrig.visibility = if (origText.isNotBlank() && origText != transText) View.VISIBLE else View.GONE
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
        val targetWidth = if (state.isMinimized) WindowManager.LayoutParams.WRAP_CONTENT else (dm.widthPixels * style.widthFraction).roundToInt()
        if (params.width != targetWidth) {
            params.width = targetWidth
            if (isAttached) runCatching { windowManager.updateViewLayout(root, params) }
        }
    }

    fun detach() {
        if (isAttached && rootView != null) {
            runCatching { windowManager.removeView(rootView) }
        }
        isAttached = false
        rootView = null
    }
}
