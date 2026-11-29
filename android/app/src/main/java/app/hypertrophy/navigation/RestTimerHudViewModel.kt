package app.hypertrophy.navigation

import androidx.lifecycle.ViewModel
import app.hypertrophy.core.data.session.RestTimerController
import app.hypertrophy.core.data.session.RestTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class RestTimerHudViewModel @Inject constructor(
    private val controller: RestTimerController,
) : ViewModel() {
    val state: StateFlow<RestTimerState> = controller.state

    fun addTime() = controller.addTime(15)

    fun skip() = controller.skip()
}
