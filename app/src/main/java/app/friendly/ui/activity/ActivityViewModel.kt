package app.friendly.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.friendly.data.ConnectionSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ActivityViewModel @Inject constructor(sessions: ConnectionSessionRepository) : ViewModel() {
    val sessions = sessions.recent.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}
