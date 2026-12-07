.PHONY: test app smoke regression accessibility webview lifecycle forms login navigation swipe drag shard-plan

GRADLE ?= ./gradlew
GRADLE_FLAGS ?= -PuseTestOrchestrator=true
ANDROID_SERIAL ?=
TEST_MODULES ?=
SERIAL_FLAG := $(if $(ANDROID_SERIAL),--serial $(ANDROID_SERIAL),)
MODULES_FLAG := $(if $(TEST_MODULES),--modules $(TEST_MODULES),)
RUN_TESTS := bash scripts/run-device-tests.sh $(SERIAL_FLAG) $(MODULES_FLAG)
RUN_PREBUILT := bash scripts/run-prebuilt-tests.sh $(SERIAL_FLAG)
ANN_PKG := com.wdiodemoapp.testshared

NUM_SHARDS ?= 1
SHARD_INDEX ?= 0
SHARD_PLAN ?= build/shard-plan.json
SHARD_HISTORY ?= build/shard-history
SHARD_CLASSES_FILE ?= app/build/outputs/test-classes.txt
SHARD_API_LEVEL ?=
PREBUILT_APKS ?= false

# Prefer a duration-balanced plan generated from historical JUnit XML. When no
# plan exists (or this shard has no classes), fall back to AndroidJUnitRunner's
# count-based numShards/shardIndex split.  A plan is only valid for the shard
# count it was generated with, so stale plans are ignored.
ifeq ($(shell test "$(NUM_SHARDS)" -gt 1 && echo yes),yes)
  COUNT_SHARD_FLAGS := -Pandroid.testInstrumentationRunnerArguments.numShards=$(NUM_SHARDS) -Pandroid.testInstrumentationRunnerArguments.shardIndex=$(SHARD_INDEX)
  SHARD_CLASSES := $(shell test -f "$(SHARD_PLAN)" && python3 scripts/shard_plan.py --plan "$(SHARD_PLAN)" --shard-index $(SHARD_INDEX) --num-shards $(NUM_SHARDS) 2>/dev/null)
  ifneq ($(strip $(SHARD_CLASSES)),)
    APP_SHARD_FLAGS := -Pandroid.testInstrumentationRunnerArguments.class=$(SHARD_CLASSES)
  else
    APP_SHARD_FLAGS := $(COUNT_SHARD_FLAGS)
  endif
else
  COUNT_SHARD_FLAGS :=
  APP_SHARD_FLAGS :=
endif

# PREBUILT_APKS=true installs the APKs from the build job directly with adb and
# runs `am instrument`; it does not restore or require a Gradle build cache.
ifeq ($(PREBUILT_APKS),true)
  APP_RUN_BASE := $(RUN_PREBUILT) --module app --num-shards $(NUM_SHARDS) --shard-index $(SHARD_INDEX) $(GRADLE_FLAGS)
  APP_RUN := $(APP_RUN_BASE) --plan "$(SHARD_PLAN)"
  # Filtered suites (annotation filters) must not combine the full-suite class
  # plan with `-e annotation`; count-based sharding still applies.
  FILTERED_APP_RUN := $(APP_RUN_BASE)
  LIFECYCLE_BASE := $(RUN_PREBUILT) --module lifecycle-androidTest $(GRADLE_FLAGS)
else
  APP_RUN_BASE := $(RUN_TESTS) $(GRADLE) :app:connectedDebugAndroidTest $(GRADLE_FLAGS)
  APP_RUN := $(APP_RUN_BASE) $(APP_SHARD_FLAGS)
  FILTERED_APP_RUN := $(APP_RUN_BASE) $(COUNT_SHARD_FLAGS)
  LIFECYCLE_BASE := $(RUN_TESTS) $(GRADLE) :lifecycle-androidTest:connectedDebugAndroidTest $(GRADLE_FLAGS)
endif

# The external host mutates the app process, so it runs whole on shard 0 only.
ifeq ($(SHARD_INDEX),0)
  LIFECYCLE_RUN := $(LIFECYCLE_BASE)
else
  LIFECYCLE_RUN := echo "Skipping :lifecycle-androidTest on shard $(SHARD_INDEX) (runs on shard 0 only)"
endif

test:
	@app_status=0; lifecycle_status=0; \
	$(APP_RUN) || app_status=$$?; \
	$(LIFECYCLE_RUN) || lifecycle_status=$$?; \
	if [ $$app_status -ne 0 ]; then exit $$app_status; fi; \
	exit $$lifecycle_status

app:
	$(APP_RUN)

smoke:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).SmokeTest

regression:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).RegressionTest

accessibility:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).AccessibilityTest

webview:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).WebViewTest

lifecycle:
	@app_status=0; lifecycle_status=0; \
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).LifecycleTest || app_status=$$?; \
	$(LIFECYCLE_RUN) || lifecycle_status=$$?; \
	if [ $$app_status -ne 0 ]; then exit $$app_status; fi; \
	exit $$lifecycle_status

forms:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).FormsTest

login:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).LoginTest

navigation:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).NavigationTest

swipe:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).SwipeTest

drag:
	$(FILTERED_APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).DragTest

# Generate build/shard-plan.json from previous JUnit XML results.
# Example: make shard-plan NUM_SHARDS=4 SHARD_API_LEVEL=36
shard-plan:
	@if [ -f app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk ] && [ ! -f "$(SHARD_CLASSES_FILE)" ]; then \
		python3 scripts/list-test-classes.py \
			app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
			--output "$(SHARD_CLASSES_FILE)"; \
	fi
	@classes_arg=""; \
	if [ -f "$(SHARD_CLASSES_FILE)" ]; then \
		classes_arg="--classes-file $(SHARD_CLASSES_FILE)"; \
	fi; \
	python3 scripts/shard_plan.py --history "$(SHARD_HISTORY)" --module app \
		$$classes_arg \
		$(if $(SHARD_API_LEVEL),--api-level $(SHARD_API_LEVEL),) \
		--num-shards $(NUM_SHARDS) --output "$(SHARD_PLAN)" --summary
