package com.luizk.navigator.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.data.ThemeMode
import com.luizk.navigator.update.AvailableUpdate
import com.luizk.navigator.update.UpdateState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = container.settings.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SISTEMA)

    val updateState: StateFlow<UpdateState> = container.updates.state

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { container.settings.setThemeMode(mode) }
    }

    fun checkUpdates() = container.updates.check()

    fun canInstall(): Boolean = container.permissions.current().installPackages

    fun install(update: AvailableUpdate) = container.updates.downloadAndInstall(update)
}
