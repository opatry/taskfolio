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

package net.opatry.tasks.ui.screen

import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import BellOff
import BellRing
import Monitor
import Smartphone
import LucideIcons
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.app.presentation.AppLanguage
import net.opatry.tasks.app.presentation.ThemeMode
import net.opatry.tasks.app.ui.screen.SettingsApp
import net.opatry.tasks.app.ui.screen.SettingsScreen
import net.opatry.tasks.app.ui.screen.SettingsScreenTestTag
import net.opatry.tasks.app.ui.screen.remindersIcon
import net.opatry.tasks.app.ui.screen.themeModeIcon
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_rate_item
import net.opatry.tasks.resources.settings_section_notifications
import net.opatry.tasks.resources.settings_theme_dark
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {
    private val rateLabel = runBlocking { getString(Res.string.about_screen_rate_item) }
    private val darkLabel = runBlocking { getString(Res.string.settings_theme_dark) }
    private val notificationsLabel = runBlocking { getString(Res.string.settings_section_notifications) }
    private val openedUris = mutableListOf<String>()

    private fun ComposeUiTest.setSettingsScreen(
        storeUrl: String? = null,
        onAddWidget: (() -> Unit)? = null,
        isWidgetAdded: Boolean = false,
        onThemeModeSelected: (ThemeMode) -> Unit = {},
        onLanguageSelected: (AppLanguage) -> Unit = {},
        areRemindersEnabled: Boolean = false,
        onRemindersToggled: ((Boolean) -> Unit)? = null,
    ) = setContent {
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUris += uri
            }
        }
        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
            SettingsScreen(
                settingsApp = SettingsApp(
                    name = "Taskfolio",
                    version = "1.0",
                    storeUrl = storeUrl,
                    onAddWidget = onAddWidget,
                    isWidgetAdded = isWidgetAdded,
                    onThemeModeSelected = onThemeModeSelected,
                    onLanguageSelected = onLanguageSelected,
                    areRemindersEnabled = areRemindersEnabled,
                    onRemindersToggled = onRemindersToggled,
                    credits = MutableStateFlow(null),
                ),
                onClose = {},
                accountSection = {},
            )
        }
    }

    @Test
    fun given_a_store_when_clicking_rate_then_should_open_its_page() = runComposeUiTest {
        setSettingsScreen("https://store/taskfolio")

        onNodeWithText(rateLabel).performClick()

        assertEquals(listOf("https://store/taskfolio"), openedUris)
    }

    @Test
    fun given_no_store_then_should_not_offer_to_rate() = runComposeUiTest {
        setSettingsScreen(storeUrl = null)

        onNodeWithText(rateLabel).assertDoesNotExist()
    }

    @Test
    fun given_a_platform_with_widgets_when_clicking_add_widget_then_should_request_it() = runComposeUiTest {
        var requests = 0
        setSettingsScreen(onAddWidget = { requests++ })

        onNodeWithTag(SettingsScreenTestTag.ADD_WIDGET).performClick()

        assertEquals(1, requests)
    }

    @Test
    fun given_a_platform_without_widgets_then_should_not_offer_to_add_one() = runComposeUiTest {
        setSettingsScreen(onAddWidget = null)

        onNodeWithTag(SettingsScreenTestTag.ADD_WIDGET).assertDoesNotExist()
    }

    @Test
    fun given_reminders_on_when_clicking_them_then_should_turn_them_off() = runComposeUiTest {
        val toggles = mutableListOf<Boolean>()
        setSettingsScreen(areRemindersEnabled = true, onRemindersToggled = { toggles += it })

        onNodeWithTag(SettingsScreenTestTag.REMINDERS).assertIsOn().performClick()

        assertEquals(listOf(false), toggles)
    }

    @Test
    fun reminders_icon_tells_whether_they_are_on() {
        assertEquals(LucideIcons.BellRing, remindersIcon(isEnabled = true))
        assertEquals(LucideIcons.BellOff, remindersIcon(isEnabled = false))
    }

    @Test
    fun given_a_platform_without_reminders_then_should_not_show_them() = runComposeUiTest {
        setSettingsScreen(onRemindersToggled = null)

        onNodeWithTag(SettingsScreenTestTag.REMINDERS).assertDoesNotExist()
        onNodeWithText(notificationsLabel).assertDoesNotExist()
    }

    @Test
    fun given_a_theme_when_clicking_it_then_should_select_it() = runComposeUiTest {
        val selected = mutableListOf<ThemeMode>()
        setSettingsScreen(onThemeModeSelected = { selected += it })

        onNodeWithTag(SettingsScreenTestTag.THEME).performClick()
        onNodeWithText(darkLabel).performClick()

        assertEquals(listOf(ThemeMode.Dark), selected)
    }

    @Test
    fun given_a_widget_already_added_then_should_not_offer_to_add_one() = runComposeUiTest {
        setSettingsScreen(onAddWidget = {}, isWidgetAdded = true)

        onNodeWithTag(SettingsScreenTestTag.ADD_WIDGET).assertDoesNotExist()
    }

    @Test
    fun given_a_language_when_clicking_it_then_should_select_it() = runComposeUiTest {
        val selected = mutableListOf<AppLanguage>()
        setSettingsScreen(onLanguageSelected = { selected += it })

        onNodeWithTag(SettingsScreenTestTag.LANGUAGE).performClick()
        onNodeWithTag(SettingsScreenTestTag.language(AppLanguage.French)).performClick()

        assertEquals(listOf(AppLanguage.French), selected)
    }

    @Test
    fun given_a_compact_window_then_system_theme_should_use_a_smartphone_icon() {
        assertEquals(LucideIcons.Smartphone, themeModeIcon(ThemeMode.System, compact = true))
    }

    @Test
    fun given_a_large_window_then_system_theme_should_use_a_desktop_icon() {
        assertEquals(LucideIcons.Monitor, themeModeIcon(ThemeMode.System, compact = false))
    }

    @Test
    fun release_builds_have_no_development_section() = runComposeUiTest {
        setSettingsScreen()

        onNodeWithTag(SettingsScreenTestTag.DESIGN_SYSTEM).assertDoesNotExist()
        onNodeWithTag(SettingsScreenTestTag.DEVELOPMENT_TOOLS).assertDoesNotExist()
    }
}
