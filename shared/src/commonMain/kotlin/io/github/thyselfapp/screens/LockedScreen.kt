package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.app_name
import io.github.thyselfapp.shared.resources.lock_locked
import io.github.thyselfapp.shared.resources.lock_unlock
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringResource

/** All there is while the app is locked. It's given nothing the user wrote, so it can't show any of it. */
@Composable
internal fun LockedScreen(onUnlock: () -> Unit) {
    ScreenColumn {
        Spacer(Modifier.height(16.dp))
        PageTitle(stringResource(Res.string.app_name))
        BasicText(
            stringResource(Res.string.lock_locked),
            style = Thyself.type.body.copy(color = Thyself.colors.ink),
            modifier = Modifier.padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        ActionButton(stringResource(Res.string.lock_unlock), onUnlock)
    }
}
