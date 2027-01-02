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

package net.opatry.tasks.app.presentation

import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.opatry.test.MainDispatcherRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class CreditsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun library(id: String, name: String = id, developer: String? = null, organization: String? = null): String {
        val developers = developer?.let { """{"name":"$it"}""" }.orEmpty()
        val org = organization?.let { ""","organization":{"name":"$it"}""" }.orEmpty()
        return """{"uniqueId":"$id","name":"$name","developers":[$developers],"licenses":[]$org}"""
    }

    private suspend fun credits(vararg libraries: String): List<Pair<String?, List<String>>> {
        val json = """{"libraries":[${libraries.joinToString(",")}],"licenses":{}}"""
        return CreditsViewModel { json }.groups.filterNotNull().first()
            .map { group -> group.author to group.libraries.map(CreditsLibrary::name) }
    }

    @Test
    fun `Given libraries whose POM names nobody, then they are grouped under their known maker`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val groups = credits(
                library("com.google.firebase:firebase-common"),
                library("com.google.android.gms:play-services-base", name = "play-services-base"),
                library("javax.inject:javax.inject", name = "javax.inject"),
            )

            assertEquals(
                listOf(
                    "Firebase" to listOf("firebase-common"),
                    "Google" to listOf("play-services-base"),
                    "The JSR-330 Expert Group" to listOf("javax.inject"),
                ),
                groups,
            )
        }

    @Test
    fun `Given the same author spelled in several ways, then there is a single group`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val groups = credits(
                library("a:one", name = "one", organization = "Google LLC"),
                library("com.google.android.gms:two", name = "two"),
                library("b:three", name = "three", developer = "Jetbrains Team"),
                library("b:four", name = "four", developer = "JetBrains Team"),
            )

            assertEquals(
                listOf("Google" to listOf("one", "two"), "JetBrains Team" to listOf("four", "three")),
                groups,
            )
        }

    @Test
    fun `Given an unknown author, then its group comes last`() = runTest(mainDispatcherRule.testDispatcher) {
        val groups = credits(
            library("a:nobody", name = "nobody"),
            library("b:somebody", name = "somebody", developer = "Zoe"),
        )

        assertEquals(listOf("Zoe" to listOf("somebody"), null to listOf("nobody")), groups)
    }
}
