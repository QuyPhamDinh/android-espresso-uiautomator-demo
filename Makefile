.PHONY: test app smoke regression accessibility webview lifecycle forms login navigation swipe drag shard-plan

GRADLE ?= ./gradlew
GRADLE_FLAGS ?= -PuseTestOrchestrator=true
ANDROID_SERIAL ?=
SERIAL_FLAG := $(if $(ANDROID_SERIAL),--serial $(ANDROID_SERIAL),)
RUN_TESTS := bash scripts/run-device-tests.sh $(SERIAL_FLAG)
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
# count-based numShards/shardIndex split.
ifeq ($(shell test "$(NUM_SHARDS)" -gt 1 && echo yes),yes)
  SHARD_CLASSES := $(shell test -f "$(SHARD_PLAN)" && python3 scripts/shard_plan.py --plan "$(SHARD_PLAN)" --shard-index $(SHARD_INDEX) 2>/dev/null)
  ifneq ($(strip $(SHARD_CLASSES)),)
    APP_SHARD_FLAGS := -Pandroid.testInstrumentationRunnerArguments.class=$(SHARD_CLASSES)
  else
    APP_SHARD_FLAGS := -Pandroid.testInstrumentationRunnerArguments.numShards=$(NUM_SHARDS) -Pandroid.testInstrumentationRunnerArguments.shardIndex=$(SHARD_INDEX)
  endif
else
  APP_SHARD_FLAGS :=
endif

# PREBUILT_APKS=true installs the APKs from the build job directly with adb and
# runs `am instrument`; it does not restore or require a Gradle build cache.
ifeq ($(PREBUILT_APKS),true)
  APP_RUN := $(RUN_PREBUILT) --module app --num-shards $(NUM_SHARDS) --shard-index $(SHARD_INDEX) --plan "$(SHARD_PLAN)" $(GRADLE_FLAGS)
  LIFECYCLE_BASE := $(RUN_PREBUILT) --module lifecycle-androidTest $(GRADLE_FLAGS)
else
  APP_RUN := $(RUN_TESTS) $(GRADLE) :app:connectedDebugAndroidTest $(GRADLE_FLAGS) $(APP_SHARD_FLAGS)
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
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).SmokeTest

regression:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).RegressionTest

accessibility:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).AccessibilityTest

webview:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).WebViewTest

lifecycle:
	@app_status=0; lifecycle_status=0; \
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).LifecycleTest || app_status=$$?; \
	$(LIFECYCLE_RUN) || lifecycle_status=$$?; \
	if [ $$app_status -ne 0 ]; then exit $$app_status; fi; \
	exit $$lifecycle_status

forms:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).FormsTest

login:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).LoginTest

navigation:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).NavigationTest

swipe:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).SwipeTest

drag:
	$(APP_RUN) -Pandroid.testInstrumentationRunnerArguments.annotation=$(ANN_PKG).DragTest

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
