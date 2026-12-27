package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.SettingsAt
import io.github.thyselfapp.flow.SettingsFlow
import io.github.thyselfapp.flow.SettingsPage
import io.github.thyselfapp.flow.SettingsState
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.about_archived
import io.github.thyselfapp.shared.resources.about_article
import io.github.thyselfapp.shared.resources.about_keyboard
import io.github.thyselfapp.shared.resources.about_licence
import io.github.thyselfapp.shared.resources.about_not_endorsed
import io.github.thyselfapp.shared.resources.about_private
import io.github.thyselfapp.shared.resources.about_source
import io.github.thyselfapp.shared.resources.about_title
import io.github.thyselfapp.shared.resources.about_version
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.credit
import io.github.thyselfapp.shared.resources.how_it_works_1
import io.github.thyselfapp.shared.resources.how_it_works_2
import io.github.thyselfapp.shared.resources.how_it_works_3
import io.github.thyselfapp.shared.resources.licences_title
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the app is, where its questions are from, and what it does with what's written. */
@Composable
internal fun AboutPage(state: SettingsState, at: SettingsAt, flow: SettingsFlow, version: String) {
    val browser = LocalUriHandler.current
    val open = { link: Link ->
        // Not after a tap that has left the page.
        if (flow.state.value.at == at) {
            // Thrown when no app opens it. The address is shown instead.
            val opened = runCatching { browser.openUri(link.address) }.isSuccess
            flow.linkTapped(at, link.address.takeIf { !opened })
        }
    }
    ScreenColumn {
        ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
        PageTitle(stringResource(Res.string.about_title))
        SettingsMessageLine(state)
        Line(stringResource(Res.string.about_version, version))
        for (text in listOf(Res.string.how_it_works_1, Res.string.how_it_works_2, Res.string.how_it_works_3)) Line(text)
        Line(Res.string.about_private)
        Line(Res.string.about_keyboard)
        Line(Res.string.credit)
        LinkButton(Res.string.about_article) { open(Link.ARTICLE) }
        LinkButton(Res.string.about_archived) { open(Link.ARCHIVED) }
        Line(Res.string.about_not_endorsed)
        Line(Res.string.about_licence)
        LinkButton(Res.string.about_source) { open(Link.SOURCE) }
        LinkButton(Res.string.licences_title) { flow.open(at, SettingsPage.LICENCES) }
    }
}

@Composable
private fun Line(text: StringResource) = Line(stringResource(text))

@Composable
private fun Line(text: String) {
    BasicText(
        text,
        style = Thyself.type.body.copy(color = Thyself.colors.ink),
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
private fun LinkButton(text: StringResource, onClick: () -> Unit) =
    ActionButton(stringResource(text), onClick, style = ActionStyle.Quiet)
