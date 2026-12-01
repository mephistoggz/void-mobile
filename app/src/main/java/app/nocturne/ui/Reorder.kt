package app.nocturne.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableCollectionItemScope

/**
 * Rows the user can drag into a new order. While a row is being dragged the list on screen follows
 * the finger; the new order is only saved once the finger lifts, so a long drag is one change.
 */
class DragOrder<T>(initial: List<T>, private val key: (T) -> Any) {
    var items by mutableStateOf(initial)
        private set

    /** The row being dragged, from the moment it is picked up. */
    var held: Any? = null

    fun move(from: Any, to: Any) {
        val a = items.indexOfFirst { key(it) == from }
        val b = items.indexOfFirst { key(it) == to }
        if (a < 0 || b < 0 || a == b) return
        items = items.toMutableList().apply { add(b, removeAt(a)) }
    }

    fun indexOf(k: Any?): Int = items.indexOfFirst { key(it) == k }
}

@Composable
fun <T> rememberDragOrder(source: List<T>, key: (T) -> Any): DragOrder<T> = remember(source) { DragOrder(source, key) }

/** The grip at the end of a row. Press it and drag; [dropped] runs when the row is let go. */
@Composable
fun ReorderableCollectionItemScope.Grip(picked: () -> Unit, dropped: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    // The drag handler keeps the callbacks it was first given for as long as the row lives, so it
    // is handed these two, which always lead to the newest ones.
    val onPicked by rememberUpdatedState(picked)
    val onDropped by rememberUpdatedState(dropped)
    Icon(
        Icons.Rounded.DragHandle, LocalStrings.current.reorder,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .draggableHandle(
                onDragStarted = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPicked()
                },
                onDragStopped = { onDropped() },
            )
            .padding(horizontal = 10.dp, vertical = 12.dp).size(24.dp),
    )
}
