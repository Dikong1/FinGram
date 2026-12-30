# FinGram

Personal income and expense tracker for Android 8.0 and later. All data stays on the phone.

- `core`: plain Kotlin with the data model, periods, filters, sorting and money formatting. It has no Android code, so a Wear OS app can use it too.
- `app`: the phone app (Jetpack Compose, Room).
- `app/.../ui/AnalyticsScreen.kt` and `BarChart.kt`: the Аналитика section. Its calculations are in `core`, in `Analytics.kt`.
- `app/.../auto`: automatic entries. A notification listener passes the chosen apps' notifications to `PaymentParser` in `core`, and the results wait in `inbox.db` until the user approves them. That file is left out of Android's backup. To support new wording, add the real message to `PaymentParserTest` first. Android's regex engine is ICU, not Java's, so avoid Java-only syntax.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew :core:test :app:testDebugUnitTest
    ./gradlew :app:assembleRelease

To sign a release, put `keystore.properties` and `fingram.jks` in this folder. Updates only install over the existing app when they are signed with the same key. Raise the database version and add a migration whenever a table changes. Raise `versionCode` in `app/build.gradle.kts` for each update.
