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

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import net.opatry.tasks.app.ui.component.BannerTestTag
import net.opatry.tasks.app.ui.component.LiftOnScrollTestTag
import net.opatry.tasks.app.ui.screen.DevelopmentTools
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.screen.SettingsScreen
import net.opatry.tasks.app.ui.screen.SettingsScreenTestTag
import net.opatry.tasks.data.TaskRepository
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

    private fun viewModel(errors: FakeRemoteErrors = FakeRemoteErrors()): DevelopmentViewModel {
        val repository = mock<TaskRepository> { on { getTaskLists() } doReturn flowOf(emptyList()) }
        return DevelopmentViewModel(mock(), mock(), repository, errors)
    }

    private fun ComposeUiTest.openFromSettings(entryTag: String, viewModel: DevelopmentViewModel) {
        val settingsApp = SettingsApp("Taskfolio", "1.0", development = DevelopmentTools(viewModel) {}, credits = MutableStateFlow(null))
        setContent { SettingsScreen(settingsApp, onClose = {}, accountSection = {}) }
        onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(entryTag))
        onNodeWithTag(entryTag).performClick()
    }

    @Test
    fun `top bar of the design system lifts once scrolled`() = runComposeUiTest {
        openFromSettings(SettingsScreenTestTag.DESIGN_SYSTEM, viewModel())

        onNodeWithText("Progress").performScrollTo()

        // the one of the settings list is lifted too
        onAllNodesWithTag(LiftOnScrollTestTag.LIFTED_HEADER).assertCountEquals(2)
    }

    @Test
    fun `top bar of the tools lifts once scrolled`() = runComposeUiTest {
        openFromSettings(SettingsScreenTestTag.DEVELOPMENT_TOOLS, viewModel())

        onNodeWithText("Endpoints it applies to").performScrollTo()

        onAllNodesWithTag(LiftOnScrollTestTag.LIFTED_HEADER).assertCountEquals(2)
    }

    @Test
    fun `faked errors are not warned about in the settings`() = runComposeUiTest {
        val errors = FakeRemoteErrors().apply { toggle(FakeRemoteError.Offline) }

        openFromSettings(SettingsScreenTestTag.DEVELOPMENT_TOOLS, viewModel(errors))

        onNodeWithTag(BannerTestTag.BANNER).assertDoesNotExist()
    }

    @Test
    fun `rows of the tools are inset`() = runComposeUiTest {
        val viewModel = viewModel()
        setContent { DevelopmentToolsContent(viewModel) }

        assertRowIsInset("Empty list")
    }

    @Test
    fun `rows of the design system are inset`() = runComposeUiTest {
        setContent { DesignSystemContent() }

        assertRowIsInset("Headline")
    }
}
