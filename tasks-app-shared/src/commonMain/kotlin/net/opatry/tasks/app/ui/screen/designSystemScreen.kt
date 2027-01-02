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

import CircleCheck
import CloudOff
import LucideIcons
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.ui.component.AppListItem
import net.opatry.tasks.app.ui.component.Banner
import net.opatry.tasks.app.ui.component.RowsInset

/** The building blocks of the app, as they look with the current theme. Debug builds only, not translated. */
@Composable
internal fun DesignSystemContent(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    // takes the focus Android gives to the screen when it opens, else the text field does and shows the keyboard
    Column(modifier.focusable().verticalScroll(scrollState).padding(horizontal = RowsInset, vertical = 8.dp)) {
        Section {
            Colors()
            Typography()
            Controls()
        }
        Feedback()
    }
}

/** Aligns content which isn't a row with the content of the rows. */
@Composable
private fun Section(content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = RowsInset)) { content() }
}

@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Colors() {
    val scheme = MaterialTheme.colorScheme
    Title("Colors")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple("primary", scheme.primary, scheme.onPrimary),
            Triple("primaryContainer", scheme.primaryContainer, scheme.onPrimaryContainer),
            Triple("secondary", scheme.secondary, scheme.onSecondary),
            Triple("secondaryContainer", scheme.secondaryContainer, scheme.onSecondaryContainer),
            Triple("tertiary", scheme.tertiary, scheme.onTertiary),
            Triple("tertiaryContainer", scheme.tertiaryContainer, scheme.onTertiaryContainer),
            Triple("surface", scheme.surface, scheme.onSurface),
            Triple("surfaceContainer", scheme.surfaceContainer, scheme.onSurfaceVariant),
            Triple("error", scheme.error, scheme.onError),
            Triple("errorContainer", scheme.errorContainer, scheme.onErrorContainer),
        ).forEach { (name, background, content) -> Swatch(name, background, content) }
    }
}

@Composable
private fun Swatch(name: String, background: Color, content: Color) {
    Text(
        text = name,
        style = MaterialTheme.typography.labelSmall,
        color = content,
        modifier = Modifier
            .background(background, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 16.dp),
    )
}

@Composable
private fun Typography() {
    val typography = MaterialTheme.typography
    Title("Typography")
    listOf(
        "Headline small" to typography.headlineSmall,
        "Title large" to typography.titleLarge,
        "Title medium" to typography.titleMedium,
        "Title small" to typography.titleSmall,
        "Body large" to typography.bodyLarge,
        "Body medium" to typography.bodyMedium,
        "Label medium" to typography.labelMedium,
        "Label small" to typography.labelSmall,
    ).forEach { (name, style) -> Text(name, style = style) }
}

@Composable
private fun Controls() {
    var isChecked by rememberSaveable { mutableStateOf(true) }
    var text by rememberSaveable { mutableStateOf("") }

    Title("Buttons")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {}) { Text("Filled") }
        FilledTonalButton(onClick = {}) { Text("Tonal") }
        OutlinedButton(onClick = {}) { Text("Outlined") }
        TextButton(onClick = {}) { Text("Text") }
    }

    Title("Inputs")
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Task title") })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(isChecked, { isChecked = it })
        Switch(isChecked, { isChecked = it })
        FilterChip(selected = isChecked, onClick = { isChecked = !isChecked }, label = { Text("Filter chip") })
        AssistChip(onClick = {}, label = { Text("Assist chip") })
    }
}

@Composable
private fun Feedback() {
    Section { Title("List item") }
    AppListItem(
        onClick = {},
        leadingContent = { Icon(LucideIcons.CircleCheck, null) },
        headlineContent = { Text("Headline") },
        supportingContent = { Text("Supporting text") },
    )
    Section {
        Title("Banner")
    }
    Banner(message = "Banner message", icon = LucideIcons.CloudOff) {}
    Section {
        Title("Progress")
        CircularProgressIndicator(Modifier.size(32.dp))
    }
}
