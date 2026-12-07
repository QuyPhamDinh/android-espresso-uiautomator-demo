#!/usr/bin/env bash
set -eu

usage() {
    printf 'Usage: %s [--serial <adb-serial>] [--modules <module[,module...]>] <command...>\n' "$0" >&2
}

modules_flag=
while [[ $# -gt 0 ]]; do
    case "${1:-}" in
        --serial)
            if [[ $# -lt 2 || -z "${2:-}" ]]; then
                usage
                exit 2
            fi
            export ANDROID_SERIAL=$2
            shift 2
            ;;
        --modules)
            if [[ $# -lt 2 || -z "${2:-}" ]]; then
                usage
                exit 2
            fi
            modules_flag=$2
            shift 2
            ;;
        --)
            shift
            break
            ;;
        *)
            break
            ;;
    esac
done

if [[ -n "${ANDROID_SERIAL:-}" ]]; then
    export ANDROID_SERIAL
fi

gradle_args=("$@")
if [[ ${#gradle_args[@]} -eq 0 ]]; then
    usage
    exit 2
fi

mkdir -p build/device-test-results
run_dir=$(mktemp -d "build/device-test-results/$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
run_id=${run_dir##*/}
printf 'Device test results: %s\n' "$run_dir"

# Preserve existing device settings if instrumentation exits before FontScaleRule can restore them.
sdk_dir=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}
adb_bin=${ADB:-$(command -v adb || printf '%s' "$sdk_dir/platform-tools/adb")}
snapshot_count=0

restore_font_scales() {
    for (( index = 0; index < snapshot_count; index++ )); do
        serial=${serials[index]}
        original=${font_scales[index]}
        current=$("$adb_bin" -s "$serial" shell settings get system font_scale) || continue
        current=${current//$'\r'/}
        [[ "$current" != "$original" ]] || continue

        if [[ "$original" == null ]]; then
            "$adb_bin" -s "$serial" shell settings delete system font_scale ||
                printf 'Could not restore the font scale on %s\n' "$serial" >&2
        else
            "$adb_bin" -s "$serial" shell settings put system font_scale "$original" ||
                printf 'Could not restore the font scale on %s\n' "$serial" >&2
        fi
    done
}

if [[ -x "$adb_bin" ]]; then
    while read -r serial state _; do
        [[ "$state" == device ]] || continue
        [[ -z "${ANDROID_SERIAL:-}" || "$serial" == "$ANDROID_SERIAL" ]] || continue
        original=$("$adb_bin" -s "$serial" shell settings get system font_scale) || continue
        original=${original//$'\r'/}
        [[ "$original" == null || "$original" =~ ^[0-9]+([.][0-9]+)?$ ]] || continue
        serials[snapshot_count]=$serial
        font_scales[snapshot_count]=$original
        snapshot_count=$((snapshot_count + 1))
    done < <("$adb_bin" devices)
fi

trap restore_font_scales EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Discover modules that actually contain instrumentation tests, so the runner is not
# tied to this repository's current module names.
discover_test_modules() {
    local module token found=0
    if [[ -f settings.gradle.kts ]]; then
        while IFS= read -r token; do
            [[ -n "$token" ]] || continue
            module=${token#:}
            module=$(printf '%s' "$module" | tr ':' '/')
            if [[ -d "$module/src/androidTest" ]]; then
                printf '%s\n' "$module"
                found=1
            fi
        done < <(
            grep -oE 'include[[:space:]]*\([^)]*\)' settings.gradle.kts |
                grep -oE '"[^"]+"' |
                tr -d '"'
        )
    fi
    if [[ "$found" -eq 0 ]]; then
        # Supports nested Gradle paths (:feature:auth -> feature/auth) without
        # needing to parse every possible settings.gradle.kts syntax.
        while IFS= read -r module; do
            module=${module#./}
            module=${module%/src/androidTest}
            printf '%s\n' "$module"
        done < <(find . -type d -name build -prune -o -type d -path '*/src/androidTest' -print | sort)
    fi
}

modules=()
add_module() {
    local candidate=${1#:} existing
    candidate=$(printf '%s' "$candidate" | tr ':' '/')
    [[ -n "$candidate" ]] || return 0
    for existing in ${modules[@]+"${modules[@]}"}; do
        [[ "$existing" == "$candidate" ]] && return 0
    done
    modules+=("$candidate")
}

requested_modules=${modules_flag:-${TEST_MODULES:-}}
if [[ -n "$requested_modules" ]]; then
    IFS=',' read -r -a requested <<< "$requested_modules"
    for module in "${requested[@]}"; do
        add_module "$module"
    done
else
    for arg in "${gradle_args[@]}"; do
        # :app:connectedDebugAndroidTest -> app
        # :feature:auth:connectedDebugAndroidTest -> feature/auth
        if [[ "$arg" =~ ^:([A-Za-z0-9_.:-]+):[^:]+$ ]]; then
            add_module "${BASH_REMATCH[1]}"
        fi
    done
    if [[ ${#modules[@]} -eq 0 ]]; then
        while IFS= read -r module; do
            add_module "$module"
        done < <(discover_test_modules)
    fi
fi

if [[ ${#modules[@]} -eq 0 ]]; then
    printf 'No instrumentation test modules detected; skipping artifact collection\n' >&2
fi

gradle_status=0
"${gradle_args[@]}" -Pandroid.enableAdditionalTestOutput=true \
    "-Pandroid.testInstrumentationRunnerArguments.artifactRunId=$run_id" || gradle_status=$?

collection_status=0
for module in ${modules[@]+"${modules[@]}"}; do
    for artifacts in "$module"/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/*/failures/"$run_id"; do
        [ -d "$artifacts" ] || continue
        device_dir=${artifacts%/failures/*}
        destination=$run_dir/$module/devices/${device_dir##*/}
        if ! mkdir -p "$destination" || ! cp -R "$artifacts/." "$destination"; then
            printf 'Could not archive failure artifacts from %s\n' "$device_dir" >&2
            collection_status=1
        fi
    done

    if [ -d "$module/build/reports/androidTests/connected" ]; then
        mkdir -p "$run_dir/$module/html"
        cp -R "$module/build/reports/androidTests/connected/." "$run_dir/$module/html" || collection_status=1
    fi

    if [ -d "$module/build/outputs/androidTest-results/connected" ]; then
        mkdir -p "$run_dir/$module/xml"
        cp -R "$module/build/outputs/androidTest-results/connected/." "$run_dir/$module/xml" || collection_status=1
    fi
done

if [ "$gradle_status" -ne 0 ]; then
    exit "$gradle_status"
fi
exit "$collection_status"
