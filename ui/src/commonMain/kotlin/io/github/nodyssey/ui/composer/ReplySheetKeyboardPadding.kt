package io.github.nodyssey.ui.composer

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

@Composable
internal expect fun rememberReplyKeyboardInsetDp(): Dp

@Composable
internal fun composeKeyboardInsetDp(): Dp = with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() }

@Composable
internal fun Modifier.replySheetKeyboardPadding(): Modifier =
    windowInsetsPadding(WindowInsets(bottom = rememberReplyKeyboardInsetDp()))
