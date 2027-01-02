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

package net.opatry.tasks.app.ui.component

import CalendarDays
import CalendarPlus
import ListPlus
import LucideIcons
import NotepadText
import Target
import X
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.builtins.nullable
import net.opatry.tasks.TodoTaskPosition
import net.opatry.tasks.app.presentation.model.TaskId
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.app.presentation.model.TaskListUIModel
import net.opatry.tasks.app.presentation.model.TaskUIModel
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.app.presentation.model.toDateRange
import net.opatry.tasks.data.model.GoogleTasksLimits
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.CANCEL_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.NOTES_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.RESET_DEADLINE_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.RESET_DUE_DATE_BUTTON
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DEADLINE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DUE_DATE_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DUE_DATE_TODAY_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SET_DUE_DATE_TOMORROW_CHIP
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.SHEET_TITLE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TASK_LIST_TITLE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TITLE_FIELD
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.TITLE_FIELD_ERROR_MESSAGE
import net.opatry.tasks.app.ui.component.TaskEditorBottomSheetTestTag.VALIDATE_BUTTON
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.task_deadline_reset
import net.opatry.tasks.resources.task_deadline_set
import net.opatry.tasks.resources.task_due_date_label_today
import net.opatry.tasks.resources.task_due_date_label_tomorrow
import net.opatry.tasks.resources.task_due_date_reset
import net.opatry.tasks.resources.task_due_date_set
import net.opatry.tasks.resources.task_editor_sheet_edit_title
import net.opatry.tasks.resources.task_editor_sheet_list_dropdown_label
import net.opatry.tasks.resources.task_editor_sheet_new_subtask_title
import net.opatry.tasks.resources.task_editor_sheet_new_task_title
import net.opatry.tasks.resources.task_editor_sheet_notes_field_label
import net.opatry.tasks.resources.task_editor_sheet_notes_field_placeholder
import net.opatry.tasks.resources.task_editor_sheet_title_field_empty_error
import net.opatry.tasks.resources.task_editor_sheet_title_field_label
import net.opatry.tasks.resources.task_editor_sheet_title_field_placeholder
import net.opatry.tasks.resources.task_editor_sheet_validate
import org.jetbrains.compose.resources.stringResource

@VisibleForTesting
object TaskEditorBottomSheetTestTag {
    const val SHEET_TITLE = "TASK_EDITOR_BOTTOM_SHEET_TITLE"
    const val TASK_LIST_TITLE = "TASK_EDITOR_BOTTOM_SHEET_TASK_LIST_TITLE"
    const val TITLE_FIELD = "TASK_EDITOR_TITLE_FIELD"
    const val TITLE_FIELD_ERROR_MESSAGE = "TASK_EDITOR_TITLE_FIELD_ERROR_MESSAGE"
    const val NOTES_FIELD = "TASK_EDITOR_NOTES_FIELD"
    const val DUE_DATE_CHIP = "TASK_EDITOR_DUE_DATE_CHIP"
    const val RESET_DUE_DATE_BUTTON = "TASK_EDITOR_RESET_DUE_DATE_BUTTON"
    const val SET_DUE_DATE_TODAY_CHIP = "TASK_EDITOR_SET_DUE_DATE_TODAY_CHIP"
    const val SET_DUE_DATE_TOMORROW_CHIP = "TASK_EDITOR_SET_DUE_DATE_TOMORROW_CHIP"
    const val SET_DUE_DATE_CHIP = "TASK_EDITOR_SET_DUE_DATE_CHIP"
    const val DEADLINE_CHIP = "TASK_EDITOR_DEADLINE_CHIP"
    const val RESET_DEADLINE_BUTTON = "TASK_EDITOR_RESET_DEADLINE_BUTTON"
    const val SET_DEADLINE_CHIP = "TASK_EDITOR_SET_DEADLINE_CHIP"
    const val CANCEL_BUTTON = "TASK_EDITOR_CANCEL_BUTTON"
    const val VALIDATE_BUTTON = "TASK_EDITOR_VALIDATE_BUTTON"
}

/** Whether a sheet gives the focus to its first field when it opens. Off for pictures, without cursor nor keyboard. */
val LocalFocusOnOpen = staticCompositionLocalOf { true }

/** What the user entered in the sheet. */
data class TaskEdition(
    val taskList: TaskListUIModel,
    val title: String,
    val notes: String,
    val dueDate: LocalDate?,
    val deadline: LocalDate?,
)

enum class TaskEditMode {
    Edit,
    NewTask,
    NewSubTask,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorBottomSheet(
    editMode: TaskEditMode,
    task: TaskUIModel?,
    allTaskLists: List<TaskListUIModel>,
    selectedTaskList: TaskListUIModel,
    // when nothing behind the sheet tells it
    showTaskListTitle: Boolean = false,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    onDismiss: () -> Unit,
    onValidate: (TaskEdition) -> Unit,
) {
    val initialTitle = task?.title.orEmpty()
    // all of it is saved, and kept from what the task was when the sheet opened
    var newTitle by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialTitle, selection = TextRange(initialTitle.length)))
    }
    // avoid displaying an error message when user didn't even started to write content
    var alreadyHadSomeContent by rememberSaveable { mutableStateOf(initialTitle.isNotBlank()) }
    val titleHasError = newTitle.text.isBlank()
    var newNotes by rememberSaveable { mutableStateOf(task?.notes.orEmpty()) }
    var newDueDate by rememberSerializable(stateSerializer = LocalDate.serializer().nullable) { mutableStateOf(task?.dueDate) }
    var newDeadline by rememberSerializable(stateSerializer = LocalDate.serializer().nullable) { mutableStateOf(task?.deadline) }
    var showDueDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeadlinePicker by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        dragHandle = null,
    ) {
        val sheetTitleRes = when (editMode) {
            TaskEditMode.Edit -> Res.string.task_editor_sheet_edit_title
            TaskEditMode.NewSubTask -> Res.string.task_editor_sheet_new_subtask_title
            TaskEditMode.NewTask -> Res.string.task_editor_sheet_new_task_title
        }
        var expandTaskListsDropDown by remember { mutableStateOf(false) }
        var targetList by remember { mutableStateOf(selectedTaskList) }

        val titleFocusRequester = remember { FocusRequester() }
        // once, not to take the focus back from another field when the screen is recreated
        var shouldFocusTitle by rememberSaveable { mutableStateOf(true) }
        val isFocusedOnOpen = LocalFocusOnOpen.current
        LaunchedEffect(Unit) {
            if (shouldFocusTitle && isFocusedOnOpen) {
                titleFocusRequester.requestFocus()
            }
            shouldFocusTitle = false
        }

        // FIXME doesn't work as expected BottomSheetDefaults.windowInsets.asPaddingValues()
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 8.dp)
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(sheetTitleRes),
                modifier = Modifier.testTag(SHEET_TITLE),
                style = MaterialTheme.typography.titleLarge
            )

            if (showTaskListTitle) {
                Text(
                    text = targetList.title,
                    modifier = Modifier.testTag(TASK_LIST_TITLE),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            OutlinedTextField(
                newTitle,
                onValueChange = {
                    val truncated = it.truncatedTo(GoogleTasksLimits.TITLE_MAX_LENGTH)
                    alreadyHadSomeContent = alreadyHadSomeContent || truncated.text.isNotBlank()
                    newTitle = truncated
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocusRequester)
                    .testTag(TITLE_FIELD),
                label = { Text(stringResource(Res.string.task_editor_sheet_title_field_label)) },
                placeholder = { Text(stringResource(Res.string.task_editor_sheet_title_field_placeholder)) },
                maxLines = 1,
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        AnimatedVisibility(visible = titleHasError && alreadyHadSomeContent) {
                            Text(
                                text = stringResource(Res.string.task_editor_sheet_title_field_empty_error),
                                modifier = Modifier.testTag(TITLE_FIELD_ERROR_MESSAGE),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        LengthCounter(newTitle.text.length, GoogleTasksLimits.TITLE_MAX_LENGTH)
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next,
                ),
                isError = (titleHasError && alreadyHadSomeContent) ||
                    newTitle.text.length >= GoogleTasksLimits.TITLE_MAX_LENGTH,
            )

            OutlinedTextField(
                newNotes,
                onValueChange = { newNotes = it.take(GoogleTasksLimits.NOTES_MAX_LENGTH) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(NOTES_FIELD),
                label = { Text(stringResource(Res.string.task_editor_sheet_notes_field_label)) },
                placeholder = { Text(stringResource(Res.string.task_editor_sheet_notes_field_placeholder)) },
                leadingIcon = { Icon(LucideIcons.NotepadText, null) },
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.weight(1f))
                        LengthCounter(newNotes.length, GoogleTasksLimits.NOTES_MAX_LENGTH)
                    }
                },
                isError = newNotes.length >= GoogleTasksLimits.NOTES_MAX_LENGTH,
                singleLine = false,
                minLines = 2,
                maxLines = 4,
            )

            DueDateField(
                dueDate = newDueDate,
                onDueDateChange = { newDueDate = it },
                onPickDueDate = { showDueDatePicker = true },
            )

            DeadlineField(
                deadline = newDeadline,
                onReset = { newDeadline = null },
                onPick = { showDeadlinePicker = true },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val enableAdvancedTaskEdit = false // TODO implement advanced task edit
                if (enableAdvancedTaskEdit && editMode == TaskEditMode.Edit) {
                    Box {
                        OutlinedTextField(
                            targetList.title,
                            onValueChange = {},
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(Res.string.task_editor_sheet_list_dropdown_label)) },
                            readOnly = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandTaskListsDropDown)
                            },
                        )
                        // the text field is read only, the whole field opens the menu
                        Box(
                            Modifier
                                .matchParentSize()
                                .clickable { expandTaskListsDropDown = true }
                        )

                        AppDropdownMenu(
                            expanded = expandTaskListsDropDown,
                            onDismissRequest = { expandTaskListsDropDown = false }
                        ) {
                            allTaskLists.forEach { taskList ->
                                DropdownMenuItem(
                                    text = { Text(taskList.title) },
                                    onClick = {
                                        targetList = taskList
                                        expandTaskListsDropDown = false
                                    }
                                )
                            }
                        }
                    }

                    // TODO instead of a button opening a dialog, TextField could be editable to let user
                    //  enter the new list name, if targetList isn't part of taskLists, then, it's a new one
                    IconButton(onClick = {}) {
                        Icon(LucideIcons.ListPlus, null)
                    }
                }
            }

            Row(
                Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(Res.string.dialog_cancel),
                        modifier = Modifier.testTag(CANCEL_BUTTON),
                    )
                }
                Button(
                    onClick = {
                        onValidate(TaskEdition(targetList, newTitle.text, newNotes, newDueDate, newDeadline))
                    },
                    modifier = Modifier.testTag(VALIDATE_BUTTON),
                    enabled = !titleHasError
                ) {
                    Text(stringResource(Res.string.task_editor_sheet_validate))
                }
            }
        }
    }

    // after the sheet, to open above it
    if (showDueDatePicker) {
        TaskDatePickerDialog(
            initialDate = newDueDate,
            resetLabel = stringResource(Res.string.task_due_date_reset),
            onDismissRequest = { showDueDatePicker = false },
            onDateChange = {
                newDueDate = it
                showDueDatePicker = false
            },
        )
    }
    if (showDeadlinePicker) {
        TaskDatePickerDialog(
            initialDate = newDeadline,
            resetLabel = stringResource(Res.string.task_deadline_reset),
            onDismissRequest = { showDeadlinePicker = false },
            onDateChange = {
                newDeadline = it
                showDeadlinePicker = false
            },
        )
    }
}

/** The date with a way to remove it, or shortcuts to set one. */
@Composable
private fun DueDateField(
    dueDate: LocalDate?,
    onDueDateChange: (LocalDate?) -> Unit,
    onPickDueDate: () -> Unit,
) {
    DateField(LucideIcons.CalendarDays) {
        if (dueDate != null) {
            val dateRange = dueDate.toDateRange()
            AssistChip(
                onClick = onPickDueDate,
                label = { Text(dateRange.toLabel()) },
                modifier = Modifier.testTag(DUE_DATE_CHIP),
                shape = MaterialTheme.shapes.large,
                colors = AssistChipDefaults.assistChipColors(labelColor = dateRange.toColor()),
            )
            IconButton(onClick = { onDueDateChange(null) }, Modifier.testTag(RESET_DUE_DATE_BUTTON)) {
                Icon(LucideIcons.X, stringResource(Res.string.task_due_date_reset), Modifier.size(18.dp))
            }
        } else {
            val colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { onDueDateChange(currentDay()) },
                    label = { Text(stringResource(Res.string.task_due_date_label_today)) },
                    modifier = Modifier.testTag(SET_DUE_DATE_TODAY_CHIP),
                    shape = MaterialTheme.shapes.large,
                    colors = colors,
                )
                AssistChip(
                    onClick = { onDueDateChange(currentDay().plus(1, DateTimeUnit.DAY)) },
                    label = { Text(stringResource(Res.string.task_due_date_label_tomorrow)) },
                    modifier = Modifier.testTag(SET_DUE_DATE_TOMORROW_CHIP),
                    shape = MaterialTheme.shapes.large,
                    colors = colors,
                )
                AssistChip(
                    onClick = onPickDueDate,
                    label = { Icon(LucideIcons.CalendarPlus, stringResource(Res.string.task_due_date_set), Modifier.size(16.dp)) },
                    modifier = Modifier.testTag(SET_DUE_DATE_CHIP),
                    shape = MaterialTheme.shapes.large,
                    colors = colors,
                )
            }
        }
    }
}

/** No shortcut, a deadline is rarely that close. */
@Composable
private fun DeadlineField(
    deadline: LocalDate?,
    onReset: () -> Unit,
    onPick: () -> Unit,
) {
    DateField(LucideIcons.Target) {
        if (deadline != null) {
            val deadlineRange = deadline.toDateRange()
            AssistChip(
                onClick = onPick,
                label = { Text(deadlineRange.toDeadlineLabel()) },
                modifier = Modifier.testTag(DEADLINE_CHIP),
                shape = MaterialTheme.shapes.large,
                colors = AssistChipDefaults.assistChipColors(labelColor = deadlineRange.toColor()),
            )
            IconButton(onClick = onReset, Modifier.testTag(RESET_DEADLINE_BUTTON)) {
                Icon(LucideIcons.X, stringResource(Res.string.task_deadline_reset), Modifier.size(18.dp))
            }
        } else {
            AssistChip(
                onClick = onPick,
                label = { Text(stringResource(Res.string.task_deadline_set)) },
                modifier = Modifier.testTag(SET_DEADLINE_CHIP),
                shape = MaterialTheme.shapes.large,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun DateField(icon: ImageVector, content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            null,
            Modifier.padding(end = 12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

private data class TaskEditorPreviewData(
    val editMode: TaskEditMode,
    val task: TaskUIModel?,
    val taskLists: List<TaskListUIModel> = emptyList(),
    val taskList: TaskListUIModel = TaskListUIModel(
        id = TaskListId(0),
        title = "osef",
    ),
)

private class TaskEditorPreviewParameterProvider : PreviewParameterProvider<TaskEditorPreviewData> {
    override val values: Sequence<TaskEditorPreviewData>
        get() = sequenceOf(
            TaskEditorPreviewData(
                TaskEditMode.NewTask,
                task = null,
                taskLists = emptyList(),
                taskList = TaskListUIModel(
                    id = TaskListId(0),
                    title = "TODO",
                ),
            ),
            TaskEditorPreviewData(
                editMode = TaskEditMode.Edit,
                task = TaskUIModel.Todo(
                    id = TaskId(0),
                    title = "My edited task",
                    dueDate = LocalDate(2018, 6, 23),
                    position = TodoTaskPosition.fromIndex(0),
                ),
                taskList = TaskListUIModel(
                    id = TaskListId(0),
                    title = "Current list",
                ),
            ),
            TaskEditorPreviewData(
                editMode = TaskEditMode.NewSubTask,
                task = null,
                taskList = TaskListUIModel(
                    id = TaskListId(0),
                    title = "Current list",
                ),
            )
        )
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun TaskEditorBottomSheetPreview(
    @PreviewParameter(TaskEditorPreviewParameterProvider::class)
    previewData: TaskEditorPreviewData
) {
    TaskfolioThemedPreview {
        val sheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.Expanded
        )
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("Task Editor demo ${previewData.editMode.name}") })
            }
        ) { padding ->
            Column(modifier = Modifier
                .padding(padding)
                .padding(horizontal = 24.dp)) {
                Text("Some screen content", style = MaterialTheme.typography.titleLarge)
                HorizontalDivider()
                Text("Task lists", style = MaterialTheme.typography.titleMedium)
                previewData.taskLists.forEach { taskList ->
                    Text(taskList.title)
                }
                HorizontalDivider()
                Text("Selected task list", style = MaterialTheme.typography.titleMedium)
                Text(previewData.taskList.title)

                // FIXME standard bottom sheet state hides the content

                TaskEditorBottomSheet(
                    editMode = previewData.editMode,
                    task = previewData.task,
                    allTaskLists = previewData.taskLists,
                    sheetState = sheetState,
                    selectedTaskList = previewData.taskList,
                    onDismiss = {},
                    onValidate = {},
                )
            }
        }
    }
}