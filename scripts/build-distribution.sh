#!/bin/sh
set -eu
VERSION_NAME="${HYPRDROID_VERSION_NAME:-1.0.0-alpha.2}"
destination="$RUNNER_TEMP/hyprdroid-distribution"
mkdir "$destination"
mkdir "$RUNNER_TEMP/hyprdroid-upgrade"
if [ "${HYPRDROID_TEST_OFFICIAL_UPGRADE:-false}" = true ]; then
  baseline_commit=d435279278f3132f27565affb8b58b47f83abb09
  test "$(git -C .local/upgrade-baseline-10199 rev-parse HEAD)" = "$baseline_commit"
  # Publisher key rotation (2026-12-04): the live catalogue is revision 3 under github-v2, which 10199
  # (github-v1) rejects. Point the baseline at the archived revision 2 so it seeds packages the way a
  # device did before the rotation; the upgrade then proves the retired-key path keeps them working.
  baseline_repo=.local/upgrade-baseline-10199/app/src/main/java/dev/hyprdroid/launcher/packages/SignedPackageRepository.kt
  grep -q 'catalog-v2/catalog.json"' "$baseline_repo"
  sed -i 's|catalog-v2/catalog.json"|catalog-v2/catalog-r2.json"|' "$baseline_repo"
  grep -q 'catalog-v2/catalog-r2.json"' "$baseline_repo"
  HYPRDROID_BUILD_COMMIT="$baseline_commit" ./gradlew -p .local/upgrade-baseline-10199 :app:assembleDebug \
    -PbuildVersionCode=10199 -PbuildVersionName=0.9.0 -PexternalLuaOnMain=true -Pv2OfficialLua=true --no-daemon --stacktrace
  cp .local/upgrade-baseline-10199/app/build/outputs/apk/debug/app-debug.apk "$RUNNER_TEMP/hyprdroid-upgrade/a.apk"
  HYPRDROID_BUILD_COMMIT="$baseline_commit" python3 scripts/verify-apk.py "$RUNNER_TEMP/hyprdroid-upgrade/a.apk" 10199 0.9.0
elif [ "${HYPRDROID_TEST_V2_OFFICIAL:-false}" = true ]; then
  baseline_commit=caf1b17edec8be135d994460ed1d87dd167bab20
  cp .local/upgrade-10185/HyprDroid-0.9.0-10185.apk "$RUNNER_TEMP/hyprdroid-upgrade/a.apk"
  HYPRDROID_BUILD_COMMIT="$baseline_commit" GITHUB_RUN_ID=45328873979 GITHUB_RUN_ATTEMPT=1     python3 scripts/verify-apk.py "$RUNNER_TEMP/hyprdroid-upgrade/a.apk" 10185 0.9.0
else
  baseline_commit=b9ac974cd333b9ae59caea409424ff7e7fda0140
  test "$(git -C .local/upgrade-baseline rev-parse HEAD)" = "$baseline_commit"
  HYPRDROID_BUILD_COMMIT="$baseline_commit" ./gradlew -p .local/upgrade-baseline :app:assembleDebug -PbuildVersionCode=10095 -PbuildVersionName=0.9.0 --no-daemon --stacktrace
  cp .local/upgrade-baseline/app/build/outputs/apk/debug/app-debug.apk "$RUNNER_TEMP/hyprdroid-upgrade/a.apk"
  HYPRDROID_BUILD_COMMIT="$baseline_commit" python3 scripts/verify-apk.py "$RUNNER_TEMP/hyprdroid-upgrade/a.apk" 10095 0.9.0
fi
set --
if [ "${HYPRDROID_TEST_EXTERNAL_LUA:-false}" = true ]; then
  set -- -PexternalLuaOnMain=true
  if [ "${HYPRDROID_TEST_V2_FIXTURES:-false}" = true ]; then
    set -- "$@" -Pv2FixtureLua=true
  elif [ "${HYPRDROID_TEST_V2_OFFICIAL:-false}" = true ]; then
    set -- "$@" -Pv2OfficialLua=true
  fi
fi
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PbuildVersionCode="$CODE_B" -PbuildVersionName="$VERSION_NAME" "$@" --no-daemon --stacktrace
if [ "${HYPRDROID_TEST_EXTERNAL_LUA:-false}" = true ]; then
  python3 - app/build/outputs/apk/debug/app-debug.apk <<'PY_CHECK'
import sys
from zipfile import ZipFile
with ZipFile(sys.argv[1]) as apk:
    workers = [name for name in apk.namelist() if name.endswith("/libhypr_external.so")]
    assert workers, "Expected native runtime"
    for worker in workers:
        binary = apk.read(worker)
        for marker in (b"-- hypr-test-force-kernel-timeout", b"-- hypr-test-native-memory-pressure",
                       b"-- hypr-test-managed-out-of-memory"):
            assert marker not in binary, f"Test fixture present in signed APK: {worker}"
PY_CHECK
fi
cp app/build/outputs/apk/debug/app-debug.apk "$destination/HyprDroid-$VERSION_NAME-$CODE_B.apk"
cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk "$RUNNER_TEMP/hyprdroid-upgrade/test.apk"
python3 scripts/verify-apk.py "$destination/HyprDroid-$VERSION_NAME-$CODE_B.apk" "$CODE_B" "$VERSION_NAME"
