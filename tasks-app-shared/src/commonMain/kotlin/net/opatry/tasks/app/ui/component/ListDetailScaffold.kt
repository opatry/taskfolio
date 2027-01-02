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

package net.opatry.tasks.app.ui.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch

/** Same as the predictive back of the Material library, which only exists for Android: a hint of the previous pane. */
private val PredictiveBackEasing = CubicBezierEasing(.1f, .1f, 0f, 1f)
private const val PREDICTIVE_BACK_MAX_FRACTION = .1f

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
val ThreePaneScaffoldNavigator<*>.isSideBySide: Boolean
    get() = scaffoldValue.primary == PaneAdaptedValue.Expanded && scaffoldValue.secondary == PaneAdaptedValue.Expanded

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
val ThreePaneScaffoldNavigator<*>.isDetailVisible: Boolean
    get() = scaffoldValue.primary != PaneAdaptedValue.Hidden

/**
 * A list and its detail. Side by side on a wide window, otherwise the detail is pushed over the list
 * and back, which follows the gesture, slides it out.
 *
 * @param detailPane given what goes back to the list, `null` side by side: there is nothing to go back to.
 * @param onBack called when going back from the detail to the list, before it slides out.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun <T> ListDetailScaffold(
    navigator: ThreePaneScaffoldNavigator<T>,
    listPane: @Composable () -> Unit,
    detailPane: @Composable (navigateBack: (() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val navigateBack: () -> Unit = {
        // the detail can still be clicked while it slides out
        if (navigator.canNavigateBack()) {
            scope.launch {
                onBack()
                navigator.navigateBack()
            }
        }
    }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    val backTransition = backState.transitionState
    if (backTransition is NavigationEventTransitionState.InProgress) {
        LaunchedEffect(backTransition) {
            val progress = PredictiveBackEasing.transform(backTransition.latestEvent.progress)
            navigator.seekBack(fraction = progress * PREDICTIVE_BACK_MAX_FRACTION)
        }
    }
    NavigationBackHandler(
        state = backState,
        isBackEnabled = navigator.canNavigateBack(),
        onBackCancelled = {
            scope.launch { navigator.seekBack(fraction = 0f) }
        },
        onBackCompleted = navigateBack,
    )

    // the panes don't follow a resize of the window on their own
    LaunchedEffect(navigator.scaffoldValue) {
        navigator.seekBack(fraction = 0f)
    }

    ListDetailPaneScaffold(
        // a divider separates the panes, each one fills its side up to it
        directive = navigator.scaffoldDirective.copy(horizontalPartitionSpacerSize = 0.dp),
        scaffoldState = navigator.scaffoldState,
        listPane = { AnimatedPane { listPane() } },
        detailPane = { AnimatedPane { detailPane(navigateBack.takeUnless { navigator.isSideBySide }) } },
        modifier = modifier,
    )
}
