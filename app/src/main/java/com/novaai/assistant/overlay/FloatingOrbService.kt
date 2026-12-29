package com.novaai.assistant.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Upgraded Floating Orb Overlay:
 * - Android 14/15 safe FGS start (uses SPECIAL_USE so it never throws SecurityException without mic)
 * - Magnetic edge-snapping when released after dragging
 * - Tap opens a sleek quick-action floating dock: Mic / Numbers / Back / App / Close
 * - Double-tap opens Nova AI directly
 * - Real-time companion aura ring & numbered screen tap badges
 */
class FloatingOrbService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var dockView: View? = null
    private var badgeViews: MutableList<View> = mutableListOf()
    private var lastTapMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        createBubble()
        observeState()
        _running.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        hideDock()
        removeBadges()
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        serviceScope.cancel()
        _running.value = false
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBubble() {
        val app = application as NovaApplication
        val density = resources.displayMetrics.density
        val sizePx = (74 * density).toInt()
        val ringPad = (5 * density).toInt()

        val root = FrameLayout(this)
        val ringBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#D9070B14"))
            setStroke((3 * density).toInt(), Color.parseColor("#22D3EE"))
        }
        root.background = ringBg
        root.elevation = 18 * density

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
        root.addView(
            imageView,
            FrameLayout.LayoutParams(sizePx - ringPad * 2, sizePx - ringPad * 2).apply {
                gravity = Gravity.CENTER
            }
        )

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - sizePx - (14 * density).toInt()).coerceAtLeast(0)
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
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        hideDock()
                    }
                    val maxX = resources.displayMetrics.widthPixels - sizePx
                    val maxY = resources.displayMetrics.heightPixels - sizePx
                    params.x = (initialX + dx).coerceIn(0, maxX)
                    params.y = (initialY + dy).coerceIn(0, maxY)
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        handleBubbleTap()
                    } else {
                        snapToNearestEdge(root, params, sizePx, density)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = root
        runCatching { windowManager.addView(root, params) }
    }

    private fun snapToNearestEdge(view: View, params: WindowManager.LayoutParams, sizePx: Int, density: Float) {
        val screenW = resources.displayMetrics.widthPixels
        val margin = (10 * density).toInt()
        val targetX = if (params.x + sizePx / 2 < screenW / 2) margin else (screenW - sizePx - margin).coerceAtLeast(margin)
        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun handleBubbleTap() {
        val now = System.currentTimeMillis()
        if (now - lastTapMs < 320L) {
            hideDock()
            openMainApp()
        } else {
            if (dockView != null) hideDock() else showDock()
        }
        lastTapMs = now
    }

    private fun showDock() {
        hideDock()
        val app = application as NovaApplication
        val bp = bubbleParams ?: return
        val density = resources.displayMetrics.density

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 26 * density
                setColor(Color.parseColor("#EB0A0F1D"))
                setStroke((1.5f * density).toInt(), Color.parseColor("#5522D3EE"))
            }
            elevation = 20 * density
        }

        fun addChip(label: String, tint: String = "#F3F7FF", action: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.parseColor(tint))
                setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
                setOnClickListener {
                    action()
                    hideDock()
                }
            }
            bar.addView(tv)
        }

        addChip("🎤 Talk", "#22D3EE") {
            if (app.liveEngine.isConnected()) app.liveEngine.stopSession()
            else if (app.prefs.getApiKey().isNotBlank()) app.liveEngine.startSession()
            else app.liveEngine.startQuickVoiceCommand()
        }
        if (app.screenBridge.isSupported()) {
            addChip(if (app.screenBridge.numbersVisible.value) "Hide #" else "# Tap", "#10B981") {
                app.screenBridge.setNumberOverlay(!app.screenBridge.numbersVisible.value)
            }
            addChip("◀ Back") { app.screenBridge.goBack() }
        }
        addChip("App") { openMainApp() }
        addChip("✕", "#F43F5E") { stopSelf() }

        val dockLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (12 * density).toInt()
            y = (bp.y + (84 * density).toInt()).coerceAtMost(resources.displayMetrics.heightPixels - (120 * density).toInt())
        }

        dockView = bar
        runCatching { windowManager.addView(bar, dockLp) }
    }

    private fun hideDock() {
        dockView?.let { runCatching { windowManager.removeView(it) } }
        dockView = null
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun observeState() {
        val app = application as NovaApplication
        serviceScope.launch {
            app.prefs.selectedCompanionId.collectLatest { id ->
                val root = bubbleView as? FrameLayout ?: return@collectLatest
                val img = root.getChildAt(0) as? ImageView ?: return@collectLatest
                img.setImageResource(CompanionPreset.byId(id).drawableRes)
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
                    else -> Color.parseColor("#22D3EE")
                }
                bg.setStroke((3.5f * density).toInt(), color)
            }
        }
        serviceScope.launch {
            combine(
                app.screenBridge.activeNumberedNodes,
                app.screenBridge.numbersVisible
            ) { nodes, visible -> nodes to visible }.collectLatest { (nodes, visible) ->
                if (visible && nodes.isNotEmpty()) showBadges(nodes) else removeBadges()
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
            runCatching {
                windowManager.addView(tv, lp)
                badgeViews.add(tv)
            }
        }
    }

    private fun removeBadges() {
        badgeViews.forEach { runCatching { windowManager.removeView(it) } }
        badgeViews.clear()
    }

    private fun buildNotification(): Notification {
        val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_overlay),
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText("Tap floating orb for quick actions, double-tap to open Nova.")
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
