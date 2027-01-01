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

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class AppDropdownMenuPositionTest {
    private val window = IntSize(width = 400, height = 800)
    private val margin = 16
    private val menu = IntSize(width = 200, height = 300)

    @Test
    fun menu_opened_from_the_window_edge_stays_inside_the_margin() {
        // trailing icon touching the right edge of the window
        val anchor = IntRect(left = 376, top = 8, right = 400, bottom = 32)

        val offset = dropdownMenuOffset(anchor, window, menu, margin)

        assertEquals(IntOffset(x = 184, y = 32), offset)
        assertEquals(margin, window.width - (offset.x + menu.width))
    }

    @Test
    fun menu_is_aligned_to_the_end_of_its_anchor_below_it() {
        val anchor = IntRect(left = 200, top = 100, right = 240, bottom = 140)

        assertEquals(IntOffset(x = 40, y = 140), dropdownMenuOffset(anchor, window, menu, margin))
    }

    @Test
    fun menu_opened_near_the_bottom_edge_stays_inside_the_margin() {
        val anchor = IntRect(left = 200, top = 760, right = 240, bottom = 790)

        val offset = dropdownMenuOffset(anchor, window, menu, margin)

        assertEquals(window.height - margin - menu.height, offset.y)
    }

    @Test
    fun menu_wider_than_the_window_is_kept_at_the_margin_on_the_left() {
        val anchor = IntRect(left = 0, top = 0, right = 10, bottom = 10)

        assertEquals(margin, dropdownMenuOffset(anchor, window, IntSize(500, 100), margin).x)
    }
}
