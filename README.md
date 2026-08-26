# Replay

An on-device Android QA automation tool.

A QA engineer starts a recording, uses some *other* app on the phone, and stops. The session is
saved as a **test case**: an ordered list of UI actions with resilient element selectors. Cases
replay unattended and produce a pass/fail report.

No code, no YAML, no CLI, no adb, no backend. Everything happens on the phone.

- Recording observes the foreground app's node tree through an `AccessibilityService`.
- Replay injects **real touches** via `dispatchGesture` — not `performAction(ACTION_CLICK)`, which
  bypasses touch listeners and would let an app pass a replay a human could not perform.
- The device is not rooted, and we do not own the source of the apps under test.

## Status

**M1 complete — the walking skeleton walks.** A tap recorded in another app is mapped off
`AccessibilityNodeInfo` inside `:engine`, normalised by a pure use case, stored in Room, and
replayed onto a cold-started app, producing a report.

Verified on device rather than asserted: Clock was parked on the Alarm tab and force-stopped, the
case was replayed, and Clock ended on Timer — so the injected tap demonstrably landed. The step
resolved `ByResourceId` at confidence 1.0.

Still hollow by design: no overlay bubble (M2, behind a spike), no screenshots, no suites, and a
plaintext credential vault behind the right port. Each is recorded with its reasoning in
[`REPLAY.md`](REPLAY.md).

## Architecture

```
:app
 └─> :feature:cases      :feature:recording      :feature:execution
      └─> :core:designsystem      :data      :engine
           └─> :domain
                └─> :core:common
```

Two rules are enforced by the build rather than by review:

- `:domain` is a pure Kotlin module. A Gradle task fails the build the moment an Android artifact
  reaches its compile classpath.
- Replay has no `INTERNET` permission, and a build check fails if one appears. There is no
  networking dependency in the version catalog either.

`:engine` is separate from `:data` because this app has two external worlds, not one — Room and the
filesystem, and the accessibility framework. Every `AccessibilityNodeInfo` lives and dies inside
`:engine`, so node-recycling discipline exists in exactly one file.

The judgement all lives in `:domain` as pure functions — which element a step means, whether a
weaker match still counts, whether a step passed, healed or failed — so the behaviour that decides
whether a QA result is trustworthy is unit-tested without a device.

## Build

```bash
./gradlew build                 # compiles, runs the tests and both architecture guards
./gradlew :app:assembleDebug
./gradlew :domain:test          # the pure logic: recorder, resolver, runner
```

Replay needs its accessibility service enabled by hand. Note that **`adb install` and
`am force-stop` both clear that grant**, so on a test device:

```bash
adb shell settings put secure enabled_accessibility_services \
  com.replay.app/com.replay.engine.ReplayAccessibilityService
adb shell settings put secure accessibility_enabled 1
```

## Where the thinking is written down

[`REPLAY.md`](REPLAY.md) is the source of truth: the product definition, the architecture rules and
why they hold, the milestone plan with its gates, a decision log, a progress log, and a list of
gotchas found the hard way. It is worth reading before the code.

## Distribution

Google Play rejects accessibility APIs used for non-accessibility purposes, so Replay is intended
for sideloading or enterprise distribution — not the Play Store.
