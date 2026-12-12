package com.aether.ai.phonecontrol

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.aether.ai.AetherApplication
import com.aether.ai.MainActivity
import com.aether.ai.R
import com.aether.ai.core.security.ApprovalQueueManager
import com.aether.ai.core.security.PendingApproval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Stark Floating HUD Overlay Service:
 * 1. Draggable Arc Reactor Floating Orb accessible over any app (tap or swipe to summon J.A.R.V.I.S. Live!).
 * 2. Real-time Stark Action HUD Pill showing live multi-step phone automation over other apps with 1-tap STOP!
 * 3. Floating approval banner if user opts into Balanced / Always Ask approval mode.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var windowManager: WindowManager
    private var orbView: View? = null
    private var approvalBannerView: View? = null
    private var liveActionPillView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (Settings.canDrawOverlays(this)) {
            attachArcReactorOrb()
            observeApprovals()
            observeLiveAgentStatus()
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachArcReactorOrb() {
        if (orbView != null) return
        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()

        val orb = TextView(this).apply {
            text = "◎"
            textSize = 22f
            setTextColor(Color.parseColor("#FF00E5FF"))
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#E6030712"), Color.parseColor("#E60B1A33"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((1.5f * density).toInt(), Color.parseColor("#AA00E5FF"))
            }
            elevation = 16f
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * density).toInt()
            y = (280 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x; initialY = params.y; touchX = event.rawX; touchY = event.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initialX + dx; params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(orb, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val swipeLeftDist = touchX - event.rawX
                    if (!moved || swipeLeftDist > 90 * density) {
                        wakeJarvis(if (moved) "edge_swipe" else "floating_orb")
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(orb, params)
            orbView = orb
        }
    }

    private fun observeLiveAgentStatus() {
        val orchestrator = (application as? AetherApplication)?.container?.orchestrator ?: return
        scope.launch {
            orchestrator.status.collectLatest { st ->
                if (st.isBusy && st.stepDescription.isNotBlank()) {
                    showLiveActionPill(st.stepDescription)
                } else {
                    removeLiveActionPill()
                }
            }
        }
    }

    private fun showLiveActionPill(stepText: String) {
        removeLiveActionPill()
        if (!Settings.canDrawOverlays(this)) return

        val density = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB060D1C"))
                cornerRadius = 26 * density
                setStroke((1.2f * density).toInt(), Color.parseColor("#9900E5FF"))
            }
        }

        val label = TextView(this).apply {
            text = "J.A.R.V.I.S. • $stepText"
            textSize = 12.5f
            setTextColor(Color.parseColor("#FFE6F9FF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val stopBtn = TextView(this).apply {
            text = "STOP"
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CCEF4444"))
                cornerRadius = 14 * density
            }
            setOnClickListener {
                (application as? AetherApplication)?.container?.orchestrator?.requestEmergencyStop()
                ApprovalQueueManager.denyAll()
                removeLiveActionPill()
            }
        }

        row.addView(label)
        row.addView(stopBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (36 * density).toInt()
        }

        runCatching {
            windowManager.addView(row, params)
            liveActionPillView = row
        }
    }

    private fun removeLiveActionPill() {
        liveActionPillView?.let { runCatching { windowManager.removeView(it) } }
        liveActionPillView = null
    }

    private fun observeApprovals() {
        scope.launch {
            ApprovalQueueManager.pendingApprovals.collectLatest { list ->
                val top = list.firstOrNull()
                if (top == null) removeApprovalBanner() else showApprovalBanner(top)
            }
        }
    }

    private fun showApprovalBanner(approval: PendingApproval) {
        removeApprovalBanner()
        if (!Settings.canDrawOverlays(this)) return
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5070E1D"))
                cornerRadius = 18 * density
                setStroke((1.2f * density).toInt(), Color.parseColor("#AA00E5FF"))
            }
        }

        card.addView(TextView(this).apply {
            text = "J.A.R.V.I.S. CONFIRMATION"
            textSize = 11f
            setTextColor(Color.parseColor("#FF00E5FF"))
        })
        card.addView(TextView(this).apply {
            text = approval.title
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
        })
        card.addView(TextView(this).apply {
            text = approval.details
            textSize = 13f
            setTextColor(Color.parseColor("#FF94A3B8"))
            setPadding(0, 0, 0, (12 * density).toInt())
        })

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        btnRow.addView(Button(this).apply {
            text = "Deny"; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#FF1E293B"))
            setOnClickListener { ApprovalQueueManager.resolve(approval.id, false) }
        })
        btnRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams((10 * density).toInt(), 1) })
        btnRow.addView(Button(this).apply {
            text = "Approve"; setTextColor(Color.BLACK); setBackgroundColor(Color.parseColor("#FF00E5FF"))
            setOnClickListener { ApprovalQueueManager.resolve(approval.id, true) }
        })
        card.addView(btnRow)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (86 * density).toInt()
        }

        runCatching { windowManager.addView(card, params); approvalBannerView = card }
    }

    private fun removeApprovalBanner() {
        approvalBannerView?.let { runCatching { windowManager.removeView(it) } }
        approvalBannerView = null
    }

    private fun wakeJarvis(trigger: String) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("wake_trigger", trigger)
            putExtra("auto_listen", true)
        })
    }

    private fun overlayWindowType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "J.A.R.V.I.S. Floating HUD", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aether_tile)
            .setContentTitle("J.A.R.V.I.S. HUD Active")
            .setContentText("Tap the floating Arc Orb anytime to speak live with J.A.R.V.I.S.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        orbView?.let { runCatching { windowManager.removeView(it) } }
        removeApprovalBanner()
        removeLiveActionPill()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "aether_floating_orb"
        const val NOTIFICATION_ID = 4203
    }
}
