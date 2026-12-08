package com.seansun.shentiejingsuan.metro

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.seansun.shentiejingsuan.MainActivity
import kotlin.math.abs

/**
 * 乘车页顶置同屏融合领航胶囊（基于 AccessibilityService 原生 TYPE_ACCESSIBILITY_OVERLAY，零额外悬浮窗权限）：
 * - 仅在「Metro 大都会 / 上海交通卡 / 随申行」处于前台时显示在顶部；
 * - 对码正确时常亮深翠绿，拿错码时立即变红高亮预警，左/右滑可临时隐藏；
 * - 切出乘车 App 毫秒级自动移除，绝不残留。
 */
class ShenTieRideHudOverlay(private val service: AccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var textView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    @Volatile
    private var isAdded = false
    private var dismissedThisSession = false

    fun isCurrentlyShowing(): Boolean = isAdded
    private var lastText: String = ""
    private var lastBgColor: Int = 0

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isAdded) return
            if (!hasVisibleTransitWindow()) {
                hideImmediate(resetDismiss = true)
            } else {
                mainHandler.postDelayed(this, 1500L)
            }
        }
    }

    fun showOrUpdate(text: String, isMismatchAlert: Boolean, isPassMode: Boolean) {
        mainHandler.post {
            if (dismissedThisSession) return@post
            val bgColor = when {
                isMismatchAlert -> Color.parseColor("#DC2626") // 拿错码醒目红
                isPassMode -> Color.parseColor("#065F46")      // 计次票深翠绿
                else -> Color.parseColor("#1E40AF")            // 普通码深宝石蓝
            }
            ensureCreated()
            val rv = rootView ?: return@post
            val tv = textView ?: return@post
            val wm = windowManager ?: return@post
            val lp = layoutParams ?: return@post

            if (text != lastText) {
                tv.text = text
                lastText = text
            }
            if (bgColor != lastBgColor) {
                rv.background = createCapsuleBackground(bgColor, isMismatchAlert)
                lastBgColor = bgColor
            }

            if (!isAdded) {
                runCatching {
                    wm.addView(rv, lp)
                    isAdded = true
                    mainHandler.removeCallbacks(watchdogRunnable)
                    mainHandler.postDelayed(watchdogRunnable, 1500L)
                }
            }
        }
    }

    fun hideImmediate(resetDismiss: Boolean) {
        mainHandler.post {
            if (resetDismiss) dismissedThisSession = false
            mainHandler.removeCallbacks(watchdogRunnable)
            if (isAdded) {
                runCatching { windowManager?.removeViewImmediate(rootView) }
                isAdded = false
            }
        }
    }

    fun hasVisibleTransitWindow(): Boolean {
        runCatching {
            for (win in service.windows) {
                val pkg = win.root?.packageName?.toString() ?: continue
                if (pkg in MetroQuickLauncher.METRO_PACKAGES) return true
            }
        }
        val activePkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return activePkg != null && activePkg in MetroQuickLauncher.METRO_PACKAGES
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureCreated() {
        if (rootView != null) return
        val ctx = service.applicationContext
        windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
            elevation = dp(ctx, 6).toFloat()
        }

        val tv = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        container.addView(
            tv,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        var downX = 0f
        var downY = 0f
        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - downX)
                    val dy = abs(event.rawY - downY)
                    if (dx > dp(ctx, 48) || dy > dp(ctx, 36)) {
                        dismissedThisSession = true
                        hideImmediate(resetDismiss = false)
                    } else if (dx < dp(ctx, 12) && dy < dp(ctx, 12)) {
                        runCatching {
                            ctx.startActivity(
                                Intent(ctx, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            )
                        }
                    }
                    true
                }
                else -> false
            }
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(ctx, 44)
        }

        rootView = container
        textView = tv
        layoutParams = lp
    }

    private fun createCapsuleBackground(bgColor: Int, isAlert: Boolean): GradientDrawable {
        val ctx = service.applicationContext
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, 22).toFloat()
            setColor(bgColor)
            setStroke(dp(ctx, if (isAlert) 2 else 1), if (isAlert) Color.parseColor("#FEF08A") else Color.parseColor("#66FFFFFF"))
        }
    }

    private fun dp(context: Context, value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
