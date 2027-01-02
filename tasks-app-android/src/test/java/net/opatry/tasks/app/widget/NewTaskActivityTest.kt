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

package net.opatry.tasks.app.widget

import android.content.Context
import android.content.Intent
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import net.opatry.tasks.app.MainActivity
import net.opatry.tasks.app.R
import net.opatry.tasks.app.presentation.model.TaskListId
import net.opatry.tasks.data.TaskListSorting
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.model.TaskListDataModel
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.xmlpull.v1.XmlPullParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

@RunWith(RobolectricTestRunner::class)
class NewTaskActivityTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val shortcutIntent = Intent(context, NewTaskActivity::class.java)

    private val groceries = TaskListDataModel(
        id = 1,
        title = "Groceries",
        lastUpdate = Clock.System.now(),
        tasks = emptyList(),
        sorting = TaskListSorting.Manual,
        isDefault = true,
    )

    private fun open(intent: Intent, vararg taskLists: TaskListDataModel): NewTaskActivity {
        val taskRepository = mock<TaskRepository> {
            on { getTaskLists() } doReturn flowOf(taskLists.toList())
        }
        stopKoin()
        startKoin {
            modules(
                module {
                    single { taskRepository }
                    single { WidgetTaskEditor(taskRepository, mock(), CoroutineScope(Dispatchers.Unconfined)) }
                }
            )
        }
        return Robolectric.buildActivity(NewTaskActivity::class.java, intent).setup().get()
            .also { shadowOf(Looper.getMainLooper()).idle() }
    }

    @Test
    fun `given a list, when opened from the shortcut, then the editor stays open`() {
        val activity = open(shortcutIntent, groceries)

        assertFalse(activity.isFinishing)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `given no list, when opened from the shortcut, then the app is opened instead`() {
        val activity = open(shortcutIntent)

        assertTrue(activity.isFinishing)
        assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity?.component?.className)
    }

    @Test
    fun `given a deleted list, when opened from the widget, then it closes without opening the app`() {
        val activity = open(NewTaskActivity.intent(context, TaskListId(2)), groceries)

        assertTrue(activity.isFinishing)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `the shortcut targets this activity, in the application of the build type`() {
        // the target package is written in the file of each build type
        val parser = context.resources.getXml(R.xml.shortcuts)
        while (parser.name != "intent" && parser.eventType != XmlPullParser.END_DOCUMENT) parser.next()

        assertEquals(context.packageName, parser.getAttributeValue(ANDROID_NAMESPACE, "targetPackage"))
        val targetClass = assertNotNull(parser.getAttributeValue(ANDROID_NAMESPACE, "targetClass"))
        assertEquals(NewTaskActivity::class.java.name, targetClass)
    }
}
