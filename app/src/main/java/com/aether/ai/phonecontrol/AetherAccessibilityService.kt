package com.aether.ai.phonecontrol

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Native Android Accessibility Service enabling full phone control:
 * inspecting the live screen UI hierarchy, tapping, swiping, typing, opening apps,
 * and performing system actions.
 *
 * SAFETY: All callers in Aether's AgentOrchestrator route every phone-control tool
 * through ApprovalPolicyEngine with ActionDomain.PHONE_CONTROL, which ALWAYS requires
 * explicit user approval regardless of in-app No Approval / Few Approval settings.
 */
class AetherAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.let { pkg ->
            if (pkg.isNotBlank()) _activePackage.value = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun inspectCurrentScreen(): String {
        val root = rootInActiveWindow
            ?: return "Unable to inspect screen: no active accessibility window."
        val pkg = root.packageName?.toString() ?: _activePackage.value
        val lines = mutableListOf<String>()
        lines.add("Active App Package: $pkg")
        lines.add("Visible Interactive & Text Elements:")
        traverseNode(root, lines, depth = 0, maxItems = 75)
        return lines.joinToString("\n")
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int,
        maxItems: Int
    ) {
        if (node == null || depth > 14 || out.size >= maxItems) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val label = listOf(text, desc).filter { it.isNotBlank() }.distinct().joinToString(" / ")

        if (label.isNotBlank() || node.isClickable || node.isEditable) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val cx = rect.centerX()
            val cy = rect.centerY()
            val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val flags = buildList {
                if (node.isClickable) add("clickable")
                if (node.isEditable) add("editable")
                if (node.isScrollable) add("scrollable")
                if (node.isFocused) add("focused")
            }.joinToString(",")
            val flagStr = if (flags.isNotBlank()) " [$flags]" else ""
            val shownLabel = label.ifBlank { node.viewIdResourceName?.substringAfterLast('/') ?: "" }
            if (shownLabel.isNotBlank() || node.isEditable) {
                out.add("- <$cls>$flagStr \"${shownLabel.take(80)}\" @ ($cx,$cy)")
            }
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxItems) break
            traverseNode(node.getChild(i), out, depth + 1, maxItems)
        }
    }

    suspend fun tapAt(x: Float, y: Float): String = withContext(Dispatchers.Main) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = dispatchGestureSuspend(gesture)
        if (ok) "Tapped screen at (${x.toInt()}, ${y.toInt()})." else "Tap gesture failed or was cancelled."
    }

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 360L): String =
        withContext(Dispatchers.Main) {
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(100L, 2000L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val ok = dispatchGestureSuspend(gesture)
            if (ok) {
                "Swiped from (${x1.toInt()},${y1.toInt()}) to (${x2.toInt()},${y2.toInt()})."
            } else {
                "Swipe gesture failed."
            }
        }

    suspend fun clickByText(targetText: String): String = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext "No active screen window."
        val matches = root.findAccessibilityNodeInfosByText(targetText)
        val directMatch = matches?.firstOrNull() ?: findNodeByDescription(root, targetText)
        if (directMatch == null) {
            return@withContext "Could not find any element matching \"$targetText\" on screen."
        }
        var clickable: AccessibilityNodeInfo? = directMatch
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return@withContext "Clicked element matching \"$targetText\"."
        }
        val rect = Rect()
        directMatch.getBoundsInScreen(rect)
        tapAt(rect.centerX().toFloat(), rect.centerY().toFloat())
    }

    suspend fun typeText(text: String): String = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext "No active screen window."
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return@withContext "No focused or editable text field found on screen."
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) "Typed text into field." else "Failed to set text on the active input field."
    }

    fun performSystemAction(actionName: String): String {
        val code = when (actionName.uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> GLOBAL_ACTION_QUICK_SETTINGS
            "LOCK_SCREEN" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else -1
            "SCREENSHOT" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else -1
            else -> -1
        }
        if (code == -1) return "Unsupported system action: $actionName"
        val ok = performGlobalAction(code)
        return if (ok) "Executed system action: $actionName" else "System action $actionName failed."
    }

    private fun findNodeByDescription(node: AccessibilityNodeInfo?, needle: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString().orEmpty()
        val txt = node.text?.toString().orEmpty()
        if (desc.contains(needle, ignoreCase = true) || txt.contains(needle, ignoreCase = true)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findNodeByDescription(node.getChild(i), needle)
            if (found != null) return found
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val started = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            },
            null
        )
        if (!started) return false
        return withTimeoutOrNull(5_000L) { deferred.await() } ?: false
    }

    companion object {
        @Volatile
        var instance: AetherAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        fun openApp(context: Context, appQuery: String): String {
            val pm = context.packageManager
            // Try direct package launch first
            pm.getLaunchIntentForPackage(appQuery.trim())?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return "Opened app ($appQuery)."
            }

            // Fuzzy match installed launcher apps by display name
            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = pm.queryIntentActivities(launcherIntent, 0)
            val needle = appQuery.trim().lowercase()
            val match = apps.firstOrNull { ri ->
                val label = ri.loadLabel(pm).toString().lowercase()
                label == needle || label.contains(needle) || ri.activityInfo.packageName.lowercase().contains(needle)
            } ?: return "Could not find installed app matching \"$appQuery\"."

            val pkg = match.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: return "App \"$appQuery\" ($pkg) cannot be launched."

            context.startActivity(launch)
            return "Opened ${match.loadLabel(pm)} ($pkg)."
        }
    }
}
