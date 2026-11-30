# Repository Guidelines

## Project Structure

LibreTorrent is a single-module Android app. Shared Java code lives in `app/src/main/java/org/proninyaroslav/libretorrent/`, with torrent and storage logic in `core/`, screens in `ui/`, and Android services in `service/`. App resources live in `app/src/main/res/`, including localized strings in `values-*/strings.xml`. Google Play overrides live in `app/src/play/`. Room schema snapshots are in `app/schemas/`. Store metadata lives in `fastlane/metadata/android/`, and source artwork lives in `art/`.

## Build, Test, and Run

Use the Gradle wrapper from the repository root. Install Android SDK Platform 36 and point Android Studio or `ANDROID_HOME` at the SDK. Gradle uses a JetBrains JDK 21 daemon, while app sources target Java 17.

- `./gradlew :app:assembleBaseDebug` builds the base debug APKs.
- `./gradlew :app:installBaseDebug` installs the debug app on a connected device or emulator. Launch it from the app drawer.
- `./gradlew :app:lintBaseDebug` runs Android Lint.
- `./gradlew :app:testBaseDebugUnitTest` runs local JVM tests.
- `./gradlew :app:connectedBaseDebugAndroidTest` runs instrumented tests on a connected device or emulator.

Use `PlayDebug` in place of `BaseDebug` to check Play-specific behavior.

## Coding Style

Match nearby Java and XML formatting. Use four spaces for Java indentation, `UpperCamelCase` for classes, `lowerCamelCase` for methods and variables, and `lower_snake_case` for resource names. Preserve license headers and add your `Name <email>` to the license declaration in each source file you change, as described in [CONTRIBUTING.md](CONTRIBUTING.md).

## Testing

Put JUnit 4 tests in `app/src/test/java/` and AndroidX instrumentation tests in `app/src/androidTest/java/`. Mirror the relevant package and name test classes `*Test`. Add tests for code changes and keep existing tests passing. Debug builds enable coverage for both suites. Update the Room schema snapshots and migration tests when changing the database schema.

Get the user's explicit consent before starting a transfer from a `.torrent` file or magnet link, including through tests, because the connection is metered and torrent traffic can disrupt other network traffic.

## Commits and Merge Requests

Use short, action-led commit subjects such as `Fix shutdown getting stuck`. Open GitLab merge requests from a feature branch on your fork. Explain what changed and why, link the relevant issue, summarize the checks you ran, and include before-and-after screenshots for visible changes where helpful. Follow the [merge request checklist](.gitlab/merge_request_templates/Default.md).
