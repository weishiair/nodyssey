package io.github.nodyssey.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.ui.common.describedAsLoading
import io.github.nodyssey.ui.common.rememberFileSizeLabel
import io.github.nodyssey.ui.common.rememberReducedMotionEnabled
import io.github.nodyssey.ui.common.rememberShareText
import io.github.nodyssey.ui.common.siteName
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.about_app_telegram_group
import io.github.nodyssey.ui.resources.about_app_telegram_group_hint
import io.github.nodyssey.ui.resources.about_changelog
import io.github.nodyssey.ui.resources.about_check_updates
import io.github.nodyssey.ui.resources.about_crash_clear
import io.github.nodyssey.ui.resources.about_crash_export
import io.github.nodyssey.ui.resources.about_crash_export_hint
import io.github.nodyssey.ui.resources.about_feedback
import io.github.nodyssey.ui.resources.about_feedback_hint
import io.github.nodyssey.ui.resources.about_help
import io.github.nodyssey.ui.resources.about_help_hint
import io.github.nodyssey.ui.resources.about_install_failed_blocked
import io.github.nodyssey.ui.resources.about_install_failed_conflict
import io.github.nodyssey.ui.resources.about_install_failed_incompatible
import io.github.nodyssey.ui.resources.about_install_failed_invalid
import io.github.nodyssey.ui.resources.about_install_failed_storage
import io.github.nodyssey.ui.resources.about_install_failed_unknown
import io.github.nodyssey.ui.resources.about_ios_update_hint
import io.github.nodyssey.ui.resources.about_licenses_hint
import io.github.nodyssey.ui.resources.about_new_year_2027_logo_cd
import io.github.nodyssey.ui.resources.about_new_year_2027_taps_left
import io.github.nodyssey.ui.resources.about_open_releases
import io.github.nodyssey.ui.resources.about_project_home
import io.github.nodyssey.ui.resources.about_theme_signature
import io.github.nodyssey.ui.resources.about_title
import io.github.nodyssey.ui.resources.about_unofficial_notice
import io.github.nodyssey.ui.resources.about_update_available
import io.github.nodyssey.ui.resources.about_update_cancel
import io.github.nodyssey.ui.resources.about_update_checking
import io.github.nodyssey.ui.resources.about_update_download
import io.github.nodyssey.ui.resources.about_update_downloading
import io.github.nodyssey.ui.resources.about_update_downloading_unknown
import io.github.nodyssey.ui.resources.about_update_failed_checksum
import io.github.nodyssey.ui.resources.about_update_failed_network
import io.github.nodyssey.ui.resources.about_update_failed_server
import io.github.nodyssey.ui.resources.about_update_failed_storage
import io.github.nodyssey.ui.resources.about_update_failed_unreadable
import io.github.nodyssey.ui.resources.about_update_install
import io.github.nodyssey.ui.resources.about_update_latest
import io.github.nodyssey.ui.resources.about_update_new_version
import io.github.nodyssey.ui.resources.about_update_open_release
import io.github.nodyssey.ui.resources.about_update_permission_action
import io.github.nodyssey.ui.resources.about_update_permission_hint
import io.github.nodyssey.ui.resources.about_update_prerelease
import io.github.nodyssey.ui.resources.about_update_prerelease_hint
import io.github.nodyssey.ui.resources.about_update_retry
import io.github.nodyssey.ui.resources.about_update_unknown
import io.github.nodyssey.ui.resources.about_upstream
import io.github.nodyssey.ui.resources.about_version
import io.github.nodyssey.ui.resources.new_year_2027_share_text
import io.github.nodyssey.ui.resources.settings_licenses
import io.github.nodyssey.ui.settings.theme.LocalHolidayDate
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.crash.CrashReport
import io.github.plaza.core.update.AppRelease
import io.github.plaza.core.update.AppUpdateState
import io.github.plaza.core.update.InstallFailure
import io.github.plaza.core.update.UpdateCheck
import io.github.plaza.core.update.UpdateDownload
import io.github.plaza.core.update.UpdateFailure
import io.github.plaza.core.update.releaseNotesText
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.IconBadge
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.SectionNote
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.groupedRowTitleStyle
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.floatShadow
import io.github.plaza.designsys.theme.readableWidth
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun AboutAppRoute(
    viewModel: AboutAppViewModel,
    onBack: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenUri: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = LocalHolidayDate.current
    LaunchedEffect(viewModel, today) { viewModel.onDateChanged(today) }
    val requestInstallPermission = rememberInstallPermissionRequest(viewModel::onInstallPermissionResult)
    val share = rememberShareText()

    AboutAppScreen(
        state = state,
        onBack = onBack,
        onCheckUpdates = viewModel::checkForUpdates,
        onDownloadUpdate = viewModel::download,
        onCancelDownload = viewModel::cancelDownload,
        onInstallUpdate = viewModel::install,
        onGrantInstallPermission = requestInstallPermission,
        onOpenChangelog = onOpenChangelog,
        onOpenHelp = onOpenHelp,
        onOpenLicenses = onOpenLicenses,
        onOpenUri = onOpenUri,
        // The share sheet, not an upload: the stack trace leaves the device only through the user's
        // own hands — see CrashReportStore for the zero-telemetry stance this preserves.
        onExportCrashReport = { report -> share(report.text, null) },
        onClearCrashReport = viewModel::clearCrashReport,
        onUnlockNewYear2027Theme = viewModel::unlockNewYear2027Theme,
        onApplyNewYear2027Theme = viewModel::applyNewYear2027Theme,
        onShareNewYear2027 = { text -> share(text, null) },
        modifier = modifier,
    )
}

/** 本软件的关于页；站点与社区信息由 [AboutCommunityScreen] 独立承载。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutAppScreen(
    state: AboutAppUiState,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onGrantInstallPermission: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenUri: (String) -> Unit,
    onExportCrashReport: (CrashReport) -> Unit,
    onClearCrashReport: () -> Unit,
    modifier: Modifier = Modifier,
    inAppUpdatesSupported: Boolean = platformHasInAppUpdates,
    updateChecksSupported: Boolean = platformHasUpdateChecks,
    onUnlockNewYear2027Theme: () -> Unit = {},
    onApplyNewYear2027Theme: () -> Unit = {},
    onShareNewYear2027: (String) -> Unit = {},
) {
    val appBarState = rememberOneHandAppBarState()
    val haptic = LocalHapticFeedback.current
    var tapCount by remember { mutableIntStateOf(0) }
    var fireworksBurst by remember { mutableIntStateOf(0) }
    var showVoyageDialog by rememberSaveable { mutableStateOf(false) }
    var celebrated by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(tapCount) {
        if (tapCount in 1 until NEW_YEAR_2027_TAP_TARGET) {
            delay(NEW_YEAR_2027_TAP_RESET_MILLIS)
            tapCount = 0
        }
    }

    val shareWishText = stringResource(Res.string.new_year_2027_share_text, state.versionName)

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(appBarState.nestedScrollConnection),
            topBar = {
                AdaptiveTopBar(
                    title = stringResource(Res.string.about_title),
                    state = appBarState,
                    onBack = onBack,
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .readableWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(SettingsPagePadding),
                verticalArrangement = Arrangement.spacedBy(SettingsItemGap),
            ) {
                AppIdentity(
                    appName = state.appName,
                    versionName = state.versionName,
                    versionCode = state.versionCode,
                    check = state.update.check,
                    onCheckUpdates = if (updateChecksSupported) onCheckUpdates else ({ onOpenUri(AppLinks.RELEASES) }),
                    inAppUpdatesSupported = inAppUpdatesSupported,
                    updateChecksSupported = updateChecksSupported,
                    tapCount = tapCount,
                    celebrating = celebrated || state.isNewYear2027ThemeActive,
                    onLogoTap = {
                        val next = tapCount + 1
                        if (next >= NEW_YEAR_2027_TAP_TARGET) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            tapCount = 0
                            celebrated = true
                            fireworksBurst += 1
                            showVoyageDialog = true
                            onUnlockNewYear2027Theme()
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tapCount = next
                        }
                    },
                )
                if (updateChecksSupported) {
                    state.update.available?.let { release ->
                        UpdateCard(
                            release = release,
                            download = state.update.download,
                            installFailure = state.update.installFailure,
                            needsInstallPermission = state.needsInstallPermission,
                            onDownload = onDownloadUpdate,
                            onCancelDownload = onCancelDownload,
                            onInstall = onInstallUpdate,
                            onGrantInstallPermission = onGrantInstallPermission,
                            onOpenRelease = { onOpenUri(release.htmlUrl) },
                            inAppUpdatesSupported = inAppUpdatesSupported,
                        )
                    }
                }
                SettingsGroup {
                    // Above 更新日志 on purpose: a reader on this screen looking for "how does this work"
                    // outnumbers the one looking for "what changed in 1.2.15", and the two rows read alike.
                    AboutRow(
                        title = stringResource(Res.string.about_help),
                        subtitle = stringResource(Res.string.about_help_hint),
                        icon = PlazaIcons.WavingHand,
                        first = true,
                        onClick = onOpenHelp,
                    )
                    AboutRow(
                        title = stringResource(Res.string.about_changelog),
                        icon = PlazaIcons.History,
                        external = !inAppUpdatesSupported,
                        onClick = if (inAppUpdatesSupported) onOpenChangelog else ({ onOpenUri(AppLinks.RELEASES) }),
                    )
                    AboutRow(
                        title = stringResource(Res.string.about_project_home),
                        subtitle = AppLinks.PROJECT_HOME.removePrefix("https://"),
                        icon = PlazaIcons.Code,
                        external = true,
                        onClick = { onOpenUri(AppLinks.PROJECT_HOME) },
                    )
                    AboutRow(
                        title = stringResource(Res.string.about_feedback),
                        subtitle = stringResource(Res.string.about_feedback_hint),
                        icon = PlazaIcons.Campaign,
                        external = true,
                        onClick = { onOpenUri(AppLinks.ISSUES) },
                    )
                    AboutRow(
                        title = stringResource(Res.string.about_app_telegram_group),
                        subtitle = stringResource(Res.string.about_app_telegram_group_hint),
                        icon = PlazaIcons.Group,
                        external = true,
                        last = true,
                        onClick = { onOpenUri(AppLinks.TELEGRAM_GROUP) },
                    )
                }
                SettingsGroup {
                    AboutRow(
                        title = stringResource(Res.string.about_upstream),
                        subtitle = AppLinks.UPSTREAM.removePrefix("https://"),
                        icon = PlazaIcons.Code,
                        external = true,
                        first = true,
                        onClick = { onOpenUri(AppLinks.UPSTREAM) },
                    )
                    AboutRow(
                        title = stringResource(Res.string.settings_licenses),
                        subtitle = stringResource(Res.string.about_licenses_hint),
                        icon = PlazaIcons.Gavel,
                        last = state.crashReport == null,
                        onClick = onOpenLicenses,
                    )
                    // Present only while a crash is on record: on a healthy install the rows do not
                    // exist, rather than sitting there promising logs that were never written.
                    state.crashReport?.let { report ->
                        AboutRow(
                            title = stringResource(Res.string.about_crash_export),
                            // Absolute rather than the relative "5min ago" the rest of the app favours: a
                            // crash record can be weeks old, and a bug report needs the actual moment.
                            subtitle =
                            stringResource(
                                Res.string.about_crash_export_hint,
                                TimeFormat.absolute(report.occurredAtMillis),
                                report.versionName,
                            ),
                            icon = PlazaIcons.BugReport,
                            onClick = { onExportCrashReport(report) },
                        )
                        AboutRow(
                            title = stringResource(Res.string.about_crash_clear),
                            icon = Icons.Default.Delete,
                            last = true,
                            onClick = onClearCrashReport,
                        )
                    }
                }
                UnofficialNotice()
                Text(
                    stringResource(Res.string.about_theme_signature),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                    textAlign = TextAlign.Center,
                )
            }
        }
        NewYear2027FireworksOverlay(
            burstKey = fireworksBurst,
            onFinished = { fireworksBurst = 0 },
        )
    }

    if (showVoyageDialog) {
        NewYear2027VoyageDialog(
            versionName = state.versionName,
            isThemeActive = state.isNewYear2027ThemeActive,
            onApplyTheme = onApplyNewYear2027Theme,
            onShare = { onShareNewYear2027(shareWishText) },
            onDismiss = { showVoyageDialog = false },
        )
    }
}

@Composable
private fun AppIdentity(
    appName: String,
    versionName: String,
    versionCode: Long,
    check: UpdateCheck,
    onCheckUpdates: () -> Unit,
    inAppUpdatesSupported: Boolean,
    updateChecksSupported: Boolean,
    tapCount: Int,
    celebrating: Boolean,
    onLogoTap: () -> Unit,
) {
    val eink = LocalEinkMode.current
    val reducedMotion = rememberReducedMotionEnabled()
    val logoCd = stringResource(Res.string.about_new_year_2027_logo_cd)
    val badgeScale by animateFloatAsState(
        targetValue = if (eink || reducedMotion) 1f else 1f + tapCount * 0.025f,
        label = "aboutBadgeScale",
    )
    val (badgeContainer, badgeContent) = if (celebrating) {
        starlightBadgeColors(eink)
    } else {
        MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm, bottom = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Surface(
            modifier = Modifier
                .size(88.dp)
                .scale(badgeScale)
                .floatShadow(MaterialTheme.shapes.extraLarge, LocalPlazaLayers.current.shadows)
                .semantics { contentDescription = logoCd }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onLogoTap,
                ),
            shape = MaterialTheme.shapes.extraLarge,
            color = badgeContainer,
            contentColor = badgeContent,
            border = if (celebrating && eink) BorderStroke(1.5.dp, badgeContent) else null,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (celebrating) "27" else "N",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(appName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(Res.string.about_version, versionName, versionCode),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(visible = tapCount in 1 until NEW_YEAR_2027_TAP_TARGET) {
                Text(
                    text = stringResource(
                        Res.string.about_new_year_2027_taps_left,
                        NEW_YEAR_2027_TAP_TARGET - tapCount,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Button(
                onClick = onCheckUpdates,
                enabled = !updateChecksSupported || check !is UpdateCheck.Checking,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            ) {
                if (updateChecksSupported && check is UpdateCheck.Checking) {
                    PlazaSpinner(
                        modifier = Modifier.describedAsLoading(),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        size = 18.dp,
                    )
                } else {
                    PlazaIcon(PlazaIcons.History, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(if (updateChecksSupported) Res.string.about_check_updates else Res.string.about_open_releases))
            }
            if (updateChecksSupported) {
                val highlighted = check is UpdateCheck.Available
                Text(
                    checkSummary(check),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        if (!inAppUpdatesSupported) SectionNote(stringResource(Res.string.about_ios_update_hint))
    }
}

/** The one-line verdict beside the button. The card below carries everything actionable. */
@Composable
private fun checkSummary(check: UpdateCheck): String =
    when (check) {
        UpdateCheck.Idle -> stringResource(Res.string.about_update_unknown)
        UpdateCheck.Checking -> stringResource(Res.string.about_update_checking)
        UpdateCheck.UpToDate -> stringResource(Res.string.about_update_latest)
        is UpdateCheck.Available -> stringResource(Res.string.about_update_available, check.release.versionName)
        is UpdateCheck.Failed -> failureText(check.failure)
    }

/** Shared with [ChangelogScreen]: both screens fail against the same API, and say so the same way. */
@Composable
internal fun failureText(failure: UpdateFailure): String =
    when (failure) {
        UpdateFailure.Network -> stringResource(Res.string.about_update_failed_network)
        is UpdateFailure.Server -> stringResource(Res.string.about_update_failed_server, failure.statusCode)
        UpdateFailure.Checksum -> stringResource(Res.string.about_update_failed_checksum)
        UpdateFailure.Unreadable -> stringResource(Res.string.about_update_failed_unreadable)
        UpdateFailure.Storage -> stringResource(Res.string.about_update_failed_storage)
    }

@Composable
private fun installFailureText(failure: InstallFailure): String =
    when (failure) {
        InstallFailure.BLOCKED -> stringResource(Res.string.about_install_failed_blocked)
        InstallFailure.CONFLICT -> stringResource(Res.string.about_install_failed_conflict)
        InstallFailure.INCOMPATIBLE -> stringResource(Res.string.about_install_failed_incompatible)
        InstallFailure.STORAGE -> stringResource(Res.string.about_install_failed_storage)
        InstallFailure.INVALID -> stringResource(Res.string.about_install_failed_invalid)
        InstallFailure.UNKNOWN -> stringResource(Res.string.about_install_failed_unknown)
    }

/**
 * The whole of 应用内更新 as one block: what is new, how big it is, and the one button that fetches
 * and installs it.
 *
 * Only drawn when there *is* a newer release, so it never occupies the screen to say "nothing to do".
 */
@Composable
private fun UpdateCard(
    release: AppRelease,
    download: UpdateDownload,
    installFailure: InstallFailure?,
    needsInstallPermission: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onGrantInstallPermission: () -> Unit,
    onOpenRelease: () -> Unit,
    inAppUpdatesSupported: Boolean,
) {
    LayerCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                IconBadge(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    PlazaIcon(PlazaIcons.Download, contentDescription = null)
                }
                Text(
                    stringResource(Res.string.about_update_new_version, release.versionName),
                    style = groupedRowTitleStyle().copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
                // Only ever set when 接收 dev 版更新 is on, and said out loud there: the card otherwise
                // looks exactly like the one offering a release that was actually tested.
                if (release.preRelease) {
                    TonalTag(
                        text = stringResource(Res.string.about_update_prerelease),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (release.sizeBytes > 0L) {
                    Text(
                        rememberFileSizeLabel(release.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (release.preRelease) {
                Text(
                    stringResource(Res.string.about_update_prerelease_hint),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            val notes = remember(release.notes) { releaseNotesText(release.notes) }
            if (notes.isNotBlank()) {
                Text(
                    notes,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = UPDATE_NOTES_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!inAppUpdatesSupported) {
                Button(onClick = onOpenRelease, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.about_open_releases))
                }
            } else {
                when (download) {
                    is UpdateDownload.Running -> DownloadProgress(download, onCancelDownload)

                    is UpdateDownload.Ready ->
                        Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(Res.string.about_update_install))
                        }

                    else -> {
                        if (download is UpdateDownload.Failed) {
                            Text(
                                failureText(download.failure),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        ) {
                            PlazaIcon(PlazaIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                stringResource(
                                    if (download is UpdateDownload.Failed) {
                                        Res.string.about_update_retry
                                    } else {
                                        Res.string.about_update_download
                                    },
                                ),
                            )
                        }
                    }
                }

                if (needsInstallPermission) {
                    InstallPermissionNotice(onGrantInstallPermission)
                }
                installFailure?.let {
                    Text(
                        installFailureText(it),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                TextButton(onClick = onOpenRelease, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(Res.string.about_update_open_release))
                }
            }
        }
    }
}

@Composable
private fun DownloadProgress(
    download: UpdateDownload.Running,
    onCancel: () -> Unit,
) {
    val fraction = download.fraction
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (fraction == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().describedAsLoading())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().describedAsLoading())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (fraction == null) {
                    stringResource(Res.string.about_update_downloading_unknown)
                } else {
                    stringResource(Res.string.about_update_downloading, (fraction * 100).roundToInt())
                },
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) {
                Text(stringResource(Res.string.about_update_cancel))
            }
        }
    }
}

/**
 * Sideloading's one unavoidable manual step.
 *
 * Android grants `REQUEST_INSTALL_PACKAGES` per app, in Settings, by hand. Nothing the app does can
 * shorten that — it can only say which switch and why before opening the screen that holds it.
 */
@Composable
private fun InstallPermissionNotice(onGrant: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            stringResource(Res.string.about_update_permission_hint),
            style = MaterialTheme.typography.labelMedium,
        )
        TextButton(onClick = onGrant) {
            Text(stringResource(Res.string.about_update_permission_action))
        }
    }
}

/** Small print under the cards: this app is not the site's, said once and quietly. */
@Composable
private fun UnofficialNotice() {
    SectionNote(
        stringResource(Res.string.about_unofficial_notice, siteName),
        modifier = Modifier.padding(top = Spacing.sm),
    )
}

/** Enough for the headline changes; the release page carries the rest. */
private const val UPDATE_NOTES_MAX_LINES = 8

internal object AppLinks {
    const val PROJECT_HOME = "https://github.com/weishiair/nodyssey"
    const val ISSUES = "$PROJECT_HOME/issues"
    const val RELEASES = "$PROJECT_HOME/releases"
    const val LICENSE = "$PROJECT_HOME/blob/main/LICENSE"
    const val UPSTREAM = "https://github.com/5151561/nodyssey"
    const val TELEGRAM_GROUP = "https://t.me/+JGCIMJmPrj0wZGVh"
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "f1 关于 Nodyssey")
@Composable
private fun AboutAppPreview() {
    PlazaTheme {
        AboutAppScreen(
            state =
            AboutAppUiState(
                versionName = "1.0.0",
                versionCode = 100,
                // The preview shows the after-a-crash shape; a healthy install has no such rows.
                crashReport =
                CrashReport(
                    occurredAtMillis = 1_756_000_000_000,
                    versionName = "1.0.0",
                    text = "java.lang.IllegalStateException: preview",
                ),
            ),
            onBack = {},
            onCheckUpdates = {},
            onDownloadUpdate = {},
            onCancelDownload = {},
            onInstallUpdate = {},
            onGrantInstallPermission = {},
            onOpenChangelog = {},
            onOpenHelp = {},
            onOpenLicenses = {},
            onOpenUri = {},
            onExportCrashReport = {},
            onClearCrashReport = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 840, heightDp = 800, name = "f1 关于 Nodyssey · 840dp")
@Composable
private fun AboutAppWidePreview() {
    PlazaTheme {
        AboutAppScreen(
            state = AboutAppUiState(versionName = "1.0.0", versionCode = 100),
            onBack = {},
            onCheckUpdates = {},
            onDownloadUpdate = {},
            onCancelDownload = {},
            onInstallUpdate = {},
            onGrantInstallPermission = {},
            onOpenChangelog = {},
            onOpenHelp = {},
            onOpenLicenses = {},
            onOpenUri = {},
            onExportCrashReport = {},
            onClearCrashReport = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "f1 关于 Nodyssey · 有新版本")
@Composable
private fun AboutAppUpdatePreview() {
    PlazaTheme {
        AboutAppScreen(
            state =
            AboutAppUiState(
                versionName = "1.1.0",
                versionCode = 3,
                update =
                AppUpdateState(
                    check =
                    UpdateCheck.Available(
                        AppRelease(
                            versionName = "1.2.0",
                            tag = "v1.2.0",
                            notes = "### 新增\n- 应用内更新\n\n### 修复\n- 跳页现在真的跳到那一页",
                            downloadUrl = "https://example.invalid/nodyssey-v1.2.0.apk",
                            assetName = "nodyssey-v1.2.0.apk",
                            sizeBytes = 8_800_000,
                            htmlUrl = AppLinks.RELEASES,
                        ),
                    ),
                ),
            ),
            onBack = {},
            onCheckUpdates = {},
            onDownloadUpdate = {},
            onCancelDownload = {},
            onInstallUpdate = {},
            onGrantInstallPermission = {},
            onOpenChangelog = {},
            onOpenHelp = {},
            onOpenLicenses = {},
            onOpenUri = {},
            onExportCrashReport = {},
            onClearCrashReport = {},
        )
    }
}
