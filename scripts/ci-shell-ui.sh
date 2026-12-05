#!/bin/sh
set -eu
mkdir -p .local/shell-ui
collect_artifacts() {
    adb logcat -d > .local/shell-ui/logcat.txt || true
    adb pull /sdcard/Download/hyprdroid-shell .local/shell-ui/ || true
}
trap collect_artifacts EXIT
if [ "${HYPRDROID_TEST_API:-35}" = 37 ]; then
  adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
  adb shell settings get secure navigation_mode > .local/shell-ui/navigation-mode.txt
  grep -q '^2' .local/shell-ui/navigation-mode.txt
fi
# Keep seeded workspaces installed for the font-size and orientation previews.
ui_status=0
if [ "${HYPRDROID_UI_SUITE:-all}" = wallpaper ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.MinimalWallpaperTest --no-daemon --stacktrace
elif [ "${HYPRDROID_UI_SUITE:-all}" = interaction ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.PanelDockInteractionTest,dev.hyprdroid.launcher.OverlaySidebarTest --no-daemon --stacktrace
elif [ "${HYPRDROID_UI_SUITE:-all}" = topbar ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.TopbarOverlayTest,dev.hyprdroid.launcher.PowerMenuTest,dev.hyprdroid.launcher.PowerActionTest --no-daemon --stacktrace
elif [ "${HYPRDROID_UI_SUITE:-all}" = showcase ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.ThemeShowcaseTest,dev.hyprdroid.launcher.ThemeEditorTest,dev.hyprdroid.launcher.SettingsRiceTest,dev.hyprdroid.launcher.DotfileRoundTripTest,dev.hyprdroid.launcher.TilingActionsTest,dev.hyprdroid.launcher.WorkspaceManagementTest,dev.hyprdroid.launcher.LocalizationTest,dev.hyprdroid.launcher.ReadmeScreenshotTest --no-daemon --stacktrace
elif [ "${HYPRDROID_UI_SUITE:-all}" = perf ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.ThemeIdleCostTest --no-daemon --stacktrace
elif [ "${HYPRDROID_UI_SUITE:-all}" = quicksettings ]; then
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.QuickSettingsUiTest,dev.hyprdroid.launcher.QuickSettingsStateTest,dev.hyprdroid.launcher.OverlaySidebarTest --no-daemon --stacktrace
else
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.notClass=dev.hyprdroid.launcher.ThemeIdleCostTest,dev.hyprdroid.launcher.UpgradePersistenceTest,dev.hyprdroid.launcher.WidgetProcessRestoreTest,dev.hyprdroid.launcher.LocalizationTest,dev.hyprdroid.launcher.ReadmeScreenshotTest --no-daemon --stacktrace || ui_status=$?
  # LocalizationTest flips the process-wide app language; run it in its own instrumentation
  # process so the expectations other tests compute in-process keep a consistent locale.
  ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=dev.hyprdroid.launcher.LocalizationTest --no-daemon --stacktrace || ui_status=$?
fi
# A separate pair of instrumentation invocations proves restoration after a real process death.
# Shell binding permission is limited to this isolated emulator fixture, never product code.
if [ "$ui_status" -ne 0 ]; then
  # A failed UI scenario can leave a widget or preferences behind. Start the
  # separate process-restoration fixture on an empty emulator app sandbox.
  adb shell pm clear --user 0 dev.hyprdroid.launcher | grep -Fx Success
fi
# Widget fixtures read Russian labels; keep the app language after a possible data clear.
adb shell cmd locale set-app-locales dev.hyprdroid.launcher --locales ru-RU
adb shell appwidget grantbind --package dev.hyprdroid.launcher --user 0
for widget_phase in seed verify; do
  if [ "$widget_phase" = verify ]; then
    adb shell appwidget revokebind --package dev.hyprdroid.launcher --user 0
    adb shell am force-stop dev.hyprdroid.launcher
    adb install -r app/build/outputs/apk/debug/app-debug.apk > .local/shell-ui/widget-install-over.txt
    grep -q Success .local/shell-ui/widget-install-over.txt
  fi
  adb shell am instrument -w -r -e class dev.hyprdroid.launcher.WidgetProcessRestoreTest -e widgetPhase "$widget_phase" \
    dev.hyprdroid.launcher.test/androidx.test.runner.AndroidJUnitRunner > ".local/shell-ui/widget-process-$widget_phase.txt"
  cat ".local/shell-ui/widget-process-$widget_phase.txt"
  grep -q 'OK (1 test)' ".local/shell-ui/widget-process-$widget_phase.txt"
done
adb shell appwidget revokebind --package dev.hyprdroid.launcher --user 0
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put system font_scale 1.6
adb shell am force-stop dev.hyprdroid.launcher
adb shell am start -n dev.hyprdroid.launcher/.MainActivity
sleep 3
adb shell screencap -p /sdcard/Download/hyprdroid-shell/large-font.png
adb shell wm size 720x1280
adb shell wm density 320
sleep 3
adb shell screencap -p /sdcard/Download/hyprdroid-shell/small-screen.png
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
adb shell screencap -p /sdcard/Download/hyprdroid-shell/landscape.png

exit "$ui_status"
