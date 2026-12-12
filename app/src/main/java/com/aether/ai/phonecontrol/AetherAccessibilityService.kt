package com.aether.ai.phonecontrol

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aether.ai.domain.llm.InlineImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PhoneScreenObservation(
    val activePackage: String,
    val hierarchySummary: String,
    val screenshotPath: String = "",
    val inlineImage: InlineImage? = null
)

/**
 * Full-Power J.A.R.V.I.S. Android Accessibility Engine:
 * - Numbered UI element inspection (`#0`, `#1`...) with exact bounding box hit targets
 * - Real Android 11+ Visual Screen Capture (`takeScreenshot`) fed directly into Gemini Vision
 * - Smart typing with Clipboard + ACTION_PASTE fallback (works in WhatsApp, Chrome, Instagram, YouTube!)
 * - Resolution-independent scrolling, gestures, taps, app launching, and system navigation
 */
class AetherAccessibilityService : AccessibilityService() {

    private val lastElementsMap = ConcurrentHashMap<Int, Rect>()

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
            ?: return "Screen unavailable: no active window detected."
        val pkg = root.packageName?.toString() ?: _activePackage.value
        lastElementsMap.clear()
        val lines = mutableListOf<String>()
        val dm = resources.displayMetrics
        lines.add("Active App: $pkg (Screen: ${dm.widthPixels}x${dm.heightPixels})")
        lines.add("Visible Elements (use #id with phone_tap_element or text with phone_click_text):")
        var counter = 0
        traverseNode(root, lines, depth = 0, maxItems = 75) { rect ->
            val id = counter++
            lastElementsMap[id] = rect
            id
        }
        return lines.joinToString("\n")
    }

    suspend fun seePhoneScreen(includeScreenshot: Boolean = true): PhoneScreenObservation {
        val summary = inspectCurrentScreen()
        val pkg = rootInActiveWindow?.packageName?.toString() ?: _activePackage.value
        var snapPath = ""
        var inlineImg: InlineImage? = null

        if (includeScreenshot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bitmap = captureScreenBitmapApi30()
            if (bitmap != null) {
                val scaled = scaleBitmap(bitmap, 900)
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
                val jpeg = baos.toByteArray()
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()

                val dir = File(filesDir, "browser_snapshots").apply { mkdirs() }
                val outFile = File(dir, "phone_${System.currentTimeMillis()}.jpg")
                withContext(Dispatchers.IO) { outFile.writeBytes(jpeg) }
                snapPath = outFile.absolutePath
                inlineImg = InlineImage(
                    mimeType = "image/jpeg",
                    base64Data = Base64.encodeToString(jpeg, Base64.NO_WRAP),
                    label = "Live Phone Screen ($pkg)"
                )
            }
        }

        return PhoneScreenObservation(
            activePackage = pkg,
            hierarchySummary = summary,
            screenshotPath = snapPath,
            inlineImage = inlineImg
        )
    }

    private suspend fun captureScreenBitmapApi30(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val deferred = CompletableDeferred<Bitmap?>()
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val bmp = runCatching {
                            val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                            val sw = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            screenshot.hardwareBuffer.close()
                            sw
                        }.getOrNull()
                        deferred.complete(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        deferred.complete(null)
                    }
                }
            )
        }.onFailure { deferred.complete(null) }
        return withTimeoutOrNull(4_000L) { deferred.await() }
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int,
        maxItems: Int,
        allocateId: (Rect) -> Int
    ) {
        if (node == null || depth > 16 || out.size >= maxItems) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString()?.trim().orEmpty() else ""
        val label = listOf(text, desc, hint).filter { it.isNotBlank() }.distinct().joinToString(" / ")

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val hasArea = rect.width() > 4 && rect.height() > 4

        if (hasArea && (label.isNotBlank() || node.isClickable || node.isEditable)) {
            val id = allocateId(rect)
            val cx = rect.centerX()
            val cy = rect.centerY()
            val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val flags = buildList {
                if (node.isClickable) add("click")
                if (node.isEditable) add("input")
                if (node.isScrollable) add("scroll")
                if (node.isFocused) add("focused")
            }.joinToString(",")
            val flagStr = if (flags.isNotBlank()) " [$flags]" else ""
            val shown = label.ifBlank { node.viewIdResourceName?.substringAfterLast('/') ?: "" }
            if (shown.isNotBlank() || node.isEditable) {
                out.add("#$id <$cls>$flagStr \"${shown.take(75)}\" @ ($cx,$cy)")
            }
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxItems) break
            traverseNode(node.getChild(i), out, depth + 1, maxItems, allocateId)
        }
    }

    suspend fun tapElementById(elementId: Int): String {
        val rect = lastElementsMap[elementId]
            ?: return "Element #$elementId not found in last screen scan. Call phone_see_screen first."
        val res = tapAt(rect.centerX().toFloat(), rect.centerY().toFloat())
        delay(650)
        return "$res\n\nUpdated Screen:\n${inspectCurrentScreen()}"
    }

    suspend fun tapAt(x: Float, y: Float): String = withContext(Dispatchers.Main) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = dispatchGestureSuspend(gesture)
        if (ok) "Tapped (${x.toInt()}, ${y.toInt()})." else "Tap gesture failed."
    }

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350L): String =
        withContext(Dispatchers.Main) {
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(120L, 1800L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val ok = dispatchGestureSuspend(gesture)
            delay(500)
            if (ok) "Swiped (${x1.toInt()},${y1.toInt()}) -> (${x2.toInt()},${y2.toInt()})." else "Swipe failed."
        }

    suspend fun scrollScreen(direction: String): String {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val res = when (direction.lowercase()) {
            "up" -> swipe(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.78f, 380L)
            "left" -> swipe(w * 0.82f, h * 0.5f, w * 0.18f, h * 0.5f, 340L)
            "right" -> swipe(w * 0.18f, h * 0.5f, w * 0.82f, h * 0.5f, 340L)
            else -> swipe(w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f, 380L) // scroll down
        }
        return "$res\n\nUpdated Screen:\n${inspectCurrentScreen()}"
    }

    suspend fun clickByText(targetText: String): String = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext "No active screen window."
        val matches = root.findAccessibilityNodeInfosByText(targetText)
        val directMatch = matches?.firstOrNull() ?: findNodeByDescription(root, targetText)
            ?: return@withContext "Could not find \"$targetText\" on screen.\n\nCurrent Screen:\n${inspectCurrentScreen()}"

        var clickable: AccessibilityNodeInfo? = directMatch
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        val clicked = if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            true
        } else {
            val rect = Rect()
            directMatch.getBoundsInScreen(rect)
            tapAt(rect.centerX().toFloat(), rect.centerY().toFloat()).startsWith("Tapped")
        }
        delay(650)
        if (clicked) {
            "Clicked \"$targetText\".\n\nUpdated Screen:\n${inspectCurrentScreen()}"
        } else {
            "Failed to click \"$targetText\"."
        }
    }

    suspend fun typeText(text: String, submit: Boolean = false): String = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow ?: return@withContext "No active screen window."
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return@withContext "No editable text box found on screen. Tap the search/message input box first."

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        delay(180)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        // Fallback: Clipboard + ACTION_PASTE (essential for WhatsApp, Chrome, Instagram, etc.)
        if (!ok) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("JARVIS", text))
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (ok && submit) {
            delay(250)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
        }
        delay(450)
        if (ok) "Typed \"$text\"." else "Could not type into field."
    }

    suspend fun performSystemAction(actionName: String): String {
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
        delay(550)
        return if (ok) "Executed $actionName." else "System action $actionName failed."
    }

    private fun findNodeByDescription(node: AccessibilityNodeInfo?, needle: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString().orEmpty()
        val txt = node.text?.toString().orEmpty()
        if (desc.contains(needle, ignoreCase = true) || txt.contains(needle, ignoreCase = true)) return node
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

    private fun scaleBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val started = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { deferred.complete(true) }
                override fun onCancelled(gestureDescription: GestureDescription?) { deferred.complete(false) }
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

        suspend fun openAppAndObserve(context: Context, appQuery: String): String {
            val launchResult = openApp(context, appQuery)
            if (!launchResult.startsWith("Opened")) return launchResult
            delay(1300) // Wait for Android app launch transition!
            val svc = instance
            return if (svc != null) {
                "$launchResult\n\nLive Screen:\n${svc.inspectCurrentScreen()}"
            } else {
                "$launchResult (Note: Enable J.A.R.V.I.S. Accessibility Service in Core → Phone Control to also tap/type inside apps.)"
            }
        }

        fun openApp(context: Context, appQuery: String): String {
            val pm = context.packageManager
            pm.getLaunchIntentForPackage(appQuery.trim())?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return "Opened $appQuery."
            }

            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            val apps = pm.queryIntentActivities(launcherIntent, 0)
            val needle = appQuery.trim().lowercase()
            val match = apps.firstOrNull { ri ->
                val label = ri.loadLabel(pm).toString().lowercase()
                label == needle
            } ?: apps.firstOrNull { ri ->
                val label = ri.loadLabel(pm).toString().lowercase()
                label.contains(needle) || ri.activityInfo.packageName.lowercase().contains(needle)
            } ?: return "Could not find installed app matching \"$appQuery\"."

            val pkg = match.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                ?: return "App \"$appQuery\" ($pkg) cannot be launched."
            context.startActivity(launch)
            return "Opened ${match.loadLabel(pm)} ($pkg)."
        }
    }
}
