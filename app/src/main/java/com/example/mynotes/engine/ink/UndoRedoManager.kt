package com.example.mynotes.engine.ink

/**
 * Per-page immutable snapshot Undo/Redo stack.
 *
 * Each committed edit (adding a stroke, completing an erase gesture, or clearing the page)
 * pushes the previous state onto [undoStack] and clears [redoStack].
 */
class UndoRedoManager<T>(
    initialState: T,
    private val maxHistorySize: Int = DEFAULT_MAX_HISTORY,
) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()

    var currentState: T = initialState
        private set

    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    val undoDepth: Int
        get() = undoStack.size

    val redoDepth: Int
        get() = redoStack.size

    /**
     * Commits a new state snapshot. Does nothing if [newState] equals [currentState].
     */
    fun commit(newState: T): T {
        if (newState == currentState) return currentState
        pushUndo(currentState)
        currentState = newState
        redoStack.clear()
        return currentState
    }

    /**
     * Commits a transition where the pre-edit snapshot was captured earlier (e.g., before a
     * continuous erase drag modified the live canvas state incrementally).
     */
    fun commitFromSnapshot(previousSnapshot: T, finalState: T): T {
        if (previousSnapshot == finalState) {
            currentState = finalState
            return currentState
        }
        pushUndo(previousSnapshot)
        currentState = finalState
        redoStack.clear()
        return currentState
    }

    /**
     * Updates the live state without recording a history entry (used during in-flight erase drags).
     */
    fun updateTransient(transientState: T): T {
        currentState = transientState
        return currentState
    }

    fun undo(): T? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(currentState)
        currentState = undoStack.removeLast()
        return currentState
    }

    fun redo(): T? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(currentState)
        currentState = redoStack.removeLast()
        return currentState
    }

    fun reset(initialState: T) {
        undoStack.clear()
        redoStack.clear()
        currentState = initialState
    }

    private fun pushUndo(snapshot: T) {
        if (undoStack.size >= maxHistorySize) {
            undoStack.removeFirst()
        }
        undoStack.addLast(snapshot)
    }

    companion object {
        const val DEFAULT_MAX_HISTORY = 100
    }
}
