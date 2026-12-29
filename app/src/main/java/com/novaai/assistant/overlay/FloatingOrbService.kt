package com.novaai.assistant.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.novaai.assistant.MainActivity
import com.novaai.assistant.NovaApplication
import com.novaai.assistant.R
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.ScreenNodeInfo
import com.novaai.assistant.core.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Floating draggable 3D orb companion bubble rendered over other apps.
 * - Single tap: start/stop Live Voice session
 * - Long press / double tap: open Nova AI main app
 * - Also renders numbered overlay badges when "show numbers" is active on sideload flavor.
 */
class FloatingOrbService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var badgeViews: MutableList<View> = mutableListOf()
    private var lastTapMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        createBubble()
        observeState()
        _running.value = true
    }

    override fun onDestroy() {
        removeBadges()
        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        bubbleView = null
        serviceScope.cancel()
        _running.value = false
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBubble() {
        val app = application as NovaApplication
        val density = resources.displayMetrics.density
        val sizePx = (78 * density).toInt()
        val ringPad = (5 * density).toInt()

        val root = FrameLayout(this)
        val ringBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#CC070B14"))
            setStroke((3 * density).toInt(), Color.parseColor("#22D3EE"))
        }
        root.background = ringBg
        root.elevation = 16 * density

        val imageView = ImageView(this).apply {
            val preset = CompanionPreset.byId(app.prefs.getCompanionId())
            setImageResource(preset.drawableRes)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        val innerParams = FrameLayout.LayoutParams(sizePx - ringPad * 2, sizePx - ringPad * 2).apply {
            gravity = Gravity.CENTER
        }
        root.addView(imageView, innerParams)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - sizePx - (18 * density).toInt()).coerceAtLeast(0)
            y = (resources.displayMetrics.heightPixels * 0.34f).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager.updateViewLayout(root, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) handleBubbleTap()
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = root
        windowManager.addView(root, params)
    }

    private fun handleBubbleTap() {
        val now = System.currentTimeMillis()
        val app = application as NovaApplication
        if (now - lastTapMs < 350L) {
            // Double tap opens full app
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        } else {
            // Single tap toggles Live Voice
            if (app.liveEngine.isConnected()) {
                app.liveEngine.stopSession()
            } else {
                app.liveEngine.startSession()
            }
        }
        lastTapMs = now
    }

    private fun observeState() {
        val app = application as NovaApplication
        serviceScope.launch {
            app.prefs.selectedCompanionId.collectLatest { id ->
                val root = bubbleView as? FrameLayout ?: return@collectLatest
                val img = root.getChildAt(0) as? ImageView ?: return@collectLatest
                val preset = CompanionPreset.byId(id)
                img.setImageResource(preset.drawableRes)
            }
        }
        serviceScope.launch {
            app.liveEngine.voiceState.collectLatest { state ->
                val root = bubbleView ?: return@collectLatest
                val bg = root.background as? GradientDrawable ?: return@collectLatest
                val density = resources.displayMetrics.density
                val preset = CompanionPreset.byId(app.prefs.getCompanionId())
                val color = when (state) {
                    VoiceState.SPEAKING -> preset.accentHex.toInt()
                    VoiceState.LISTENING -> Color.parseColor("#10B981")
                    VoiceState.THINKING -> Color.parseColor("#A78BFA")
                    VoiceState.ERROR -> Color.parseColor("#F43F5E")
                    else -> Color.parseColor("#475569")
                }
                bg.setStroke((3.5f * density).toInt(), color)
            }
        }
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                app.screenBridge.activeNumberedNodes,
                app.screenBridge.numbersVisible
            ) { nodes, visible -> nodes to visible }.collectLatest { (nodes, visible) ->
                if (visible && nodes.isNotEmpty()) {
                    showBadges(nodes)
                } else {
                    removeBadges()
                }
            }
        }
    }

    private fun showBadges(nodes: List<ScreenNodeInfo>) {
        removeBadges()
        val density = resources.displayMetrics.density
        val size = (24 * density).toInt()
        for (node in nodes.take(36)) {
            val tv = TextView(this).apply {
                text = node.number.toString()
                setTextColor(Color.WHITE)
                textSize = 11f
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#E60EA5E9"))
                    setStroke((1.5f * density).toInt(), Color.WHITE)
                }
            }
            val lp = WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (node.left + 4).coerceAtLeast(0)
                y = (node.top - size / 3).coerceAtLeast(0)
            }
            try {
                windowManager.addView(tv, lp)
                badgeViews.add(tv)
            } catch (_: Throwable) {
            }
        }
    }

    private fun removeBadges() {
        badgeViews.forEach {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        badgeViews.clear()
    }

    private fun buildNotification(): Notification {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_overlay),
                NotificationManager.IMPORTANCE_LOW
            )
            mgr.createNotificationChannel(channel)
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText(getString(R.string.notification_overlay_text))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "nova_overlay_channel"
        private const val NOTIFICATION_ID = 7001

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
