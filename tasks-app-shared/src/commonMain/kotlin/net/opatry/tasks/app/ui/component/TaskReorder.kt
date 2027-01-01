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
 * @property previousTask The sibling to put the dragged task after, `null` to put it first.
 * @property lineY Where to show the drop position, from the top of the list.
 * @property indent Indentation of the dragged task, which stays under the same parent.
 */
internal data class TaskDropTarget(
    val previousTask: TaskUIModel.Todo?,
    val lineY: Float,
    val indent: Int,
)

/** A task along with its subtasks, limited to what's visible. */
private data class VisibleTaskBlock(
    val index: Int,
    val top: Int,
    val bottom: Int,
)

/**
 * Drag state of a task among the ones sharing the same parent, subtasks follow their parent.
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
        val subtasks = tasks.drop(draggedIndex + 1).takeWhile { it.indent > tasks[draggedIndex].indent }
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
        val task = tasks.firstOrNull { it.id.value == item?.key }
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
        val task = draggedTask ?: return null
        val blocks = siblingBlocks(task)
        val draggedIndex = blocks.indexOfFirst { it.first().id == task.id }
        if (draggedIndex < 0) return null

        val layoutInfo = listState.layoutInfo
        val visibleBlocks = visibleBlocks(blocks)
        val lastBlock = visibleBlocks.lastOrNull() ?: return null
        val contentY = pointerY + layoutInfo.viewportStartOffset
        val nextBlock = visibleBlocks.firstOrNull { contentY < (it.top + it.bottom) / 2f }
        val insertionIndex = nextBlock?.index ?: (lastBlock.index + 1)
        // right before or after itself
        if (insertionIndex == draggedIndex || insertionIndex == draggedIndex + 1) return null

        val halfSpacing = layoutInfo.mainAxisItemSpacing / 2f
        val lineContentY = nextBlock?.let { it.top - halfSpacing } ?: (lastBlock.bottom + halfSpacing)
        return TaskDropTarget(
            previousTask = blocks.getOrNull(insertionIndex - 1)?.first(),
            lineY = (lineContentY - layoutInfo.viewportStartOffset).coerceIn(0f, layoutInfo.viewportSize.height.toFloat()),
            indent = task.indent,
        )
    }

    /** The tasks sharing the same parent as [task], itself included, each one followed by its subtasks. */
    private fun siblingBlocks(task: TaskUIModel.Todo): List<List<TaskUIModel.Todo>> {
        val tasks = tasks
        val taskIndex = tasks.indexOfFirst { it.id == task.id }
        // it might have been indented or unindented by a sync meanwhile
        if (taskIndex < 0 || tasks[taskIndex].indent != task.indent) return emptyList()
        val parentIndex = tasks.subList(0, taskIndex).indexOfLast { it.indent < task.indent }
        val blocks = mutableListOf<MutableList<TaskUIModel.Todo>>()
        tasks.drop(parentIndex + 1).takeWhile { it.indent >= task.indent }.forEach {
            if (it.indent == task.indent) blocks += mutableListOf(it) else blocks.lastOrNull()?.add(it)
        }
        return blocks
    }

    private fun visibleBlocks(blocks: List<List<TaskUIModel.Todo>>): List<VisibleTaskBlock> {
        val visibleItems = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
        return blocks.mapIndexedNotNull { index, block ->
            val items = block.mapNotNull { visibleItems[it.id.value] }
            if (items.isEmpty()) return@mapIndexedNotNull null
            VisibleTaskBlock(index, items.minOf { it.offset }, items.maxOf { it.offset + it.size })
        }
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
