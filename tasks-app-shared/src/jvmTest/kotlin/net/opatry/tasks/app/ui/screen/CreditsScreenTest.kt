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

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.mikepenz.aboutlibraries.Libs
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.credits_screen_license_unknown_authors
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class CreditsScreenTest {

    private fun library(id: String, name: String = id, developer: String? = null, organization: String? = null): String {
        val developers = developer?.let { """{"name":"$it"}""" }.orEmpty()
        val org = organization?.let { ""","organization":{"name":"$it"}""" }.orEmpty()
        return """{"uniqueId":"$id","name":"$name","developers":[$developers],"licenses":[]$org}"""
    }

    private fun assertScreenShows(vararg libraries: String, expected: Map<String, Int>) = runComposeUiTest {
        val libs = Libs.Builder()
            .withJson("""{"libraries":[${libraries.joinToString(",")}],"licenses":{}}""")
            .build()
        var unknownAuthors = ""
        setContent {
            unknownAuthors = stringResource(Res.string.credits_screen_license_unknown_authors)
            MaterialTheme {
                CreditsScreenContent(libs) {}
            }
        }

        expected.forEach { (text, count) ->
            onAllNodesWithText(text).assertCountEquals(count)
        }
        onAllNodesWithText(unknownAuthors).assertCountEquals(0)
    }

    @Test
    fun `Given libraries whose POM names nobody, then they are grouped under their known maker`() = assertScreenShows(
        library("com.google.firebase:firebase-common"),
        library("com.google.android.gms:play-services-base", name = "play-services-base"),
        library("com.google.android.datatransport:transport-api"),
        library("javax.inject:javax.inject", name = "javax.inject"),
        expected = mapOf("Firebase" to 1, "Google" to 1, "The JSR-330 Expert Group" to 1),
    )

    @Test
    fun `Given a library named after its Maven coordinates, then only the artifact is shown`() = assertScreenShows(
        library("com.google.firebase:firebase-common"),
        expected = mapOf("firebase-common" to 1, "com.google.firebase:firebase-common" to 0),
    )

    @Test
    fun `Given the same author spelled in several ways, then there is a single group`() = assertScreenShows(
        library("a:one", organization = "Google LLC"),
        library("com.google.android.gms:two"),
        library("b:three", developer = "Jetbrains Team"),
        library("b:four", developer = "JetBrains Team"),
        expected = mapOf("Google" to 1, "Google LLC" to 0, "JetBrains Team" to 1, "Jetbrains Team" to 0),
    )
}
