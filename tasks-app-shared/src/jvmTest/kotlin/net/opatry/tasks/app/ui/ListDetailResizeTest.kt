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

package net.opatry.tasks.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import net.opatry.tasks.app.presentation.DevelopmentViewModel
import net.opatry.tasks.app.ui.screen.DevelopmentTools
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.screen.SettingsScreen
import net.opatry.tasks.app.ui.screen.SettingsScreenTestTag
import org.mockito.kotlin.mock
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ListDetailResizeTest {
    @Test
    fun `the list leaves the screen when the window gets too narrow for both panes`() = runDesktopComposeUiTest(width = 1400, height = 900) {
        var width by mutableStateOf(1200)
        val development = DevelopmentTools(mock<DevelopmentViewModel>()) {}
        setContent {
            val density = LocalDensity.current.density
            val windowInfo = remember {
                object : WindowInfo {
                    override val isWindowFocused = true
                    override val containerSize get() = IntSize((width * density).toInt(), (800 * density).toInt())
                }
            }
            CompositionLocalProvider(LocalWindowInfo provides windowInfo) {
                Box(Modifier.requiredSize(width.dp, 800.dp)) {
                    SettingsScreen(SettingsApp("Taskfolio", "1.0", development = development, credits = MutableStateFlow(null)), onClose = {}, accountSection = {})
                }
            }
        }
        onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(SettingsScreenTestTag.DESIGN_SYSTEM))
        onNodeWithTag(SettingsScreenTestTag.DESIGN_SYSTEM).performClick()
        waitForIdle()
        onNodeWithTag(SettingsScreenTestTag.DESIGN_SYSTEM).assertExists()

        width = 700
        waitForIdle()

        onAllNodesWithTag(SettingsScreenTestTag.DESIGN_SYSTEM).assertCountEquals(0)
    }
}
