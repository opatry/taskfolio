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

package net.opatry.tasks.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import net.opatry.tasks.NowProvider
import net.opatry.tasks.app.MainActivity
import net.opatry.tasks.app.widget.OPEN_TASK_ID_EXTRA
import net.opatry.tasks.app.widget.WidgetTaskEditor
import net.opatry.tasks.data.TaskRepository
import net.opatry.tasks.data.UserDao
import net.opatry.tasks.data.entity.UserEntity
import net.opatry.tasks.data.model.DatedTask
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

private class InMemoryReminderSettingsStorage(settings: ReminderSettings) : ReminderSettingsStorage {
    override val settings = MutableStateFlow(settings)

    override suspend fun update(transform: (ReminderSettings) -> ReminderSettings) = settings.update(transform)
}

@RunWith(RobolectricTestRunner::class)
class RemindersTest {
    private val application: Application = RuntimeEnvironment.getApplication()
    private val notificationManager = application.getSystemService(NotificationManager::class.java)
    private val alarmManager = application.getSystemService(AlarmManager::class.java)

    private val yesterday = LocalDate(2027, 1, 1)
    private val today = LocalDate(2027, 1, 2)
    private val tomorrow = LocalDate(2027, 1, 3)

    private var now = today.at(8)
    private val storage = InMemoryReminderSettingsStorage(ReminderSettings(isEnabled = true, lastReminderDate = yesterday))
    private val tasks = MutableStateFlow(emptyList<DatedTask>())
    private val taskRepository = mock<TaskRepository> {
        on { getRemainingDatedTasks() } doReturn tasks
    }
    private val accounts = MutableStateFlow(listOf(UserEntity(id = 1, remoteId = "alice", name = "Alice")))
    private val userDao = mock<UserDao> {
        on { getAccountsAsFlow() } doReturn accounts
    }

    private fun LocalDate.at(hour: Int): Instant =
        LocalDateTime(year, month, day, hour, 0).toInstant(TimeZone.currentSystemDefault())

    private fun task(id: Long, dueDate: LocalDate = today, accountId: Long = 1) = DatedTask(
        id = id,
        title = "task $id",
        notes = "",
        dueDate = dueDate.atStartOfDayIn(TimeZone.UTC),
        taskListId = 10,
        taskListTitle = "Groceries",
        accountId = accountId,
        accountEmail = "account$accountId@example.com",
    )

    private fun reminders(scope: CoroutineScope) = Reminders(
        settingsStorage = storage,
        notifications = ReminderNotifications(application),
        alarm = ReminderAlarm(application),
        taskRepository = lazyOf(taskRepository),
        userDao = lazyOf(userDao),
        taskEditor = lazyOf(WidgetTaskEditor(taskRepository, mock(), scope)),
        nowProvider = NowProvider { now },
        logger = mock(),
        scope = scope,
    )

    private fun runRemindersTest(test: suspend TestScope.(Reminders) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        test(reminders(backgroundScope))
    }

    private val shown: List<Notification>
        get() = notificationManager.activeNotifications.map { it.notification }

    private val Notification.title: String
        get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private val Notification.isSummary: Boolean
        get() = flags and Notification.FLAG_GROUP_SUMMARY != 0

    private val shownTasks: Set<String>
        get() = shown.filterNot { it.isSummary }.map { it.title }.toSet()

    private val nextAlarm: Instant?
        get() = shadowOf(alarmManager).scheduledAlarms.singleOrNull()?.let { Instant.fromEpochMilliseconds(it.triggerAtMs) }

    @BeforeTest
    fun setUp() {
        shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `given tasks on several days, then only the ones due today are reminded`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2), task(3, yesterday), task(4, tomorrow))

        reminders.remind()

        assertEquals(setOf("task 1", "task 2"), shownTasks)
        assertEquals("2 tasks for today", shown.single { it.isSummary }.title)
        assertEquals(tomorrow.at(8), nextAlarm)
    }

    @Test
    fun `given a single task, then there is no summary`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))

        reminders.remind()

        assertEquals("task 1", shown.single().title)
    }

    @Test
    fun `given tasks changed on another device, then they are synced first`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))
        whenever(taskRepository.syncAllAccounts()).doSuspendableAnswer { tasks.value = listOf(task(2)) }

        reminders.remind()

        assertEquals(setOf("task 2"), shownTasks)
    }

    @Test
    fun `given no answer from the network, then local tasks are reminded`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))
        whenever(taskRepository.syncAllAccounts()).doSuspendableAnswer { awaitCancellation() }

        reminders.remind()

        assertEquals(setOf("task 1"), shownTasks)
    }

    @Test
    fun `given a failing sync, then local tasks are reminded`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))
        whenever(taskRepository.syncAllAccounts()).doSuspendableAnswer { error("no network") }

        reminders.remind()

        assertEquals(setOf("task 1"), shownTasks)
    }

    @Test
    fun `given a day already reminded, then nothing is shown again`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))
        reminders.remind()
        notificationManager.cancelAll()

        reminders.remind()

        assertEquals(emptyList(), shown)
        assertEquals(tomorrow.at(8), nextAlarm)
    }

    @Test
    fun `given disabled reminders, then nothing is shown nor scheduled`() = runRemindersTest { reminders ->
        storage.settings.update { it.copy(isEnabled = false) }
        tasks.value = listOf(task(1))

        reminders.remind()

        assertEquals(emptyList(), shown)
        assertNull(nextAlarm)
        verifyBlocking(taskRepository, never()) { syncAllAccounts() }
    }

    @Test
    fun `given reminders, when disabling them, then notifications and alarm are removed`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2))
        reminders.start()
        reminders.remind()

        storage.settings.update { it.copy(isEnabled = false) }

        assertEquals(emptyList(), shown)
        assertNull(nextAlarm)
    }

    @Test
    fun `given shown reminders, when tasks are completed, deleted or postponed, then theirs are removed`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2), task(3))
        reminders.start()
        reminders.remind()

        tasks.value = listOf(task(2, tomorrow), task(3))
        assertEquals(setOf("task 3"), shownTasks)

        tasks.value = emptyList()
        assertEquals(emptyList(), shown)
    }

    @Test
    fun `given reminders left untouched, then the ones of the next day replace them`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2, tomorrow))
        reminders.remind()

        now = tomorrow.at(8)
        reminders.remind()

        assertEquals("task 2", shown.single().title)
    }

    @Test
    fun `given several accounts, then each reminder tells its own`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1, accountId = 1))
        reminders.remind()
        assertNull(shown.single().extras.getCharSequence(Notification.EXTRA_SUB_TEXT))

        now = tomorrow.at(8)
        accounts.update { it + UserEntity(id = 2, remoteId = "bob", name = "Bob") }
        tasks.value = listOf(task(2, tomorrow, accountId = 2))
        reminders.remind()
        assertEquals("account2@example.com", shown.single().extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
    }

    @Test
    fun `given a reminder, when clicking it, then its task is opened in its account`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2, accountId = 5))
        reminders.remind()

        val intent = shadowOf(shown.single { it.title == "task 2" }.contentIntent).savedIntent

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(2, intent.getLongExtra(OPEN_TASK_ID_EXTRA, -1))
        assertEquals(5, intent.getLongExtra(OPEN_TASK_ACCOUNT_ID_EXTRA, -1))
    }

    /** Clicks a button as the system does, through the receiver. */
    private fun clickAction(reminders: Reminders, notification: Notification, index: Int) {
        stopKoin()
        startKoin {
            modules(
                module {
                    single { reminders }
                    single(ReminderScope) { CoroutineScope(Dispatchers.Unconfined) }
                }
            )
        }
        val intent: Intent = shadowOf(notification.actions[index].actionIntent).savedIntent
        assertEquals(ReminderActionReceiver::class.java.name, assertNotNull(intent.component).className)
        ReminderActionReceiver().onReceive(application, intent)
    }

    @Test
    fun `given a reminder, when completing its task, then only this one is completed`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1), task(2))
        reminders.remind()

        clickAction(reminders, shown.single { it.title == "task 2" }, index = 0)

        assertEquals(setOf("task 1"), shownTasks)
        verifyBlocking(taskRepository) { completeTask(2) }
        verifyBlocking(taskRepository, never()) { updateTaskDueDate(any(), any()) }
    }

    @Test
    fun `given a reminder, when postponing its task, then it is due tomorrow`() = runRemindersTest { reminders ->
        tasks.value = listOf(task(1))
        reminders.remind()

        clickAction(reminders, shown.single(), index = 1)

        assertEquals(emptyList(), shown)
        verifyBlocking(taskRepository) { updateTaskDueDate(1, tomorrow.atStartOfDayIn(TimeZone.UTC)) }
    }

    @Test
    fun `given the app starts, then the next reminder is scheduled`() = runRemindersTest { reminders ->
        now = today.at(6)

        reminders.start()

        assertEquals(today.at(8), nextAlarm)
    }

    @Test
    fun `given blocked notifications, then nothing is shown but the next day is scheduled`() = runRemindersTest { reminders ->
        shadowOf(notificationManager).setNotificationsEnabled(false)
        tasks.value = listOf(task(1))

        reminders.remind()

        assertEquals(emptyList(), shown)
        assertEquals(tomorrow.at(8), nextAlarm)
    }
}
