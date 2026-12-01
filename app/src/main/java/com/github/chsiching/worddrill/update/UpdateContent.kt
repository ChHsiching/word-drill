package com.github.chsiching.worddrill.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.chsiching.worddrill.R
import com.github.chsiching.worddrill.ui.theme.DialogButton
import com.github.chsiching.worddrill.ui.theme.DialogButtonStyle
import com.github.chsiching.worddrill.ui.theme.DialogFact
import com.github.chsiching.worddrill.ui.theme.DialogFacts
import com.github.chsiching.worddrill.ui.theme.WordDrillDialog
import com.github.chsiching.worddrill.ui.theme.wordDrillColors

/**
 * Production entry: hosts the update ViewModel, runs the silent launch check, and
 * bridges the permission event to the unknown-app-sources settings screen.
 * Composed only once the splash has finished, so the dialog can never cover it.
 */
@Composable
fun UpdateGate(modifier: Modifier = Modifier) {
    val viewModel: UpdateViewModel = hiltViewModel()
    LaunchedEffect(viewModel) {
        viewModel.checkForUpdate()
    }
    UpdateContent(
        viewModel = viewModel,
        onRequestInstallPermission = rememberInstallPermissionRequest(viewModel),
        modifier = modifier,
    )
}

/**
 * Me-tab host for the manual check-update row (#59): renders the update dialogs while an
 * update is on its way and bridges the install-permission event. The result dialogs
 * (up-to-date / errors) stay in MeScreen, which owns the manual-check flow.
 */
@Composable
fun UpdateDialogHost(viewModel: UpdateViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectInstallEvents(viewModel, rememberInstallPermissionRequest(viewModel))
    UpdateDialogs(state, viewModel)
}

/** Opens what the view model asks for: the permission page, or the system's own confirmation. */
@Composable
private fun CollectInstallEvents(viewModel: UpdateViewModel, requestPermission: () -> Unit) {
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                UpdateEvent.RequestInstallPermission -> requestPermission()
                is UpdateEvent.OpenInstallConfirmation -> event.open()
            }
        }
    }
}

/** The dialog for every state that has one; the other states are rendered by the host. */
@Composable
private fun UpdateDialogs(state: UpdateUiState, viewModel: UpdateViewModel) {
    when (state) {
        UpdateUiState.Idle, UpdateUiState.UpToDate, is UpdateUiState.Notice -> Unit
        is UpdateUiState.Available -> UpdateDialog(
            state = state,
            onUpdateNow = viewModel::updateNow,
            onDismiss = viewModel::dismissDialog,
        )
        UpdateUiState.NeedInstallPermission -> InstallPermissionDialog(
            onGoToSettings = viewModel::openInstallPermissionSettings,
            onCancel = viewModel::dismissDialog,
        )
        is UpdateUiState.Downloading -> DownloadDialog(
            percent = state.percent,
            onCancel = viewModel::cancelDownload,
        )
        UpdateUiState.Installing -> InstallingDialog()
    }
}

/** Launcher for the unknown-app-sources settings screen; routes the activity result
 *  back into [UpdateViewModel.onInstallPermissionResult]. */
@Composable
private fun rememberInstallPermissionRequest(viewModel: UpdateViewModel): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onInstallPermissionResult()
    }
    return {
        permissionLauncher.launch(
            DownloadManagerApkInstaller.installPermissionIntent(context)
        )
    }
}

/**
 * Renders the update dialog or the inline failure notice for [viewModel]'s state.
 * [onRequestInstallPermission] launches the settings intent in production; tests
 * record the call instead.
 */
@Composable
fun UpdateContent(
    viewModel: UpdateViewModel,
    onRequestInstallPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectInstallEvents(viewModel, onRequestInstallPermission)
    UpdateDialogs(state, viewModel)
    (state as? UpdateUiState.Notice)?.let { current ->
        UpdateNoticeBanner(
            message = stringResource(current.messageRes),
            onDismiss = viewModel::dismissNotice,
            modifier = modifier,
        )
    }
}

@Composable
private fun UpdateDialog(
    state: UpdateUiState.Available,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    WordDrillDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.update_dialog_title),
        message = stringResource(R.string.update_dialog_version, state.release.version),
        content = state.release.notes.takeIf { it.isNotBlank() }?.let { notes ->
            {
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = notes,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        buttons = {
            DialogButton(
                text = stringResource(R.string.update_action_later),
                onClick = onDismiss,
                style = DialogButtonStyle.Cancel,
            )
            DialogButton(
                text = stringResource(R.string.update_action_now),
                onClick = onUpdateNow,
                style = DialogButtonStyle.Primary,
            )
        },
    )
}

/** The first update of an install explains why the system's page opens, that it happens once, and what
 *  to do there. */
@Composable
private fun InstallPermissionDialog(onGoToSettings: () -> Unit, onCancel: () -> Unit) {
    WordDrillDialog(
        onDismissRequest = onCancel,
        title = stringResource(R.string.update_permission_title),
        content = {
            DialogFacts {
                DialogFact(
                    label = stringResource(R.string.update_permission_fact_reason_label),
                    lines = listOf(stringResource(R.string.update_permission_fact_reason_line)),
                )
                DialogFact(
                    label = stringResource(R.string.update_permission_fact_once_label),
                    lines = listOf(stringResource(R.string.update_permission_fact_once_line)),
                )
                DialogFact(
                    label = stringResource(R.string.update_permission_fact_after_label),
                    lines = listOf(
                        stringResource(R.string.update_permission_fact_after_line1),
                        stringResource(R.string.update_permission_fact_after_line2),
                    ),
                )
            }
        },
        buttons = {
            DialogButton(
                text = stringResource(R.string.me_cancel),
                onClick = onCancel,
                style = DialogButtonStyle.Cancel,
            )
            DialogButton(
                text = stringResource(R.string.update_permission_go),
                onClick = onGoToSettings,
                style = DialogButtonStyle.Primary,
            )
        },
    )
}

/** The download on its way, with its share and a way out. */
@Composable
private fun DownloadDialog(percent: Int?, onCancel: () -> Unit) {
    UpdateProgressDialog(
        message = stringResource(
            if (percent != null) R.string.update_progress_downloading else R.string.update_progress_downloading_unknown,
            *(if (percent != null) arrayOf(percent) else emptyArray()),
        ),
        content = { UpdateProgressTrack(percent) },
        buttons = {
            DialogButton(
                text = stringResource(R.string.me_cancel),
                onClick = onCancel,
                style = DialogButtonStyle.Cancel,
            )
        },
    )
}

/** The package is with the system. Nothing can be stopped, and the app closes when the install
 *  has finished, so the dialog has no button and no way to close it. */
@Composable
private fun InstallingDialog() {
    UpdateProgressDialog(message = stringResource(R.string.update_progress_installing)) {
        DialogFacts {
            DialogFact(
                label = stringResource(R.string.update_progress_installing_fact_label),
                lines = listOf(stringResource(R.string.update_progress_installing_fact_line)),
            )
        }
    }
}

/** The dialog of an update on its way: one title, one line of status, the content and the
 *  buttons the phase needs. It never closes on its own. */
@Composable
private fun UpdateProgressDialog(
    message: String,
    buttons: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    WordDrillDialog(
        onDismissRequest = {},
        title = stringResource(R.string.update_progress_title),
        message = message,
        content = content,
        buttons = buttons,
        dismissOnBackPress = false,
    )
}

/** The stats card's progress track: the same 6dp bar, the same fill, the same motion. */
@Composable
private fun UpdateProgressTrack(percent: Int?) {
    val fraction by animateFloatAsState(
        targetValue = ((percent ?: 0) / 100f).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "updateProgress",
    )
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(MaterialTheme.wordDrillColors.progressTrack, RoundedCornerShape(3.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .background(colors.onSurface, RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun UpdateNoticeBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp),
        ) {
            Text(
                text = message,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.update_notice_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
