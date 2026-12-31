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

import java.util.Locale
import java.util.prefs.Preferences

private const val LANGUAGE_KEY = "language"

class PreferencesAppLanguageRepository(private val preferences: Preferences) : AppLanguageRepository {
    override fun current(): AppLanguage {
        val tag = preferences.get(LANGUAGE_KEY, null)
        return AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.System
    }

    override fun select(language: AppLanguage) {
        preferences.put(LANGUAGE_KEY, language.tag ?: "")
        applyLanguage(language)
    }
}

private var systemLocale: Locale? = null

/** Changes the locale the resources are read with. [AppLanguage.System] goes back to the locale of the system. */
fun applyLanguage(language: AppLanguage) {
    val system = systemLocale ?: Locale.getDefault().also { systemLocale = it }
    Locale.setDefault(language.tag?.let(Locale::forLanguageTag) ?: system)
}
