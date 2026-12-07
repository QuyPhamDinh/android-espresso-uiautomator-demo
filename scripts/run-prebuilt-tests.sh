#!/usr/bin/env bash
#
# Install prebuilt APKs directly and run instrumentation with `am instrument`.
#
# This is the PREBUILT_APKS=true path used by CI.  It deliberately does not
# invoke Gradle, so a shard never needs the full Gradle build cache that the
# build job used to upload as an artifact.
#
# Results are written in the same layout as scripts/run-device-tests.sh:
#
#   build/device-test-results/<run>/<module>/xml/<device>/TEST-<module>.xml
#
# The Makefile also passes Gradle-style -Pandroid.testInstrumentationRunnerArguments.*
# flags (suite filters, orchestrator opt-in), which are translated to -e args.

set -euo pipefail

adb_bin=${ADB:-$(command -v adb || printf '%s' "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}/platform-tools/adb")}
serial=${ANDROID_SERIAL:-}
module=""
num_shards=1
shard_index=0
plan=""
orchestrator=false
results_root="build/device-test-results"
runner="androidx.test.runner.AndroidJUnitRunner"
app_apk="app/build/outputs/apk/debug/app-debug.apk"
test_apk=""
host_apk=""
orchestrator_dir=""
user_args=()

usage() {
    cat >&2 <<'EOF'
Usage: scripts/run-prebuilt-tests.sh [options] [gradle-style -P args]

Options:
  --serial <serial>          Target device (or set ANDROID_SERIAL)
  --module <name>            app | lifecycle-androidTest
  --num-shards <n>           Fallback count-based shard count
  --shard-index <i>          Fallback count-based shard index
  --plan <file>              Duration-balanced shard plan from scripts/shard_plan.py
  --orchestrator             Install AndroidX Test Orchestrator APKs if present
  --results-dir <dir>        Results root (default build/device-test-results)
  --app-apk <path>           App APK
  --test-apk <path>          Instrumentation test APK
  --host-apk <path>          Lifecycle host APK (lifecycle module only)
  --orchestrator-dir <dir>   Directory containing orchestrator/test-services APKs
  --runner <class>           Instrumentation runner class
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --serial)
            serial=$2
            shift 2
            ;;
        --module)
            module=$2
            shift 2
            ;;
        --num-shards)
            num_shards=$2
            shift 2
            ;;
        --shard-index)
            shard_index=$2
            shift 2
            ;;
        --plan)
            plan=$2
            shift 2
            ;;
        --orchestrator)
            orchestrator=true
            shift
            ;;
        --no-orchestrator)
            orchestrator=false
            shift
            ;;
        --results-dir)
            results_root=$2
            shift 2
            ;;
        --app-apk)
            app_apk=$2
            shift 2
            ;;
        --test-apk)
            test_apk=$2
            shift 2
            ;;
        --host-apk)
            host_apk=$2
            shift 2
            ;;
        --orchestrator-dir)
            orchestrator_dir=$2
            shift 2
            ;;
        --runner)
            runner=$2
            shift 2
            ;;
        --build-cache)
            shift
            ;;
        -PuseTestOrchestrator=true)
            orchestrator=true
            shift
            ;;
        -PuseTestOrchestrator=false)
            orchestrator=false
            shift
            ;;
        -Pandroid.testInstrumentationRunnerArguments.*)
            payload=${1#-Pandroid.testInstrumentationRunnerArguments.}
            key=${payload%%=*}
            value=${payload#*=}
            user_args+=("$key" "$value")
            shift
            ;;
        -P*)
            # Other Gradle properties are irrelevant without Gradle.
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            printf 'error: unknown argument: %s\n' "$1" >&2
            usage
            exit 2
            ;;
    esac
done

if [[ -z "$module" ]]; then
    printf 'error: --module is required\n' >&2
    usage
    exit 2
fi

case "$module" in
    app)
        test_apk=${test_apk:-app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk}
        test_package="com.wdiodemoapp.test"
        target_package="com.wdiodemoapp"
        orchestrator_dir=${orchestrator_dir:-app/build/outputs/androidTestUtil}
        ;;
    lifecycle-androidTest)
        test_apk=${test_apk:-lifecycle-androidTest/build/outputs/apk/androidTest/debug/lifecycle-androidTest-debug-androidTest.apk}
        host_apk=${host_apk:-lifecycle-androidTest/build/outputs/apk/debug/lifecycle-androidTest-debug.apk}
        test_package="com.wdiodemoapp.lifecycle.host.test"
        target_package="com.wdiodemoapp.lifecycle.host"
        orchestrator_dir=${orchestrator_dir:-lifecycle-androidTest/build/outputs/androidTestUtil}
        ;;
    *)
        printf 'error: unsupported module: %s\n' "$module" >&2
        exit 2
        ;;
esac

if [[ -z "$serial" ]]; then
    serial=$("$adb_bin" devices | awk '$2 == "device" { print $1; exit }')
fi
if [[ -z "$serial" ]]; then
    printf 'error: no connected device found; set ANDROID_SERIAL\n' >&2
    exit 2
fi

original_font_scale=$("$adb_bin" -s "$serial" shell settings get system font_scale 2>/dev/null | tr -d '\r' || true)
restore_font_scale() {
    [[ -n "${original_font_scale:-}" ]] || return 0
    if [[ "$original_font_scale" == "null" ]]; then
        "$adb_bin" -s "$serial" shell settings delete system font_scale >/dev/null 2>&1 || true
    else
        "$adb_bin" -s "$serial" shell settings put system font_scale "$original_font_scale" >/dev/null 2>&1 || true
    fi
}
trap restore_font_scale EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

device_api=$("$adb_bin" -s "$serial" shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r' || true)

install_apk() {
    local apk=$1
    if [[ ! -f "$apk" ]]; then
        printf 'error: APK not found: %s\n' "$apk" >&2
        exit 1
    fi
    if ! "$adb_bin" -s "$serial" install -r -t "$apk" >/dev/null; then
        printf 'error: failed to install %s\n' "$apk" >&2
        exit 1
    fi
}

# API 30+ package visibility requires --force-queryable for the orchestrator
# and test-services APKs to see the target instrumentation.
install_util_apk() {
    local apk=$1
    local options=()
    if [[ "$device_api" =~ ^[0-9]+$ && "$device_api" -ge 30 ]]; then
        options+=(--force-queryable)
    fi
    if [[ ! -f "$apk" ]]; then
        printf 'error: APK not found: %s\n' "$apk" >&2
        exit 1
    fi
    if ! "$adb_bin" -s "$serial" install "${options[@]}" -r -t "$apk" >/dev/null; then
        printf 'error: failed to install %s\n' "$apk" >&2
        exit 1
    fi
}

shell_quote() {
    local value=$1
    printf "'%s'" "$(printf '%s' "$value" | sed "s/'/'\\\\''/g")"
}

install_apk "$app_apk"
if [[ -n "$host_apk" ]]; then
    install_apk "$host_apk"
fi
install_apk "$test_apk"

args=()
has_class=false
has_annotation=false
has_artifact_run_id=false
has_listener=false
for ((index = 0; index < ${#user_args[@]}; index += 2)); do
    key=${user_args[index]}
    value=${user_args[index + 1]}
    [[ "$key" == "class" ]] && has_class=true
    [[ "$key" == "annotation" ]] && has_annotation=true
    [[ "$key" == "artifactRunId" ]] && has_artifact_run_id=true
    [[ "$key" == "listener" ]] && has_listener=true
    args+=(-e "$key" "$value")
done

# AndroidJUnitRunner's raw output has no per-test timing, so install the
# listener that writes timings for the shard-history cache.
if [[ "$has_listener" == false ]]; then
    args+=(-e listener com.wdiodemoapp.testshared.TimingRunListener)
fi

mkdir -p "$results_root"
run_dir=$(mktemp -d "$results_root/$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
run_id=${run_dir##*/}
log="$run_dir/$module/instrumentation.log"
xml_dir="$run_dir/$module/xml/$serial"
mkdir -p "$xml_dir"

# A full-suite class plan must not be combined with an annotation filter:
# `-e class` and `-e annotation` intersect, so a filtered suite could end up
# with zero tests on some shards.  Filtered runs fall back to count-based
# sharding below.  The plan is also ignored when there is only one shard, so a
# stale multi-shard plan cannot silently omit half the suite.
if [[ "$has_class" == false && "$has_annotation" == false &&
    "$num_shards" -gt 1 && -n "$plan" && -f "$plan" ]]; then
    shard_classes=$(python3 scripts/shard_plan.py \
        --plan "$plan" \
        --shard-index "$shard_index" \
        --num-shards "$num_shards" 2>/dev/null || true)
    if [[ -n "$shard_classes" ]]; then
        args+=(-e class "$shard_classes")
    fi
fi

if [[ "$has_class" == false && -z "${shard_classes:-}" && "$num_shards" -gt 1 ]]; then
    args+=(-e numShards "$num_shards" -e shardIndex "$shard_index")
fi

if [[ "$has_artifact_run_id" == false ]]; then
    args+=(-e artifactRunId "$run_id")
fi
args+=(-e additionalTestOutputDir "/sdcard/Android/data/$target_package/files")

if [[ "$orchestrator" == true ]]; then
    installed_orchestrator=false
    for apk in "$orchestrator_dir"/*.apk; do
        if [[ -f "$apk" ]]; then
            install_util_apk "$apk"
            installed_orchestrator=true
        fi
    done
    if [[ "$installed_orchestrator" == true ]]; then
        args+=(-e clearPackageData true)
    else
        printf 'warning: no orchestrator APKs in %s; running without orchestration\n' \
            "$orchestrator_dir" >&2
        orchestrator=false
    fi
fi

printf 'Running %s on %s (run %s)\n' "$module" "$serial" "$run_id"
printf '  %s\n' "$test_package/$runner"

local_timings="$run_dir/$module/timings.jsonl"
local_retries="$run_dir/$module/retries.log"
# Give the diagnostic lines room to survive a noisy emulator log buffer.
"$adb_bin" -s "$serial" logcat -G 64M >/dev/null 2>&1 ||
    "$adb_bin" -s "$serial" logcat -G 16M >/dev/null 2>&1 || true
"$adb_bin" -s "$serial" logcat -c >/dev/null 2>&1 || true

started_epoch=$(python3 -c 'import time; print(time.time())')
set +e
if [[ "$orchestrator" == true ]]; then
    # The orchestrator is a separate instrumentation and must be launched
    # through the test-services shell executor (see the AndroidX docs).
    orchestrator_cmd='CLASSPATH=$(pm path androidx.test.services) app_process / androidx.test.services.shellexecutor.ShellMain am instrument -w -r'
    orchestrator_cmd+=" $(shell_quote "-e") $(shell_quote "targetInstrumentation") $(shell_quote "$test_package/$runner")"
    # args holds `-e key value` triplets; quote each element on its own so the
    # loop never reads past the end of the array.
    for arg in "${args[@]}"; do
        orchestrator_cmd+=" $(shell_quote "$arg")"
    done
    orchestrator_cmd+=" $(shell_quote "androidx.test.orchestrator/.AndroidTestOrchestrator")"
    "$adb_bin" -s "$serial" shell "$orchestrator_cmd" >"$log" 2>&1
else
    "$adb_bin" -s "$serial" shell am instrument -w -r "${args[@]}" "$test_package/$runner" \
        >"$log" 2>&1
fi
adb_status=$?
set -e
total_time=$(python3 -c "import time; print(max(0.0, time.time() - $started_epoch))")

cat "$log"

# TimingRunListener logs one JSON line per test and FlakeRule logs retry
# attempts; the raw logcat view keeps the messages intact (the leading
# "beginning of ..." lines are ignored by the parsers).
"$adb_bin" -s "$serial" logcat -d -b main -v raw -s TimingRunListener:I \
    >"$local_timings" 2>/dev/null || true
"$adb_bin" -s "$serial" logcat -d -b main -v raw -s FlakeRule:W \
    >"$local_retries" 2>/dev/null || true

parser_status=0
timing_args=(--total-time "$total_time")
if [[ -f "$local_timings" ]]; then
    timing_args+=(--timings "$local_timings")
fi
if [[ -f "$local_retries" ]]; then
    timing_args+=(--retries "$local_retries")
fi
python3 scripts/am_instrument_to_junit.py \
    --input "$log" \
    --output "$xml_dir/TEST-$module.xml" \
    --device "$serial" \
    "${timing_args[@]}" || parser_status=$?

remote_artifacts="/sdcard/Android/data/$target_package/files/failures/$run_id"
artifact_destination="$run_dir/$module/devices/$serial"
mkdir -p "$artifact_destination"
"$adb_bin" -s "$serial" pull "$remote_artifacts" "$artifact_destination" >/dev/null 2>&1 || true
"$adb_bin" -s "$serial" shell rm -rf "$remote_artifacts" >/dev/null 2>&1 || true

test_status=0
if [[ "$adb_status" -ne 0 || "$parser_status" -ne 0 ]]; then
    test_status=1
fi
if [[ -f "$xml_dir/TEST-$module.xml" ]] &&
    grep -qE '<failure|<error' "$xml_dir/TEST-$module.xml"; then
    test_status=1
fi

printf 'Results: %s\n' "$run_dir"
exit "$test_status"
