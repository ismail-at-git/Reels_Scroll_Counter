package com.scrollless.app.diagnostics

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File
import java.io.OutputStream
import java.time.Instant

/**
 * Bounded, opt-in diagnostic log stored in app-private storage.
 * Callers pass reason codes and structural details only, never screen text.
 * Writes happen on a background coroutine; a full queue drops entries instead of blocking.
 */
class DiagnosticRecorder(
    val file: File,
    scope: CoroutineScope,
) {
    @Volatile
    var enabled: Boolean = false

    private val queue = Channel<String>(capacity = QUEUE_CAPACITY)

    init {
        scope.launch(Dispatchers.IO) {
            for (entry in queue) handle(entry)
        }
    }

    fun record(reason: String, detail: String = "", maxDetailChars: Int = MAX_DETAIL_CHARS) {
        if (!enabled) return
        queue.trySend("${Instant.now()} $reason ${detail.take(maxDetailChars)}")
    }

    fun clear() {
        queue.trySend(CLEAR_COMMAND)
    }

    /** Copies the log to a user-chosen destination. Returns false when there is nothing to export. */
    fun copyTo(out: OutputStream): Boolean {
        if (!file.exists()) return false
        file.inputStream().use { it.copyTo(out) }
        return true
    }

    private fun handle(entry: String) {
        if (entry == CLEAR_COMMAND) {
            file.delete()
            return
        }
        file.appendText(entry + "\n")
        if (file.length() > MAX_FILE_CHARS) {
            val kept = file.readText().takeLast(KEEP_CHARS)
            file.writeText(kept.substringAfter('\n', missingDelimiterValue = ""))
        }
    }

    companion object {
        const val CLEAR_COMMAND = "\u0000CLEAR"
        const val QUEUE_CAPACITY = 512
        const val MAX_DETAIL_CHARS = 2_000
        /** A 300-node structural snapshot is roughly 60 KB; keep all of it. */
        const val MAX_SNAPSHOT_CHARS = 80_000
        const val MAX_FILE_CHARS = 512 * 1024
        const val KEEP_CHARS = 256 * 1024
    }
}

/**
 * Structural snapshot of a window: class names, resource IDs, geometry, and flags.
 * Text and content descriptions are deliberately excluded. The caller owns [root].
 */
@Suppress("DEPRECATION")
fun snapshotStructure(root: AccessibilityNodeInfo, maxNodes: Int = 300, maxDepth: Int = 14): String {
    val out = StringBuilder()
    var visited = 0

    fun walk(node: AccessibilityNodeInfo, depth: Int) {
        if (visited >= maxNodes || depth > maxDepth) return
        visited++
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        out.append("  ".repeat(depth))
            .append(node.className?.toString()?.substringAfterLast('.') ?: "?")
            .append(" id=").append(node.viewIdResourceName ?: "-")
            .append(" bounds=").append(bounds.flattenToString())
            .append(" sel=").append(node.isSelected)
            .append(" vis=").append(node.isVisibleToUser)
            .append(" children=").append(node.childCount)
            .append(" row=").append(node.collectionItemInfo?.rowIndex ?: -1)
            .append('\n')
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                walk(child, depth + 1)
            } finally {
                child.recycle()
            }
        }
    }

    walk(root, 0)
    return out.toString()
}
