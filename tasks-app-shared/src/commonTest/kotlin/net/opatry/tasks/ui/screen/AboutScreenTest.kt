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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.coroutines.runBlocking
import net.opatry.tasks.app.ui.screen.AboutApp
import net.opatry.tasks.app.ui.screen.AboutScreen
import net.opatry.tasks.app.ui.screen.AboutScreenTestTag
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.about_screen_rate_item
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AboutScreenTest {
    private val rateLabel = runBlocking { getString(Res.string.about_screen_rate_item) }
    private val openedUris = mutableListOf<String>()

    private fun ComposeUiTest.setAboutScreen(
        storeUrl: String? = null,
        onAddWidget: (() -> Unit)? = null,
    ) = setContent {
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUris += uri
            }
        }
        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
            AboutScreen(AboutApp("Taskfolio", "1.0", storeUrl, onAddWidget) { "" })
        }
    }

    @Test
    fun given_a_store_when_clicking_rate_then_should_open_its_page() = runComposeUiTest {
        setAboutScreen("https://store/taskfolio")

        onNodeWithText(rateLabel).performClick()

        assertEquals(listOf("https://store/taskfolio"), openedUris)
    }

    @Test
    fun given_no_store_then_should_not_offer_to_rate() = runComposeUiTest {
        setAboutScreen(storeUrl = null)

        onNodeWithText(rateLabel).assertDoesNotExist()
    }

    @Test
    fun given_a_platform_with_widgets_when_clicking_add_widget_then_should_request_it() = runComposeUiTest {
        var requests = 0
        setAboutScreen(onAddWidget = { requests++ })

        onNodeWithTag(AboutScreenTestTag.ADD_WIDGET).performClick()

        assertEquals(1, requests)
    }

    @Test
    fun given_a_platform_without_widgets_then_should_not_offer_to_add_one() = runComposeUiTest {
        setAboutScreen(onAddWidget = null)

        onNodeWithTag(AboutScreenTestTag.ADD_WIDGET).assertDoesNotExist()
    }
}
