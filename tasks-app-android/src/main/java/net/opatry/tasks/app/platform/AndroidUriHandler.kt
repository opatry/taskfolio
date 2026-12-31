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

package net.opatry.tasks.app.platform

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.platform.UriHandler
import androidx.core.net.toUri

/**
 * Opens links in the app that owns them when one is installed (the GitHub app for GitHub, the Play Store app for the
 * store page), and in a Chrome Custom Tab otherwise, so the page keeps the browser's sign-in and back behaviour.
 */
class AndroidUriHandler(private val context: Context) : UriHandler {
    override fun openUri(uri: String) {
        val target = uri.toUri()
        val view = Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)
        val browsers = browsers()
        val ownPackage = context.packageName
        val apps = resolved.filter { it.activityInfo.packageName !in browsers && it.activityInfo.packageName != ownPackage }
        try {
            when (apps.size) {
                0 -> openCustomTab(target)
                1 -> context.startActivity(view.setPackage(apps.single().activityInfo.packageName))
                else -> {
                    // Several apps own the link: the chooser offers them, and not the browsers that also answer.
                    val excluded = resolved
                        .filter { it !in apps }
                        .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                    context.startActivity(
                        Intent.createChooser(view, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excluded.toTypedArray())
                    )
                }
            }
        } catch (e: ActivityNotFoundException) {
            openCustomTab(target)
        }
    }

    private fun browsers(): Set<String> {
        val probe = Intent(Intent.ACTION_VIEW, "https://www.example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val installed = context.packageManager
            .queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
        return (installed + listOfNotNull(CustomTabsClient.getPackageName(context, null))).toSet()
    }

    private fun openCustomTab(uri: Uri) {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, uri)
    }
}
