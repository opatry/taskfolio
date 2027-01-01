/*
 * Copyright (c) 2027 Olivier Patry
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the Software
 * is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.opatry.tasks.app.ui.component

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel

/** The list scrolls when the pointer is that close to its top or bottom edge. */
private val AutoScrollEdge = 72.dp

/** Scroll speed per second once the pointer reaches the edge. */
internal val AutoScrollMaxSpeed = 900.dp

/**
 * @property previousTask The top level task to put the dragged one after, `null` to put it first.
 * @property lineY Where to show the drop position, from the top of the list.
 */
internal data class TaskDropTarget(
    val previousTask: TaskUIModel.Todo?,
    val lineY: Float,
)

/** A top level task along with its subtasks, limited to what's visible. */
private data class VisibleTaskBlock(
    val topLevelIndex: Int,
    val top: Int,
    val bottom: Int,
)

/**
 * Drag state of a top level task among the ones of its list, subtasks follow their parent.
 *
 * The gesture belongs to the list and not to the dragged row, which might leave the composition when the list scrolls.
 */
@Stable
internal class TaskReorderState(
    private val listState: LazyListState,
    private val currentTaskList: () -> TaskListUIModel,
) {
    var draggedTask by mutableStateOf<TaskUIModel.Todo?>(null)
        private set

    val isDragging: Boolean
        get() = draggedTask != null

    private var startY = 0f
    private var grabOffsetY = 0f
    private var pointerY by mutableFloatStateOf(0f)
    private var autoScrollEdge by mutableFloatStateOf(0f)
    private var orderBeforeDrop: List<TaskId>? = null

    private val tasks: List<TaskUIModel.Todo>
        get() = currentTaskList().allRemainingTasks

    /** Top of the dragged row, from the top of the list. */
    val draggedRowY: Float
        get() = pointerY - grabOffsetY

    /** The dragged task and its subtasks. */
    val draggedTaskIds: Set<TaskId> by derivedStateOf {
        val draggedIndex = tasks.indexOfFirst { it.id == draggedTask?.id }
        if (draggedIndex < 0) return@derivedStateOf emptySet()
        val subtasks = tasks.drop(draggedIndex + 1).takeWhile { it.indent > 0 }
        (subtasks + tasks[draggedIndex]).map(TaskUIModel::id).toSet()
    }

    /** `null` when dropping the task wouldn't move it. */
    val dropTarget: TaskDropTarget? by derivedStateOf(::computeDropTarget)

    /** From -1 (up) to 1 (down), 0 when the list shouldn't scroll. */
    private val autoScrollSpeed: Float by derivedStateOf {
        val bottomEdge = listState.layoutInfo.viewportSize.height - autoScrollEdge
        when {
            !isDragging || autoScrollEdge <= 0f -> 0f
            // picking a task up next to an edge isn't enough to scroll
            pointerY < autoScrollEdge && pointerY < startY && listState.canScrollBackward ->
                ((pointerY - autoScrollEdge) / autoScrollEdge).coerceAtLeast(-1f)

            pointerY > bottomEdge && pointerY > startY && listState.canScrollForward ->
                ((pointerY - bottomEdge) / autoScrollEdge).coerceAtMost(1f)

            else -> 0f
        }
    }

    val isAutoScrolling: Boolean by derivedStateOf { autoScrollSpeed != 0f }

    /** @return `true` if there's a task to drag at this position. */
    fun start(y: Float, autoScrollEdge: Float): Boolean {
        val layoutInfo = listState.layoutInfo
        val contentY = y + layoutInfo.viewportStartOffset
        val item = layoutInfo.visibleItemsInfo.firstOrNull { contentY >= it.offset && contentY < it.offset + it.size }
        val task = tasks.firstOrNull { it.indent == 0 && it.id.value == item?.key }
        if (item == null || task == null) return false
        startY = y
        pointerY = y
        grabOffsetY = contentY - item.offset
        this.autoScrollEdge = autoScrollEdge
        draggedTask = task
        return true
    }

    fun dragTo(y: Float) {
        pointerY = y
    }

    fun drop(): TaskAction.MoveAfter? {
        val action = draggedTask?.let { task ->
            dropTarget?.let { TaskAction.MoveAfter(task, it.previousTask) }
        }
        // the dragged task is above the visible ones when the list scrolled meanwhile, what's visible shouldn't move then
        val draggedIndex = tasks.indexOfFirst { it.id == action?.task?.id }
        if (draggedIndex >= listState.firstVisibleItemIndex) {
            orderBeforeDrop = tasks.map(TaskUIModel::id)
        }
        draggedTask = null
        return action
    }

    fun cancel() {
        draggedTask = null
    }

    /**
     * To be called before the layout of the moved tasks.
     *
     * The list follows its first visible item when it moves: it would scroll along with the dropped task, or hide it when dropped first.
     */
    fun keepScrollPositionAfterDrop() {
        val previousOrder = orderBeforeDrop ?: return
        if (previousOrder != tasks.map(TaskUIModel::id)) {
            orderBeforeDrop = null
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    }

    suspend fun autoScroll(maxSpeed: Float) {
        var previousFrame = withFrameNanos { it }
        while (isAutoScrolling) {
            val frame = withFrameNanos { it }
            listState.scrollBy(autoScrollSpeed * maxSpeed * (frame - previousFrame) / 1_000_000_000f)
            previousFrame = frame
        }
    }

    private fun computeDropTarget(): TaskDropTarget? {
        val topLevelTasks = tasks.filter { it.indent == 0 }
        val draggedIndex = topLevelTasks.indexOfFirst { it.id == draggedTask?.id }
        if (draggedIndex < 0) return null

        val layoutInfo = listState.layoutInfo
        val blocks = visibleTaskBlocks()
        val lastBlock = blocks.lastOrNull() ?: return null
        val contentY = pointerY + layoutInfo.viewportStartOffset
        val nextBlock = blocks.firstOrNull { contentY < (it.top + it.bottom) / 2f }
        val insertionIndex = nextBlock?.topLevelIndex ?: (lastBlock.topLevelIndex + 1)
        // right before or after itself
        if (insertionIndex == draggedIndex || insertionIndex == draggedIndex + 1) return null

        val halfSpacing = layoutInfo.mainAxisItemSpacing / 2f
        val lineContentY = nextBlock?.let { it.top - halfSpacing } ?: (lastBlock.bottom + halfSpacing)
        return TaskDropTarget(
            previousTask = topLevelTasks.getOrNull(insertionIndex - 1),
            lineY = (lineContentY - layoutInfo.viewportStartOffset).coerceIn(0f, layoutInfo.viewportSize.height.toFloat()),
        )
    }

    private fun visibleTaskBlocks(): List<VisibleTaskBlock> {
        var topLevelIndex = -1
        val topLevelIndexByKey = tasks.associate { task ->
            if (task.indent == 0) topLevelIndex++
            task.id.value to topLevelIndex
        }
        return listState.layoutInfo.visibleItemsInfo
            .filter { it.key in topLevelIndexByKey }
            .groupBy { topLevelIndexByKey.getValue(it.key as Long) }
            .map { (index, items) ->
                VisibleTaskBlock(index, items.minOf { it.offset }, items.maxOf { it.offset + it.size })
            }
            .sortedBy(VisibleTaskBlock::topLevelIndex)
    }
}

internal fun Modifier.reorderTasksOnLongPress(
    state: TaskReorderState,
    onPickUp: () -> Unit,
    onDrop: (TaskAction.MoveAfter) -> Unit,
): Modifier = pointerInput(state) {
    detectDragGesturesAfterLongPress(
        onDragStart = { position ->
            if (state.start(position.y, AutoScrollEdge.toPx())) {
                onPickUp()
            }
        },
        onDrag = { change, _ ->
            if (state.isDragging) {
                change.consume()
                state.dragTo(change.position.y)
            }
        },
        onDragEnd = { state.drop()?.let(onDrop) },
        onDragCancel = state::cancel,
    )
}
