package com.aether.ai.core.security

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aether.ai.MainActivity
import com.aether.ai.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PendingApproval(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String,
    val title: String,
    val details: String,
    val domain: ActionDomain,
    val isPhoneControl: Boolean,
    val reason: String,
    val createdAt: Long = System.currentTimeMillis()
)

object ApprovalQueueManager {
    private const val CHANNEL_ID = "aether_approvals"
    const val ACTION_APPROVE = "com.aether.ai.ACTION_APPROVE"
    const val ACTION_DENY = "com.aether.ai.ACTION_DENY"
    const val EXTRA_APPROVAL_ID = "approval_id"

    private val _pendingApprovals = MutableStateFlow<List<PendingApproval>>(emptyList())
    val pendingApprovals: StateFlow<List<PendingApproval>> = _pendingApprovals.asStateFlow()

    private val waiters = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        createChannel(context.applicationContext)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Action Approvals",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Approval prompts for Phone Control and sensitive AI assistant actions"
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    suspend fun requestApproval(
        toolName: String,
        title: String,
        details: String,
        domain: ActionDomain,
        reason: String,
        timeoutMs: Long = 120_000L
    ): Boolean {
        val request = PendingApproval(
            toolName = toolName,
            title = title,
            details = details,
            domain = domain,
            isPhoneControl = domain == ActionDomain.PHONE_CONTROL,
            reason = reason
        )
        val deferred = CompletableDeferred<Boolean>()
        waiters[request.id] = deferred
        _pendingApprovals.value = _pendingApprovals.value + request

        showApprovalNotification(request)

        val result = withTimeoutOrNull(timeoutMs) {
            deferred.await()
        } ?: false

        cleanup(request.id)
        return result
    }

    fun resolve(approvalId: String, approved: Boolean) {
        waiters.remove(approvalId)?.complete(approved)
        cleanup(approvalId)
    }

    fun denyAll() {
        val ids = waiters.keys.toList()
        ids.forEach { id ->
            waiters.remove(id)?.complete(false)
            cleanup(id)
        }
    }

    private fun cleanup(approvalId: String) {
        waiters.remove(approvalId)
        _pendingApprovals.value = _pendingApprovals.value.filterNot { it.id == approvalId }
        appContext?.let { ctx ->
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(approvalId.hashCode())
        }
    }

    private fun showApprovalNotification(request: PendingApproval) {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = PendingIntent.getActivity(
            ctx,
            request.id.hashCode(),
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val approveIntent = PendingIntent.getBroadcast(
            ctx,
            (request.id + "_ok").hashCode(),
            Intent(ctx, ApprovalActionReceiver::class.java).apply {
                action = ACTION_APPROVE
                putExtra(EXTRA_APPROVAL_ID, request.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val denyIntent = PendingIntent.getBroadcast(
            ctx,
            (request.id + "_no").hashCode(),
            Intent(ctx, ApprovalActionReceiver::class.java).apply {
                action = ACTION_DENY
                putExtra(EXTRA_APPROVAL_ID, request.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prefix = if (request.isPhoneControl) "[PHONE CONTROL] " else "[APPROVAL] "
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aether_tile)
            .setContentTitle(prefix + request.title)
            .setContentText(request.details)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${request.details}\n\n${request.reason}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .addAction(0, "Approve", approveIntent)
            .addAction(0, "Deny", denyIntent)
            .build()

        runCatching { nm.notify(request.id.hashCode(), notification) }
    }
}

class ApprovalActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ApprovalQueueManager.EXTRA_APPROVAL_ID) ?: return
        when (intent.action) {
            ApprovalQueueManager.ACTION_APPROVE -> ApprovalQueueManager.resolve(id, true)
            ApprovalQueueManager.ACTION_DENY -> ApprovalQueueManager.resolve(id, false)
        }
    }
}
