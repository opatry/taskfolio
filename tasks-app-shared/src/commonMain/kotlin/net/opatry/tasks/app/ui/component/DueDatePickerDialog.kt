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

import CalendarX2
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import net.opatry.tasks.app.ui.component.DueDatePickerDialogTestTag.CONFIRM_BUTTON
import net.opatry.tasks.app.ui.component.DueDatePickerDialogTestTag.RESET_BUTTON
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.dialog_cancel
import net.opatry.tasks.resources.task_due_date_reset
import net.opatry.tasks.resources.task_due_date_update_cta
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@VisibleForTesting
object DueDatePickerDialogTestTag {
    const val CONFIRM_BUTTON = "DUE_DATE_PICKER_CONFIRM_BUTTON"
    const val RESET_BUTTON = "DUE_DATE_PICKER_RESET_BUTTON"
}

/** @param onDueDateChange given `null` to remove the date. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueDatePickerDialog(
    initialDueDate: LocalDate?,
    onDismissRequest: () -> Unit,
    onDueDateChange: (LocalDate?) -> Unit,
) {
    // the picker only knows days in UTC
    val state = rememberDatePickerState(initialDueDate?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds())
    val selectedDate = state.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date }

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        // all the buttons on a single line: the height of the dialog is limited, a month of six weeks needs the rest of it
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (initialDueDate != null) {
                    TooltipIconButton(
                        label = stringResource(Res.string.task_due_date_reset),
                        onClick = { onDueDateChange(null) },
                        modifier = Modifier.testTag(RESET_BUTTON),
                    ) {
                        Icon(LucideIcons.CalendarX2, null, tint = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(Res.string.dialog_cancel))
                }
                Button(
                    onClick = { onDueDateChange(selectedDate) },
                    modifier = Modifier.testTag(CONFIRM_BUTTON),
                    enabled = selectedDate != null,
                ) {
                    Text(stringResource(Res.string.task_due_date_update_cta))
                }
            }
        },
    ) {
        DatePicker(state)
    }
}
