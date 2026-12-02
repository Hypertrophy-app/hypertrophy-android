package app.hypertrophy.feature.squad

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixMonoTextStyle
import kotlin.math.round

private enum class GamificationCreationKind { CHALLENGE, GOAL, BATTLE }

@Composable
fun GamificationRoute(
    onBack: () -> Unit,
    viewModel: GamificationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    GamificationScreen(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onCreateChallenge = viewModel::createChallenge,
        onCreateGoal = viewModel::createGroupGoal,
        onCreateBattle = viewModel::createBattle,
    )
}

@Composable
fun GamificationScreen(
    state: GamificationUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCreateChallenge: (String, String, Long, Int) -> Unit,
    onCreateGoal: (String, String, Long, Int) -> Unit,
    onCreateBattle: (String, String, Long, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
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
            TextButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(R.string.gamification_back), color = colors.textGold)
            }
            Text(
                text = stringResource(R.string.gamification_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRefresh,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.gamification_refresh),
                    color = colors.textGold,
                )
            }
        }
        Text(
            text = stringResource(R.string.gamification_week, state.weekKey),
            style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
            color = colors.textSecondary,
        )
        if (state.isRefreshing) {
            Text(
                text = stringResource(R.string.gamification_refresh),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textEmber,
            )
        }
        state.error?.let { message ->
            Text(
                text = stringResource(R.string.gamification_error, message),
                style = MaterialTheme.typography.labelMedium,
                color = colors.formErrorCrimson,
            )
        }

        GamificationCreationCard(
            state = state,
            onCreateChallenge = onCreateChallenge,
            onCreateGoal = onCreateGoal,
            onCreateBattle = onCreateBattle,
        )

        GamificationSection(title = stringResource(R.string.gamification_challenges)) {
            if (state.challenges.isEmpty()) {
                GamificationEmpty(stringResource(R.string.gamification_challenge_empty))
            } else {
                state.challenges.forEach { challenge ->
                    GamificationCard {
                        Text(text = challenge.title, color = colors.textPrimary)
                        val progressLabel = stringResource(
                            R.string.gamification_challenge_progress,
                            formatValue(challenge.progressValue),
                            formatValue(challenge.targetValue.toDouble()),
                            metricLabel(challenge.metric),
                        )
                        Text(
                            text = progressLabel,
                            style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.semantics { contentDescription = progressLabel },
                        )
                        LinearProgressIndicator(
                            progress = { challenge.progressFraction },
                            color = colors.crimsonPrimary,
                            trackColor = colors.elevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        )
                        challenge.leaderName?.let { leader ->
                            Text(
                                text = stringResource(
                                    R.string.gamification_leader,
                                    leader,
                                    formatValue(challenge.leaderProgress),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }

        GamificationSection(title = stringResource(R.string.gamification_goals)) {
            if (state.goals.isEmpty()) {
                GamificationEmpty(stringResource(R.string.gamification_goal_empty))
            } else {
                state.goals.forEach { goal ->
                    GamificationCard {
                        Text(text = goal.title, color = colors.textPrimary)
                        val progressLabel = stringResource(
                            R.string.gamification_goal_progress,
                            formatValue(goal.progressValue),
                            formatValue(goal.targetValue.toDouble()),
                            metricLabel(goal.metric),
                            goal.contributorCount,
                        )
                        Text(
                            text = progressLabel,
                            style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
                            color = colors.textPrimary,
                            modifier = Modifier.semantics { contentDescription = progressLabel },
                        )
                        LinearProgressIndicator(
                            progress = { goal.progressFraction },
                            color = colors.textGold,
                            trackColor = colors.elevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        )
                    }
                }
            }
        }

        GamificationSection(title = stringResource(R.string.gamification_battles)) {
            if (state.battles.isEmpty()) {
                GamificationEmpty(stringResource(R.string.gamification_battle_empty))
            } else {
                state.battles.forEach { battle ->
                    GamificationCard {
                        Text(
                            text = stringResource(
                                R.string.gamification_battle_score,
                                battle.challengerName,
                                formatValue(battle.challengerProgress),
                                battle.opponentName,
                                formatValue(battle.opponentProgress),
                            ),
                            style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = battleStatusLabel(battle.status),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textEmber,
                        )
                        battle.winnerId?.let { winnerId ->
                            val winnerName = when (winnerId) {
                                battle.challengerId -> battle.challengerName
                                battle.opponentId -> battle.opponentName
                                else -> winnerId
                            }
                            Text(
                                text = stringResource(R.string.gamification_battle_winner, winnerName),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textGold,
                            )
                        }
                    }
                }
            }
        }

        GamificationSection(title = stringResource(R.string.gamification_rankings)) {
            if (state.rankings.isEmpty()) {
                GamificationEmpty(stringResource(R.string.gamification_rankings_empty))
            } else {
                state.rankings.forEach { ranking ->
                    Text(
                        text = stringResource(
                            R.string.gamification_rank_row,
                            ranking.rank,
                            ranking.displayName.ifBlank { ranking.userId },
                            formatValue(ranking.volumeKg),
                            ranking.sessions,
                        ),
                        style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
                        color = colors.textPrimary,
                    )
                }
            }
        }

        GamificationSection(title = stringResource(R.string.gamification_milestones)) {
            if (state.milestones.isEmpty()) {
                GamificationEmpty(stringResource(R.string.gamification_milestone_empty))
            } else {
                state.milestones.forEach { milestone ->
                    GamificationCard {
                        Text(
                            text = milestoneText(milestone),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun GamificationCreationCard(
    state: GamificationUiState,
    onCreateChallenge: (String, String, Long, Int) -> Unit,
    onCreateGoal: (String, String, Long, Int) -> Unit,
    onCreateBattle: (String, String, Long, Int) -> Unit,
) {
    val colors = LocalPhoenixColors.current
    var kind by remember { mutableStateOf(GamificationCreationKind.CHALLENGE) }
    var title by remember { mutableStateOf("") }
    var metricIndex by remember { mutableStateOf(0) }
    var target by remember { mutableStateOf("100") }
    var days by remember { mutableStateOf("7") }
    var opponent by remember { mutableStateOf("") }
    val metrics = GamificationMetric.entries
    val isCreating = when (kind) {
        GamificationCreationKind.CHALLENGE -> state.isCreatingChallenge
        GamificationCreationKind.GOAL -> state.isCreatingGoal
        GamificationCreationKind.BATTLE -> state.isCreatingBattle
    }

    GamificationCard {
        Text(
            text = stringResource(R.string.gamification_create_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CreationKindButton(
                label = stringResource(R.string.gamification_create_challenge),
                selected = kind == GamificationCreationKind.CHALLENGE,
                onClick = { kind = GamificationCreationKind.CHALLENGE },
                modifier = Modifier.weight(1f),
            )
            CreationKindButton(
                label = stringResource(R.string.gamification_create_goal),
                selected = kind == GamificationCreationKind.GOAL,
                onClick = { kind = GamificationCreationKind.GOAL },
                modifier = Modifier.weight(1f),
            )
            CreationKindButton(
                label = stringResource(R.string.gamification_create_battle),
                selected = kind == GamificationCreationKind.BATTLE,
                onClick = { kind = GamificationCreationKind.BATTLE },
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.gamification_field_title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            onClick = { metricIndex = (metricIndex + 1) % metrics.size },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.gamification_metric_label,
                    metricLabel(metrics[metricIndex]),
                ),
                color = colors.textEmber,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = target,
                onValueChange = { target = it.filter(Char::isDigit).take(10) },
                label = { Text(stringResource(R.string.gamification_field_target)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = days,
                onValueChange = { days = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.gamification_field_days)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        if (kind == GamificationCreationKind.BATTLE) {
            OutlinedTextField(
                value = opponent,
                onValueChange = { opponent = it },
                label = { Text(stringResource(R.string.gamification_field_opponent)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = {
                if (isCreating) return@Button
                val targetValue = target.toLongOrNull() ?: return@Button
                val dayCount = days.toIntOrNull() ?: return@Button
                if (targetValue <= 0L || dayCount <= 0) return@Button
                val metricKey = metrics[metricIndex].key
                when (kind) {
                    GamificationCreationKind.CHALLENGE ->
                        onCreateChallenge(title, metricKey, targetValue, dayCount)
                    GamificationCreationKind.GOAL ->
                        onCreateGoal(title, metricKey, targetValue, dayCount)
                    GamificationCreationKind.BATTLE ->
                        if (opponent.isNotBlank()) {
                            onCreateBattle(opponent.trim(), metricKey, targetValue, dayCount)
                        }
                }
            },
            enabled = !isCreating,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.solarGold,
                contentColor = colors.onGold,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(text = stringResource(R.string.gamification_submit))
        }
    }
}

@Composable
private fun CreationKindButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .background(
                color = if (selected) colors.elevated else colors.surface,
                shape = RoundedCornerShape(10.dp),
            ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.textGold else colors.textSecondary,
        )
    }
}

@Composable
private fun GamificationSection(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = colors.textSecondary,
    )
    content()
}

@Composable
private fun GamificationCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPhoenixColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun GamificationEmpty(message: String) {
    val colors = LocalPhoenixColors.current
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
    )
}

@Composable
private fun metricLabel(metric: GamificationMetric): String = when (metric) {
    GamificationMetric.TOTAL_VOLUME -> stringResource(R.string.gamification_metric_total_volume)
    GamificationMetric.SESSIONS -> stringResource(R.string.gamification_metric_sessions)
    GamificationMetric.STREAK -> stringResource(R.string.gamification_metric_streak)
    GamificationMetric.REPS -> stringResource(R.string.gamification_metric_reps)
}

@Composable
private fun battleStatusLabel(status: String): String = when (status) {
    "scheduled" -> stringResource(R.string.gamification_battle_scheduled)
    "active" -> stringResource(R.string.gamification_battle_active)
    else -> stringResource(R.string.gamification_battle_completed)
}

@Composable
private fun milestoneText(event: MilestoneEvent): String = when (event) {
    is MilestoneEvent.PersonalRecord -> stringResource(
        R.string.gamification_milestone_pr,
        event.exerciseId,
        formatValue(event.weightKg),
        event.reps,
    )
    is MilestoneEvent.Badge -> stringResource(R.string.gamification_milestone_badge, event.code)
    is MilestoneEvent.FirstWorkout -> stringResource(R.string.gamification_milestone_first)
    is MilestoneEvent.ConsistencyStreak -> stringResource(
        R.string.gamification_milestone_streak,
        event.days,
    )
    is MilestoneEvent.ChallengeCompleted -> stringResource(
        R.string.gamification_milestone_challenge,
        event.title,
    )
    is MilestoneEvent.GoalCompleted -> stringResource(
        R.string.gamification_milestone_goal,
        event.title,
    )
    is MilestoneEvent.BattleWon -> stringResource(
        R.string.gamification_milestone_battle,
        event.opponentName,
    )
    is MilestoneEvent.WeeklyPodium -> stringResource(
        R.string.gamification_milestone_podium,
        event.rank,
        event.weekKey,
    )
}

private fun formatValue(value: Double): String {
    val rounded = round(value * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
