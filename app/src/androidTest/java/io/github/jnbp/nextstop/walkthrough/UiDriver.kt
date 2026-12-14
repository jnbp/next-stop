package io.github.jnbp.nextstop.walkthrough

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
 * Drives the installed app from outside, as a user would: it reads the screen through the
 * accessibility tree and acts on what it finds there, so system dialogs, sheets and the map are
 * within reach as well. Controls are found by their test tag (ui/UiTags.kt), which the app hands
 * to the accessibility tree as the resource id of the node, never by their text: the walkthrough
 * works in every language of the app.
 *
 * Only the platform's own [UiAutomation] is used, so the test needs no library beyond the test
 * runner. Compose lists only what is on screen and not covered in the accessibility tree: a
 * control further down a page is found by scrolling to it ([findByScrolling]).
 */
internal class UiDriver(private val instrumentation: Instrumentation) {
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

    /** rv174: the first node with the test tag [tag] even where it is not in view (a chip scrolled aside in its row). */
    fun firstAnywhere(tag: String): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        roots().forEach { root -> walk(root) { if (found == null && hasTag(it, tag)) found = it } }
        return found
    }

    /**
     * rv180: the nodes on screen whose text or description is one of [words] ([partial]: holds one),
     * walked by hand. Compose does not answer findAccessibilityNodeInfosByText, so the store
     * pictures never found "Auf großer Karte öffnen" or the sun side that way.
     */
    fun nodesSaying(words: List<String>, partial: Boolean = false): List<AccessibilityNodeInfo> {
        val found = ArrayList<AccessibilityNodeInfo>()
        fun says(value: CharSequence?): Boolean {
            val text = value?.toString()?.trim() ?: return false
            if (text.isEmpty()) return false
            return words.any { if (partial) text.contains(it, ignoreCase = true) else text.equals(it, ignoreCase = true) }
        }
        roots().forEach { root -> walk(root) { if (it.isVisibleToUser && (says(it.text) || says(it.contentDescription))) found += it } }
        return found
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

    /**
     * rv132 review: a text of the app not wholly seen ([hidden] of its first [checked] characters have
     * no box on screen), with its tag, its box and whether it lies in something that scrolls
     * ([scrolling]: a list or a row cut at its edge by design, or a field one types in, which scrolls its
     * own text). See [clippedTexts].
     */
    class ClippedText(val text: String, val tag: String?, val box: Rect, val hidden: Int, val checked: Int, val scrolling: Boolean) {
        override fun toString(): String =
            "\"" + text.replace('\n', ' ').take(48) + "\" " + box.toShortString() + (tag?.let { " id=$it" } ?: "") +
                " ($hidden of $checked characters not seen" + (if (scrolling) ", in a scrolling container" else "") + ")"
    }

    /**
     * rv132 review (the phone had no such check, only the watch: WatchDriver.clippedTexts): the texts of
     * the app cut by what holds them or by the screen. Compose gives, on request, the screen box of each
     * character of a text (EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY), already cut to the part of the text
     * that is seen; a character without a box is not seen at all. To stay cheap only a text whose box
     * meets an edge of something around it (within a pixel; a cut text always does) is asked, at most
     * [maxAsked] per screen. A text shortened with "…" inside its box keeps a box for every character and
     * is not listed (the screenshot shows it); a text drawn without a node (the chart's pills, the map)
     * is not seen here at all.
     */
    fun clippedTexts(maxAsked: Int = 60): List<ClippedText> {
        val pkg = instrumentation.targetContext.packageName
        val found = ArrayList<ClippedText>()
        var asked = 0
        fun meets(box: Rect, outer: Rect): Boolean =
            kotlin.math.abs(box.left - outer.left) <= 1 || kotlin.math.abs(box.right - outer.right) <= 1 ||
                kotlin.math.abs(box.top - outer.top) <= 1 || kotlin.math.abs(box.bottom - outer.bottom) <= 1
        fun visit(node: AccessibilityNodeInfo, around: List<Rect>, scrolling: Boolean) {
            val box = bounds(node)
            val text = node.text?.toString().orEmpty()
            if (asked < maxAsked && node.isVisibleToUser && text.isNotBlank() && !box.isEmpty && around.any { meets(box, it) } &&
                node.availableExtraData?.contains(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY) == true
            ) {
                asked++
                val checked = minOf(text.length, 200)
                val hidden = try {
                    hiddenCharacters(node, text, checked)
                } catch (e: Exception) {
                    null
                }
                if (hidden != null && hidden > 0) found += ClippedText(text, node.viewIdResourceName?.substringAfter(":id/"), box, hidden, checked, scrolling || node.isEditable)
            }
            val inner = around + box
            val scrolls = scrolling || node.isScrollable
            for (i in 0 until node.childCount) {
                val child = try {
                    node.getChild(i)
                } catch (e: Exception) {
                    null
                } ?: continue
                visit(child, inner, scrolls)
            }
        }
        roots().filter { it.packageName?.toString() == pkg }.forEach { visit(it, emptyList(), false) }
        return found
    }

    /** How many of the first [count] characters of [text] (not spaces) [node] gives no box on screen for; null where it gives none at all. */
    private fun hiddenCharacters(node: AccessibilityNodeInfo, text: String, count: Int): Int? {
        val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0)
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, count)
        }
        if (!node.refreshWithExtraData(key, args)) return null
        @Suppress("DEPRECATION")
        val boxes = node.extras?.getParcelableArray(key) ?: return null
        if (boxes.all { it == null }) return null
        return (0 until minOf(count, boxes.size)).count { i -> boxes[i] == null && !text[i].isWhitespace() }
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

    /** rv132: a long press at a point of the screen, held [millis] (well past the system's long-press time). */
    fun longPress(x: Float, y: Float, millis: Long = 900) {
        val down = SystemClock.uptimeMillis()
        motion(down, down, MotionEvent.ACTION_DOWN, x, y)
        SystemClock.sleep(millis)
        motion(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
    }

    /** rv132: the labels of the actions [node] offers a screen reader (its custom actions among them, "Neu laden"). */
    fun actionLabels(node: AccessibilityNodeInfo): List<String> = node.actionList.mapNotNull { it.label?.toString() }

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
     * rv167: swipes the list [listTag] until the control [tag] (already on screen) lies with its top
     * in the upper quarter of the list, so what unfolds under it is on screen too; the finger runs
     * down near the list's left edge, clear of the small maps (which take a drag for themselves)
     * and of the system's back gesture at the screen's edge.
     * Gives the control afresh, or null when it is gone.
     */
    fun bringUp(listTag: String, tag: String, attempts: Int = 4): AccessibilityNodeInfo? {
        repeat(attempts) {
            val list = first(listTag) ?: return first(tag)
            val node = first(tag) ?: return null
            val box = bounds(list)
            val at = bounds(node)
            val target = box.top + box.height() / 4
            val distance = at.top - target
            if (distance in -40..40 && at.bottom <= box.bottom) return node
            val x = box.left + 24f * instrumentation.targetContext.resources.displayMetrics.density
            val from = if (distance > 0) box.top + box.height() * 0.85f else box.top + box.height() * 0.15f
            val to = (from - distance).coerceIn(box.top + 10f, box.bottom - 10f)
            swipe(x, from, x, to, 700)
            pause(500)
        }
        return first(tag)
    }

    /**
     * The control [tag] inside the list [listTag], which is scrolled until it is on screen: back to
     * the start first, then forward to the end. Null when the list does not hold it.
     */
    fun findByScrolling(listTag: String, tag: String, screens: Int = 20, onlyForward: Boolean = false): AccessibilityNodeInfo? {
        first(tag)?.let { return it }
        // rv122: [onlyForward] for what can only lie further down (the foot of a country just folded
        // out): up first, then down from the top, did not reach it within its screens on a long page.
        for (forward in if (onlyForward) listOf(true) else listOf(false, true)) {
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
        walk(root) { node -> if (node.viewIdResourceName?.substringAfterLast('/')?.startsWith("ns_") == true) found = true }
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
}
