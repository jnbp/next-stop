package io.github.jnbp.nextstop.wear.walkthrough

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File

/** A step of the walkthrough that could not be done; its message goes into the report as it is. */
internal class StepFailure(message: String) : Exception(message)

/**
 * rv117: the driver of the phone's walkthrough (app/src/androidTest, UiDriver), for the watch,
 * with the watch's own gestures at the end: the swipe back from the left edge, the swipe between
 * the pages of a pager, and the crown ([rotary]). Tags are the watch's (ui/WatchUiTags.kt).
 *
 * Drives the installed app from outside, as a user would: it reads the screen through the
 * accessibility tree and acts on what it finds there, so system dialogs, sheets and the map are
 * within reach as well. Controls are found by their test tag (ui/WatchUiTags.kt), which the app hands
 * to the accessibility tree as the resource id of the node, never by their text: the walkthrough
 * works in every language of the app.
 *
 * Only the platform's own [UiAutomation] is used, so the test needs no library beyond the test
 * runner. Compose lists only what is on screen and not covered in the accessibility tree: a
 * control further down a page is found by scrolling to it ([findByScrolling]).
 */
internal class WatchDriver(private val instrumentation: Instrumentation) {
    private val automation: UiAutomation = instrumentation.uiAutomation

    /** No wait ends later than this (SystemClock.elapsedRealtime): the walkthrough never hangs. */
    var deadline: Long = Long.MAX_VALUE

    init {
        // Every node, with its resource id, in every window (a sheet and the keyboard are windows of their own).
        automation.serviceInfo?.let { info ->
            info.flags = info.flags or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = info
        }
    }

    // ---- Reading the screen ----

    /** The roots of the windows on screen, the one on top first. */
    private fun roots(): List<AccessibilityNodeInfo> {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                automation.clearCache()
            } catch (e: Exception) {
                // An old picture of the tree at worst; the waits ask again.
            }
        }
        val windows = try {
            automation.windows.mapNotNull { it.root }
        } catch (e: Exception) {
            emptyList()
        }
        return windows.ifEmpty { listOfNotNull(automation.rootInActiveWindow) }
    }

    private fun walk(node: AccessibilityNodeInfo, visit: (AccessibilityNodeInfo) -> Unit) {
        visit(node)
        for (i in 0 until node.childCount) {
            val child = try {
                node.getChild(i)
            } catch (e: Exception) {
                null
            } ?: continue
            walk(child, visit)
        }
    }

    private fun hasTag(node: AccessibilityNodeInfo, tag: String): Boolean {
        val id = node.viewIdResourceName ?: return false
        return id == tag || id.endsWith(":id/$tag")
    }

    /** Every node on screen with the test tag [tag], from left to right and top to bottom. */
    fun all(tag: String): List<AccessibilityNodeInfo> {
        val found = ArrayList<AccessibilityNodeInfo>()
        roots().forEach { root -> walk(root) { if (hasTag(it, tag) && it.isVisibleToUser) found += it } }
        return found.sortedWith(compareBy({ bounds(it).left }, { bounds(it).top }))
    }

    /** The texts and descriptions of [node] and of everything inside it, each once, in the order of [textOf]. */
    fun textsOf(node: AccessibilityNodeInfo): List<String> = textOf(node).split(" | ").filter { it.isNotEmpty() }

    /** True when a node with the test tag [tag] lies over [node] (its middle inside the bounds of [node]). */
    fun holds(node: AccessibilityNodeInfo, tag: String): Boolean {
        val outer = bounds(node)
        return all(tag).any { inner -> bounds(inner).let { outer.contains(it.centerX(), it.centerY()) } }
    }

    /** The first node on screen with the test tag [tag], or null. */
    fun first(tag: String): AccessibilityNodeInfo? = all(tag).firstOrNull()

    fun bounds(node: AccessibilityNodeInfo): Rect = Rect().also { node.getBoundsInScreen(it) }

    /** What [node] and everything in it say: their texts and descriptions, joined by " | ". */
    fun textOf(node: AccessibilityNodeInfo): String {
        val parts = ArrayList<String>()
        walk(node) { inner ->
            listOf(inner.text, inner.contentDescription).forEach { value ->
                val text = value?.toString()?.trim().orEmpty()
                if (text.isNotEmpty() && parts.lastOrNull() != text) parts += text
            }
        }
        return parts.joinToString(" | ")
    }

    /** Every text or description on screen that contains [part], whatever the case of the letters. */
    fun textsContaining(part: String): List<String> {
        val found = LinkedHashSet<String>()
        roots().forEach { root ->
            walk(root) { node ->
                if (!node.isVisibleToUser) return@walk
                listOf(node.text, node.contentDescription).forEach { value ->
                    val text = value?.toString().orEmpty()
                    if (text.contains(part, ignoreCase = true)) found += text
                }
            }
        }
        return found.toList()
    }

    /** The screen as text: one line per node that has a tag, a text or a description. */
    fun dump(): String {
        val out = StringBuilder()
        roots().forEachIndexed { index, root ->
            out.append("# window ").append(index).append(' ').append(root.packageName).append('\n')
            walk(root) { node ->
                if (!node.isVisibleToUser) return@walk
                val id = node.viewIdResourceName
                val text = node.text?.toString()
                val description = node.contentDescription?.toString()
                if (id == null && text.isNullOrEmpty() && description.isNullOrEmpty()) return@walk
                out.append(bounds(node).toShortString())
                if (id != null) out.append(" id=").append(id)
                if (!text.isNullOrEmpty()) out.append(" text=\"").append(text.replace('\n', ' ')).append('"')
                if (!description.isNullOrEmpty()) out.append(" desc=\"").append(description.replace('\n', ' ')).append('"')
                if (node.isClickable) out.append(" clickable")
                if (node.isSelected) out.append(" selected")
                if (node.isScrollable) out.append(" scrollable")
                if (node.isEditable) out.append(" editable")
                out.append('\n')
            }
        }
        return out.toString()
    }

    // ---- Waiting ----

    /** Sleeps [millis], but never past the [deadline]. */
    fun pause(millis: Long) {
        val left = deadline - SystemClock.elapsedRealtime()
        if (millis > 0 && left > 0) SystemClock.sleep(minOf(millis, left))
    }

    /** Asks [check] every quarter of a second until it gives a value, for [timeoutMillis] at most; null when it never did. */
    fun <T : Any> poll(timeoutMillis: Long, check: () -> T?): T? {
        val end = minOf(SystemClock.elapsedRealtime() + timeoutMillis, deadline)
        while (true) {
            check()?.let { return it }
            if (SystemClock.elapsedRealtime() >= end) return null
            SystemClock.sleep(250)
        }
    }

    /** The node with [tag], waited for [timeoutMillis]; a [StepFailure] that names [what] when it does not come. */
    fun waitFor(tag: String, timeoutMillis: Long, what: String): AccessibilityNodeInfo =
        poll(timeoutMillis) { first(tag) }
            ?: throw StepFailure("$what did not appear within ${timeoutMillis / 1000} s (tag $tag)")

    // ---- Acting ----

    private fun clickableIn(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(node) { if (found == null && it.isClickable && it.isEnabled) found = it }
        return found
    }

    /**
     * Presses [node]: the click of the node itself or of the first clickable thing in it, and a
     * touch on its centre where neither takes one. Says which it was ("click" or "touch").
     */
    fun click(node: AccessibilityNodeInfo): String {
        val target = clickableIn(node)
        if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "click"
        val at = bounds(node)
        if (at.isEmpty) throw StepFailure("the control to press has no place on screen")
        touch(at.exactCenterX(), at.exactCenterY())
        return "touch"
    }

    /** A short touch at a point of the screen. */
    fun touch(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        motion(down, down, MotionEvent.ACTION_DOWN, x, y)
        SystemClock.sleep(60)
        motion(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
    }

    private fun motion(down: Long, at: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, at, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            automation.injectInputEvent(event, true)
        } finally {
            event.recycle()
        }
    }

    /** A finger drawn from one point to another in [millis]. */
    fun swipe(fromX: Float, fromY: Float, toX: Float, toY: Float, millis: Long = 400) {
        val down = SystemClock.uptimeMillis()
        motion(down, down, MotionEvent.ACTION_DOWN, fromX, fromY)
        val steps = 20
        for (i in 1..steps) {
            SystemClock.sleep(millis / steps)
            val share = i / steps.toFloat()
            motion(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * share, fromY + (toY - fromY) * share)
        }
        // Held a moment at the end, so the page stops where the finger is and is not flung on.
        SystemClock.sleep(150)
        motion(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, toX, toY)
    }

    /** Puts [text] into the text field [node] (or the one in it), in place of what it holds. */
    fun setText(node: AccessibilityNodeInfo, text: String) {
        var field: AccessibilityNodeInfo? = null
        walk(node) { if (field == null && it.isEditable) field = it }
        val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if ((field ?: node).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return
        // The field takes no text this way: typed over the keyboard's path instead.
        click(node)
        pause(500)
        shell("input text " + text.replace(" ", "%s"))
    }

    /** Scrolls the list [node] on by a screenful; false at its end. */
    fun scrollForward(node: AccessibilityNodeInfo): Boolean = scroll(node, forward = true)

    /** Scrolls the list [node] back by a screenful; false at its start. */
    fun scrollBackward(node: AccessibilityNodeInfo): Boolean = scroll(node, forward = false)

    private fun scroll(node: AccessibilityNodeInfo, forward: Boolean): Boolean {
        var list: AccessibilityNodeInfo? = null
        walk(node) { if (list == null && it.isScrollable) list = it }
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val scrollable = list
        if (scrollable != null) return scrollable.performAction(action)
        // Not known as a list to the tree: a finger over its middle; the end shows as an unchanged screen.
        val at = bounds(node)
        if (at.isEmpty) return false
        val before = dump()
        val far = at.top + at.height() * 0.75f
        val near = at.top + at.height() * 0.3f
        if (forward) swipe(at.exactCenterX(), far, at.exactCenterX(), near) else swipe(at.exactCenterX(), near, at.exactCenterX(), far)
        pause(500)
        return dump() != before
    }

    /**
     * The control [tag] inside the list [listTag], which is scrolled until it is on screen: back to
     * the start first, then forward to the end. Null when the list does not hold it.
     */
    fun findByScrolling(listTag: String, tag: String, screens: Int = 20): AccessibilityNodeInfo? {
        first(tag)?.let { return it }
        for (forward in listOf(false, true)) {
            for (screen in 0 until screens) {
                val list = first(listTag) ?: return null
                val moved = if (forward) scrollForward(list) else scrollBackward(list)
                pause(500)
                first(tag)?.let { return it }
                if (!moved) break
            }
        }
        return null
    }

    /**
     * Closes a dialog or sheet of the app that lies over its page (a second window of the app),
     * with the system's back; gives what it said, or null when there was none.
     */
    fun closeDialog(): String? {
        val own = try {
            automation.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root }
                .filter { it.packageName?.toString() == instrumentation.targetContext.packageName }
        } catch (e: Exception) {
            emptyList()
        }
        // A dialog is a window of its own; the page under it is not always reported beside it.
        // A window of the app without any of its tagged controls is the dialog.
        val dialog = if (own.size >= 2) own.first() else own.firstOrNull()?.takeIf { !holdsAnyTag(it) } ?: return null
        val said = textOf(dialog)
        back()
        pause(800)
        return said
    }

    private fun holdsAnyTag(root: AccessibilityNodeInfo): Boolean {
        var found = false
        walk(root) { node -> if (node.viewIdResourceName?.substringAfterLast('/')?.startsWith("nsw_") == true) found = true }
        return found
    }

    /** The system's back, as the gesture or the button gives it. */
    fun back() {
        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    /** Runs [command] as the shell user of the device and gives what it printed. */
    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    /** The picture of the screen as a PNG in [file]; false when the system gave none. */
    fun screenshot(file: File): Boolean {
        val picture = automation.takeScreenshot() ?: return false
        return try {
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            picture.recycle()
        }
    }

    // ---- The watch's own gestures ----

    /** The size of the screen (the round watch: width and height alike). */
    fun screen(): Rect {
        val all = Rect()
        roots().forEach { root -> all.union(bounds(root)) }
        if (!all.isEmpty) return all
        val metrics = instrumentation.targetContext.resources.displayMetrics
        return Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    /** The system's swipe back of Wear OS: a finger from the very left edge to the right (SwipeToDismiss). */
    fun swipeBack() {
        val at = screen()
        val y = at.exactCenterY()
        swipe(at.left + at.width() * 0.02f, y, at.left + at.width() * 0.85f, y, millis = 300)
    }

    /** To the next page of a pager: a finger from right to left through the middle (never from an edge). */
    fun swipeToNextPage() {
        val at = screen()
        val y = at.exactCenterY()
        swipe(at.left + at.width() * 0.8f, y, at.left + at.width() * 0.2f, y, millis = 300)
    }

    /** To the page before in a pager: from the middle to the right, away from the left edge (which would go back). */
    fun swipeToPreviousPage(slow: Boolean = false) {
        val at = screen()
        // rv135: [slow] (a second try): longer and slower, a little above the middle, where the
        // cards of the overview leave room, so the pager takes it as a drag of the page.
        val y = if (slow) at.top + at.height() * 0.42f else at.exactCenterY()
        if (slow) {
            swipe(at.left + at.width() * 0.22f, y, at.left + at.width() * 0.92f, y, millis = 600)
        } else {
            swipe(at.left + at.width() * 0.3f, y, at.left + at.width() * 0.9f, y, millis = 300)
        }
    }

    /**
     * rv135: lets a page settle (an animation, a page still moving) for [millis], with the tree
     * read again (no wait for an idle main thread: the trip's pages animate all the time).
     */
    fun settle(millis: Long = 300) {
        pause(millis)
        dump()
    }

    /** A finger up the middle of the screen (the list goes on), or down with [forward] false. */
    fun swipeVertical(forward: Boolean = true) {
        val at = screen()
        val x = at.exactCenterX()
        val low = at.top + at.height() * 0.75f
        val high = at.top + at.height() * 0.3f
        if (forward) swipe(x, low, x, high) else swipe(x, high, x, low)
    }

    /**
     * Turns the crown by [detents] steps (positive: down the list, as turning it clockwise), each
     * a scroll event of the rotary encoder injected as the crown sends it. Says how: "injected"
     * when the screen changed, else "shell" when the shell's input command moved it, else "none".
     */
    fun rotary(detents: Int): String {
        val before = dump()
        repeat(kotlin.math.abs(detents)) {
            rotaryEvent(if (detents > 0) -1f else 1f)
            SystemClock.sleep(40)
        }
        pause(700)
        if (dump() != before) return "injected"
        // The input command of the shell (Android 13 on) as a second way.
        shell("input rotaryencoder scroll --axis SCROLL," + (-detents).toFloat())
        pause(700)
        return if (dump() != before) "shell" else "none"
    }

    private fun rotaryEvent(value: Float) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_UNKNOWN
        }
        val coordinates = MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, value) }
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(properties), arrayOf(coordinates),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0,
        )
        try {
            automation.injectInputEvent(event, true)
        } finally {
            event.recycle()
        }
    }

    /** True while a window of the system says an app does not respond (the ANR dialog), of any app. */
    fun anrDialog(): String? = textsContaining("responding").firstOrNull()
        ?: textsContaining("reagiert nicht").firstOrNull()

    /**
     * rv118: a cheap check for text cut off by the round screen (the smallest watch first): the
     * texts of the app whose box reaches past the circle of the screen at the height of their
     * middle, by more than a few pixels. Only texts in the middle band of the screen count; at the
     * top and the bottom of a list the circle cuts every row, by design. A hint for the report, not
     * a failure: a text that is shortened with "..." inside its box is not seen here (the screen
     * reader gets the whole text), the screenshot shows that.
     */
    fun clippedTexts(): List<String> {
        val at = screen()
        if (at.isEmpty) return emptyList()
        val round = instrumentation.targetContext.resources.configuration.isScreenRound
        val pkg = instrumentation.targetContext.packageName
        val cx = at.exactCenterX()
        val cy = at.exactCenterY()
        val radius = minOf(at.width(), at.height()) / 2f
        val slack = 4f
        val found = LinkedHashSet<String>()
        roots().filter { it.packageName?.toString() == pkg }.forEach { root ->
            walk(root) { node ->
                if (!node.isVisibleToUser) return@walk
                val text = node.text?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@walk
                val box = bounds(node)
                if (box.isEmpty) return@walk
                val dy = box.exactCenterY() - cy
                if (kotlin.math.abs(dy) > radius * 0.6f) return@walk
                val half = if (round) kotlin.math.sqrt(radius * radius - dy * dy) else at.width() / 2f
                if (box.left < cx - half - slack || box.right > cx + half + slack) {
                    found += text.replace('\n', ' ').take(48) + " " + box.toShortString()
                }
            }
        }
        return found.toList()
    }
}
