package app.hypertrophy.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.hypertrophy.feature.profile.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ProgressRoute(
    onBack: () -> Unit,
    viewModel: ProgressViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProgressScreen(
        state = state,
        onBack = onBack,
        onPeriodChange = viewModel::selectPeriod,
    )
}

@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onBack: () -> Unit,
    onPeriodChange: (ProgressPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPhoenixColors.current
    var showHistory by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.progress_back), color = colors.solarGold)
            }
            Text(
                text = stringResource(R.string.progress_title),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { showHistory = false },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.progress_analytics_tab), color = colors.textPrimary)
            }
            OutlinedButton(
                onClick = { showHistory = true },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.progress_history_tab), color = colors.textPrimary)
            }
        }

        if (!showHistory) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onPeriodChange(ProgressPeriod.WEEK) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.progress_weekly_tab), color = colors.textPrimary)
                }
                OutlinedButton(
                    onClick = { onPeriodChange(ProgressPeriod.MONTH) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.progress_monthly_tab), color = colors.textPrimary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showHistory) {
                item { ProgressSectionTitle(stringResource(R.string.progress_section_history)) }
                if (state.history.isEmpty()) {
                    item { Text(stringResource(R.string.progress_empty), color = colors.textSecondary) }
                } else {
                    state.history.forEach { entry -> item { HistoryEntryCard(entry) } }
                }
            } else {
                state.report?.let { report ->
                    item { ReportCard(report) }
                }
                item { BucketsCard(state) }
                item { MuscleActivityCard(state) }
                item { StatisticsCard(state.statistics) }
                item { AchievementsCard(state.badges) }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun ProgressSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = LocalPhoenixColors.current.solarGold,
    )
}

@Composable
private fun ReportCard(report: ProgressReport) {
    val colors = LocalPhoenixColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProgressSectionTitle(stringResource(R.string.progress_section_report))
            Text(
                text = stringResource(R.string.progress_report_label, report.label),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
            )
            Metric(stringResource(R.string.progress_sessions_value, report.sessions))
            Metric(stringResource(R.string.progress_volume_value, report.volumeKg))
            Metric(stringResource(R.string.progress_sets_reps, report.sets, report.reps))
            report.insights.forEach { insight ->
                Text(
                    text = insightText(insight),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            report.topExercise?.let { exercise ->
                Text(
                    text = stringResource(
                        R.string.progress_insight_top_exercise,
                        exercise.name,
                        exercise.bestEstimated1RmKg,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.emberOrange,
                )
            }
        }
    }
}

@Composable
private fun insightText(insight: ProgressInsight): String = when (insight) {
    is ProgressInsight.VolumeChange ->
        stringResource(R.string.progress_insight_volume, insight.percent)
    is ProgressInsight.SessionChange -> when {
        insight.count > 0 -> stringResource(R.string.progress_insight_sessions_up, insight.count)
        insight.count < 0 -> stringResource(R.string.progress_insight_sessions_down, -insight.count)
        else -> stringResource(R.string.progress_insight_sessions_same)
    }
    is ProgressInsight.TopMuscle ->
        stringResource(R.string.progress_insight_top_muscle, insight.muscle.label)
    is ProgressInsight.Consistency ->
        stringResource(R.string.progress_insight_consistency, insight.percent)
    ProgressInsight.NoData -> stringResource(R.string.progress_insight_no_data)
}

@Composable
private fun BucketsCard(state: ProgressUiState) {
    val colors = LocalPhoenixColors.current
    val title = if (state.period == ProgressPeriod.WEEK) {
        stringResource(R.string.progress_section_buckets)
    } else {
        stringResource(R.string.progress_section_buckets_monthly)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressSectionTitle(title)
            state.buckets.forEachIndexed { index, bucket ->
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (index == 0) colors.crimsonPrimary else colors.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.progress_sessions_value, bucket.sessions),
                            style = PhoenixMonoTextStyle.copy(fontSize = 13.sp),
                            color = colors.textPrimary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.progress_volume_value, bucket.volumeKg),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MuscleActivityCard(state: ProgressUiState) {
    val colors = LocalPhoenixColors.current
    val maxScore = state.muscleActivity.maxOfOrNull { it.activityScore } ?: 0.0
    val mapDescription = stringResource(R.string.progress_activity_map_description)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressSectionTitle(stringResource(R.string.progress_section_activity))
            MuscleAnatomyMap(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .semantics { contentDescription = mapDescription },
                colorForMuscle = { muscle ->
                    val score = state.muscleActivity
                        .firstOrNull { it.muscle == muscle }
                        ?.activityScore
                        ?: 0.0
                    if (score <= 0.0 || maxScore <= 0.0) {
                        null
                    } else {
                        val strength = (score / maxScore).coerceIn(0.0, 1.0)
                        colors.solarGold.copy(alpha = (0.35f + 0.6f * strength.toFloat()))
                    }
                },
            )
            state.muscleActivity.take(5).forEach { activity ->
                Text(
                    text = stringResource(
                        R.string.progress_activity_row,
                        activity.muscle.label,
                        activity.primarySets,
                        activity.secondarySets,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                )
            }
            Text(
                text = stringResource(R.string.progress_activity_legend),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun StatisticsCard(statistics: WorkoutStatistics) {
    val colors = LocalPhoenixColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProgressSectionTitle(stringResource(R.string.progress_section_stats))
            Metric(stringResource(R.string.progress_stat_sessions, statistics.sessions))
            Metric(stringResource(R.string.progress_stat_volume, statistics.totalVolumeKg))
            Metric(stringResource(R.string.progress_stat_sets, statistics.totalSets))
            Metric(stringResource(R.string.progress_stat_reps, statistics.totalReps))
            Metric(stringResource(R.string.progress_stat_duration, (statistics.totalDurationSeconds / 60L).toInt()))
            Metric(stringResource(R.string.progress_stat_avg_session, statistics.avgSessionMinutes))
            Metric(stringResource(R.string.progress_stat_avg_form, statistics.avgFormScore))
            Metric(stringResource(R.string.progress_stat_best_1rm, statistics.bestEstimated1RmKg))
        }
    }
}

@Composable
private fun AchievementsCard(badges: List<BadgeState>) {
    val colors = LocalPhoenixColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProgressSectionTitle(stringResource(R.string.progress_section_achievements))
            Metric(
                stringResource(
                    R.string.progress_badge_count,
                    badges.count { it.unlocked },
                    badges.size,
                ),
            )
            badges.filter { it.unlocked }.take(4).forEach { badge ->
                Text(
                    text = stringResource(R.string.progress_badge_item, badge.definition.title),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.solarGold,
                )
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(entry: HistoryEntry) {
    val colors = LocalPhoenixColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = formatDate(entry.createdAtMillis),
                style = MaterialTheme.typography.labelMedium,
                color = colors.emberOrange,
            )
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Metric(stringResource(R.string.progress_duration_value, (entry.durationSeconds / 60L).toInt()))
            Metric(stringResource(R.string.progress_volume_value, entry.totalVolumeKg))
            entry.avgFormScore?.let { score ->
                Metric(stringResource(R.string.progress_form_score, score))
            }
            entry.exercises.take(4).forEach { exercise ->
                Text(
                    text = stringResource(
                        R.string.progress_exercise_summary,
                        exercise.name,
                        exercise.sets,
                        exercise.reps,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun Metric(text: String) {
    Text(
        text = text,
        style = PhoenixMonoTextStyle.copy(fontSize = 13.sp, lineHeight = 18.sp),
        color = LocalPhoenixColors.current.textSecondary,
    )
}

private fun formatDate(epochMillis: Long): String {
    val date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()).format(date)
}
