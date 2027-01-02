/*
 * Copyright (c) 2025 Olivier Patry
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

package net.opatry.tasks.data.model

import kotlinx.datetime.LocalDate
import kotlin.time.Instant


data class TaskDataModel(
    val id: Long,
    val title: String,
    val notes: String = "",
    val isCompleted: Boolean = false,
    val dueDate: Instant? = null,
    val deadline: LocalDate? = null,
    val lastUpdateDate: Instant,
    val completionDate: Instant? = null,
    val position: String,
    val indent: Int,
    val isParentTask: Boolean,
    /** Set whatever the sorting, unlike [indent] which is only meaningful with the user defined one. */
    val parentTaskId: Long? = null,
) {
    init {
        when {
            isCompleted -> require(!isParentTask) { "Completed tasks cannot be parent tasks." }
            isParentTask -> require(indent == 0) { "Parent tasks must have an indent of 0." }
        }
    }
}
