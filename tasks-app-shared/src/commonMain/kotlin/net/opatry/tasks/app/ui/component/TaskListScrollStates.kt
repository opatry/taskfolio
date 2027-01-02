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

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/** Where each task list is scrolled to, by task list id. */
class TaskListScrollStates(private val states: MutableMap<Long, LazyListState> = mutableMapOf()) {
    operator fun get(taskListId: Long): LazyListState = states.getOrPut(taskListId) { LazyListState() }

    companion object {
        val Saver: Saver<TaskListScrollStates, Any> = listSaver(
            save = { scrollStates ->
                scrollStates.states.flatMap { (taskListId, state) ->
                    listOf(taskListId, state.firstVisibleItemIndex.toLong(), state.firstVisibleItemScrollOffset.toLong())
                }
            },
            restore = { saved ->
                val states = saved.chunked(3).associate { (taskListId, index, offset) ->
                    taskListId to LazyListState(index.toInt(), offset.toInt())
                }
                TaskListScrollStates(states.toMutableMap())
            },
        )
    }
}

@Composable
fun rememberTaskListScrollStates(): TaskListScrollStates =
    rememberSaveable(saver = TaskListScrollStates.Saver) { TaskListScrollStates() }
