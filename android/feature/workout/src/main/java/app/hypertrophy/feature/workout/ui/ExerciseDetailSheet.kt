package app.hypertrophy.feature.workout.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hypertrophy.core.data.local.ExerciseEntity
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.feature.workout.R
import java.io.File
import org.json.JSONArray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailSheet(
    exercise: ExerciseEntity,
    modelFile: File?,
    onDismiss: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val instructions = rememberStringList(exercise.instructionsJson)
    val secondaryMuscles = rememberStringList(exercise.secondaryMusclesJson)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.planner_detail_metadata,
                    exercise.primaryMuscle.replace('_', ' '),
                    exercise.equipment,
                    exercise.kinematicProfileType.replace('_', ' '),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = colors.emberOrange,
            )
            Text(
                text = stringResource(R.string.planner_difficulty, exercise.difficulty.replace('_', ' ')),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            if (secondaryMuscles.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.planner_secondary_muscles,
                        secondaryMuscles.joinToString { it.replace('_', ' ') },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            ExerciseFormViewer(exercise = exercise, modelFile = modelFile)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.planner_instructions),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (instructions.isEmpty()) {
                Text(
                    text = stringResource(R.string.planner_no_instructions),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            } else {
                instructions.forEachIndexed { index, instruction ->
                    Text(
                        text = stringResource(R.string.planner_instruction_item, index + 1, instruction),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberStringList(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return androidx.compose.runtime.remember(raw) {
        runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
    }
}
