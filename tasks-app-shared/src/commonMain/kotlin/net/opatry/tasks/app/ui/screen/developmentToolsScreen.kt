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

package net.opatry.tasks.app.ui.screen

import ChevronDown
import CircleFadingPlus
import LucideIcons
import RefreshCw
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.opatry.tasks.app.development.DEV_LIST_PREFIX
import net.opatry.tasks.app.development.FakeRemoteError
import net.opatry.tasks.app.development.FakeRemoteErrors
import net.opatry.tasks.app.development.SpecialCase
import net.opatry.tasks.app.development.TasksEndpoint
import net.opatry.tasks.app.development.TasksEndpointFamily
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.component.AppDropdownMenu
import net.opatry.tasks.app.ui.component.AppListItem
import net.opatry.tasks.app.ui.component.RowsInset
import androidx.compose.material3.DropdownMenuItem

private val indentDepths = listOf(2, 3, 5)

// debug builds only, not translated

@Composable
internal fun DevelopmentToolsContent(
    viewModel: DevelopmentViewModel,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val taskLists by viewModel.taskLists.collectAsStateWithLifecycle(emptyList())

    Column(modifier.verticalScroll(scrollState).padding(start = RowsInset, end = RowsInset, bottom = 16.dp)) {
        Hint("Generated lists are prefixed with $DEV_LIST_PREFIX. They sync to the signed in account like any list.")

        OverIndentedList(taskLists, enabled = !isBusy, onGenerate = viewModel::generateOverIndentedList)
        SpecialCases(viewModel, enabled = !isBusy)
        FakeRemoteErrorsSection(viewModel.fakeRemoteErrors)
    }
}

@Composable
private fun OverIndentedList(
    taskLists: List<Pair<Long, String>>,
    enabled: Boolean,
    onGenerate: (depth: Int, taskListId: Long?) -> Unit,
) {
    var depth by rememberSaveable { mutableStateOf(indentDepths.first()) }
    var taskListId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isMenuExpanded by remember { mutableStateOf(false) }
    val newListLabel = "New ${DEV_LIST_PREFIX}list"

    SectionTitle("Over-indented list")
    SubsectionTitle("Deepest indent level")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        indentDepths.forEachIndexed { index, value ->
            SegmentedButton(
                selected = value == depth,
                onClick = { depth = value },
                shape = SegmentedButtonDefaults.itemShape(index, indentDepths.size),
            ) {
                Text(value.toString())
            }
        }
    }
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            OutlinedButton(onClick = { isMenuExpanded = true }) {
                Text(taskLists.firstOrNull { it.first == taskListId }?.second ?: newListLabel)
                Icon(LucideIcons.ChevronDown, null, Modifier.padding(start = 8.dp))
            }
            AppDropdownMenu(expanded = isMenuExpanded, onDismissRequest = { isMenuExpanded = false }) {
                (listOf(null to newListLabel) + taskLists).forEach { (id, title) ->
                    DropdownMenuItem(
                        text = { Text(title) },
                        onClick = {
                            taskListId = id
                            isMenuExpanded = false
                        },
                    )
                }
            }
        }
        Button(
            // a list deleted since it was picked falls back to a new one
            onClick = { onGenerate(depth, taskListId?.takeIf { id -> taskLists.any { it.first == id } }) },
            enabled = enabled,
        ) {
            Text("Generate")
        }
    }
}

@Composable
private fun SpecialCases(viewModel: DevelopmentViewModel, enabled: Boolean) {
    var isConfirmingDeletion by remember { mutableStateOf(false) }

    SectionTitle("Special cases")
    SpecialCase.entries.forEach { case ->
        AppListItem(
            onClick = { if (enabled) viewModel.generate(case) },
            headlineContent = { Text(case.label) },
            supportingContent = { Text(case.description) },
            trailingContent = { Icon(LucideIcons.CircleFadingPlus, null) },
        )
    }
    AppListItem(
        onClick = { if (enabled) viewModel.resetCleanupSnoozes() },
        headlineContent = { Text("Offer cleanup again") },
        supportingContent = { Text("Forget that it was postponed") },
        trailingContent = { Icon(LucideIcons.RefreshCw, null) },
    )
    Button(
        onClick = { isConfirmingDeletion = true },
        modifier = Modifier.padding(horizontal = 16.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Text("Delete all ${DEV_LIST_PREFIX}lists")
    }

    if (isConfirmingDeletion) {
        AlertDialog(
            onDismissRequest = { isConfirmingDeletion = false },
            text = { Text("Delete all ${DEV_LIST_PREFIX}lists, here and on Google Tasks?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDeletion = false
                        viewModel.deleteGeneratedLists()
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { isConfirmingDeletion = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FakeRemoteErrorsSection(errors: FakeRemoteErrors) {
    val state by errors.state.collectAsStateWithLifecycle()

    SectionTitle("Fake remote errors")
    Hint("Pick an error to start faking it, tap it again to stop. Off after an app restart.")
    SubsectionTitle("Error")
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FakeRemoteError.entries.forEach { error ->
            FilterChip(
                selected = state.error == error,
                onClick = { errors.toggle(error) },
                label = { Text(error.label) },
            )
        }
    }
    SubsectionTitle("Endpoints it applies to")
    TasksEndpointFamily.entries.forEach { family ->
        EndpointFamily(family, state.endpoints, errors::setEndpoints)
    }
}

@Composable
private fun EndpointFamily(
    family: TasksEndpointFamily,
    failing: Set<TasksEndpoint>,
    onChange: (Collection<TasksEndpoint>, Boolean) -> Unit,
) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val endpoints = TasksEndpoint.entries.filter { it.family == family }
    val count = endpoints.count(failing::contains)
    val familyState = when (count) {
        0 -> ToggleableState.Off
        endpoints.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    val chevronRotation by animateFloatAsState(if (isExpanded) 180f else 0f)

    AppListItem(
        onClick = { isExpanded = !isExpanded },
        leadingContent = {
            Icon(
                imageVector = LucideIcons.ChevronDown,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        },
        headlineContent = { Text(family.label) },
        supportingContent = { Text("$count of ${endpoints.size} endpoints") },
        trailingContent = {
            TriStateCheckbox(state = familyState, onClick = { onChange(endpoints, familyState != ToggleableState.On) })
        },
    )
    AnimatedVisibility(
        visible = isExpanded,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column {
            endpoints.forEach { endpoint ->
                val isFailing = endpoint in failing
                AppListItem(
                    modifier = Modifier.padding(start = 40.dp),
                    onClick = { onChange(listOf(endpoint), !isFailing) },
                    headlineContent = { Text(endpoint.label) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isFailing, onCheckedChange = { onChange(listOf(endpoint), it) })
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SubsectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
