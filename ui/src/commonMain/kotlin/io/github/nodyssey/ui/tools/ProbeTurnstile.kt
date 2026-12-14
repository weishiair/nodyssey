package io.github.nodyssey.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeException
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeTurnstileChallenge
import io.github.nodyssey.ui.login.LocalTurnstileOrigin
import io.github.nodyssey.ui.login.TurnstileWidget
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.probe_error_turnstile
import io.github.nodyssey.ui.resources.probe_testing
import io.github.nodyssey.ui.resources.probe_turnstile_load_failed
import io.github.nodyssey.ui.resources.probe_turnstile_title
import io.github.plaza.core.net.UserAgent
import io.github.plaza.designsys.theme.Spacing
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal typealias ProbeTurnstileAction = (address: String, afterVerified: () -> Unit) -> Unit

@Composable
internal fun ProbeTurnstileHost(
    viewModel: ProbeViewModel,
    userAgent: UserAgent?,
    content: @Composable (ProbeTurnstileAction?) -> Unit,
) {
    if (userAgent == null) {
        content(null)
        return
    }

    var request by remember { mutableStateOf<ProbeTurnstileRequest?>(null) }
    content { address, afterVerified -> request = ProbeTurnstileRequest(address, afterVerified) }
    val current = request ?: return
    ProbeTurnstileDialog(
        address = current.address,
        viewModel = viewModel,
        userAgent = userAgent,
        onVerified = {
            request = null
            current.afterVerified()
        },
        onDismiss = { request = null },
    )
}

private data class ProbeTurnstileRequest(val address: String, val afterVerified: () -> Unit)

@Composable
private fun ProbeTurnstileDialog(
    address: String,
    viewModel: ProbeViewModel,
    userAgent: UserAgent,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    var challenge by remember { mutableStateOf<ProbeTurnstileChallenge?>(null) }
    var error by remember { mutableStateOf<ProbeError?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var resetSignal by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(address, reload) {
        challenge = null
        error = null
        unavailable = false
        try {
            challenge = viewModel.loadTurnstileChallenge(address, ProbeKind.CFSM)
        } catch (failure: ProbeException) {
            error = failure.error
        }
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text(stringResource(Res.string.probe_turnstile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(Res.string.probe_error_turnstile))
                val currentError = error
                challenge?.let { widget ->
                    CompositionLocalProvider(LocalTurnstileOrigin provides widget.origin) {
                        TurnstileWidget(
                            sitekey = widget.siteKey,
                            darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
                            userAgent = userAgent,
                            resetSignal = resetSignal,
                            onToken = { token ->
                                if (!submitting) {
                                    submitting = true
                                    error = null
                                    scope.launch {
                                        try {
                                            viewModel.submitTurnstileToken(address, ProbeKind.CFSM, token)
                                            onVerified()
                                        } catch (failure: ProbeException) {
                                            error = failure.error
                                            resetSignal++
                                        } finally {
                                            submitting = false
                                        }
                                    }
                                }
                            },
                            onExpired = { if (!submitting) resetSignal++ },
                            onUnavailable = {
                                if (!submitting) {
                                    challenge = null
                                    unavailable = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(72.dp),
                        )
                    }
                }
                when {
                    unavailable || currentError == ProbeError.UNSUPPORTED || currentError == ProbeError.TURNSTILE_REQUIRED ->
                        Text(stringResource(Res.string.probe_turnstile_load_failed))

                    currentError != null -> ProbeErrorText(currentError)

                    submitting || challenge == null -> Text(stringResource(Res.string.probe_testing))
                }
            }
        },
        confirmButton = {
            if (challenge == null && (error != null || unavailable)) {
                TextButton(onClick = { reload++ }) { Text(stringResource(Res.string.action_retry)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
