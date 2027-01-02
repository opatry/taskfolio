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

package net.opatry.tasks.app.ui.component

import Bell
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.opatry.tasks.app.ui.component.RemindersOfferTestTag.ACCEPT_BUTTON
import net.opatry.tasks.app.ui.component.RemindersOfferTestTag.DECLINE_BUTTON
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.reminders_offer_accept
import net.opatry.tasks.resources.reminders_offer_decline
import net.opatry.tasks.resources.reminders_offer_desc
import net.opatry.tasks.resources.reminders_offer_title
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

@VisibleForTesting
object RemindersOfferTestTag {
    const val ACCEPT_BUTTON = "REMINDERS_OFFER_ACCEPT_BUTTON"
    const val DECLINE_BUTTON = "REMINDERS_OFFER_DECLINE_BUTTON"
}

/** Lets the user see where they land first. */
private val OfferDelay = 1.seconds

/**
 * Offers to turn reminders on, in a bottom sheet.
 *
 * @param isPending whether the offer still has to be answered.
 * @param isHeldBack not a good time, the tasks are being loaded for instance. An offer already shown stays.
 * @param onDecline also called when the sheet is dismissed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersOffer(
    isPending: Boolean,
    isHeldBack: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(isPending, isHeldBack) {
        if (!isPending) {
            isShown = false
        } else if (!isHeldBack) {
            delay(OfferDelay)
            isShown = true
        }
    }

    if (isShown) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        fun hideThen(onHidden: () -> Unit) {
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                isShown = false
                onHidden()
            }
        }
        ModalBottomSheet(
            sheetState = sheetState,
            onDismissRequest = {
                isShown = false
                onDecline()
            },
            dragHandle = null,
        ) {
            RemindersOfferContent(
                onAccept = { hideThen(onAccept) },
                onDecline = { hideThen(onDecline) },
            )
        }
    }
}

@Composable
private fun RemindersOfferContent(onAccept: () -> Unit, onDecline: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 32.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(LucideIcons.Bell, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(Res.string.reminders_offer_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.reminders_offer_desc),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = onAccept, Modifier.fillMaxWidth().testTag(ACCEPT_BUTTON)) {
                Text(stringResource(Res.string.reminders_offer_accept))
            }
            TextButton(onClick = onDecline, Modifier.fillMaxWidth().testTag(DECLINE_BUTTON)) {
                Text(stringResource(Res.string.reminders_offer_decline))
            }
        }
    }
}

@Preview
@Composable
private fun RemindersOfferPreview() {
    TaskfolioThemedPreview {
        RemindersOfferContent(onAccept = {}, onDecline = {})
    }
}
