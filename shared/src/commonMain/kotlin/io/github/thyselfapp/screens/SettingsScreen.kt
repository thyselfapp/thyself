package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.SettingsAt
import io.github.thyselfapp.flow.SettingsFlow
import io.github.thyselfapp.flow.SettingsMessage
import io.github.thyselfapp.flow.SettingsPage
import io.github.thyselfapp.flow.SettingsState
import io.github.thyselfapp.lock.AppLock
import io.github.thyselfapp.lock.Asker
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.hide_about
import io.github.thyselfapp.shared.resources.hide_title
import io.github.thyselfapp.shared.resources.hide_with_lock
import io.github.thyselfapp.shared.resources.lock_about
import io.github.thyselfapp.shared.resources.lock_failed
import io.github.thyselfapp.shared.resources.lock_no_pin
import io.github.thyselfapp.shared.resources.lock_title
import io.github.thyselfapp.shared.resources.setting_failed
import io.github.thyselfapp.shared.resources.setting_off
import io.github.thyselfapp.shared.resources.setting_on
import io.github.thyselfapp.shared.resources.settings_title
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.MessageLine
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.SwitchRow
import org.jetbrains.compose.resources.stringResource

/** The settings page that [state] is on. */
@Composable
internal fun SettingsScreen(state: SettingsState, flow: SettingsFlow, lock: AppLock, asker: Asker) {
    val at = state.at ?: return
    key(at) {
        when (at.page) {
            SettingsPage.SETTINGS -> Switches(state, at, flow) { lock.change(at, it, asker) }
        }
    }
}

@Composable
private fun Switches(state: SettingsState, at: SettingsAt, flow: SettingsFlow, onLock: (Boolean) -> Unit) {
    ScreenColumn {
        ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
        PageTitle(stringResource(Res.string.settings_title))
        SettingsMessageLine(state)
        SettingSwitch(
            title = stringResource(Res.string.lock_title),
            about = stringResource(Res.string.lock_about),
            on = state.settings.lock,
            onChange = onLock,
            enabled = state.canLock,
        )
        SettingSwitch(
            title = stringResource(Res.string.hide_title),
            about = stringResource(if (state.canHide) Res.string.hide_about else Res.string.hide_with_lock),
            on = state.settings.hidden,
            onChange = { flow.hide(at, it) },
            enabled = state.canHide,
        )
    }
}

@Composable
private fun SettingSwitch(title: String, about: String, on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean) {
    SwitchRow(
        title = title,
        about = about,
        state = stringResource(if (on) Res.string.setting_on else Res.string.setting_off),
        on = on,
        onChange = onChange,
        modifier = Modifier.padding(top = 16.dp),
        enabled = enabled,
    )
}

/** The page's message, which brings itself into view. */
@Composable
private fun SettingsMessageLine(state: SettingsState) {
    val view = remember { BringIntoViewRequester() }
    val text = when (state.message) {
        null -> null
        SettingsMessage.FAILED -> Res.string.setting_failed
        SettingsMessage.LOCK_FAILED -> Res.string.lock_failed
        SettingsMessage.NO_PIN -> Res.string.lock_no_pin
    }
    if (text != null) MessageLine(stringResource(text), Modifier.bringIntoViewRequester(view).padding(top = 16.dp))
    LaunchedEffect(state.message) { if (state.message != null) view.bringIntoView() }
}
