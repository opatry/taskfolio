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
 * @property parentTask The task to put the dragged one under, `null` to put it at top level.
 * @property previousTask The sibling to put the dragged task after, `null` to put it first.
 * @property lineY Where to show the drop position, from the top of the list.
 * @property isMove `false` when it's where the dragged task already is.
 */
internal data class TaskDropTarget(
    val parentTask: TaskUIModel.Todo?,
    val previousTask: TaskUIModel.Todo?,
    val lineY: Float,
    val isMove: Boolean,
) {
    val indent: Int = if (parentTask == null) 0 else 1
}

/** A task along with its subtasks, limited to what's visible. */
private data class VisibleTaskBlock(
    val index: Int,
    val top: Int,
    val bottom: Int,
)

/**
 * Drag state of a task. A top level task stays at top level and its subtasks follow it, a subtask can leave its parent.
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
    private var draggedRowHeight = 0
    private var pointerY by mutableFloatStateOf(0f)
    private var autoScrollEdge by mutableFloatStateOf(0f)
    private var orderBeforeDrop: List<TaskId>? = null

    private val tasks: List<TaskUIModel.Todo>
        get() = currentTaskList().allRemainingTasks

    /** Top of the dragged row, from the top of the list. The row stays within the list with its shadow, what's around would hide them. */
    val draggedRowY: Float
        get() {
            val layoutInfo = listState.layoutInfo
            val minY = layoutInfo.beforeContentPadding
            val maxY = (layoutInfo.viewportSize.height - layoutInfo.afterContentPadding - draggedRowHeight).coerceAtLeast(minY)
            return (pointerY - grabOffsetY).coerceIn(minY.toFloat(), maxY.toFloat())
        }

    /** The dragged task and its subtasks. */
    val draggedTaskIds: Set<TaskId> by derivedStateOf {
        val draggedIndex = tasks.indexOfFirst { it.id == draggedTask?.id }
        if (draggedIndex < 0) return@derivedStateOf emptySet()
        val subtasks = tasks.drop(draggedIndex + 1).takeWhile { it.indent > tasks[draggedIndex].indent }
        (subtasks + tasks[draggedIndex]).map(TaskUIModel::id).toSet()
    }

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
        draggedRowHeight = item.size
        this.autoScrollEdge = autoScrollEdge
        draggedTask = task
        return true
    }

    fun dragTo(y: Float) {
        pointerY = y
    }

    fun drop(): TaskAction.MoveAfter? {
        val action = draggedTask?.let { task ->
            dropTarget?.takeIf(TaskDropTarget::isMove)?.let { TaskAction.MoveAfter(task, it.previousTask, it.parentTask) }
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
        // it might have been completed, indented or unindented by a sync meanwhile
        if (tasks.none { it.id == task.id && it.indent == task.indent }) return null
        return if (task.indent == 0) computeTaskDropTarget(task) else computeSubtaskDropTarget(task)
    }

    /** A top level task moves between the other ones, over their subtasks. */
    private fun computeTaskDropTarget(task: TaskUIModel.Todo): TaskDropTarget? {
        val blocks = topLevelBlocks()
        val draggedIndex = blocks.indexOfFirst { it.first().id == task.id }
        val visibleBlocks = visibleBlocks(blocks)
        val lastBlock = visibleBlocks.lastOrNull() ?: return null
        val nextBlock = visibleBlocks.firstOrNull { pointerContentY < (it.top + it.bottom) / 2f }
        val insertionIndex = nextBlock?.index ?: (lastBlock.index + 1)
        return TaskDropTarget(
            parentTask = null,
            previousTask = blocks.getOrNull(insertionIndex - 1)?.first(),
            lineY = nextBlock?.let { lineAbove(it.top) } ?: lineBelow(lastBlock.bottom),
            // neither right before nor right after itself
            isMove = insertionIndex != draggedIndex && insertionIndex != draggedIndex + 1,
        )
    }

    /**
     * A subtask moves between any tasks.
     *
     * After the last subtask of a task, it's either one more subtask or the next top level task:
     * it takes the level of the row under the pointer.
     */
    private fun computeSubtaskDropTarget(task: TaskUIModel.Todo): TaskDropTarget? {
        val visibleItems = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val visibleTasks = tasks.mapNotNull { visibleTask -> visibleItems[visibleTask.id.value]?.let { visibleTask to it } }
        val halfSpacing = listState.layoutInfo.mainAxisItemSpacing / 2f
        val (hoveredTask, hoveredItem) = visibleTasks.lastOrNull { (_, item) -> pointerContentY >= item.offset - halfSpacing }
            ?: visibleTasks.firstOrNull()
            ?: return null
        val hoveredBottom = hoveredItem.offset + hoveredItem.size
        val isUpperHalf = pointerContentY < hoveredItem.offset + hoveredItem.size / 2f

        val otherTasks = tasks.filterNot { it.id == task.id }
        val draggedIndex = tasks.indexOfFirst { it.id == task.id }
        val currentParent = otherTasks.parentAt(draggedIndex)
        val currentPreviousTask = otherTasks.previousSiblingAt(draggedIndex, currentParent)

        val insertionIndex: Int
        val parentTask: TaskUIModel.Todo?
        if (pointerContentY >= hoveredBottom && hoveredTask.id == tasks.last().id) {
            insertionIndex = otherTasks.size
            parentTask = null
        } else if (hoveredTask.id == task.id) {
            insertionIndex = draggedIndex
            parentTask = currentParent
        } else {
            val hoveredIndex = otherTasks.indexOfFirst { it.id == hoveredTask.id }
            insertionIndex = if (isUpperHalf) hoveredIndex else hoveredIndex + 1
            val hasSubtasks = hoveredTask.id == currentParent?.id || (otherTasks.getOrNull(hoveredIndex + 1)?.indent ?: 0) > 0
            parentTask = when {
                hoveredTask.indent > 0 -> otherTasks.parentAt(hoveredIndex)
                !isUpperHalf && hasSubtasks -> hoveredTask
                else -> null
            }
        }
        val previousTask = otherTasks.previousSiblingAt(insertionIndex, parentTask)
        return TaskDropTarget(
            parentTask = parentTask,
            previousTask = previousTask,
            lineY = if (isUpperHalf) lineAbove(hoveredItem.offset) else lineBelow(hoveredBottom),
            isMove = parentTask?.id != currentParent?.id || previousTask?.id != currentPreviousTask?.id,
        )
    }

    private fun List<TaskUIModel.Todo>.parentAt(index: Int): TaskUIModel.Todo? =
        subList(0, index).lastOrNull { it.indent == 0 }

    private fun List<TaskUIModel.Todo>.previousSiblingAt(index: Int, parentTask: TaskUIModel.Todo?): TaskUIModel.Todo? = when (parentTask) {
        null -> parentAt(index)
        else -> subList(0, index).lastOrNull()?.takeIf { it.indent > 0 }
    }

    private val pointerContentY: Float
        get() = pointerY + listState.layoutInfo.viewportStartOffset

    private fun lineAbove(top: Int): Float = lineAt(top - listState.layoutInfo.mainAxisItemSpacing / 2f)

    private fun lineBelow(bottom: Int): Float = lineAt(bottom + listState.layoutInfo.mainAxisItemSpacing / 2f)

    private fun lineAt(contentY: Float): Float {
        val layoutInfo = listState.layoutInfo
        return (contentY - layoutInfo.viewportStartOffset).coerceIn(0f, layoutInfo.viewportSize.height.toFloat())
    }

    /** The top level tasks, each one followed by its subtasks. */
    private fun topLevelBlocks(): List<List<TaskUIModel.Todo>> {
        val blocks = mutableListOf<MutableList<TaskUIModel.Todo>>()
        tasks.forEach {
            if (it.indent == 0) blocks += mutableListOf(it) else blocks.lastOrNull()?.add(it)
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
