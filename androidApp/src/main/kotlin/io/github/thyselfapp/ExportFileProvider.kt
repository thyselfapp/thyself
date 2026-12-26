package io.github.thyselfapp

import androidx.core.content.FileProvider

/** Lets the app chosen in the share sheet read the one file it was given. A class of its own, as Android advises. */
class ExportFileProvider : FileProvider()
