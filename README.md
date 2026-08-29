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

## Recording a tap in an app that reports none

Most modern apps are built with Jetpack Compose, and **Compose does not emit `TYPE_VIEW_CLICKED`
when a human taps.** Measured against a real third-party app rather than assumed: a single tap
produced 27 `TYPE_WINDOW_CONTENT_CHANGED` events and no click event of any kind. A recorder that
waits for click events therefore saves a ten-tap session as zero steps — which looks exactly like a
broken recorder and is the first thing anyone tries.

Replay handles both kinds of app:

| The app under test | How the tap is captured |
| --- | --- |
| Classic Views | Its own `TYPE_VIEW_CLICKED`, which names the node that handled the click. |
| Compose, Flutter, WebView, anything silent | Reconstructed from the touch itself. |

The reconstruction uses `TouchInteractionController` (API 33+). The service sees the `ACTION_DOWN`,
and the *first* thing it does with it is `requestDelegating()` — which hands the whole gesture back
to the input pipeline untouched, so the app under test receives it as a finger, at the finger's own
timing. Delegating any later does not work: wait for the up event in order to classify the gesture
first and the app is left holding a press that never releases.

That leaves a coordinate, and a coordinate is turned back into an element by
[`hitTest`](domain/src/main/kotlin/com/replay/domain/usecase/HitTest.kt). The naive answer — the
deepest node under the finger — is useless in Compose, where the node carrying the click is a bare
`android.view.View` with no id, no text and no content description, and the words a human would
name it by ("Pickup", "+ Add") live on its *descendants*. So the hit test finds the node that will
handle the tap, then names it after the nearest labelled node inside it, and records the real touch
point as the coordinate fallback.

Touch capture is switched on for the duration of a recording and off again when it stops. It costs
the app under test a little touch latency, which is a fair price while recording and the wrong one
during a replay run, where the app has to behave exactly as it would for a user.

## Status

**Recording and replay both work end to end against a real third-party Compose app.** Verified on
device, not asserted: an order was placed in a sideloaded POS app — mode, customer number, order
type, menu item, size, add-to-cart — and every interaction was saved, with the item reaching the
cart as it would for a human driving the app by hand. Steps resolve by content description or text
where the app exposes one and fall back to the recorded touch point where it does not.

Also working: the floating recording bubble, live step count, pause/resume, case editing, suites,
and a credential vault behind its own port.

Still open: screenshots, assertions (the control is visible but inert rather than silently
pretending), and a recording that survives the process being killed mid-session.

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
whether a QA result is trustworthy is unit-tested without a device. The hit test is pure for the
same reason: the tree shape a Compose app produces is a fixture, not a device.

## Build

```bash
./gradlew build                 # compiles, runs the tests and both architecture guards
./gradlew :app:assembleDebug
./gradlew :domain:test          # the pure logic: recorder, hit test, resolver, runner
```

Replay needs its accessibility service enabled by hand. Note that **`adb install` and
`am force-stop` both clear that grant**, so on a test device:

```bash
adb shell settings put secure enabled_accessibility_services \
  com.replay.app/com.replay.engine.ReplayAccessibilityService
adb shell settings put secure accessibility_enabled 1
```

### Testing the recorder itself

`adb shell input tap` is **injected** input: it bypasses the accessibility input filter entirely, so
it will never exercise touch capture and a recording driven that way stays empty. Exercising the
real path needs a hardware-level touch written to the touchscreen device with `sendevent`, which
needs `adb root`. `settings put system pointer_location 1` is the quickest way to confirm a
synthesised touch is landing where you meant it to.

## Contributing

`main` is protected: it takes changes through a pull request with one approval, and rejects direct
pushes, force pushes and deletion. Clone or fork freely.

## Where the thinking is written down

The reasoning behind a decision is written where the decision lives — in the KDoc above the code
that makes it, next to the measurement that settled it. The architecture rules are enforced by the
build rather than by a document, so start with the Gradle guards and the module graph above.

## Distribution

Google Play rejects accessibility APIs used for non-accessibility purposes, so Replay is intended
for sideloading or enterprise distribution — not the Play Store.
