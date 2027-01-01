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

import CircleUserRound
import LucideIcons
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import net.opatry.tasks.app.presentation.UserState
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.AVATAR_IMAGE
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.FALLBACK_AVATAR_ICON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.LOADING_INDICATOR
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.PROFILE_BUTTON
import net.opatry.tasks.app.ui.component.ProfileIconTestTag.UNSIGNED_ICON
import net.opatry.tasks.app.ui.tooling.TaskfolioThemedPreview
import net.opatry.tasks.resources.Res
import net.opatry.tasks.resources.navigation_settings_icon_content_desc
import org.jetbrains.compose.resources.stringResource

@VisibleForTesting
internal object ProfileIconTestTag {
    const val PROFILE_BUTTON = "PROFILE_ICON_BUTTON"
    const val LOADING_INDICATOR = "PROFILE_ICON_LOADING_INDICATOR"
    const val UNSIGNED_ICON = "PROFILE_ICON_UNSIGNED"
    const val AVATAR_IMAGE = "PROFILE_ICON_AVATAR_IMAGE"
    const val FALLBACK_AVATAR_ICON = "PROFILE_ICON_FALLBACK_ICON"
}

/** The user's avatar, which opens the settings: they hold the account. */
@Composable
fun ProfileIcon(userState: UserState?, onClick: () -> Unit) {
    val label = stringResource(Res.string.navigation_settings_icon_content_desc)
    TooltipIconButton(label, onClick, Modifier.testTag(PROFILE_BUTTON)) {
        UserAvatar(userState, size = 24.dp)
    }
}

@Composable
fun UserAvatar(userState: UserState?, size: Dp) {
    Crossfade(targetState = userState, label = "avatar_crossfade") { state ->
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            when (state) {
                null -> LoadingIndicator(
                    modifier = Modifier.testTag(LOADING_INDICATOR),
                    color = LocalContentColor.current,
                )

                UserState.Newcomer,
                UserState.Unsigned -> Icon(
                    imageVector = LucideIcons.CircleUserRound,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().testTag(UNSIGNED_ICON),
                )

                is UserState.SignedIn -> {
                    if (state.avatarUrl != null) {
                        AsyncImage(
                            model = state.avatarUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .testTag(AVATAR_IMAGE),
                        )
                    } else {
                        Icon(
                            imageVector = LucideIcons.CircleUserRound,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().testTag(FALLBACK_AVATAR_ICON),
                        )
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun ProfileIconPreview() {
    TaskfolioThemedPreview {
        ProfileIcon(userState = UserState.Unsigned, onClick = {})
    }
}
