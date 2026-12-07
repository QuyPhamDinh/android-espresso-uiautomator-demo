# WdioNativeDemoApp (`com.wdiodemoapp`)

Native Kotlin Android demo application built with Android Views + ViewBinding, plus a hybrid **Espresso + UIAutomator** instrumentation test framework that exercises it. The app mirrors the controls, accessibility IDs (`contentDescription`), `resource-id` conventions, dialogs, deep links, WebView, biometrics, and gesture interactions required by the Appium/WebdriverIO Android test suite.

- **App:** single-activity, 6-tab demo app (`com.wdiodemoapp`)
- **Tests:** 25 instrumentation tests across 11 classes (23 in `:app`, 2 in `:lifecycle-androidTest`)
- **Contract:** one shared locator/string source of truth used by the app and every test module

---

## Table of Contents

1. [Quick Start](#quick-start)
2. [App Overview](#app-overview)
3. [Project Structure](#project-structure)
4. [Test Framework Architecture](#test-framework-architecture)
5. [Test Inventory](#test-inventory)
6. [Running Tests](#running-tests)
7. [CI Pipeline](#ci-pipeline)
8. [Reports & Failure Artifacts](#reports--failure-artifacts)
9. [Determinism & Isolation](#determinism--isolation)
10. [Adding a New Test](#adding-a-new-test)
11. [Troubleshooting](#troubleshooting)
12. [Navigation & Deep Links](#navigation--deep-links)
13. [Window Insets, Top Offset & Branding](#window-insets-top-offset--branding)
14. [Screen & Control Reference](#screen--control-reference)
15. [Cross-checking with Appium](#cross-checking-with-appium)

---

## Quick Start

### Prerequisites

| Requirement | Version / Notes |
| :--- | :--- |
| JDK | 17 for the project (`sourceCompatibility`/`targetCompatibility`); CI builds with JDK 25 |
| Android SDK Platform | `android-37` (`compileSdk = 37`) |
| Build Tools | `36.0.0` |
| Gradle | `9.6.0` via the checked-in wrapper (`./gradlew`) |
| Android Gradle Plugin | `9.5.2` |
| Device | API 26+ emulator or physical device, reachable over `adb` |
| `local.properties` | Must exist with `sdk.dir=/path/to/Android/sdk` (git-ignored) |

### Build and run

```bash
# Build the app APK and both instrumentation test APKs
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :lifecycle-androidTest:assembleDebugAndroidTest

# Run the in-app Espresso/UIAutomator suite (23 tests)
./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true

# Run the external process-kill/force-stop suite (2 tests)
./gradlew :lifecycle-androidTest:connectedDebugAndroidTest -PuseTestOrchestrator=true
```

> **Important:** run `:app:connectedDebugAndroidTest` and `:lifecycle-androidTest:connectedDebugAndroidTest` as **separate** Gradle invocations. AGP uninstalls `:app` when the `:app` connected task tears down, which would break the lifecycle host's `am kill`/`am force-stop` targets.

The `Makefile` wraps these commands and adds suite filtering, device selection, and sharding — see [Running Tests](#running-tests).

---

## App Overview

| Property | Value |
| :--- | :--- |
| **Package / Application ID** | `com.wdiodemoapp` |
| **Launcher Activity** | `com.wdiodemoapp.MainActivity` (`launchMode="singleTop"`, portrait-locked) |
| **Version** | `1.0.0` (`versionCode = 1`) |
| **SDK Levels** | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`, `buildToolsVersion = "36.0.0"` |
| **Build System** | Gradle `9.6.0`, Android Gradle Plugin `9.5.2` (built-in Kotlin), Java `17` target |
| **UI Toolkit** | Android Views XML + ViewBinding (`AppCompat`, `MaterialComponents`, `ViewPager2`, `BiometricPrompt`, `WebView`) |
| **Deep Link Scheme** | `wdio://` |
| **Cleartext traffic** | Allowed (`android:usesCleartextTraffic="true"`) so the test WebView can reach the in-process local server |

---

## Project Structure

```text
android-espresso-uiautomator-demo/
├── Makefile                                        # Suite/device/shard entry points
├── build.gradle.kts                                # AGP 9.5.2 plugin declarations
├── settings.gradle.kts                             # Includes :app, :ui-identifiers, :ui-resources, :test-shared, :lifecycle-androidTest
├── gradle.properties / gradle/wrapper/             # Gradle 9.6.0 wrapper
├── gradlew / gradlew.bat
├── local.properties                                # sdk.dir (git-ignored)
│
├── ui-identifiers/                                 # Compile-time locator contract (no resources)
│   └── src/main/java/com/wdiodemoapp/uiidentifiers/
│       ├── AccessibilityIds.kt                     # Facade: Tabs, Screens, DeepLinks, Home, Login, Forms, Swipe, Drag
│       ├── NavigationIds.kt                        # TabIds, ScreenIds, DeepLinkRoutes
│       ├── HomeIds.kt / LoginIds.kt / FormsIds.kt   # Per-screen contentDescription constants
│       └── SwipeIds.kt / DragIds.kt                # Carousel cards, drag/drop pairs
│
├── ui-resources/                                   # Localized strings shared by app + tests
│   └── src/main/res/values/
│       ├── strings_common.xml / strings_navigation.xml
│       └── strings_home.xml / strings_login.xml / strings_forms.xml / strings_swipe.xml / strings_drag.xml
│
├── test-shared/                                    # Driver-agnostic test core (JUnit + UIAutomator)
│   ├── build.gradle.kts                            # api-exposes :ui-identifiers, :ui-resources, JUnit, runner, rules, uiautomator
│   └── src/main/java/com/wdiodemoapp/testshared/
│       ├── ScreenContracts.kt                      # Navigation/Home/Login/Forms/Swipe/Drag/WebView/Alert interfaces
│       ├── UiAutomatorRobots.kt                    # Out-of-process implementations of all eight contracts
│       ├── SystemActions.kt                        # Home/Recents, deep links, ps, am kill, am force-stop
│       ├── Waiters.kt                              # waitUntil / waitUntilNoThrow polling helpers
│       ├── TestAnnotations.kt                      # @SmokeTest, @RegressionTest, @AccessibilityTest, @LifecycleTest, @WebViewTest
│       ├── TestConfig.kt                           # Package/scheme overrides, timeouts, flake/quarantine flags
│       ├── TestData.kt                             # TestUser builder and shared fixture defaults
│       ├── FlakeRules.kt                           # @Flaky retries and @Quarantined skips
│       ├── TimingRunListener.kt                    # Per-test durations for the direct-APK CI path
│       ├── FailureArtifactsRule.kt                 # Screenshot + hierarchy XML + logcat on failure
│       └── FontScaleRule.kt                        # System font_scale override + restore
│
├── app/
│   ├── build.gradle.kts                            # App + androidTest deps, Orchestrator opt-in, util APK copy
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml                 # INTERNET, USE_BIOMETRIC, wdio:// intent filter
│       │   └── java/com/wdiodemoapp/
│       │       ├── MainActivity.kt                 # 6-tab host, insets, wdio:// deep links, EXTRA_WEBVIEW_URL
│       │       ├── IdlingHooks.kt                  # CountingIdlingResources: TabNavigation, WebViewPageLoad, CarouselScroll
│       │       └── ui/
│       │           ├── ViewInsetsHelper.kt         # One-time ~1/3 top offset
│       │           ├── home/HomeFragment.kt
│       │           ├── webview/WebViewFragment.kt  # Default https://webdriver.io/, URL overridable
│       │           ├── login/LoginFragment.kt      # Login/Sign Up, AlertDialog, BiometricPrompt
│       │           ├── forms/FormsFragment.kt      # Input, switch, ListView dropdown, active/inactive
│       │           ├── swipe/SwipeFragment.kt      # ViewPager2 6-card carousel + reveal badge
│       │           └── drag/DragFragment.kt        # 3x3 touch-drag puzzle + renew / Retry
│       └── androidTest/java/com/wdiodemoapp/
│           ├── framework/
│           │   ├── core/
│           │   │   ├── IdlingResourceRule.kt       # Register/unregister IdlingResources
│           │   │   ├── EspressoActions.kt          # Scroll-aware taps, text entry, keyboard dismissal
│           │   │   ├── GestureActions.kt           # Espresso coordinates + UIAutomator pixel drag
│           │   │   ├── CustomMatchers.kt           # Touch-target and accessible-name assertions
│           │   │   └── LocalWebServerRule.kt       # Deterministic in-process WebView fixture
│           │   ├── rules/AppHybridTestRule.kt      # ActivityScenario + SystemActions + FailureArtifactsRule
│           │   └── screens/                        # 8 Espresso Screen Robots + DocSearch helper
│           │       ├── NavigationRobot.kt / AlertRobot.kt / HomeRobot.kt
│           │       ├── LoginRobot.kt / FormsRobot.kt / SwipeRobot.kt
│           │       ├── DragRobot.kt / WebViewRobot.kt
│           │       └── DocSearchRobot.kt           # Site-specific WebView flow
│           └── tests/                              # 10 test classes / 23 tests
│               ├── navigation/ (TabBarNavigationTests, DeepLinkNavigationTests)
│               ├── auth/ (LoginAndSignupTests)
│               ├── forms/ (FormsInteractionTests)
│               ├── swipe/ (SwipeCarouselTests)
│               ├── drag/ (DragAndDropTests)
│               ├── webview/ (WebViewTests)
│               ├── accessibility/ (HomeAccessibilityTests, FormsFontScaleTests)
│               └── lifecycle/ (WarmResumeTests)
│
├── lifecycle-androidTest/                          # External host APK (com.wdiodemoapp.lifecycle.host)
│   ├── build.gradle.kts                            # Depends on :app:installDebug for connected tests
│   ├── src/main/AndroidManifest.xml                # <queries> for com.wdiodemoapp
│   └── src/androidTest/java/com/wdiodemoapp/tests/lifecycle/
│       └── ProcessLifecycleTests.kt                # 2 tests: am kill + am force-stop
│
├── scripts/
│   ├── run-device-tests.sh                         # Gradle wrapper: serial/module selection, artifacts, font_scale restore
│   ├── run-prebuilt-tests.sh                       # PREBUILT_APKS=true: adb install + am instrument (no Gradle)
│   ├── am_instrument_to_junit.py                   # Raw am instrument output -> JUnit XML
│   ├── list-test-classes.py                        # Current test classes from the test APK dex
│   ├── shard_plan.py                               # Historical JUnit durations -> duration-balanced shard plan
│   ├── update-shard-history.py                     # Persist this run's XML into the shard-timing cache
│   ├── junit_results.py                            # Shared JUnit XML parsing for both CI summaries
│   ├── write-github-summary.py                     # JUnit XML -> per-shard step summary
│   └── merge-test-reports.py                       # Per-shard artifacts -> one combined step summary
│
└── .github/workflows/android-tests.yml             # Build + emulator matrix + sharding + merged report
```

### Module graph

```text
:ui-identifiers ──┐
:ui-resources ────┼──> :app  (app + androidTest)
                  ├──> :test-shared ──> :app:androidTest
                  └──> :test-shared ──> :lifecycle-androidTest:androidTest
```

`:ui-identifiers` and `:ui-resources` are plain Android libraries with no dependencies. `:test-shared` `api`-exposes them plus JUnit/UIAutomator so every test module sees the same contract.

---

## Test Framework Architecture

The framework is layered so that a locator, string, or screen action is defined once and reused by both in-process Espresso tests and out-of-process UIAutomator tests.

### 1. Locator & string contract (`:ui-identifiers`, `:ui-resources`)

- **`AccessibilityIds`** is the single source of truth for every `contentDescription` and resource-id string used by the app and tests. It is a facade over `TabIds`, `ScreenIds`, `DeepLinkRoutes`, `HomeIds`, `LoginIds`, `FormsIds`, `SwipeIds`, and `DragIds`.
- **`ui-resources`** owns user-visible strings (headers, dialog titles, labels, hints). Tests assert against these resources instead of hard-coded literals, so localization changes do not silently break tests. Dropdown option values live in `FormsIds.DROPDOWN_OPTIONS` because they are also locator content.
- The app's fragments assign these constants to `contentDescription` at runtime, and every test module reads the same constants, so a renamed locator fails compilation in the app **and** all tests rather than failing at runtime.

### 2. Shared test core (`:test-shared`)

| File | Responsibility |
| :--- | :--- |
| `ScreenContracts.kt` | `NavigationScreen`, `HomeScreen`, `LoginScreen`, `FormsScreen`, `SwipeScreen`, `DragScreen`, `WebViewScreen`, and `AlertScreen` interfaces — the driver-agnostic API a test can use |
| `UiAutomatorRobots.kt` | One `UiAutomator<Screen>Robot` per contract, all driven by `UiDevice` + `By.desc(...)` / `By.text(...)` |
| `SystemActions.kt` | OS-level actions: `activateApp`, `openDeepLink`, `sendToBackground`, `openRecents`, `mainProcessId`, `forceStop`, `killBackgroundProcess`, `awaitWindowVisible/Gone` |
| `Waiters.kt` | `waitUntil(condition)` and `waitUntilNoThrow(block)` with configurable timeout/poll and assertion messages |
| `TestAnnotations.kt` | Suite tags consumed by `-Pandroid.testInstrumentationRunnerArguments.annotation=...` |
| `TestConfig.kt` | `targetPackage` / `deepLinkScheme` instrumentation overrides; 10s UI, 11s dialog, 12s process-kill timeouts; `includeQuarantined` / `flakeRetries` flags |
| `TestData.kt` | `TestUser` builder with shared defaults (`TestData.user { ... }`) instead of per-test credential literals |
| `FlakeRules.kt` | `@Flaky(retries = …)` retries and `@Quarantined` skips (skipped unless `includeQuarantined=true`) |
| `FailureArtifactsRule.kt` | On failure: screenshot, UIAutomator hierarchy dump, scoped logcat tail |
| `FontScaleRule.kt` | Applies `settings put system font_scale`, waits for resources to reflect it, restores the original value |

### 3. Hybrid test layer (`:app/src/androidTest`)

| Component | Responsibility |
| :--- | :--- |
| `AppHybridTestRule` | Launches an `ActivityScenario` (default `MainActivity`), exposes `device`, `system`, `scenario`, and `recreateCurrentActivity()`; accepts `idlingResources: List<IdlingResource>` (defaults to every `IdlingHooks` resource; pass `emptyList()` to disable) and chains `FlakeRule` + `FailureArtifactsRule` |
| `IdlingResourceRule` | Registers/unregisters `CountingIdlingResource`s; `AppHybridTestRule` uses it to auto-wire the app's idling resources |
| `IdlingHooks` (app) | `TabNavigation`, `WebViewPageLoad`, and `CarouselScroll` idling resources, exposed individually and as `allResources`, so tests never `Thread.sleep`; `MainActivity` toggles the navigation one around fragment commits |
| `EspressoActions` | `onDesc`, `tapDesc`, `scrollIfNeededAndTap`, `ensureVisible`, `replaceTextAndCloseKeyboard`, `assertDisplayed`; every action has a `Matcher<View>` overload and auto-scrolls within `ScrollView`, `NestedScrollView`, or `RecyclerView` |
| `GestureActions` | Instantiable with an injected `UiDevice`; `dragAndDrop(sourceDesc, targetDesc, steps)` reads view centers with Espresso and performs a pixel-accurate UIAutomator drag |
| `CustomMatchers` | `hasMinimumTouchTargetDp(47.5f)` and `clickableControlsHaveAccessibleNames()` accessibility assertions |
| `LocalWebServerRule` | In-process `ServerSocket` HTTP server on `127.0.0.1`; accepts a `routes: Map<String, HttpResponse>` and defaults to the DocSearch fixture (see [Determinism](#determinism--isolation)) |
| Screen Robots | Fluent, intention-revealing actions/assertions per screen; every Espresso robot is an instantiable `Espresso<Screen>Robot` class implementing the matching driver-agnostic contract, with a singleton `object` entry point |
| `DocSearchRobot` | Site-specific DocSearch actions built on the generic `EspressoWebViewRobot` primitives |

### 4. Robot pattern

Tests read as user intent, not selectors:

```kotlin
FormsRobot.open()
    .enterText("Hello")
    .assertMirrorContains("Hello")
    .setSwitch(true)
    .assertSwitchChecked(true)
```

All eight screens expose a driver-agnostic contract. Each Espresso robot follows the `EspressoFormsRobot` + `FormsRobot` pattern: an open `Espresso<Screen>Robot` class with injectable collaborators (`NavigationScreen`, `GestureActions`, or a WebView `Matcher<View>`), plus a singleton `object` entry point for concise tests. The same contracts have out-of-process `UiAutomator<Screen>Robot` implementations, so the lifecycle module can reuse them. For example:

```kotlin
val navigation = EspressoNavigationRobot()
val forms = EspressoFormsRobot(navigation)

forms.open()
    .enterText("Hello")
    .setSwitch(true)
```

The singleton form stays convenient for tests that do not need custom collaborators.

`WebViewRobot` exposes generic WebView/DOM primitives scoped to an injected matcher, while `DocSearchRobot` owns the site-specific search flow.

### 5. Test annotations

| Annotation | Kind | Purpose | Where used |
| :--- | :--- | :--- | :--- |
| `@SmokeTest` | Suite | Fast critical-path coverage | `TabBarNavigationTests`, `DeepLinkNavigationTests`, `LoginAndSignupTests`, 2 `FormsInteractionTests` methods |
| `@RegressionTest` | Suite | Broader functional coverage | `SwipeCarouselTests`, `DragAndDropTests`, `WebViewTests`, 3 `FormsInteractionTests` methods |
| `@AccessibilityTest` | Suite | A11y / touch-target / font-scale checks | `HomeAccessibilityTests`, `FormsFontScaleTests` |
| `@LifecycleTest` | Suite | Warm resume, `am kill`, `am force-stop` | `WarmResumeTests`, `ProcessLifecycleTests` |
| `@WebViewTest` | Suite | Espresso-Web / DOM interaction | `WebViewTests` |
| `@FormsTest` | Feature | Forms feature slice | `FormsInteractionTests`, `WarmResumeTests` |
| `@LoginTest` | Feature | Login/Sign Up feature slice | `LoginAndSignupTests` |
| `@NavigationTest` | Feature | Tab bar + deep-link navigation | `TabBarNavigationTests`, `DeepLinkNavigationTests` |
| `@SwipeTest` | Feature | Swipe carousel | `SwipeCarouselTests` |
| `@DragTest` | Feature | Drag-and-drop puzzle | `DragAndDropTests` |

Suite annotations select *how deep* a run is; feature annotations select *what area* is exercised. They are stackable, so one test can appear in multiple runs: `WarmResumeTests` is `@FormsTest @LifecycleTest`, and `WebViewTests` is `@WebViewTest @RegressionTest`. Method-level tags let a single class participate in multiple suites (as `FormsInteractionTests` does).

### 6. Flake handling

`FlakeRule` is the outermost rule in `AppHybridTestRule` and in `ProcessLifecycleTests`, so both modules support:

| Annotation / flag | Behaviour |
| :--- | :--- |
| `@Flaky(retries = 1, reason = "…")` | Re-runs the full rule chain (setup, test, teardown) after a failure; the last failure is still reported. `WebViewTests` uses one retry for cold-emulator page loads. Retries relaunch the activity but do **not** clear app data, so state left by a failed attempt is visible to the retry. |
| `@Quarantined(reason = "…")` | Skips the test via `Assume`, so CI stays green while the test is tracked. Pass `-Pandroid.testInstrumentationRunnerArguments.includeQuarantined=true` to run it locally. |
| `-Pandroid.testInstrumentationRunnerArguments.flakeRetries=N` | Overrides the annotation retry count for the run (useful when reproducing a flake). |

Retries never swallow `AssumptionViolatedException`; quarantined/skipped tests stay skipped.

`FlakeRule` logs each retry under the `FlakeRule` logcat tag. The prebuilt runner captures those lines into `retries.log`, and `scripts/am_instrument_to_junit.py` adds a `system-out` note (`Retried N time(s) before this result`) to the JUnit XML, so a retried test is visible in the merged report instead of looking like a first-attempt pass. The merged Markdown summary also shows a `Retried` column. Failure artifacts from earlier attempts are kept under `attempt-2`, `attempt-3`, … so a later failure cannot overwrite the original evidence.

---

## Test Inventory

| Module | Test class | Tag(s) | Tests | Coverage |
| :--- | :--- | :--- | ---: | :--- |
| `:app` | `TabBarNavigationTests` | `@NavigationTest`, `@SmokeTest` | 1 | Visits all 6 tabs and returns Home |
| `:app` | `DeepLinkNavigationTests` | `@NavigationTest`, `@SmokeTest` | 1 | `wdio://` routes open each target screen |
| `:app` | `LoginAndSignupTests` | `@LoginTest`, `@SmokeTest` | 2 | Login and Sign Up success alerts, dismissal |
| `:app` | `FormsInteractionTests` | `@FormsTest`, `@SmokeTest` (2), `@RegressionTest` (3) | 5 | Mirror text, switch, 3 dropdown options, active/inactive buttons |
| `:app` | `SwipeCarouselTests` | `@SwipeTest`, `@RegressionTest` | 2 | Forward/back swipe across 6 cards; vertical reveal |
| `:app` | `DragAndDropTests` | `@DragTest`, `@RegressionTest` | 2 | Solve puzzle + Retry; renew resets in-progress puzzle |
| `:app` | `WebViewTests` | `@WebViewTest`, `@RegressionTest` | 2 | DocSearch DOM query + navigation; tab switch preserves WebView |
| `:app` | `HomeAccessibilityTests` | `@AccessibilityTest` | 4 | Readable text, accessible names, 47.5dp touch targets, selected tab |
| `:app` | `FormsFontScaleTests` | `@AccessibilityTest` | 1 | Forms usable at 2.0× font scale |
| `:app` | `WarmResumeTests` | `@FormsTest`, `@LifecycleTest` | 3 | Home/Recents resume keeps draft + PID; recreate clears state |
| `:lifecycle-androidTest` | `ProcessLifecycleTests` | `@LifecycleTest` | 2 | `am kill` and `am force-stop` clear temporary state |
| **Total** | **11 classes** | | **25** | **23 in `:app` + 2 in `:lifecycle-androidTest`** |

**Not automated:** the `BiometricPrompt` flow. It requires an emulator/device with an enrolled fingerprint and cannot be driven reliably on all CI images, so it is a manual check. See [Troubleshooting](#troubleshooting).

---

## Running Tests

### Gradle

All commands run from `android-espresso-uiautomator-demo/`.

```bash
# Build everything
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest \
  :lifecycle-androidTest:assembleDebug :lifecycle-androidTest:assembleDebugAndroidTest

# In-app suite with AndroidX Test Orchestrator (clearPackageData between tests)
./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true

# External process-kill suite (auto-installs :app:installDebug)
./gradlew :lifecycle-androidTest:connectedDebugAndroidTest -PuseTestOrchestrator=true

# Filter by annotation
./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true \
  -Pandroid.testInstrumentationRunnerArguments.annotation=com.wdiodemoapp.testshared.SmokeTest

# Filter by class or method
./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true \
  -Pandroid.testInstrumentationRunnerArguments.class=com.wdiodemoapp.tests.forms.FormsInteractionTests
```

**Orchestrator is opt-in.** Without `-PuseTestOrchestrator=true`, the build uses the standard `AndroidJUnitRunner` with `animationsDisabled = true` and no `clearPackageData`. With the flag, `app/build.gradle.kts` and `lifecycle-androidTest/build.gradle.kts` add `androidx.test:orchestrator` and set `execution = "ANDROIDX_TEST_ORCHESTRATOR"`.

**Test APK outputs:**

- App: `app/build/outputs/apk/debug/app-debug.apk`
- App tests: `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`
- Lifecycle host: `lifecycle-androidTest/build/outputs/apk/debug/lifecycle-androidTest-debug.apk`
- Lifecycle tests: `lifecycle-androidTest/build/outputs/apk/androidTest/debug/lifecycle-androidTest-debug-androidTest.apk`

### Make targets

`make` is the recommended local and CI entry point. With `PREBUILT_APKS=false`, every target wraps `scripts/run-device-tests.sh`, which selects the device, runs Gradle, collects reports/artifacts, and restores the system font scale. With `PREBUILT_APKS=true` it wraps `scripts/run-prebuilt-tests.sh`, which installs the APKs with `adb` and runs `am instrument` directly.

| Target | Runs |
| :--- | :--- |
| `make test` | Full `:app` suite + `:lifecycle-androidTest` suite |
| `make app` | `:app` suite only |
| `make smoke` | `@SmokeTest` only |
| `make regression` | `@RegressionTest` only |
| `make accessibility` | `@AccessibilityTest` only |
| `make webview` | `@WebViewTest` only |
| `make lifecycle` | `@LifecycleTest` in `:app` + `:lifecycle-androidTest` |
| `make forms` | `@FormsTest` only |
| `make login` | `@LoginTest` only |
| `make navigation` | `@NavigationTest` only |
| `make swipe` | `@SwipeTest` only |
| `make drag` | `@DragTest` only |

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `ANDROID_SERIAL` | auto-detect | Target a specific device (`make test ANDROID_SERIAL=emulator-5554`) |
| `TEST_MODULES` | auto-detect | Restrict artifact collection to comma-separated modules (`make test TEST_MODULES=app`) |
| `NUM_SHARDS` | `1` | Split `:app` tests across N instrumentation shards |
| `SHARD_INDEX` | `0` | Which shard this invocation runs |
| `SHARD_PLAN` | `build/shard-plan.json` | Duration-balanced class plan; falls back to count-based sharding when absent |
| `SHARD_HISTORY` | `build/shard-history` | Historical JUnit XML used by `make shard-plan` |
| `SHARD_CLASSES_FILE` | `app/build/outputs/test-classes.txt` | Current test-class list so newly added classes are always scheduled |
| `SHARD_API_LEVEL` | empty | Filter history to one API level when generating a plan; falls back to untagged local results if the cache has no `api-<level>-` paths |
| `PREBUILT_APKS` | `false` | `true` installs prebuilt APKs with `adb` and runs `am instrument`; no Gradle build cache is required |
| `GRADLE_FLAGS` | `-PuseTestOrchestrator=true` | Override Gradle flags (also parsed by the prebuilt runner) |
| `GRADLE` | `./gradlew` | Gradle executable |

#### Sharding

`AndroidJUnitRunner`'s `numShards` / `shardIndex` arguments split tests by **count**, not duration. When a shard plan is available, the Makefile passes a comma-separated `class` filter per shard instead, so heavy classes such as `DragAndDropTests`, `WebViewTests`, and `FormsFontScaleTests` do not clump together. Without a plan (or when a shard has no classes) it falls back to count-based sharding. A plan is only applied when it was generated for the current `NUM_SHARDS`, and it is never combined with an annotation filter (`make smoke`, `regression`, …): `-e class` and `-e annotation` intersect, so filtered runs always use count-based sharding.

The planner reads the current class list from `scripts/list-test-classes.py`, which scans the test APK's dex files for `@Test`/`@RunWith` annotations and concrete (non-abstract) classes. That keeps abstract base classes and helpers out of the plan while still scheduling newly added test classes with the median historical duration.

```bash
# Generate build/shard-plan.json from previous JUnit XML results
make shard-plan NUM_SHARDS=4 SHARD_API_LEVEL=36

# Run one shard with the plan
make app NUM_SHARDS=4 SHARD_INDEX=2
```

`:lifecycle-androidTest` runs **only on shard 0**, because it mutates the target app process; shards 1..N skip that module instead of paying emulator/install overhead for zero tests. `:app` tests are sharded on every shard.

With `PREBUILT_APKS=true`, `scripts/run-prebuilt-tests.sh` installs the app, test, and (for lifecycle) host APKs with `adb install`, optionally installs the AndroidX Test Orchestrator/test-services APKs copied by the build job, and runs `am instrument -w -r`. When orchestration is enabled it launches `androidx.test.orchestrator/.AndroidTestOrchestrator` through the test-services shell executor and passes `-e targetInstrumentation` plus `-e clearPackageData true`, matching the AndroidX command-line flow. It converts the raw output to JUnit XML with `scripts/am_instrument_to_junit.py`, so the reports and shard history work unchanged. This mode expects the APKs from [Test APK outputs](#gradle) to exist; run the assemble command first.

Because raw `am instrument` output has no per-test timing, the runner passes `-e listener com.wdiodemoapp.testshared.TimingRunListener`; the listener logs one JSON line per test under the `TimingRunListener` logcat tag, and the runner captures that tag into `timings.jsonl` so the JUnit XML keeps real durations. Logcat is used because the instrumentation runs in the app-under-test process, where the test package's files dir is not writable and Orchestrator's `clearPackageData` removes the app's files after each test. If the listener could not load, the runner falls back to splitting the measured wall-clock time across the reported tests. The runner raises the logcat buffer to 64 MB (falling back to 16 MB when the device rejects it) and reads only `-b main`, which keeps timing/retry lines for a normal shard; a very large or extremely noisy shard can still wrap the buffer, in which case the fallback timing split is used.

The shard-timing cache is updated only by full-suite runs (`make test` / the `test` dispatch suite); filtered runs, including the app-only dispatch suite, never overwrite it with a subset. When the shard count changes, `scripts/update-shard-history.py` prunes shard directories for the API levels present in the current run, and it leaves an API level untouched when one of its shard artifacts is missing, so a partially failed run cannot corrupt the next plan.

`scripts/run-device-tests.sh` also:

- Reads `ANDROID_SERIAL` or a `--serial <id>` prefix argument.
- Accepts `--modules app,lifecycle-androidTest` (or `TEST_MODULES`) to override module discovery; otherwise it derives module names from Gradle task flags such as `:app:connectedDebugAndroidTest`, falling back to modules declared in `settings.gradle.kts` that contain `src/androidTest`.
- Snapshots `settings get system font_scale` for every connected device and restores it via an `EXIT` trap, so a crashed test run cannot leave the device at 2.0×.
- Passes `artifactRunId` and `-Pandroid.enableAdditionalTestOutput=true` so failure artifacts land in a deterministic directory.

### Device selection

```bash
adb devices
make test ANDROID_SERIAL=emulator-5554

# or, bypassing make:
bash scripts/run-device-tests.sh --serial emulator-5554 \
  ./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true
```

`app/build.gradle.kts` sets `testOptions.animationsDisabled = true`; the CI emulator additionally boots with `disable-animations: true`.

---

## CI Pipeline

[`.github/workflows/android-tests.yml`](.github/workflows/android-tests.yml) has three jobs:

1. **`build-apks`** — assembles the app, app-test, lifecycle-host, and lifecycle-test APKs on `ubuntu-24.04`, plus the Orchestrator/test-services APKs and test-class lists, and uploads **only those outputs** as the `prebuilt-apks` artifact. The Gradle build cache is no longer an artifact.
2. **`android-tests`** — restores the shard-timing history, generates a duration-balanced plan, boots an emulator matrix, runs `make "$TEST_SUITE"` with `PREBUILT_APKS=true` (adb install + `am instrument`, no Gradle), publishes a per-shard step summary, and uploads results.
3. **`test-report`** — downloads every `android-espresso-results-*` artifact, merges the JUnit XML into one summary with `scripts/merge-test-reports.py`, updates the shard-timing cache for the next run, and fails if the build or any shard failed. This job is the stable `Test report` status check.

| Setting | Value |
| :--- | :--- |
| Emulator | `google_apis` x86_64, Pixel 2, 4096 MB |
| API matrix | `[36]` on PR/push; `[30,34,36]` on `main`; selectable via `workflow_dispatch` |
| Shards | 2 by default; selectable 1/2/4 via `workflow_dispatch`; `:app` is sharded by duration, `:lifecycle-androidTest` runs only on shard 0 |
| Shard history | `actions/cache` stores the latest JUnit XML per API/shard; full-suite runs update it and prune stale shard directories, filtered runs leave it untouched; `scripts/shard_plan.py` builds the next plan from it |
| AVD snapshot | Cached per API level (API 30 always cold-boots) and saved on `main` shard 0 |
| Timeouts | 15 min build, 30 min tests, 10 min report |
| Concurrency | Cancels superseded runs per ref |

Manual runs accept three inputs: `suite` (`test`, `app`, `smoke`, `regression`, `accessibility`, `webview`, `lifecycle`, `forms`, `login`, `navigation`, `swipe`, `drag`), `api-levels`, and `shards`.

---

## Reports & Failure Artifacts

Both `scripts/run-device-tests.sh` (Gradle) and `scripts/run-prebuilt-tests.sh` (`PREBUILT_APKS=true`) create a timestamped directory with the same XML/artifact layout. The prebuilt runner has no AGP `html/` report; it writes `xml/` and `devices/` directly.

```text
build/device-test-results/<UTC-timestamp>-<random>/
├── app/
│   ├── devices/<device>/...        # failure artifacts
│   ├── html/                       # AGP connected-test HTML report
│   └── xml/                        # JUnit XML
└── lifecycle-androidTest/
    ├── devices/<device>/...
    ├── html/
    └── xml/
```

On failure, `FailureArtifactsRule` writes into
`failures/<artifactRunId>/<testClass>/<testMethod>/` (a retried failure adds
`/attempt-<n>` so earlier attempts are preserved):

| File | Contents |
| :--- | :--- |
| `screen.png` | Device screenshot at failure time |
| `hierarchy.xml` | UIAutomator window hierarchy dump |
| `logcat.txt` | Logcat tail, sliced after the per-test baseline |

`scripts/write-github-summary.py` parses the JUnit XML and renders a Markdown summary (status, totals, per-class table, failed/skipped test names) into `$GITHUB_STEP_SUMMARY`; without that variable it prints to stdout. The `test-report` job runs `scripts/merge-test-reports.py` over the downloaded shard artifacts instead: it groups rows by artifact, module, and test class, labels each row with its API level and shard, totals the run across shards, and exits non-zero when any test failed or no reports were produced. Both scripts share the XML parsing in `scripts/junit_results.py`.

---

## Determinism & Isolation

### WebView tests do not use the network

`LocalWebServerRule` starts an in-process HTTP server on `127.0.0.1` with a random port. It defaults to an ES5-compatible WebdriverIO DocSearch fixture:

- `/` — search page with `.DocSearch`, `.DocSearch-Input`, `.DocSearch-Hit`
- `/docs/api/browser/url`
- `/docs/ocr-testing/ocr-testing`

Pass `routes = mapOf("/" to HttpResponse(body = "..."))` to serve any other fixture; query strings are stripped before route lookup and unknown paths return `404`.

`WebViewTests` injects the server URL through `MainActivity.EXTRA_WEBVIEW_URL`:

```kotlin
AppHybridTestRule(
    intentProvider = {
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WEBVIEW_URL, webServer.baseUrl)
    },
)
```

The fixture is deliberately ES5-only so Chromium 83 on API 30 and modern WebViews parse it identically. The app's default URL remains `https://webdriver.io/` when no extra is supplied.

### Idling resources instead of sleeps

`IdlingHooks` exposes three `CountingIdlingResource`s:

- `TabNavigation` — incremented while a tab fragment transaction is committing
- `WebViewPageLoad` — incremented while the WebView reports loading
- `CarouselScroll` — incremented while `ViewPager2` is settling

`AppHybridTestRule` registers every resource through `IdlingResourceRule` by default; pass `AppHybridTestRule(listOf(resourceA, resourceB))` to override the set, or `AppHybridTestRule(emptyList())` to disable registration. `MainActivity` toggles `TabNavigation` around `commitAllowingStateLoss`, and `SwipeRobot` additionally waits for `ViewPager2.SCROLL_STATE_IDLE` and calls `onIdle()` after each swipe.

### Font scale

`FontScaleRule(2f)` sets `settings put system font_scale 2.0`, waits until `resources.configuration.fontScale` reflects it, and restores the original value in `finally`. `scripts/run-device-tests.sh` keeps a second, process-level snapshot so an instrumentation crash cannot leave the device scaled.

### Process lifecycle isolation

`am kill` and `am force-stop com.wdiodemoapp` would kill the test runner if it lived in the same process. `:lifecycle-androidTest` therefore builds a **separate host APK** (`com.wdiodemoapp.lifecycle.host`) with a `<queries>` entry for the app, and drives the app entirely through UIAutomator. Its `connectedDebugAndroidTest` task depends on `:app:installDebug`.

### Orchestrator

With `-PuseTestOrchestrator=true`, each test runs in its own instrumentation process and `clearPackageData=true` resets app data between tests. This is the most reproducible mode, at the cost of a slower run.

---

## Adding a New Test

The walkthrough below adds a complete `LoginValidationTests` class. It exercises the inline validation already implemented in `LoginFragment`, so it touches every layer: locator contract → shared string → robot → test → annotation → run.

> This example is illustrative. The shipped suite remains 25 tests until you add these files; doing so adds 3 tests and 1 test class.

### Goal

Verify three validation branches:

- an invalid email shows the email error
- a password shorter than 8 characters shows the password error
- mismatched Sign Up passwords show the repeat-password error

### Step 1 — Add the locators to `:ui-identifiers`

The error views already exist in `app/src/main/res/layout/fragment_login.xml` (`R.id.error_email`, `R.id.error_password`, `R.id.error_repeat_password`) but have no `contentDescription`, so the shared contract cannot address them.

Edit `ui-identifiers/src/main/java/com/wdiodemoapp/uiidentifiers/LoginIds.kt`:

```kotlin
object LoginIds {
    const val HEADER_TEXT = "Login / Sign up Form"
    const val LOGIN_TAB = "button-login-container"
    const val SIGNUP_TAB = "button-sign-up-container"
    const val EMAIL = "input-email"
    const val PASSWORD = "input-password"
    const val REPEAT_PASSWORD = "input-repeat-password"
    const val LOGIN_BUTTON = "button-LOGIN"
    const val SIGNUP_BUTTON = "button-SIGN UP"
    const val BIOMETRIC_BUTTON = "button-biometric"

    // New: inline validation messages
    const val ERROR_EMAIL = "error-email"
    const val ERROR_PASSWORD = "error-password"
    const val ERROR_REPEAT_PASSWORD = "error-repeat-password"
}
```

No facade change is needed: `AccessibilityIds.Login` already exposes `LoginIds`.

Wire the constants into the app in `app/src/main/java/com/wdiodemoapp/ui/login/LoginFragment.kt` (inside `onViewCreated`, after the existing assignments):

```kotlin
binding.errorEmail.contentDescription = LoginIds.ERROR_EMAIL
binding.errorPassword.contentDescription = LoginIds.ERROR_PASSWORD
binding.errorRepeatPassword.contentDescription = LoginIds.ERROR_REPEAT_PASSWORD
```

> Accessibility note: `contentDescription` overrides the spoken text for TalkBack on a `TextView`. This matches the app's existing convention (`switch-text`, `input-text-result`). If you need TalkBack to read the real message, use `viewIdResourceName` + `withId`, as the carousel does.

### Step 2 — Add the user-visible strings to `:ui-resources`

These already exist in `ui-resources/src/main/res/values/strings_login.xml`, so no edit is required:

```xml
<string name="error_invalid_email">Please enter a valid email address</string>
<string name="error_invalid_password">Please enter at least 8 characters</string>
<string name="error_password_mismatch">Please enter the same password</string>
```

If they were missing, add them there. Tests resolve them through `com.wdiodemoapp.uiresources.R`, never as literals.

### Step 3 — Extend the screen robot

Edit `app/src/androidTest/java/com/wdiodemoapp/framework/screens/LoginRobot.kt`. Add the `allOf` import:

```kotlin
import org.hamcrest.Matchers.allOf
```

Add these methods:

```kotlin
fun enterEmail(email: String) = apply {
    replaceTextAndCloseKeyboard(AccessibilityIds.Login.EMAIL, email)
}

fun enterPassword(password: String) = apply {
    replaceTextAndCloseKeyboard(AccessibilityIds.Login.PASSWORD, password)
}

fun enterRepeatPassword(repeat: String) = apply {
    replaceTextAndCloseKeyboard(AccessibilityIds.Login.REPEAT_PASSWORD, repeat)
}

fun tapLogin() = apply {
    tapDesc(AccessibilityIds.Login.LOGIN_BUTTON)
}

fun tapSignUp() = apply {
    tapDesc(AccessibilityIds.Login.SIGNUP_BUTTON)
}

fun assertEmailError(message: String) = apply {
    onDesc(AccessibilityIds.Login.ERROR_EMAIL)
        .check(matches(allOf(isDisplayed(), withText(message))))
}

fun assertPasswordError(message: String) = apply {
    onDesc(AccessibilityIds.Login.ERROR_PASSWORD)
        .check(matches(allOf(isDisplayed(), withText(message))))
}

fun assertRepeatPasswordError(message: String) = apply {
    onDesc(AccessibilityIds.Login.ERROR_REPEAT_PASSWORD)
        .check(matches(allOf(isDisplayed(), withText(message))))
}
```

Tests call the robot, never `onView(...)` directly. If a locator changes, only the robot changes.

### Step 4 — Write the test class

Create `app/src/androidTest/java/com/wdiodemoapp/tests/auth/LoginValidationTests.kt`:

```kotlin
package com.wdiodemoapp.tests.auth

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wdiodemoapp.framework.rules.AppHybridTestRule
import com.wdiodemoapp.framework.screens.LoginRobot
import com.wdiodemoapp.testshared.LoginTest
import com.wdiodemoapp.testshared.RegressionTest
import com.wdiodemoapp.testshared.TestData
import com.wdiodemoapp.uiresources.R as UiR
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LoginTest
@RegressionTest
@RunWith(AndroidJUnit4::class)
class LoginValidationTests {

    @get:Rule
    val app = AppHybridTestRule()

    private fun str(resId: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)

    @Test
    fun invalidEmailShowsInlineError() {
        val user = TestData.user()
        LoginRobot.open()
            .enterEmail("not-an-email")
            .enterPassword(user.password)
            .tapLogin()
            .assertEmailError(str(UiR.string.error_invalid_email))
    }

    @Test
    fun tooShortPasswordShowsInlineError() {
        val user = TestData.shortPasswordUser()
        LoginRobot.open()
            .enterEmail(user.email)
            .enterPassword(user.password)
            .tapLogin()
            .assertPasswordError(str(UiR.string.error_invalid_password))
    }

    @Test
    fun mismatchedPasswordsShowRepeatError() {
        val user = TestData.mismatchedPasswordsUser()
        LoginRobot.open()
            .switchToSignUp()
            .enterEmail(user.email)
            .enterPassword(user.password)
            .enterRepeatPassword(user.repeatPassword)
            .tapSignUp()
            .assertRepeatPasswordError(str(UiR.string.error_password_mismatch))
    }
}
```

Why each piece matters:

- `AppHybridTestRule` launches `MainActivity`, auto-registers the idling resources, and captures failure artifacts.
- `LoginRobot.open()` navigates to Login and asserts the screen is visible.
- One validation branch per test keeps failures precise.
- `str(...)` resolves the localized message from `:ui-resources`, matching what the app renders.

### Step 5 — Tag it

```kotlin
@LoginTest      // feature slice: make login
@RegressionTest // suite: make regression
```

Resulting membership:

| Command | Includes `LoginValidationTests`? |
| :--- | :--- |
| `make login` | Yes, via `@LoginTest` |
| `make regression` | Yes, via `@RegressionTest` |
| `make smoke` | No — validation is not a smoke path |
| `make test` | Yes — all `:app` tests |

If only the invalid-email case should be smoke, put `@SmokeTest` on that method and keep `@LoginTest` on the class, as `FormsInteractionTests` does.

### Step 6 — Run it

Filtered Gradle run (fastest loop):

```bash
./gradlew :app:connectedDebugAndroidTest -PuseTestOrchestrator=true \
  -Pandroid.testInstrumentationRunnerArguments.class=com.wdiodemoapp.tests.auth.LoginValidationTests
```

By feature and suite:

```bash
make login
make regression
```

Specific device:

```bash
make login ANDROID_SERIAL=emulator-5554
```

CI: run the workflow manually with `suite = login` or `suite = regression`. On failure, artifacts land under:

```text
build/device-test-results/<timestamp>-<id>/app/devices/<device>/failures/<runId>/
└── com.wdiodemoapp.tests.auth.LoginValidationTests/<method>/
    ├── screen.png
    ├── hierarchy.xml
    └── logcat.txt
```

### What changed

| File | Change |
| :--- | :--- |
| `ui-identifiers/.../LoginIds.kt` | +3 locator constants |
| `app/.../ui/login/LoginFragment.kt` | +3 `contentDescription` assignments |
| `app/.../framework/screens/LoginRobot.kt` | +8 robot methods, +1 import |
| `app/.../tests/auth/LoginValidationTests.kt` | new file, 3 tests |
| `ui-resources/.../strings_login.xml` | no change (strings already existed) |
| `:test-shared` | no change (Espresso-only test) |

Build check before running:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

### Black-box variant

For a test that must kill or force-stop the app, add it to `:lifecycle-androidTest` instead:

1. Reuse the existing `LoginScreen` contract in `test-shared/.../ScreenContracts.kt`.
2. Reuse `UiAutomatorLoginRobot` in `test-shared/.../UiAutomatorRobots.kt` (add a screen-specific method there if the scenario needs one).
3. Add the test under `lifecycle-androidTest/src/androidTest/.../tests/auth/` and tag it `@LoginTest @LifecycleTest`.

---

## Troubleshooting

| Symptom | Cause / Fix |
| :--- | :--- |
| `adb: command not found` | Add `$ANDROID_HOME/platform-tools` to `PATH`, or set `ADB=/path/to/adb` |
| `No connected devices` | Boot an emulator / plug in a device; check `adb devices`; set `ANDROID_SERIAL` |
| `SDK location not found` | Create `local.properties` with `sdk.dir=...` |
| Orchestrator fails to install | Ensure `-PuseTestOrchestrator=true`; the runner is only added under that flag |
| App uninstalled after `:app` tests | Expected; run the lifecycle module in a separate invocation |
| `am kill` does not stop the app | The app must be backgrounded first; `SystemActions.killBackgroundProcess()` calls `sendToBackground()` before polling `ps` |
| Device stuck at 2.0× font scale | `adb shell settings put system font_scale 1.0`; the script/rule normally restore it |
| Biometric test cannot run | No automated biometric test; requires an emulator with an enrolled fingerprint |
| WebView test blank / times out | Tests use `LocalWebServerRule`; check cleartext traffic is allowed and the fixture server started. The app default URL needs network |
| API 30 WebView behaves differently | API 30 ships Chromium 83; keep fixture JavaScript ES5-compatible |
| Carousel assertions flaky | `AppHybridTestRule` already registers `IdlingHooks.carouselResource`; check the `ViewPager2` `SCROLL_STATE_IDLE` wait in `SwipeRobot` instead of adding sleeps |
| Stale test APK | `./gradlew clean` then rebuild |

---

## Navigation & Deep Links

### Bottom Tab Bar

[MainActivity.kt](app/src/main/java/com/wdiodemoapp/MainActivity.kt) hosts all 6 tab fragments inside `@id/fragment_container` using `show`/`hide` transactions (preserving in-memory tab state such as loaded WebView pages and active form drafts across tab switches). The custom 6-tab bar in [activity_main.xml](app/src/main/res/layout/activity_main.xml) avoids Material `BottomNavigationView`'s 5-item cap and exposes exact `contentDescription` attributes:

| Tab | View ID | `contentDescription` / Appium `~` | Espresso Matcher |
| :--- | :--- | :--- | :--- |
| Home | `R.id.nav_home` | `Home` | `withContentDescription("Home")` |
| Webview | `R.id.nav_webview` | `Webview` | `withContentDescription("Webview")` |
| Login | `R.id.nav_login` | `Login` | `withContentDescription("Login")` |
| Forms | `R.id.nav_forms` | `Forms` | `withContentDescription("Forms")` |
| Swipe | `R.id.nav_swipe` | `Swipe` | `withContentDescription("Swipe")` |
| Drag | `R.id.nav_drag` | `Drag` | `withContentDescription("Drag")` |

These values are defined once in `ui-identifiers/.../NavigationIds.kt` (`TabIds`) and consumed by the app, the Espresso robots, and the UIAutomator robots.

### Deep Links (`wdio://`)

`MainActivity` handles `ACTION_VIEW` intents in both `onCreate` and `onNewIntent`:

| URI | Destination Tab |
| :--- | :--- |
| `wdio://` or `wdio://home` | `Home` |
| `wdio://webview` | `Webview` |
| `wdio://login` | `Login` |
| `wdio://forms` | `Forms` |
| `wdio://swipe` | `Swipe` |
| `wdio://drag` | `Drag` |

Routes are centralized in `DeepLinkRoutes` (`SCHEME = "wdio"`). `TestConfig.deepLinkScheme` can be overridden with the `deepLinkScheme` instrumentation argument, and `targetPackage` can override `com.wdiodemoapp`.

---

## Window Insets, Top Offset & Branding

- **System Bars & Camera Cutout Protection:** `MainActivity` registers `ViewCompat.setOnApplyWindowInsetsListener` for `WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()`, applying padding to the root layout.
- **~1/3 Top Offset for Top Controls:**
  - [fragment_webview.xml](app/src/main/res/layout/fragment_webview.xml) uses a horizontal `Guideline` (`layout_constraintGuide_percent="0.33"`) below a branding header so the WebView search bar stays ~1/3 down from the top and clear of the camera area.
  - [ViewInsetsHelper.kt](app/src/main/java/com/wdiodemoapp/ui/ViewInsetsHelper.kt) (`applyTopThirdOffset`) applies a one-time `height / 3` top padding on initial layout (preventing jumps when the soft keyboard resizes the window) in `FormsFragment`, `LoginFragment`, `SwipeFragment`, and `DragFragment` (capped via `reservedContentHeightDp = 580` on Drag so all 9 slots and 9 pieces remain visible without scrolling).
- **Branding:** Visual badges on Home, Swipe carousel cards, WebView header, and the Swipe reveal card display **"Quy Pham"** ([bg_brand_badge.xml](app/src/main/res/drawable/bg_brand_badge.xml)). The Swipe bottom badge retains `android:contentDescription="WebdriverIO logo"` so automated locators remain intact.

---

## Screen & Control Reference

All identifiers below are also defined in `:ui-identifiers`; prefer the constants over string literals.

### 1. Home (`HomeFragment`)

- **Screen container:** `R.id.home_screen` / `contentDescription="Home-screen"` (`ScreenIds.HOME`)
- Displays the **Quy Pham** badge, `WEBDRIVERIO` heading, and summary text centered vertically.
- Strings: `ui-resources/.../strings_home.xml` (`home_title`, `home_subtitle`).

### 2. WebView (`WebViewFragment`)

- **Screen container:** `R.id.webview_screen`
- **WebView widget:** `android.webkit.WebView` (`R.id.webview`) loading `https://webdriver.io/` by default, with `javaScriptEnabled = true`, `domStorageEnabled = true`, `WebView.setWebContentsDebuggingEnabled(true)`, and an in-app `WebViewClient` so navigation stays inside the app.
- **Test override:** `MainActivity.EXTRA_WEBVIEW_URL` replaces the default URL. `WebViewTests` uses it to point at `LocalWebServerRule`.

### 3. Login / Sign Up (`LoginFragment`)

- **Screen container (`ScrollView`):** `R.id.login_screen` / `contentDescription="Login-screen"` (`ScreenIds.LOGIN`)
- **Controls:**
  - Header `TextView` (`R.id.login_header`): `android:text="Login / Sign up Form"` — tapping clears focus and dismisses the soft keyboard.
  - Mode tabs: `button-login-container` (`R.id.button_login_container`), `button-sign-up-container` (`R.id.button_sign_up_container`).
  - Inputs: `input-email` (`R.id.input_email`), `input-password` (`R.id.input_password`), `input-repeat-password` (`R.id.input_repeat_password`, visible only in Sign Up mode).
  - Submit buttons: `button-LOGIN` (`R.id.button_login`), `button-SIGN UP` (`R.id.button_sign_up`).
  - Biometric button: `button-biometric` (`R.id.button_biometric`), visible only in Login mode when `BiometricManager.canAuthenticate(...) == BIOMETRIC_SUCCESS`.
- **Dialogs & Biometrics:**
  - Uses framework `android.app.AlertDialog` (`android:id/alertTitle`, `android:id/message`) with uppercase button rendering (`isAllCaps = true`):
    - Login alert: title `"Success"`, message `"You are logged in!"`, button `"OK"`.
    - Sign Up alert: title `"Signed Up!"`, message `"You successfully signed up!"`, button `"OK"`.
  - `BiometricPrompt` title `"Login with Fingerprint"`, negative button `"Cancel"`; keeps the prompt open on non-matching fingerprints and shows the `"Success"` alert on match.
- **Test note:** login/signup tests use `TestData.user()` (or a builder override); the biometric path is manual.

### 4. Forms (`FormsFragment`)

- **Screen container (`ScrollView`):** `R.id.forms_screen` / `contentDescription="Forms-screen"` (`ScreenIds.FORMS`)
- **Controls:**
  - `text-input` (`R.id.text_input`, `EditText`, `hint="Type something"`, `saveEnabled="false"`) mirrored live into `input-text-result` (`R.id.input_text_result`).
  - `switch` (`R.id.form_switch`, `SwitchCompat`, `saveEnabled="false"`) paired with status text `switch-text` (`R.id.switch_text`).
  - `Dropdown` (`R.id.dropdown_container`, containing non-focusable `EditText` `R.id.dropdown_value` and `dropdown-chevron` `R.id.dropdown_chevron`) opening a framework `AlertDialog` `ListView` with options: `"This app is awesome"`, `"webdriver.io is awesome"`, `"Appium is awesome"` (`FormsIds.DROPDOWN_OPTIONS`).
  - `button-Active` (`R.id.button_active`): opens framework `AlertDialog` (`"This button is"` / `"This button is active"`) with 3 buttons: `"Ask me later"`, `"Cancel"`, `"OK"` (`isAllCaps = true`).
  - `button-Inactive` (`R.id.button_inactive`): disabled (`android:enabled="false"`) and takes no action when tapped.
- **Lifecycle behavior:** Temporary `text-input`, `form_switch`, and `dropdown_value` state survives warm backgrounding/Recents in memory and is explicitly cleared on Activity/process recreation (`savedInstanceState != null`). This is verified by `WarmResumeTests` and `ProcessLifecycleTests`.

### 5. Swipe (`SwipeFragment`)

- **Screen container (`ScrollView`):** `R.id.swipe_screen` / `contentDescription="Swipe-screen"` (`ScreenIds.SWIPE`)
- **Carousel (`ViewPager2`):** `R.id.Carousel`, `contentDescription="Carousel"`, plus `AccessibilityDelegateCompat` setting `info.viewIdResourceName = "Carousel"`.
- **6 Cards:** `R.id.__CAROUSEL_ITEM_0__` .. `R.id.__CAROUSEL_ITEM_5__` (`contentDescription` and `viewIdResourceName` set to `__CAROUSEL_ITEM_0__` .. `__CAROUSEL_ITEM_5__`, `SwipeIds.CARDS`), full-width horizontally aligned at `x = 0` when active.
- **Below-fold reveal badge:** `R.id.wdio_logo` with `contentDescription="WebdriverIO logo"` displaying **Quy Pham** and `"You found me!!!"` after scrolling down.

### 6. Drag and Drop (`DragFragment`)

- **Screen container:** `R.id.drag_drop_screen` / `contentDescription="Drag-drop-screen"` (`ScreenIds.DRAG`)
- **Puzzle controls:**
  - 9 drop targets: `drop-l1`, `drop-c1`, `drop-r1`, `drop-l2`, `drop-c2`, `drop-r2`, `drop-l3`, `drop-c3`, `drop-r3`.
  - 9 draggable tiles: `drag-l1`, `drag-c1`, `drag-r1`, `drag-l2`, `drag-c2`, `drag-r2`, `drag-l3`, `drag-c3`, `drag-r3` driven by `OnTouchListener` translation + `elevation`/`translationZ` lift and screen-bounds hit-testing (compatible with Espresso/UIAutomator `GestureActions.dragAndDrop` and Appium `dragAndDrop`).
  - Reset icon: `renew` (`R.id.renew_button`).
  - Completion view: shown once all 9 pieces match their slots, displaying `button-Retry` (`R.id.button_retry`) to reset the puzzle.
- `DragIds.PUZZLE_PAIRS` maps each `drag-*` tile to its `drop-*` slot so tests do not duplicate the mapping.

---

## Cross-checking with Appium

The same APK can be driven by the sibling Appium/WebdriverIO repository, which lives next to this project:

```bash
cd ../appium-wdio

# Boot an emulator (if needed) and run the Android Appium specs against app-debug.apk
ANDROID_NPM_SCRIPT=android.native.app ./scripts/run-android-app.sh

# Or run directly against an already-running emulator/device
npm run android.native.app
```

The Appium suite relies on the same `contentDescription` values and `resource-id` conventions documented above; the `:ui-identifiers` module is the shared contract for both frameworks.
