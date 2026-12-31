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

package net.opatry.tasks.app.presentation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeThemeModeStorage(initial: ThemeMode) : ThemeModeStorage {
    val stored = MutableStateFlow(initial)
    override val themeMode = stored

    override suspend fun update(themeMode: ThemeMode) {
        stored.value = themeMode
    }
}

class ThemeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `given a stored theme then should expose it`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ThemeViewModel(FakeThemeModeStorage(ThemeMode.Dark))

        advanceUntilIdle()
        assertEquals(ThemeMode.Dark, viewModel.themeMode.value)
    }

    @Test
    fun `given no stored theme then should follow the system`() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = ThemeViewModel(FakeThemeModeStorage(ThemeMode.System))

        advanceUntilIdle()
        assertEquals(ThemeMode.System, viewModel.themeMode.value)
    }

    @Test
    fun `given a selected theme then should apply it live and store it`() = runTest(mainDispatcherRule.testDispatcher) {
        val storage = FakeThemeModeStorage(ThemeMode.System)
        val viewModel = ThemeViewModel(storage)

        viewModel.selectThemeMode(ThemeMode.Light)
        advanceUntilIdle()

        assertEquals(ThemeMode.Light, viewModel.themeMode.value)
        assertEquals(ThemeMode.Light, storage.stored.value)
    }
}
