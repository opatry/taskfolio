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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavBackStackSerializer

@Composable
fun rememberTabNavigator(startTab: AppTasksScreen): TabNavigator {
    val openTabs = rememberSerializable(serializer = NavBackStackSerializer(AppTasksScreen.serializer())) {
        NavBackStack(startTab)
    }
    return remember(startTab, openTabs) { TabNavigator(startTab, openTabs) }
}

/**
 * Navigates between the tabs of the app. Back always returns to [startTab], and leaves the app from there.
 *
 * @param openTabs the tabs whose state is kept, the current one last. Always holds [startTab].
 */
@Stable
class TabNavigator(
    private val startTab: AppTasksScreen,
    private val openTabs: NavBackStack<AppTasksScreen>,
) {
    val currentTab: AppTasksScreen
        get() = openTabs.last()

    /** Shows [tab], as it was left if it is still open. */
    fun select(tab: AppTasksScreen) {
        if (tab == currentTab) return
        openTabs.remove(tab)
        openTabs.add(tab)
    }

    /** Closes the current tab, which forgets its state. */
    fun goBack() {
        val closedTab = currentTab
        if (closedTab == startTab) return
        select(startTab)
        openTabs.remove(closedTab)
    }

    /**
     * The entries to display: [startTab], with the current tab above it if it is another one.
     * The other open tabs are not displayed, but their state is kept.
     */
    @Composable
    fun rememberEntries(entryProvider: (AppTasksScreen) -> NavEntry<AppTasksScreen>): List<NavEntry<AppTasksScreen>> {
        val entries = rememberDecoratedNavEntries(
            backStack = openTabs,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = entryProvider,
        )
        return listOf(startTab, currentTab).distinct().map { tab -> entries[openTabs.indexOf(tab)] }
    }
}
