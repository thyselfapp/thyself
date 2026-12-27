package io.github.thyselfapp.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.thyselfapp.flow.SettingsAt
import io.github.thyselfapp.flow.SettingsFlow
import io.github.thyselfapp.shared.resources.Res
import io.github.thyselfapp.shared.resources.back
import io.github.thyselfapp.shared.resources.licence_apache
import io.github.thyselfapp.shared.resources.licence_gpl
import io.github.thyselfapp.shared.resources.licence_mit_nbvcxz
import io.github.thyselfapp.shared.resources.licence_mit_zxcvbn
import io.github.thyselfapp.shared.resources.licences_about
import io.github.thyselfapp.shared.resources.licences_title
import io.github.thyselfapp.ui.ActionButton
import io.github.thyselfapp.ui.ActionStyle
import io.github.thyselfapp.ui.ScreenColumn
import io.github.thyselfapp.ui.Thyself
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

private const val APACHE = "Apache License 2.0"
private const val MIT = "MIT License"
private const val JETBRAINS = "JetBrains and contributors"

/** Something the app is built with. These are names, so they aren't in `strings.xml`. */
internal class Credit(val what: String, val whose: String, val licence: String)

internal val credits = listOf(
    Credit("AndroidX and Jetpack Compose", "The Android Open Source Project", APACHE),
    Credit("Compose Multiplatform", JETBRAINS, APACHE),
    Credit(
        "Kotlin, kotlinx.coroutines, kotlinx.datetime, kotlinx.serialization and JetBrains annotations",
        JETBRAINS,
        APACHE,
    ),
    Credit("SQLDelight", "Square, Inc.", APACHE),
    Credit("Guava's ListenableFuture", "The Guava Authors", APACHE),
    Credit("JSpecify", "The JSpecify Authors", APACHE),
    Credit("nbvcxz", "Copyright (c) 2017, Adam Brusselback", MIT),
    Credit(
        "zxcvbn, the likely origin of most of nbvcxz's word lists",
        "Copyright (c) 2012-2016 Dan Wheeler and Dropbox, Inc.",
        MIT,
    ),
    Credit(
        "EFF's long word list, in nbvcxz",
        "Electronic Frontier Foundation, https://www.eff.org/copyright",
        "CC BY 4.0, https://creativecommons.org/licenses/by/4.0/",
    ),
)

private val licences = listOf(
    "GNU General Public License 3.0" to Res.array.licence_gpl,
    APACHE to Res.array.licence_apache,
    "$MIT, nbvcxz" to Res.array.licence_mit_nbvcxz,
    "$MIT, zxcvbn" to Res.array.licence_mit_zxcvbn,
)

/** What the app is built with, and then the licences in full, the app's own first. */
@Composable
internal fun LicencesPage(at: SettingsAt, flow: SettingsFlow) {
    val body = Thyself.type.body.copy(color = Thyself.colors.ink)
    val small = Thyself.type.small.copy(color = Thyself.colors.quiet)
    ScreenColumn {
        ActionButton(stringResource(Res.string.back), { flow.back(at) }, style = ActionStyle.Quiet)
        PageTitle(stringResource(Res.string.licences_title))
        BasicText(stringResource(Res.string.licences_about), style = body, modifier = Modifier.padding(top = 16.dp))
        for (credit in credits) {
            // One thing for a screen reader.
            Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
                BasicText(credit.what, style = body)
                BasicText("${credit.whose}  ·  ${credit.licence}", style = small)
            }
        }
        for ((name, text) in licences) {
            BasicText(
                name,
                style = Thyself.type.label.copy(color = Thyself.colors.ink),
                modifier = Modifier.padding(top = 32.dp).semantics { heading() },
            )
            for (paragraph in stringArrayResource(text)) {
                BasicText(paragraph, style = small, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
