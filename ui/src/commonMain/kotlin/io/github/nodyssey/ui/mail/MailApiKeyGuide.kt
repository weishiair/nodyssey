package io.github.nodyssey.ui.mail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.mail.MailError
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.mail_api_key
import io.github.nodyssey.ui.resources.mail_api_key_guide_title
import io.github.nodyssey.ui.resources.mail_api_key_switch_hint
import io.github.nodyssey.ui.resources.mail_connect
import io.github.nodyssey.ui.resources.mail_connect_hint
import io.github.nodyssey.ui.resources.mail_connecting
import io.github.nodyssey.ui.resources.mail_create_key
import io.github.nodyssey.ui.resources.mail_lock_reason_alias
import io.github.nodyssey.ui.resources.mail_lock_reason_compose
import io.github.nodyssey.ui.resources.mail_lock_reason_folders
import io.github.nodyssey.ui.resources.mail_lock_reason_sent
import io.github.nodyssey.ui.resources.mail_lock_reason_tags
import io.github.nodyssey.ui.resources.mail_replace_key
import io.github.nodyssey.ui.resources.mail_scopes_optional_detail
import io.github.nodyssey.ui.resources.mail_scopes_optional_label
import io.github.nodyssey.ui.resources.mail_scopes_required_label
import io.github.nodyssey.ui.resources.mail_scopes_send_label
import io.github.nodyssey.ui.resources.mail_view_saved_drafts
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal const val MAIL_DEVELOPER_URL = "https://seek.li/manage/support?tab=developer"

internal enum class MailApiKeyFeature {
    COMPOSE,
    SENT,
    FOLDERS,
    TAGS,
    ALIAS,
}

internal fun MailApiKeyFeature.reasonRes(): StringResource = when (this) {
    MailApiKeyFeature.COMPOSE -> Res.string.mail_lock_reason_compose
    MailApiKeyFeature.SENT -> Res.string.mail_lock_reason_sent
    MailApiKeyFeature.FOLDERS -> Res.string.mail_lock_reason_folders
    MailApiKeyFeature.TAGS -> Res.string.mail_lock_reason_tags
    MailApiKeyFeature.ALIAS -> Res.string.mail_lock_reason_alias
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MailApiKeyGuideCard(
    apiKey: TextFieldState,
    connecting: Boolean,
    onConnect: () -> Unit,
    onOpenWebsite: (String) -> Unit,
    modifier: Modifier = Modifier,
    switching: Boolean = false,
    replacingExistingKey: Boolean = false,
    lockedFeature: MailApiKeyFeature? = null,
    error: MailError? = null,
    savedDraftCount: Int = 0,
    onOpenDrafts: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    LayerCard(
        modifier = modifier,
        contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (lockedFeature != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.secondaryContainer.copy(alpha = 0.7f),
                contentColor = colors.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.Top,
                ) {
                    PlazaIcon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.padding(top = 2.dp).size(16.dp),
                    )
                    Text(
                        text = stringResource(lockedFeature.reasonRes()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (switching && savedDraftCount > 0 && onOpenDrafts != null) {
            TextButton(
                onClick = onOpenDrafts,
                enabled = !connecting,
                contentPadding = PaddingValues(horizontal = Spacing.xs),
            ) {
                Text(stringResource(Res.string.mail_view_saved_drafts, savedDraftCount))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = stringResource(Res.string.mail_api_key_guide_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(Res.string.mail_connect_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            if (switching) {
                Text(
                    text = stringResource(Res.string.mail_api_key_switch_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (layers.inset != layers.raised) layers.inset else layers.page,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.mail_scopes_required_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    REQUIRED_MAIL_SCOPES.forEach { scope ->
                        TonalTag(
                            text = scope,
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurface,
                        )
                    }
                }
                Text(
                    text = stringResource(Res.string.mail_scopes_send_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    TonalTag(
                        text = SEND_MAIL_SCOPE,
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                }
                Text(
                    text = stringResource(Res.string.mail_scopes_optional_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.mail_scopes_optional_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        OutlinedSecureTextField(
            state = apiKey,
            label = { Text(stringResource(Res.string.mail_api_key)) },
            textObfuscationMode = TextObfuscationMode.Hidden,
            enabled = !connecting,
            modifier = Modifier.fillMaxWidth(),
            shape = PlazaFieldDefaults.shape,
            colors = PlazaFieldDefaults.colors(inCard = true),
        )
        if (error != null) {
            Text(
                text = stringResource(error.messageRes()),
                color = colors.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { onOpenWebsite(MAIL_DEVELOPER_URL) },
                enabled = !connecting,
            ) {
                Text(stringResource(Res.string.mail_create_key))
            }
            Button(
                onClick = onConnect,
                enabled = !connecting && apiKey.text.isNotBlank(),
            ) {
                Text(
                    stringResource(
                        when {
                            connecting -> Res.string.mail_connecting
                            replacingExistingKey -> Res.string.mail_replace_key
                            else -> Res.string.mail_connect
                        },
                    ),
                )
            }
        }
    }
}

private val REQUIRED_MAIL_SCOPES = listOf("mailbox:read", "mail:read", "mail:manage")
private const val SEND_MAIL_SCOPE = "mail:send"
