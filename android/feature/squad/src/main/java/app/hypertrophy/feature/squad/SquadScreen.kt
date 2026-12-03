package app.hypertrophy.feature.squad

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hypertrophy.core.data.catalog.ExerciseCatalog
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixMonoTextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.collect

@Composable
fun SquadRoute(
    onOpenGamification: (String) -> Unit,
    onOpenWorkout: (String) -> Unit,
    signedIn: Boolean,
    onSignIn: () -> Unit,
    initialInviteCode: String? = null,
    viewModel: SquadViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted || hasNotificationPermission(context)
    }
    var requestedNotifications by remember { mutableStateOf(false) }

    LaunchedEffect(initialInviteCode, signedIn) {
        if (!initialInviteCode.isNullOrBlank() && signedIn) {
            viewModel.joinByCode(initialInviteCode)
        }
    }
    LaunchedEffect(signedIn) {
        if (signedIn) viewModel.clearSignInRequirement()
    }
    LaunchedEffect(viewModel) {
        viewModel.navigationEvents.collect { event ->
            when (event) {
                is SquadNavigationEvent.OpenWorkout -> onOpenWorkout(event.workoutId)
                is SquadNavigationEvent.OpenHostSession -> {
                    onOpenWorkout("squad:${event.squadId}")
                }
            }
        }
    }
    LaunchedEffect(state.selectedSquadId, notificationsGranted) {
        if (state.selectedSquadId != null && !notificationsGranted && !requestedNotifications) {
            requestedNotifications = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val shareTemplate = stringResource(R.string.squad_share_message)
    SquadScreen(
        state = state,
        signedIn = signedIn,
        initialInviteCode = initialInviteCode,
        notificationsGranted = notificationsGranted,
        onSignIn = onSignIn,
        onRequestNotifications = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onCreateSquad = viewModel::createSquad,
        onJoinByCode = viewModel::joinByCode,
        onSelectSquad = viewModel::selectSquad,
        onShareInvite = { squad ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    String.format(Locale.US, shareTemplate, squad.inviteCode),
                )
            }
            context.startActivity(
                Intent.createChooser(send, context.getString(R.string.squad_share_chooser)),
            )
        },
        onSendChat = viewModel::sendChat,
        onToggleStealth = viewModel::setStealthMode,
        onCreateHostSession = viewModel::createHostSession,
        onMoveHostExercise = viewModel::moveHostExercise,
        onSetHostExerciseRest = viewModel::setHostExerciseRest,
        onStartHostSession = viewModel::startHostSession,
        onMarkFeedRead = viewModel::markFeedRead,
        onInviteMember = viewModel::inviteMember,
        onRespondInvitation = viewModel::respondInvitation,
        onRefresh = viewModel::refreshSocial,
        onOpenHostWorkout = { squadId -> onOpenWorkout("squad:$squadId") },
        onOpenGamification = onOpenGamification,
    )
}

@Composable
fun SquadScreen(
    state: SquadUiState,
    signedIn: Boolean,
    notificationsGranted: Boolean,
    onSignIn: () -> Unit,
    onRequestNotifications: () -> Unit,
    onCreateSquad: (String) -> Unit,
    onJoinByCode: (String) -> Unit,
    onSelectSquad: (String) -> Unit,
    onShareInvite: (SquadDto) -> Unit,
    onSendChat: (String) -> Unit,
    onToggleStealth: (Boolean) -> Unit,
    onCreateHostSession: (Int) -> Unit,
    onMoveHostExercise: (Int, Int) -> Unit,
    onSetHostExerciseRest: (Int, Int) -> Unit,
    onStartHostSession: () -> Unit,
    onMarkFeedRead: () -> Unit,
    onInviteMember: (String, String) -> Unit,
    onRespondInvitation: (String, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenHostWorkout: (String) -> Unit,
    onOpenGamification: (String) -> Unit,
    initialInviteCode: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    var squadName by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable {
        mutableStateOf(initialInviteCode?.let(InviteCode::normalize).orEmpty())
    }
    var chatDraft by rememberSaveable { mutableStateOf("") }
    var restDraft by rememberSaveable { mutableStateOf("90") }
    var inviteNote by rememberSaveable { mutableStateOf("") }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.US) }
    val selectedSquad = state.squads.firstOrNull { it.id == state.selectedSquadId }

    LaunchedEffect(state.selectedSquadId) {
        squadName = ""
        inviteCode = ""
        chatDraft = ""
        restDraft = "90"
        inviteNote = ""
    }
    LaunchedEffect(initialInviteCode) {
        if (!initialInviteCode.isNullOrBlank()) {
            inviteCode = InviteCode.normalize(initialInviteCode)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.squad_title),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    lineHeight = 30.sp,
                ),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRefresh,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.squad_refresh), color = colors.textGold)
            }
        }
        Text(
            text = stringResource(R.string.squad_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )

        if (signedIn && !state.signInRequired) {
            SquadCard {
                Text(
                    text = stringResource(R.string.squad_create_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = squadName,
                        onValueChange = { squadName = it.take(60) },
                        label = { Text(stringResource(R.string.squad_name_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    GoldButton(
                        label = stringResource(R.string.squad_create_button),
                        enabled = !state.isCreatingSquad,
                        onClick = { onCreateSquad(squadName) },
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = inviteCode,
                        onValueChange = {
                            inviteCode = it.uppercase(Locale.US).filter(Char::isLetterOrDigit).take(6)
                        },
                        label = { Text(stringResource(R.string.squad_code_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    GoldButton(
                        label = stringResource(R.string.squad_join_button),
                        enabled = !state.isJoiningSquad,
                        onClick = { onJoinByCode(inviteCode) },
                    )
                }
            }
        } else {
            SquadCard(highlighted = true) {
                Text(
                    text = stringResource(R.string.squad_sign_in_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.squad_sign_in_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                GoldButton(
                    label = stringResource(R.string.squad_sign_in_button),
                    onClick = onSignIn,
                )
            }
        }

        state.error?.let { message ->
            Text(
                text = message,
                color = colors.formErrorCrimson,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        state.notice?.let { message ->
            Text(
                text = message,
                color = colors.textGold,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        SectionTitle(stringResource(R.string.squad_list_title))
        if (state.squads.isEmpty()) {
            Text(
                text = stringResource(R.string.squad_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        state.squads.forEach { squad ->
            SquadRow(
                squad = squad,
                selected = squad.id == state.selectedSquadId,
                onSelect = { onSelectSquad(squad.id) },
                onShare = { onShareInvite(squad) },
                onOpenGamification = { onOpenGamification(squad.id) },
            )
        }

        if (selectedSquad == null) {
            Text(
                text = stringResource(R.string.squad_connect_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        } else {
            NotificationCard(
                notificationsGranted = notificationsGranted,
                onRequestNotifications = onRequestNotifications,
            )
            PrivacyCard(
                stealthMode = state.stealthMode,
                onToggleStealth = onToggleStealth,
            )

            SectionTitle(stringResource(R.string.squad_host_title))
            HostLobbyCard(
                session = state.hostSession,
                restDraft = restDraft,
                onRestDraftChange = { restDraft = it.filter(Char::isDigit).take(3) },
                onCreateLobby = {
                    onCreateHostSession(restDraft.toIntOrNull() ?: 90)
                },
                onMoveExercise = onMoveHostExercise,
                onSetBreak = onSetHostExerciseRest,
                onStartSession = onStartHostSession,
                onOpenSession = { onOpenHostWorkout(selectedSquad.id) },
                timeFormat = timeFormat,
            )

            SectionTitle(stringResource(R.string.squad_live_title))
            LiveStatus(
                state = state,
                selected = true,
            )

            SectionTitle(stringResource(R.string.squad_invitations_title))
            if (state.invitations.isEmpty()) {
                Text(
                    text = stringResource(R.string.squad_invitations_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            state.invitations.forEach { invitation ->
                InvitationCard(
                    invitation = invitation,
                    currentUserId = state.currentUserId,
                    isResponding = invitation.id in state.respondingInvitationIds,
                    onRespond = onRespondInvitation,
                )
            }

            SectionTitle(stringResource(R.string.squad_invite_member_title))
            InviteMemberCard(
                members = state.members,
                currentUserId = state.currentUserId,
                note = inviteNote,
                onNoteChange = { inviteNote = it.take(200) },
                onInvite = { userId ->
                    onInviteMember(userId, inviteNote)
                    inviteNote = ""
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle(
                    text = stringResource(R.string.squad_feed_title),
                    modifier = Modifier.weight(1f),
                )
                if (state.unreadCount > 0) {
                    Text(
                        text = stringResource(R.string.squad_feed_unread, state.unreadCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textGold,
                    )
                    TextButton(
                        onClick = onMarkFeedRead,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.squad_feed_mark_read),
                            color = colors.textGold,
                        )
                    }
                }
            }
            if (state.activities.isEmpty()) {
                Text(
                    text = stringResource(R.string.squad_feed_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            state.activities.forEach { activity ->
                ActivityCard(
                    activity = activity,
                    currentUserId = state.currentUserId,
                    timeFormat = timeFormat,
                )
            }

            SectionTitle(stringResource(R.string.squad_chat_title))
            if (state.messages.isEmpty()) {
                Text(
                    text = stringResource(R.string.squad_chat_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            state.messages.forEach { message ->
                ChatBubble(message = message, timeFormat = timeFormat)
            }
            val sendDescription = stringResource(R.string.squad_send_description)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = chatDraft,
                    onValueChange = { chatDraft = it.take(500) },
                    label = { Text(stringResource(R.string.squad_chat_input)) },
                    modifier = Modifier.weight(1f),
                )
                GoldButton(
                    label = stringResource(R.string.squad_chat_send),
                    onClick = {
                        onSendChat(chatDraft)
                        chatDraft = ""
                    },
                    modifier = Modifier.semantics {
                        contentDescription = sendDescription
                    },
                )
            }
        }
    }
}

@Composable
private fun SquadRow(
    squad: SquadDto,
    selected: Boolean,
    onSelect: () -> Unit,
    onShare: () -> Unit,
    onOpenGamification: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val shareDescription = stringResource(R.string.squad_share_invite_description, squad.name)
    SquadCard(highlighted = selected) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = squad.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                if (squad.inviteCode.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.squad_invite_code_value, squad.inviteCode),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
                squad.role?.let { role ->
                    Text(
                        text = roleLabel(role),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
            }
            if (selected) {
                Text(
                    text = stringResource(R.string.squad_connected),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textGold,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = onSelect,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(
                        if (selected) R.string.squad_connected else R.string.squad_select,
                    ),
                    color = colors.textGold,
                )
            }
            TextButton(
                onClick = onOpenGamification,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.squad_gamification),
                    color = colors.crimsonPrimary,
                )
            }
            if (squad.inviteCode.isNotBlank()) {
                TextButton(
                    onClick = onShare,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = shareDescription },
                ) {
                    Text(
                        text = stringResource(R.string.squad_share_invite),
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    SquadCard {
        Text(
            text = stringResource(R.string.squad_notifications_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        Text(
            text = stringResource(R.string.squad_notifications_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        if (notificationsGranted) {
            Text(
                text = stringResource(R.string.squad_notifications_enabled),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textGold,
            )
        } else {
            GoldButton(
                label = stringResource(R.string.squad_notifications_enable),
                onClick = onRequestNotifications,
            )
        }
    }
}

@Composable
private fun PrivacyCard(
    stealthMode: Boolean,
    onToggleStealth: (Boolean) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val stealthDescription = stringResource(R.string.squad_stealth_description)
    SquadCard {
        Text(
            text = stringResource(R.string.squad_stealth_title),
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.squad_stealth_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.squad_stealth_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Switch(
                checked = stealthMode,
                onCheckedChange = onToggleStealth,
                modifier = Modifier.semantics {
                    contentDescription = stealthDescription
                },
            )
        }
        Text(
            text = stringResource(
                if (stealthMode) R.string.squad_stealth_on else R.string.squad_stealth_off,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = if (stealthMode) colors.textGold else colors.textSecondary,
        )
    }
}

@Composable
private fun HostLobbyCard(
    session: HostSessionUi?,
    restDraft: String,
    onRestDraftChange: (String) -> Unit,
    onCreateLobby: () -> Unit,
    onMoveExercise: (Int, Int) -> Unit,
    onSetBreak: (Int, Int) -> Unit,
    onStartSession: () -> Unit,
    onOpenSession: () -> Unit,
    timeFormat: SimpleDateFormat,
) {
    val colors = LocalPhoenixColors.current
    SquadCard {
        if (session == null) {
            Text(
                text = stringResource(R.string.squad_host_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = restDraft,
                    onValueChange = onRestDraftChange,
                    label = { Text(stringResource(R.string.squad_host_rest_label)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                GoldButton(
                    label = stringResource(R.string.squad_host_create),
                    onClick = onCreateLobby,
                )
            }
            return@SquadCard
        }

        val startedAt = session.startedAtMillis
        val editable = session.isHost && startedAt == null
        Text(
            text = if (session.isHost) {
                stringResource(R.string.squad_host_you_are_host)
            } else {
                stringResource(
                    R.string.squad_host_hosted_by,
                    session.hostUserId.ifBlank { "teammate" },
                )
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (session.isHost) colors.textGold else colors.textSecondary,
        )
        if (editable) {
            Text(
                text = stringResource(R.string.squad_host_editor_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.squad_host_editor_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Text(
            text = stringResource(R.string.squad_host_queue_title),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        if (session.queue.isEmpty()) {
            Text(
                text = stringResource(R.string.squad_host_queue_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        session.queue.forEachIndexed { index, exercise ->
            val label = exerciseLabel(exercise.exerciseId)
            val upDescription = stringResource(R.string.squad_host_move_up_description, label)
            val downDescription = stringResource(R.string.squad_host_move_down_description, label)
            val lessBreakDescription = stringResource(
                R.string.squad_host_break_less_description,
                label,
            )
            val moreBreakDescription = stringResource(
                R.string.squad_host_break_more_description,
                label,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.squad_host_queue_row,
                            exercise.sets,
                            exercise.reps,
                            exercise.restSeconds,
                        ),
                        style = PhoenixMonoTextStyle.copy(fontSize = 12.sp, lineHeight = 15.sp),
                        color = colors.textSecondary,
                    )
                }
                if (editable) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = { onMoveExercise(index, index - 1) },
                                enabled = index > 0,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = upDescription },
                            ) {
                                Text(
                                    text = stringResource(R.string.squad_host_move_up),
                                    color = colors.textGold,
                                )
                            }
                            TextButton(
                                onClick = { onMoveExercise(index, index + 1) },
                                enabled = index < session.queue.lastIndex,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = downDescription },
                            ) {
                                Text(
                                    text = stringResource(R.string.squad_host_move_down),
                                    color = colors.textGold,
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    onSetBreak(
                                        index,
                                        exercise.restSeconds - HOST_REST_STEP_SECONDS,
                                    )
                                },
                                enabled = exercise.restSeconds > SquadViewModel.MIN_REST_SECONDS,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = lessBreakDescription },
                            ) {
                                Text(
                                    text = stringResource(R.string.squad_host_break_less),
                                    color = colors.textEmber,
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.squad_host_break_value,
                                    exercise.restSeconds,
                                ),
                                style = PhoenixMonoTextStyle.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                color = colors.textSecondary,
                            )
                            TextButton(
                                onClick = {
                                    onSetBreak(
                                        index,
                                        exercise.restSeconds + HOST_REST_STEP_SECONDS,
                                    )
                                },
                                enabled = exercise.restSeconds < SquadViewModel.MAX_REST_SECONDS,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = moreBreakDescription },
                            ) {
                                Text(
                                    text = stringResource(R.string.squad_host_break_more),
                                    color = colors.textEmber,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            R.string.squad_host_break_value,
                            exercise.restSeconds,
                        ),
                        style = PhoenixMonoTextStyle.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = colors.textSecondary,
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.squad_host_rest_value, session.restSeconds),
            style = PhoenixMonoTextStyle.copy(fontSize = 11.sp, lineHeight = 16.sp),
            color = colors.textSecondary,
        )
        when {
            startedAt != null -> {
                Text(
                    text = stringResource(
                        R.string.squad_host_started_at,
                        timeFormat.format(Date(startedAt)),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textGold,
                )
                GoldButton(
                    label = stringResource(R.string.squad_host_open),
                    onClick = onOpenSession,
                )
            }

            session.isHost -> GoldButton(
                label = stringResource(R.string.squad_host_start),
                onClick = onStartSession,
            )

            else -> Text(
                text = stringResource(R.string.squad_host_waiting),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun LiveStatus(
    state: SquadUiState,
    selected: Boolean,
) {
    val colors = LocalPhoenixColors.current
    if (!selected) {
        Text(
            text = stringResource(R.string.squad_connect_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        return
    }
    if (state.members.isEmpty() && state.presence.isEmpty()) {
        Text(
            text = stringResource(R.string.squad_live_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        return
    }

    state.members.forEach { member ->
        val status = state.presence[member.userId]?.status ?: PresenceStatus.OFFLINE
        LiveStatusRow(
            label = if (member.userId == state.currentUserId) {
                stringResource(R.string.squad_you)
            } else {
                member.userId
            },
            role = roleLabel(member.role),
            status = status,
        )
    }
    state.presence.values
        .filter { presence -> state.members.none { it.userId == presence.userId } }
        .forEach { presence ->
            LiveStatusRow(
                label = if (presence.userId == state.currentUserId) {
                    stringResource(R.string.squad_you)
                } else {
                    presence.userId
                },
                role = "",
                status = presence.status,
            )
        }
}

@Composable
private fun LiveStatusRow(
    label: String,
    role: String,
    status: PresenceStatus,
) {
    val colors = LocalPhoenixColors.current
    val pillColor = when (status) {
        PresenceStatus.WORKING_OUT -> colors.crimsonPrimary
        PresenceStatus.RESTING -> colors.emberOrange
        PresenceStatus.IDLE -> colors.solarGold
        PresenceStatus.OFFLINE -> colors.textSecondary.copy(alpha = 0.4f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(pillColor, CircleShape),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (role.isBlank()) label else "$label - $role",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
            )
            Text(
                text = statusLabel(status),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun InvitationCard(
    invitation: SquadInvitationUi,
    currentUserId: String,
    isResponding: Boolean,
    onRespond: (String, Boolean) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val incoming = invitation.isIncoming(currentUserId)
    val pending = invitation.isPending()
    SquadCard {
        Text(
            text = invitation.title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Text(
            text = if (incoming) {
                stringResource(R.string.squad_invitation_from, invitation.fromUserId)
            } else {
                stringResource(R.string.squad_invitation_to, invitation.toUserId)
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        invitation.note?.takeIf { it.isNotBlank() }?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
            )
        }
        Text(
            text = invitationStatusLabel(invitation),
            style = MaterialTheme.typography.labelMedium,
            color = if (pending) colors.textGold else colors.textSecondary,
        )
        when {
            incoming && pending -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton(
                    label = stringResource(R.string.squad_invitation_accept),
                    enabled = !isResponding,
                    onClick = { onRespond(invitation.id, true) },
                )
                TextButton(
                    onClick = { onRespond(invitation.id, false) },
                    enabled = !isResponding,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.squad_invitation_decline),
                        color = colors.formErrorCrimson,
                    )
                }
            }

            !incoming && pending -> Text(
                text = stringResource(R.string.squad_invitation_waiting),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun InviteMemberCard(
    members: List<SquadMemberUi>,
    currentUserId: String,
    note: String,
    onNoteChange: (String) -> Unit,
    onInvite: (String) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val targets = members.filter { it.userId != currentUserId }
    SquadCard {
        Text(
            text = stringResource(R.string.squad_invite_uses_plan),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text(stringResource(R.string.squad_invite_note_label)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        if (targets.isEmpty()) {
            Text(
                text = stringResource(R.string.squad_invite_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        targets.forEach { member ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = member.userId,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = roleLabel(member.role),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
                TextButton(
                    onClick = { onInvite(member.userId) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.squad_invite_button),
                        color = colors.textGold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityCard(
    activity: SquadActivityUi,
    currentUserId: String,
    timeFormat: SimpleDateFormat,
) {
    val colors = LocalPhoenixColors.current
    val unreadDescription = stringResource(R.string.squad_activity_unread_description)
    SquadCard(highlighted = !activity.isRead) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = activity.title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (!activity.isRead) {
                Text(
                    text = stringResource(R.string.squad_feed_new),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textGold,
                    modifier = Modifier.semantics {
                        contentDescription = unreadDescription
                    },
                )
            }
        }
        Text(
            text = activity.body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
        )
        val actor = if (activity.userId == currentUserId) {
            stringResource(R.string.squad_feed_you)
        } else {
            activity.userId
        }
        Text(
            text = "$actor  ${timeFormat.format(Date(activity.createdAtMillis))}",
            style = PhoenixMonoTextStyle.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun ChatBubble(message: SquadChatMessage, timeFormat: SimpleDateFormat) {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (message.isSystem) colors.elevated else colors.surface,
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = if (message.isSystem) {
                stringResource(R.string.squad_chat_system)
            } else {
                "${message.userId}  ${timeFormat.format(Date(message.createdAtMillis))}"
            },
            style = PhoenixMonoTextStyle.copy(fontSize = 9.sp, lineHeight = 11.sp),
            color = if (message.isSystem) colors.textGold else colors.textSecondary,
        )
        Text(
            text = message.body,
            style = MaterialTheme.typography.bodyMedium,
            color = if (message.isSystem) colors.textGold else colors.textPrimary,
        )
    }
}

@Composable
private fun SquadCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = if (highlighted) colors.elevated else colors.surface,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun GoldButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalPhoenixColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.solarGold,
            contentColor = colors.onGold,
        ),
    ) {
        Text(label)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val colors = LocalPhoenixColors.current
    Text(
        text = text.uppercase(Locale.US),
        style = MaterialTheme.typography.titleSmall,
        color = colors.textSecondary,
        modifier = modifier,
    )
}

@Composable
private fun roleLabel(role: String): String = stringResource(
    when (role) {
        "owner" -> R.string.squad_role_owner
        "coach" -> R.string.squad_role_coach
        else -> R.string.squad_role_athlete
    },
)

@Composable
private fun statusLabel(status: PresenceStatus): String = stringResource(
    when (status) {
        PresenceStatus.WORKING_OUT -> R.string.squad_status_working
        PresenceStatus.RESTING -> R.string.squad_status_resting
        PresenceStatus.IDLE -> R.string.squad_status_idle
        PresenceStatus.OFFLINE -> R.string.squad_status_offline
    },
)

@Composable
private fun invitationStatusLabel(invitation: SquadInvitationUi): String {
    val expired = invitation.status == "pending" &&
        invitation.expiresAtMillis <= System.currentTimeMillis()
    return stringResource(
        when {
            expired -> R.string.squad_invitation_expired
            invitation.status == "accepted" -> R.string.squad_invitation_accepted
            invitation.status == "declined" -> R.string.squad_invitation_declined
            else -> R.string.squad_invitation_pending
        },
    )
}

private const val HOST_REST_STEP_SECONDS = 15

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun exerciseLabel(exerciseId: String): String =
    ExerciseCatalog.exercises.firstOrNull { it.id == exerciseId }?.name
        ?: exerciseId.removePrefix("ex_").replace('_', ' ')
