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

package net.opatry.tasks.app.development

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.screen.DesignSystemContent
import net.opatry.tasks.app.ui.screen.DevelopmentToolsContent
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import kotlin.test.Test

/** Rows keep away from the edges of their pane, as their rounded shape shows once hovered or selected. */
@OptIn(ExperimentalTestApi::class)
class DevelopmentPanesTest {
    private fun ComposeUiTest.assertRowIsInset(text: String) {
        onNode(hasText(text) and hasClickAction()).assertLeftPositionInRootIsEqualTo(8.dp)
    }

    @Test
    fun `rows of the tools are inset`() = runComposeUiTest {
        val viewModel = DevelopmentViewModel(mock(), mock(), mock { on { getTaskLists() } doReturn kotlinx.coroutines.flow.flowOf(emptyList()) }, FakeRemoteErrors())
        setContent { DevelopmentToolsContent(viewModel) }

        assertRowIsInset("Empty list")
    }

    @Test
    fun `rows of the design system are inset`() = runComposeUiTest {
        setContent { DesignSystemContent() }

        assertRowIsInset("Headline")
    }
}
