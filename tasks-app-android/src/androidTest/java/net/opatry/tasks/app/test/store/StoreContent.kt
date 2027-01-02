/*
 * Copyright (c) 2025 Olivier Patry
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

package net.opatry.tasks.app.test.store

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import net.opatry.tasks.app.presentation.model.currentDay
import net.opatry.tasks.data.TaskDao
import net.opatry.tasks.data.TaskListDao
import net.opatry.tasks.data.entity.TaskEntity
import net.opatry.tasks.data.entity.TaskListEntity
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

internal enum class StoreList { Errands, Home, Work, Trip, Groceries, Books, Gifts }

internal data class StoreTask(
    val title: String,
    val notes: String = "",
    /** Days from today. The app only translates yesterday, today and tomorrow: other days would show in English. */
    val dueInDays: Int? = null,
    val isCompleted: Boolean = false,
    val subTasks: List<StoreTask> = emptyList(),
)

internal data class StoreTaskList(
    val key: StoreList,
    val title: String,
    val sorting: TaskListEntity.Sorting = TaskListEntity.Sorting.UserDefined,
    val tasks: List<StoreTask>,
)

/** The made up content of the store screenshots, in every language of the listing. */
internal enum class StoreContent(val locale: String, val taskLists: List<StoreTaskList>) {
    English(
        locale = "en-US",
        taskLists = listOf(
            StoreTaskList(
                key = StoreList.Errands,
                title = "📌 My tasks",
                tasks = listOf(
                    StoreTask("Call the dentist 🦷", dueInDays = 0),
                    StoreTask("Return library books", notes = "Before 6 pm", dueInDays = 1),
                    StoreTask("Renew passport", notes = "Two photos needed", dueInDays = 1),
                    StoreTask("Sell the old bike 🚲", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Home,
                title = "🏡 Home",
                tasks = listOf(
                    StoreTask("Fix the leaking tap 🔧", notes = "The spare washer is in the top drawer", dueInDays = 0),
                    StoreTask("Water the plants 🌿", dueInDays = 0),
                    StoreTask("Mow the lawn", dueInDays = 1),
                    StoreTask("Car service 🚗", notes = "Oil change, check the brakes", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Work,
                title = "💼 Work",
                sorting = TaskListEntity.Sorting.DueDate,
                tasks = listOf(
                    StoreTask("Send the quarterly report", notes = "Include last quarter’s figures", dueInDays = -1),
                    StoreTask("Team meeting", notes = "Share the project timeline", dueInDays = 0),
                    StoreTask("Reply to Camille", dueInDays = 0),
                    StoreTask("Review the budget proposal", dueInDays = 1),
                    StoreTask("Prepare the demo 🎬", notes = "Slides, then a dry run", dueInDays = 1),
                    StoreTask("Book the meeting room", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Trip,
                title = "✈️ Lisbon",
                tasks = listOf(
                    StoreTask(
                        title = "Pack the suitcase 🧳",
                        dueInDays = 1,
                        subTasks = listOf(
                            StoreTask("Sunscreen", dueInDays = 1),
                            StoreTask("Phone charger", dueInDays = 1),
                            StoreTask("Swimsuits", dueInDays = 1),
                        ),
                    ),
                    StoreTask(
                        title = "Book the visits",
                        notes = "Tickets are cheaper online",
                        dueInDays = 0,
                        subTasks = listOf(
                            StoreTask("Tram 28 🚋", dueInDays = 0),
                            StoreTask("Belém Tower", dueInDays = 0),
                        ),
                    ),
                ),
            ),
            StoreTaskList(
                key = StoreList.Groceries,
                title = "🛒 Groceries",
                tasks = listOf(
                    StoreTask("Milk 🥛", isCompleted = true),
                    StoreTask("Cheese 🧀", isCompleted = true),
                    StoreTask("Tomatoes 🍅", isCompleted = true),
                    StoreTask("Bread 🥖", isCompleted = true),
                    StoreTask("Carrots 🥕", isCompleted = true),
                    StoreTask("Coffee ☕", isCompleted = true),
                    StoreTask("Apples 🍎", isCompleted = true),
                ),
            ),
            StoreTaskList(
                key = StoreList.Books,
                title = "📚 Reading list",
                tasks = listOf(StoreTask("Dune"), StoreTask("The Little Prince")),
            ),
            StoreTaskList(
                key = StoreList.Gifts,
                title = "🎁 Gift ideas",
                tasks = listOf(StoreTask("Board game"), StoreTask("Scarf"), StoreTask("Concert tickets")),
            ),
        ),
    ),
    French(
        locale = "fr-FR",
        taskLists = listOf(
            StoreTaskList(
                key = StoreList.Errands,
                title = "📌 Mes tâches",
                tasks = listOf(
                    StoreTask("Appeler le dentiste 🦷", dueInDays = 0),
                    StoreTask("Rendre les livres", notes = "Avant 18 h", dueInDays = 1),
                    StoreTask("Refaire le passeport", notes = "Prévoir deux photos", dueInDays = 1),
                    StoreTask("Vendre le vieux vélo 🚲", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Home,
                title = "🏡 Maison",
                tasks = listOf(
                    StoreTask("Réparer le robinet 🔧", notes = "Le joint est dans le tiroir du haut", dueInDays = 0),
                    StoreTask("Arroser les plantes 🌿", dueInDays = 0),
                    StoreTask("Tondre la pelouse", dueInDays = 1),
                    StoreTask("Révision de la voiture 🚗", notes = "Vidange, vérifier les freins", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Work,
                title = "💼 Travail",
                sorting = TaskListEntity.Sorting.DueDate,
                tasks = listOf(
                    StoreTask("Envoyer le bilan", notes = "Avec les chiffres du trimestre", dueInDays = -1),
                    StoreTask("Réunion d’équipe", notes = "Présenter le planning du projet", dueInDays = 0),
                    StoreTask("Répondre à Camille", dueInDays = 0),
                    StoreTask("Relire le budget", dueInDays = 1),
                    StoreTask("Préparer la démo 🎬", notes = "Les diapos, puis une répétition", dueInDays = 1),
                    StoreTask("Réserver la salle", dueInDays = 1),
                ),
            ),
            StoreTaskList(
                key = StoreList.Trip,
                title = "✈️ Lisbonne",
                tasks = listOf(
                    StoreTask(
                        title = "Préparer la valise 🧳",
                        dueInDays = 1,
                        subTasks = listOf(
                            StoreTask("Crème solaire", dueInDays = 1),
                            StoreTask("Chargeur", dueInDays = 1),
                            StoreTask("Maillots de bain", dueInDays = 1),
                        ),
                    ),
                    StoreTask(
                        title = "Réserver les visites",
                        notes = "Moins cher en ligne",
                        dueInDays = 0,
                        subTasks = listOf(
                            StoreTask("Tram 28 🚋", dueInDays = 0),
                            StoreTask("Tour de Belém", dueInDays = 0),
                        ),
                    ),
                ),
            ),
            StoreTaskList(
                key = StoreList.Groceries,
                title = "🛒 Courses",
                tasks = listOf(
                    StoreTask("Lait 🥛", isCompleted = true),
                    StoreTask("Fromage 🧀", isCompleted = true),
                    StoreTask("Tomates 🍅", isCompleted = true),
                    StoreTask("Pain 🥖", isCompleted = true),
                    StoreTask("Carottes 🥕", isCompleted = true),
                    StoreTask("Café ☕", isCompleted = true),
                    StoreTask("Pommes 🍎", isCompleted = true),
                ),
            ),
            StoreTaskList(
                key = StoreList.Books,
                title = "📚 À lire",
                tasks = listOf(StoreTask("Dune"), StoreTask("Le Petit Prince")),
            ),
            StoreTaskList(
                key = StoreList.Gifts,
                title = "🎁 Idées cadeaux",
                tasks = listOf(StoreTask("Jeu de société"), StoreTask("Écharpe"), StoreTask("Places de concert")),
            ),
        ),
    ),
}

/** Writes straight to the local database: nothing goes through the network. Returns the id of each list. */
@OptIn(ExperimentalTime::class)
internal suspend fun StoreContent.insertInto(accountId: Long, taskListDao: TaskListDao, taskDao: TaskDao): Map<StoreList, Long> {
    val now = Clock.System.now()
    // the app compares due dates with the UTC day
    val today = currentDay()

    suspend fun insertTask(listId: Long, parentId: Long?, index: Int, task: StoreTask) {
        val dueDate: LocalDate? = task.dueInDays?.let { today.plus(it, DateTimeUnit.DAY) }
        val taskId = taskDao.insert(
            TaskEntity(
                parentListLocalId = listId,
                parentTaskLocalId = parentId,
                title = task.title,
                notes = task.notes,
                dueDate = dueDate?.atStartOfDayIn(TimeZone.UTC),
                lastUpdateDate = now,
                isCompleted = task.isCompleted,
                completionDate = now.takeIf { task.isCompleted },
                position = index.toString().padStart(20, '0'),
            )
        )
        task.subTasks.forEachIndexed { subIndex, subTask -> insertTask(listId, taskId, subIndex, subTask) }
    }

    return taskLists.associate { taskList ->
        val listId = taskListDao.insert(
            TaskListEntity(accountId = accountId, title = taskList.title, lastUpdateDate = now, sorting = taskList.sorting)
        )
        taskList.tasks.forEachIndexed { index, task -> insertTask(listId, null, index, task) }
        taskList.key to listId
    }
}
