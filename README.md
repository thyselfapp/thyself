# Thyself

A daily notebook for philosophical meditation.

Three questions, each day: what am I presently anxious about, upset about, excited about? For each one you write down fragments first, single words and names, without explaining them. Then you pick one or two and work through a few prompts until they make sense. Thyself keeps every session on your phone and exports them as Markdown when you choose to share them.

The practice and its questions come from The School of Life's ["Philosophical Meditation"](https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/) ([archived copy](https://web.archive.org/web/20190818152857/https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/)). The app quotes the questions and the short prompts, with one small change, and credits them. Everything else it says about the practice is written for this project. Thyself isn't made or endorsed by The School of Life.

Private by design: the app has no internet permission, no account, no analytics and no cloud backup. Apart from your keyboard and apps you've allowed to read your screen, other apps get your words only when you share them, copy them, save a backup or use the menu on selected text. The [privacy policy](PRIVACY.md) has the details.

Free and open source. Android first, built with Kotlin Multiplatform.

The first release is 1.0.0. Signed APKs go on [GitHub Releases](https://github.com/thyselfapp/thyself/releases). See [docs/PLAN.md](docs/PLAN.md) for what comes later.

## Building

With JDK 21 and the Android SDK:

```
./gradlew check assembleDebug
```

The APK is in `androidApp/build/outputs/apk/debug/`. [CONTRIBUTING.md](CONTRIBUTING.md) has the
details and the rules for changes.

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).
