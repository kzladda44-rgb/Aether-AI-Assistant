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
 * System overlay service providing:
 * 1. Draggable Cosmic Orb / Edge Gesture Trigger accessible over any app (tap, double-tap, or drag/swipe).
 * 2. Live floating Approval Banner so Phone Control actions can be approved or denied right over any app.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var windowManager: WindowManager
    private var orbView: View? = null
    private var approvalBannerView: View? = null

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
            attachCosmicOrb()
            observeApprovals()
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCosmicOrb() {
        if (orbView != null) return
        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()

        val orb = TextView(this).apply {
            text = "○"
            textSize = 20f
            setTextColor(Color.parseColor("#FFF5F5F7"))
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#E616161E"), Color.parseColor("#E6242236"))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((1.2f * density).toInt(), Color.parseColor("#55FFFFFF"))
            }
            elevation = 16f
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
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
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(orb, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val swipeLeftDist = touchX - event.rawX
                    if (!moved || swipeLeftDist > 90 * density) {
                        // Tap or edge swipe inward wakes Aether voice/chat!
                        wakeAssistantUi(trigger = if (moved) "edge_swipe" else "floating_orb")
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

    private fun observeApprovals() {
        scope.launch {
            ApprovalQueueManager.pendingApprovals.collectLatest { list ->
                val top = list.firstOrNull()
                if (top == null) {
                    removeApprovalBanner()
                } else {
                    showApprovalBanner(top)
                }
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
                setColor(Color.parseColor("#F5121217"))
                cornerRadius = 20 * density
                setStroke(
                    (1 * density).toInt(),
                    Color.parseColor(if (approval.isPhoneControl) "#88FBBF24" else "#44FFFFFF")
                )
            }
        }

        val badge = TextView(this).apply {
            text = if (approval.isPhoneControl) "PHONE CONTROL APPROVAL" else "ACTION APPROVAL"
            textSize = 11f
            setTextColor(Color.parseColor(if (approval.isPhoneControl) "#FFFBBF24" else "#FF8E7CFF"))
        }

        val titleView = TextView(this).apply {
            text = approval.title
            textSize = 15f
            setTextColor(Color.parseColor("#FFF4F4F6"))
            setPadding(0, (6 * density).toInt(), 0, (4 * density).toInt())
        }

        val detailView = TextView(this).apply {
            text = approval.details
            textSize = 13f
            setTextColor(Color.parseColor("#FF9A9AA8"))
            setPadding(0, 0, 0, (12 * density).toInt())
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val denyBtn = Button(this).apply {
            text = "Deny"
            setTextColor(Color.parseColor("#FFF4F4F6"))
            setBackgroundColor(Color.parseColor("#FF22222C"))
            setOnClickListener { ApprovalQueueManager.resolve(approval.id, false) }
        }

        val approveBtn = Button(this).apply {
            text = "Approve"
            setTextColor(Color.parseColor("#FF09090B"))
            setBackgroundColor(Color.parseColor(if (approval.isPhoneControl) "#FFFBBF24" else "#FFF5F5F7"))
            setOnClickListener { ApprovalQueueManager.resolve(approval.id, true) }
        }

        btnRow.addView(denyBtn)
        btnRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams((10 * density).toInt(), 1) })
        btnRow.addView(approveBtn)

        card.addView(badge)
        card.addView(titleView)
        card.addView(detailView)
        card.addView(btnRow)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (48 * density).toInt()
        }

        runCatching {
            windowManager.addView(card, params)
            approvalBannerView = card
        }
    }

    private fun removeApprovalBanner() {
        approvalBannerView?.let { v ->
            runCatching { windowManager.removeView(v) }
            approvalBannerView = null
        }
    }

    private fun wakeAssistantUi(trigger: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("wake_trigger", trigger)
            putExtra("auto_listen", true)
        }
        startActivity(intent)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Assistant Orb",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aether_tile)
            .setContentTitle("Aether Orb Active")
            .setContentText("Tap or swipe the floating orb anytime to summon your assistant.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        orbView?.let { runCatching { windowManager.removeView(it) } }
        removeApprovalBanner()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "aether_floating_orb"
        const val NOTIFICATION_ID = 4203
    }
}
