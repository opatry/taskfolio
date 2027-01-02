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

package net.opatry.tasks.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.opatry.logging.Logger
import net.opatry.tasks.app.development.DevDataGenerator
import net.opatry.tasks.app.development.FakeRemoteErrors
import net.opatry.tasks.app.development.SpecialCase
import net.opatry.tasks.data.TaskRepository

class DevelopmentViewModel(
    private val logger: Logger,
    private val generator: DevDataGenerator,
    taskRepository: TaskRepository,
    val fakeRemoteErrors: FakeRemoteErrors,
) : ViewModel() {
    /** Title of the task lists, by id. */
    val taskLists = taskRepository.getTaskLists().map { lists -> lists.map { it.id to it.title } }

    private val _isBusy = MutableStateFlow(false)
    val isBusy = _isBusy.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    fun generate(case: SpecialCase) = run("${case.label} generated") { generator.generate(case) }

    fun generateOverIndentedList(depth: Int, taskListId: Long?) = run("Over-indented list generated") {
        generator.generateOverIndentedList(depth, taskListId)
    }

    fun deleteGeneratedLists() = run("[DEV] lists deleted") { generator.deleteGeneratedLists() }

    fun resetCleanupSnoozes() = run("Cleanup offer reset") { generator.resetCleanupSnoozes() }

    private fun run(success: String, action: suspend () -> Unit) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val message = try {
                action()
                success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.logError("Development action failed", e)
                "Failed: ${e.message}"
            } finally {
                _isBusy.value = false
            }
            _messages.emit(message)
        }
    }
}
