package io.github.thyselfapp.screens

/** The only addresses the app gives to the browser. Nothing is ever added to them. */
internal enum class Link(val address: String) {
    ARTICLE("https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/"),
    ARCHIVED(
        "https://web.archive.org/web/20190818152857/" +
            "https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/",
    ),
    SOURCE("https://github.com/thyselfapp/thyself"),
}
