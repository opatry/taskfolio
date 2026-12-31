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

package net.opatry.tasks.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.launch
import net.opatry.tasks.app.presentation.ReviewViewModel
import net.opatry.tasks.app.presentation.TaskListsViewModel
import net.opatry.tasks.app.review.PlayReviews
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Shows the rating card of Google Play at a good moment.
 *
 * @param isBlocked another prompt is displayed in the window of the app, the card must not add to it.
 */
@Composable
fun ReviewPrompt(
    tasksViewModel: TaskListsViewModel,
    isBlocked: Boolean = false,
    reviewViewModel: ReviewViewModel = koinViewModel(),
    playReviews: PlayReviews = koinInject(),
) {
    // dialogs, bottom sheets and menus have their own window, which takes the focus
    val isHeldBack = isBlocked || !LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(reviewViewModel, isHeldBack) {
        reviewViewModel.holdBack(isHeldBack)
    }

    LaunchedEffect(tasksViewModel, reviewViewModel) {
        launch { tasksViewModel.successfulActions.collect(reviewViewModel::onSuccessfulAction) }
        launch {
            tasksViewModel.eventFlow.collect { event ->
                when (event) {
                    is TaskEvent.Error -> reviewViewModel.onError()
                }
            }
        }
    }

    val activity = LocalActivity.current
    LaunchedEffect(reviewViewModel, activity) {
        if (activity != null) {
            reviewViewModel.cardReady.collect { playReviews.show(activity) }
        }
    }
}
