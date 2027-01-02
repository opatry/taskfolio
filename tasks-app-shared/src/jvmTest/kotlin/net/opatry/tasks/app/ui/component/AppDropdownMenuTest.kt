/*
 * Copyright (c) 2026 Olivier Patry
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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppDropdownMenuTest {

    private var windowSize = Size.Zero

    private fun ComposeUiTest.openMenu(anchorAlignment: Alignment, itemCount: Int): Rect {
        setContent {
            Box(Modifier.fillMaxSize().testTag("window")) {
                Box(Modifier.align(anchorAlignment).size(48.dp)) {
                    AppDropdownMenu(expanded = true, onDismissRequest = {}, modifier = Modifier.testTag("menu")) {
                        repeat(itemCount) { index ->
                            DropdownMenuItem(text = { Text("Item $index") }, onClick = {})
                        }
                    }
                }
            }
        }
        windowSize = onNodeWithTag("window").fetchSemanticsNode().boundsInWindow.size
        return onNodeWithTag("menu").fetchSemanticsNode().boundsInWindow
    }

    @Test
    fun `menu anchored at the end edge of the window keeps Material margin`() = runComposeUiTest {
        val menu = openMenu(Alignment.TopEnd, itemCount = 3)

        assertEquals(windowSize.width - 8 * density.density, menu.right)
    }

    @Test
    fun `menu anchored at the start edge of the window keeps Material margin`() = runComposeUiTest {
        val menu = openMenu(Alignment.TopStart, itemCount = 3)

        assertTrue(menu.left >= 8 * density.density, "menu starts at ${menu.left}")
    }

    @Test
    fun `menu taller than the window keeps margins and scrolls to its last item`() = runComposeUiTest {
        val menu = openMenu(Alignment.CenterEnd, itemCount = 60)

        assertTrue(menu.top >= 48 * density.density, "menu top is ${menu.top}")
        assertTrue(menu.bottom <= windowSize.height - 48 * density.density, "menu bottom is ${menu.bottom}")
        onNodeWithText("Item 59").performScrollTo().assertIsDisplayed()
    }

    private fun ComposeUiTest.openSubmenu(menuWidth: Dp, itemCount: Int = 3): Rect {
        setContent {
            Box(Modifier.fillMaxSize().testTag("window")) {
                Box(Modifier.align(Alignment.TopEnd).size(48.dp)) {
                    AppDropdownMenu(expanded = true, onDismissRequest = {}, modifier = Modifier.testTag("menu")) {
                        Box(Modifier.width(menuWidth).testTag("item")) {
                            DropdownMenuItem(text = { Text("Move to") }, onClick = {})
                            AppDropdownSubmenu(expanded = true, onDismissRequest = {}, modifier = Modifier.testTag("submenu")) {
                                repeat(itemCount) { index ->
                                    DropdownMenuItem(text = { Text("Item $index") }, onClick = {})
                                }
                            }
                        }
                    }
                }
            }
        }
        windowSize = onNodeWithTag("window").fetchSemanticsNode().boundsInWindow.size
        return onNodeWithTag("submenu").fetchSemanticsNode().boundsInWindow
    }

    private fun ComposeUiTest.itemBounds() = onNodeWithTag("item").fetchSemanticsNode().boundsInWindow

    @Test
    fun `submenu opens beside its menu when there is room`() = runSkikoComposeUiTest(Size(1024f, 768f)) {
        val submenu = openSubmenu(menuWidth = 200.dp)

        assertEquals(itemBounds().left, submenu.right)
        assertEquals(itemBounds().top, submenu.top)
    }

    @Test
    fun `submenu opens over its menu in a narrow window and keeps its item visible`() = runSkikoComposeUiTest(Size(360f, 768f)) {
        val submenu = openSubmenu(menuWidth = 280.dp)

        assertEquals(itemBounds().right, submenu.right)
        assertEquals(itemBounds().bottom, submenu.top)
    }

    @Test
    fun `submenu taller than the window keeps margins and scrolls to its last item`() = runSkikoComposeUiTest(Size(360f, 768f)) {
        val submenu = openSubmenu(menuWidth = 280.dp, itemCount = 60)

        assertTrue(submenu.top >= 48, "submenu top is ${submenu.top}")
        assertTrue(submenu.bottom <= windowSize.height - 48, "submenu bottom is ${submenu.bottom}")
        onNodeWithText("Item 59").performScrollTo().assertIsDisplayed()
    }
}
