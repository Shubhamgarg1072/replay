# REPLAY — Build Prompt & Progress Tracker

> **This file is the single source of truth for the project.**
> Keep it at the repo root. Every session starts by reading it and ends by updating it.

---

## HOW TO USE THIS FILE

**To the agent reading this:** you are the principal Android engineer on this project.

At the **start** of every session:
1. Read this entire file.
2. Read the "Progress log" and "Open decisions" sections to find where we left off.
3. Find the first unchecked task in the current milestone. Confirm with me what you're about to do in one or two sentences, then start.
4. If the current milestone's gate is already met, tell me and propose moving to the next one.

At the **end** of every session, or whenever you complete a task:
1. Tick the completed checkboxes.
2. Append a dated entry to the "Progress log" with what changed and what broke.
3. Record any new decision in "Decision log" and any new trap in "Gotchas found".
4. If you discovered something that invalidates a plan in this file, **edit the plan** — do not silently work around it.

**Rules of engagement:**
- Push back if a task in this file is wrong. Say so before building it.
- Prefer the simpler design that meets the constraints. If you see one, argue for it first.
- One module per session. Commit at every green build.
- Never mark a task done if it isn't verified by a test or by me running it on a device.
- If you need a decision from me, stop and ask. Don't guess and continue.

---

## 1. PRODUCT

**Replay** is an on-device Android QA automation tool.

A QA engineer starts a recording session, manually uses some *other* Android app, and stops. The session is saved as a **test case**: an ordered list of UI actions with resilient element selectors. Cases can be replayed individually or as a **suite**, unattended, producing a pass/fail report.

- Recording uses an `AccessibilityService` to observe the foreground app's node tree and events.
- Replay uses `AccessibilityService.dispatchGesture()` to inject real touches.
- The device is **not rooted**. We do **not** own the source of the apps under test.
- Users are manual QA engineers, not developers. No code, no YAML, no CLI. Everything on the phone.

**Non-goals for v1:** cloud sync, parallel multi-device execution, CI integration, any LLM/agent layer, recording from Canvas-drawn or Flutter apps without semantics enabled.

---

## 2. TECH CONSTRAINTS

- Kotlin, minSdk 26, targetSdk current.
- Jetpack Compose for all UI, **including the floating overlay**.
- Clean Architecture, strictly layered, enforced by Gradle module boundaries.
- Coroutines + Flow. No RxJava, no LiveData.
- Room for persistence, DataStore for settings, Hilt for DI.
- Fully on-device. No backend. No adb dependency in v1.
- Test cases must export/import as plain JSON so teams can commit them to git.

---

## 3. ARCHITECTURE

### Module graph

```
:app
 └─> :feature:cases      :feature:recording      :feature:execution
      └─> :core:designsystem      :data      :engine
           └─> :domain
                └─> :core:common
```

| Module | Responsibility |
|---|---|
| `:app` | Hilt wiring, navigation host, manifest, the only module that sees both interfaces and implementations |
| `:feature:cases` | Test case list, case detail, step editor |
| `:feature:recording` | Overlay bubble, recording session control, assertion picker |
| `:feature:execution` | Run progress, suites, run reports |
| `:core:designsystem` | Compose theme, semantic tokens, shared components |
| `:data` | Room, file storage, JSON export/import |
| `:engine` | AccessibilityService, gesture dispatch, tree capture, app inventory |
| `:domain` | Pure Kotlin. Models, use cases, repository/port interfaces |
| `:core:common` | Dispatchers, Result type, logging |

### The rules that must hold

1. **Feature modules never depend on `:data` or `:engine`.** They depend on `:domain` only. `:app` binds implementations via Hilt.
2. **`:domain` is a pure Kotlin module** — `kotlin("jvm")`, not the Android plugin. Add a convention-plugin check that fails the build if an Android dependency is added to it.
3. **No Android framework type crosses into `:domain`.** `AccessibilityNodeInfo`, `AccessibilityEvent`, `View`, `Context`, `Bundle` are mapped to pure Kotlin types at the `:engine` boundary and never escape it.
4. **Every layer boundary crosses through an interface owned by the inner layer.**
5. **One immutable `UiState` per screen** exposed as `StateFlow`; events flow back as a sealed interface.
6. **No exceptions cross layer boundaries.** Use a domain-level sealed error type.

### Why `:engine` exists separately from `:data`

This app has two external worlds, not one. Room and the filesystem are `:data`. The Android accessibility framework — reading foreign UI trees, injecting gestures, listing installed apps — is `:engine`. Both implement `:domain` interfaces; neither knows the other exists.

Critically, **every `AccessibilityNodeInfo` lives and dies inside `:engine`**. Recycling discipline stays in one module instead of smeared across the codebase.

### Compose conventions

```kotlin
// Stateless — previewable and screenshot-testable from fixture state
@Composable
fun CasesScreen(state: CasesUiState, onEvent: (CasesEvent) -> Unit)

// Thin stateful wrapper — the only thing that touches Hilt
@Composable
fun CasesRoute(vm: CasesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    CasesScreen(state, vm::onEvent)
}
```

**Stability trap:** domain models live in a module with no Compose compiler applied, so the compiler treats them as unstable and over-recomposes. Fix with *both*:
- `kotlinx-collections-immutable` for any `List` inside a `UiState`
- a `stability_config.conf` listing the domain package, wired via `stabilityConfigurationFile`

Without this a 50-step editor visibly stutters.

### What not to do

Do not split `:data` into `:data:local` / `:data:remote` / `:data:repository`. Do not create a module per screen. Do not add `:core:navigation` / `:core:model` / `:core:testing` on day one. Eight modules is right for a team of two or three.

Shared config goes in `build-logic` convention plugins (`replay.android.feature`, `replay.jvm.domain`). Dependencies in a version catalog.

---

## 4. DOMAIN MODEL

Pure Kotlin. Sealed hierarchies where variants differ structurally — not enums with nullable fields.

```
TestCase   id, name, tags[], targetPackage, precondition, steps[]
           recordedOn { appVersion, widthPx, heightPx, density, api, locale }

Step       index, action, selector, fallbackCoords, waitStrategy,
           isOptional, screenshotRef

Action     Tap | LongPress | Swipe | TypeText | KeyPress | Wait | Assert | LaunchApp

Selector   resourceId?, contentDesc?, text?, className?, siblingIndex?,
           ancestorPath?, normalizedBounds

Assertion  ElementVisible | ElementAbsent | TextMatches | ScreenshotMatches

UiNode     className, resourceId?, contentDesc?, text?, bounds,
           isClickable, isScrollable, isEditable, children[]
UiTree     root: UiNode, packageName, capturedAt

Suite      id, name, orderedCaseIds[], stopOnFailure, retries, setupFlow?

RunResult  id, target, startedAt, device, status, stepResults[]
StepResult stepIndex, status, resolvedBy, confidence, durationMs,
           screenshotRef?, error?

Status     PASSED | FAILED | HEALED | SKIPPED
```

`HEALED` = the step matched, but not by its primary identifier.

---

## 5. SUBSYSTEMS

For each, the design must specify: owning module, public interface, threading model, failure modes.

| # | Subsystem | Module | Core problem |
|---|---|---|---|
| A | Capture | `:engine` | Event backpressure during fast scrolls; `AccessibilityNodeInfo` recycling; service is an OS entry point that outlives every Activity — how does it get dependencies and reach the app? |
| B | Normalization | `:domain` | Raw events → Steps. Debounce scroll bursts into one swipe, coalesce per-character text into one type action, build a Selector, pick a wait strategy. **Pure. Fully unit-testable. The most important testable surface in the app.** |
| C | Selector resolution | `:domain` | Score every node in a live `UiTree` against a `Selector`; return best match + confidence, or fail. Pure function. Weights are configurable data, not hardcoded constants. |
| D | Runner | `:engine` + `:domain` | Foreground service, resumable state machine, progress as a Flow the UI attaches/detaches from freely, abortable, survives process death mid-suite. **Never a fixed sleep** — settle detection only. |
| E | Overlay | `:feature:recording` | Compose in a `WindowManager` overlay has no `LifecycleOwner`, `ViewModelStoreOwner`, or `SavedStateRegistryOwner`. Must be hand-rolled and attached via `setViewTree*Owner`. |
| F | State reset | `:engine` | Without adb we cannot clear another app's data. Ship a per-suite recorded setup flow; design the seam so an optional adb-over-wifi companion drops in later without touching the Runner. |

---

## 6. MILESTONES

Build **vertically**, not layer by layer. M1 is a walking skeleton that touches every module thinly — that kills integration risk permanently.

### M0 — Spikes (throwaway code, separate scratch project)

Gate: **node dumps from real apps show usable identifiers**

- [ ] **Spike 1 — visibility.** AccessibilityService that dumps `getRootInActiveWindow()` to JSON for any foreground app. Per node: className, viewIdResourceName, contentDescription, text, bounds, isClickable, isScrollable, isEditable, childCount, sibling index. Also log every `AccessibilityEvent`. Correct node recycling. Analysis script printing: node count, tree depth, % of clickable nodes with a resource id, with a content description, with text only, with none of the three.
- [ ] Dump each golden app on ≥5 screens (list, form, WebView).
- [ ] **Spike 2 — injection.** Hardcoded `dispatchGesture` tap / long press / slow swipe / fling with `GestureResultCallback` logging. Find-node-by-text then tap its bounds centre. Same lookup but via `performAction(ACTION_CLICK)` for comparison. Text entry via `ACTION_SET_TEXT` vs key events. Latency timestamps.
- [ ] **Spike 3 — Compose overlay.** `TYPE_APPLICATION_OVERLAY` hosting a `ComposeView` from a foreground service. Hand-rolled lifecycle owners. Collapsed/expanded animated states. Draggable with edge snap. Non-focus-stealing, touches pass through. A timer that keeps ticking while another app is foreground. Clean teardown, no leaks.
- [ ] Write the three findings reports into section 9 of this file.

### M1 — Walking skeleton

Gate: **one tap recorded, persisted, and replayed on a real device**

- [x] `build-logic` convention plugins + version catalog + `settings.gradle.kts`
- [x] All 8 modules created empty with correct dependency direction
- [x] Build fails if `:domain` gains an Android dependency (verify by trying it)
- [x] Minimal domain: `TestCase`, `Step`, `Action.Tap`, `Selector`, `UiNode`, `UiTree`
- [x] `:engine` accessibility service declared and enable-able
- [x] `:engine` captures one tree, maps to `UiNode`, no leak
- [x] `:data` persists one `TestCase` in Room
- [x] `:engine` dispatches one tap from a persisted `Step`
- [x] Trivial Compose screen: record button, case list, play button
- [x] **End-to-end on device: record a tap in a golden app, kill the app, replay it**
      — verified on an emulator against Clock: parked on the Alarm tab, force-stopped, replayed,
      ended on Timer. Run #3 Passed, step resolved `ByResourceId` at confidence 1.0.

### M2 — Full recorder

Gate: **normalization unit-tested against real fixture trees**

- [ ] All `Action` variants modelled
- [ ] Capture pipeline with backpressure handling
- [ ] Normalization: scroll debounce, text coalescing, wait strategy
- [ ] Fixture `UiTree` corpus committed from spike 1 dumps
- [ ] Normalization test suite, high coverage, zero Android deps
- [x] Overlay bubble with start / pause / add-assertion / stop — assertion picker still inert (M2)
- [ ] Step editor: reorder, delete, edit wait, mark optional
- [ ] Screenshot capture per step + storage decision implemented

### M3 — Resolver and healing (**this is the real product**)

Gate: **a case recorded on app version N replays on version N+1**

- [ ] Selector scoring function, weights as configurable data
- [ ] Confidence score + `resolvedBy` reporting
- [ ] Coordinate fallback path
- [ ] `HEALED` status wired end to end
- [ ] **Re-record a single step** (highest-value feature — build it here, not later)
- [ ] Resolver test suite against two versions of a golden app

### M4 — Runner and suites

Gate: **a 4-case suite runs to completion with the screen off**

- [ ] Foreground service runner with ongoing notification
- [ ] Resumable state machine, abortable
- [ ] Settle detection (content-changed quiescence, never `sleep`)
- [ ] Retries, stop-on-failure, continue-on-fail per step
- [ ] Suite model + per-suite recorded setup flow (state reset)
- [ ] Seam for a future adb companion, unused but designed
- [ ] Process-death recovery behaviour defined and tested

### M5 — Reports and portability

Gate: **a case exported on one device replays on another**

- [ ] Run report: per-step timeline, failure expansion, screenshot at failure
- [ ] "Accept and heal" and "re-record this step" from the report
- [ ] JSON export/import, human-readable and diffable
- [ ] Device profile mismatch warnings on import

### M6 — Design system integration

Gate: **no feature module contains a hardcoded colour or dimension**

- [x] `:core:designsystem` with semantic tokens (`ReplayTheme.colors.statusFailed`)
- [x] Shared components: status pill, step row, selector chip w/ confidence, device badge, empty state, bubble
- [ ] Compose stability config applied and verified with compiler metrics
- [x] All screens rebuilt on tokens
- [ ] Screenshot tests from fixture `UiState`

---

## 7. GOLDEN APPS

Three real apps, frozen APK versions, kept locally. Used from M1 onward as the regression corpus.

| Slot | App | Version | Why |
|---|---|---|---|
| Compose-based | _TBD_ | | Modern UI, testTag availability |
| Classic XML | _TBD_ | | Resource-id rich |
| WebView-heavy | _TBD_ | | Worst-case selector quality |

Also keep **two versions of one app** — that is how M3 healing gets tested for real.

---

## 8. DECISION LOG

Append an entry per decision. Never delete; supersede.

| # | Date | Decision | Rationale | Status |
|---|---|---|---|---|
| 1 | | Multi-module by hybrid layer+feature, 8 modules | Team of 2–3; more modules means more `build.gradle` churn than benefit | accepted |
| 2 | | `:engine` separate from `:data` | Two distinct external worlds; contains node recycling | accepted |
| 3 | 2026-08-26 | App-scoped singleton `AccessibilityBridge`; the service publishes itself on connect | Same process, so a bound service adds a connection lifecycle to every caller for nothing. A persisted event log survives process death, which M4's suite resume needs — but that belongs in `RunRepository`, not in the capture path | accepted |
| 4 | 2026-08-26 | Normalization runs live, and steps are written to the case on every interaction | Interactions carry `UiNode`s mapped while the native nodes were valid, so batching raw events means either holding native nodes or mapping anyway. And the step count has to be visible *during* recording — a QA engineer who cannot see a tap register only finds out after the session | accepted |
| 5 | | | Screenshot storage: Room blobs vs internal files with paths in Room | **open** — no screenshots captured yet; `ScreenshotRef` already models a path, so the seam favours files |
| 6 | | | Compose vs plain View for the overlay — settle with spike 3 evidence | **open** — M1 ships no overlay; the recording control is the notification plus an in-app status bar |
| 7 | 2026-08-26 | A coordinate fallback is reported `HEALED`, not `PASSED` | A coordinate tap can land on a different element after a layout change. Reporting it as a plain pass hides exactly the failure the status exists to surface; `resolvedBy = ByCoordinates` and `confidence = 0.3` say which kind of heal it was | accepted |
| 8 | 2026-08-26 | Steps are one JSON column on the case row, not a child table | Steps are only ever read, written and reordered as a whole — no query anywhere asks for steps across cases — so a child table buys join cost and a renumbering transaction per edit. It also makes the row and the M5 JSON export the same bytes | accepted |
| 9 | 2026-08-26 | A scroll within 800 ms of a tap is discarded as the app's own doing | Tapping a tab makes the pager scroll itself, and the platform reports it identically to a finger drag. Recording both replays both and lands two tabs over. Measured on Clock: one tap produced a tap step *and* a phantom swipe until this rule | accepted |
| 10 | 2026-08-26 | "Re-run" on a report re-runs the *case*, minting a new run, and pops the report it came from | A run is a past event; it cannot be repeated, only the case it was a run of can. The route was handing back the finished `RunId`, which is why nothing could be done with it. Popping keeps the back stack from accumulating one superseded report per re-run | accepted |
| 11 | 2026-08-26 | **Decision 6 resolved: the overlay is Compose**, hosted in a `TYPE_APPLICATION_OVERLAY` window from `RecordingService` | The bubble composable already existed and was previewable; the only open question was whether it could be driven from a service. Three hand-rolled ViewTree owners is the whole cost, written once. A plain-View bubble would have meant rebuilding a designed surface to save thirty lines | accepted |
| 12 | 2026-08-26 | The collapsed bubble gets a **wrap-content window that is moved**, never a full-screen one | A full-screen overlay swallows every touch, and those touches are exactly what the recorder exists to observe — the session would capture nothing while looking like it worked. Only the expanded panel goes full-screen, where blocking is the intent | accepted |

---

## 9. SPIKE FINDINGS

_Fill in after M0. Several open decisions above resolve differently depending on these numbers._

### Spike 1 — identifier availability
```
App:            
Screens dumped: 
Clickable nodes with resource id:        __%
Clickable nodes with content desc:       __%
Clickable nodes with text only:          __%
Clickable nodes with none of the three:  __%
Max tree depth:                          
Traversal leaks observed:                
```
> Under 10% "none of the three" → selector strategy works as designed.
> Over 40% → text and geometry carry far more weight; resolver scoring becomes critical and cross-device replay gets harder.

### Spike 2 — injection viability
```
dispatchGesture tap:        works / no-op / partial
long press:                 
slow swipe:                 
fling:                      
performAction(ACTION_CLICK) vs gesture — behavioural difference?
ACTION_SET_TEXT:            
Key events:                 
Median dispatch latency:    
```

### Spike 3 — overlay
```
Lines of owner-wiring boilerplate: 
Unexpected Compose behaviour:      
Would plain Views have been less work?  yes / no — because:
```

---

## 10. GOTCHAS FOUND

_Append as you hit them. This section is worth more than the rest of the file after month one._

- Compose treats pure-Kotlin domain models as unstable → over-recomposition. Fix with `kotlinx-collections-immutable` + `stabilityConfigurationFile`.
- Compose in `WindowManager` needs three hand-rolled owners attached via `setViewTreeLifecycleOwner` / `setViewTreeViewModelStoreOwner` / `setViewTreeSavedStateRegistryOwner`.
- `pm clear` is unavailable to an unrooted app — state reset must be a recorded flow, not an API call.
- `FLAG_SECURE` screens yield black screenshots and a restricted tree.
- Play Store rejects accessibility APIs used for non-accessibility purposes — plan on sideloading or enterprise distribution.
- **`adb install` *and* `am force-stop` both clear the accessibility grant.** The secure setting goes to `null`, not just unbound, so every reinstall and every force-stop needs the grant restored before testing:
  `adb shell settings put secure enabled_accessibility_services com.replay.app/com.replay.engine.ReplayAccessibilityService && adb shell settings put secure accessibility_enabled 1`
- **Settle detection must measure quiet from *now*, not from the last recorded change.** Seeding the quiet window with the last tree-change timestamp returns "settled" instantly whenever nothing has happened recently — which is precisely the moment just after a gesture was dispatched and before its events arrive. The next step then runs against the previous screen. Costs a guaranteed `quietMs` per step; worth it.
- **Waiting for an app to launch is not a settle.** A cold start contains several quiet moments — the launcher animating out, a splash screen holding still — and any of them satisfies a settle check while Replay is still the foreground app. Poll for the target package instead. This produced a false `AppNotForeground` on the first real run.
- A tab tap makes the pager emit `TYPE_VIEW_SCROLLED` indistinguishable from a finger drag. See decision 9.
- `AccessibilityEvent.className` is the *window's* class on a window change (`DeskClock`); the source node's is `FrameLayout` on essentially every screen. Only the former is usable as a screen-group name.
- `AccessibilityNodeInfo.ACTION_IME_ENTER` does not exist — it is `AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER`.
- English has no CLDR `zero` plural, so a `<item quantity="zero">` is silently never selected. The empty case needs its own string.
- An edge-to-edge activity draws a top-of-screen status bar *behind* the system status bar, and the system swallows taps there. `Modifier.statusBarsPadding()` on the bar itself, not on the nav host, or the control is unreachable.
- On a stock emulator every installed app is a system app, so a picker that filters system apps out shows an empty list and Replay cannot be tested at all.
- **A Room `Flow<T?>` emits `null` for a row that has not been written *yet*, and that is indistinguishable from a row that is gone.** `ReplayRunService` waited on `first { it == null || it.status.isFinished() }` to follow a run to its end; the run publishes itself a moment *after* `runCase` returns, so the null won the race and the foreground service tore itself down **77 ms into a 2,938 ms run** — measured, every time. It looked fine, because the runner has its own app-scoped coroutine and the run finishes anyway. All that is lost is the promise that keeps the process alive, which is invisible until a real device under memory pressure kills a suite at step nine. Wait for a real verdict, never for the absence of one.
- **The verification for that class of bug is a timestamp, not a screenshot.** `adb logcat -v epoch` plus the run's own `started_at + duration_ms` out of `run-as … sqlite3` puts the service's teardown and the run's lifetime on one clock. Nothing in the UI would ever have shown it.
- `AccessibilityEvent.className` on an **in-app tab switch** is the *source's* class (`FrameLayout`), not the window's — the usable `DeskClock`-style name only appears on a true window change. So `screenGroup` records `"FrameLayout"` and the step list renders a section header reading **"FRAMELAYOUT"**. The §10 note above says only the window's class is usable; this is the case where even that does not fire.
- **Never name a composable `Content()` inside `ComposeView.setContent { }`.** The lambda's receiver is the `ComposeView`, which already declares a `@Composable Content()`; a private `Content()` in the enclosing class loses the overload race to it and the view recurses into itself. The result is a `StackOverflowError` hundreds of frames deep whose trace names only Compose internals and your own file, with nothing pointing at a name collision. Cost an install cycle to find.
- **A floating bubble must not be a full-screen overlay window.** Sizing the window to the bubble and moving it with `updateViewLayout` is not an optimisation — it is the only arrangement in which touches still reach the app underneath, and those touches are the recording. See decision 12.
- `adb shell input tap` produces a real touch, so it raises `TYPE_VIEW_CLICKED` exactly as a finger does. **The recorder can therefore be driven end-to-end from a shell script** — record, inject, stop, replay, assert — with no human hands on the device. This is how M1 was re-verified and is the cheapest path to a regression harness before the golden apps land.

---

## 11. PROGRESS LOG

_Newest first. One entry per session._

```
### 2026-08-26 — session 6
Did:
  - **The overlay bubble is real.** `RecordingOverlayHost` in `:app` puts the existing (and until now
    entirely dead) `RecordingOverlay` composable into a `TYPE_APPLICATION_OVERLAY` window owned by
    `RecordingService`. Verified on device over RestroPOS: bubble visible, drag-and-snap, tap to
    expand, live timer and step count, Stop → confirm → Save case, window removed cleanly.
    **Settles decision 6 in favour of Compose** (11) and adds the constraint that shapes it (12).
  - **Delete a test case.** The capability already existed end-to-end — it was reachable only by
    long-pressing a row and hitting an unlabelled trash icon, with *no confirmation at all*. Added
    "Delete case" to the case-level overflow menu (which had a `{}` handler and was another dead
    control) behind a confirmation that names the case, its step count, and whether this is the only
    copy. Verified: 7 cases → 5, navigating back to the list as the case disappears.
  - The stop confirmation now names the case rather than the app — `StartedRecording` carries the
    case name through to the service.

Broke, and what it taught:
  - The first overlay build died with a `StackOverflowError` on attach. The private composable was
    named `Content()`, and inside `setContent { }` the receiver is the `ComposeView`, which declares
    its own `Content()` — the view recursed into itself. The trace named only Compose internals.
    New gotcha in §10.
  - The first design would have been a full-screen overlay, which would have been silently
    catastrophic: it swallows the touches the recorder exists to observe, so every session would
    have recorded nothing while looking like it worked. The window is sized to the bubble and moved
    instead. Proven rather than argued — a step was recorded through the bubble on screen.

Still open from session 5, unanswered:
  - **How to record taps in an app that emits no `TYPE_VIEW_CLICKED`.** This is still the blocker for
    RestroPOS: 5 taps, including on a real `android.widget.Button`, recorded nothing. The bubble and
    delete both work, but a case recorded against that app still contains only text steps.

Next:
  - The tap-recording fork, once decided. Nothing else in M2 matters as much: it is the difference
    between the recorder working on the user's actual app and not.

Needs my decision:
  - Unchanged and now urgent: the tap-recording mechanism (session 5's three options).
  - The "All" tab in the app picker still excludes system apps.

### 2026-08-26 — session 5
Did:
  - **Full end-to-end verification of M1 on a device, and it holds.** Not a re-reading of session 4's
    claim — a fresh recording made in this session: two taps injected into Clock, two steps persisted
    with resourceId + contentDesc + siblingIndex + ancestorPath + normalised bounds + fallback coords,
    Clock parked on Alarm and force-stopped, then replayed onto a cold start and it ended on the Clock
    tab. Run #7 Passed, both steps resolved ByResourceId at confidence 1.0. Verified against the
    database directly with `run-as … sqlite3`, not against the UI's own rendering of it.
  - Two behaviours the log had claimed but never demonstrated are now demonstrated: the live step
    count updates *during* recording (decision 4), and one tap on a tab produces exactly one step
    with no phantom swipe (decision 9).
  - **All three architecture guards tested by breaking them**, not by reading them. Two fire with
    their intended message. The `:domain` purity guard has a wrinkle worth knowing: an `.aar` never
    reaches it, because Gradle variant matching rejects it first with an unrelated resolution error.
    The guard only actually runs for androidx artifacts that publish a JVM jar. It works — proved
    with `androidx.annotation:annotation-jvm` — but the failure you will usually see is Gradle's.
  - Fixed the foreground-service teardown race (gotchas, §10) and the dead "Re-run" control. Re-run
    now takes the *case*, not the finished run it was handed before — a run is a past event and
    cannot be repeated. It also pops the superseded report, which stops the back stack accumulating
    one dead report per run; that was observable during testing.
  - `./gradlew build` green, 45 domain tests pass, 0 lint errors across all 8 modules.

Broke, and what it taught:
  - The run's foreground service was abandoning its promise 77 ms into every run and had been since
    it was written. It never showed up because the run completes regardless — the runner owns its own
    scope — so the only symptom is a suite that dies under memory pressure on a device nobody is
    watching. Caught by putting the service's teardown and the run's `started_at + duration_ms` on
    one epoch clock. See §10; this is the second time a *timing* assumption in this codebase has been
    wrong in a way no screen could show, after settle detection in session 4.
  - "Re-run" on the report had a `{}` handler. It is not in the same class as the other no-op
    handlers — pause/resume, new suite, run suite are all M4 and read as unbuilt — because running a
    case *works*, so this one reads as broken. Worth a rule: a control for a shipped capability
    either works or is not on screen.

Found, deliberately not fixed:
  - The app picker's "All" tab excludes system apps (`StartRecordingViewModel.kt:86` maps
    `AppFilter.All` to `sideloadedApps`). On the emulator Clock appears only under "System" and "All"
    shows one app. This is the §10 emulator trap half-mitigated: the System tab was added, but "All"
    still does not mean all. Left alone because the right fix depends on what the tab is *for* — see
    "Needs my decision".
  - `screenGroup` records `"FrameLayout"` and the step list renders a header reading "FRAMELAYOUT".
    New gotcha in §10. Real screen chunking is M2's step-editor work, not a patch here.
  - `RunReportViewModel.kt:102` interpolates `appUnderTest.versionName` unguarded, so an app with no
    versionName renders "MyApp null" — the `versionCode` immediately beside it *is* guarded. One-line
    fix, folded into the next change that touches the report rather than on its own.

Next:
  - M2 as planned: overlay (spike 3), screenshots, fixture corpus. The shell-driven record/replay
    loop in §10 should become a checked-in script first — it is most of a regression harness and it
    already caught two defects.

Needs my decision:
  - What is the "All" tab for? Either it means every launchable app and the System tab becomes a
    filter on top of it, or it is renamed to what it actually shows ("Installed"). The second is a
    one-word change; the first is the one a QA engineer would expect.
  - Golden apps (section 7) — unchanged, and now the blocker for anything past M1 being *regression*
    tested rather than spot-checked.
  - Decision #14 (org-wide distribution) still open.

### 2026-08-26 — session 4
Did:
  - **M1 is done. The walking skeleton walks**: a tap recorded in Clock, persisted to Room, the app
    force-stopped, and the case replayed onto a cold start — verified on an emulator, not asserted.
    The decisive check was parking Clock on the Alarm tab first, so "ends on Timer" could only mean
    the injected tap landed. Run #3 Passed, step resolved ByResourceId at confidence 1.0.
  - :domain gained the ports and the pure logic that everything else is arranged around —
    UiTreeSource, GesturePort, RecordingController, RunController, plus BuildSelector,
    ResolveSelector, StepAccumulator and RunCase. 45 unit tests, zero Android dependencies.
  - :engine gained the real accessibility boundary: AccessibilityBridge (decision 3), NodeMapper
    with the recycling discipline, tree capture, settle detection, and dispatchGesture-based
    injection. Real touches, not performAction(ACTION_CLICK) — a synthetic click bypasses touch
    listeners, so an app can pass a replay a human could not perform.
  - :data is Room now. The in-memory fixture repositories are deleted. Steps live as one JSON
    column (decision 8) in :data's own DTOs, so the storage format and the domain model can change
    independently and the M5 export is the same bytes.
  - :app gained two foreground services — recording and replay both run with Replay in the
    background, which is exactly when Android is most willing to kill the process.

Broke, and what it taught:
  - The first real run failed with AppNotForeground while Clock was visibly on screen. Settle
    detection was treating stale silence as "settled". Two gotchas came out of that one bug.
  - One tap on a tab recorded two steps: the tap, and the pager scrolling itself. Decision 9.
  - The in-app recording bar drew behind the system status bar, so its STOP was untappable.
  - Steps were only written on stop, so a killed recording lost the whole session and the case
    being recorded into showed "0 steps" the entire time. Now written per interaction.
  - Two tests I wrote failed and both were right to: the resolver punished a renamed resource id —
    the exact case healing exists for — and a coordinate fallback was reporting a plain pass.

Not done, deliberately:
  - No overlay bubble. It is M2 behind spike 3, and shipping a half-wired one would settle
    decision 6 by accident. The recording control is the notification plus an in-app status bar.
  - No screenshots, so ScreenshotMatches assertions report Skipped rather than passing silently.
  - The credential vault stores plaintext in DataStore behind the CredentialVault port. There is no
    screen to enter a value on yet, so a Keystore implementation would be untestable ceremony.
    Excluded from backup and device transfer in the meantime.

Next:
  - M0 spike 1 still wants real golden apps. Note that the recorder now *is* the dump tool — a
    recorded case is a node dump with the interesting nodes already picked out.
  - M2: overlay (spike 3), screenshots, and the fixture corpus for the normalization tests.

Needs my decision:
  - Golden apps (section 7). Clock was used to prove M1; it is not a regression corpus.
  - The permission gate still demands the overlay grant, which nothing uses until M2. Keep gating on
    it, or drop it to a single permission until the bubble ships?
  - Decision #14 (org-wide distribution) still open.

### 2026-08-25 — session 3
Did:
  - Fixed the permission gate, which was a dead end on device. Three separate defects:
      1. No AccessibilityService was declared anywhere, so step 1 could never be satisfied —
         system settings had no Replay entry to enable. Added ReplayAccessibilityService in
         :engine with its service config and manifest declaration (no capture logic yet).
      2. `Modifier.fillMaxHeight()` on the step-connector column expanded to the full screen and
         pushed step 2 and the "Not now" link off-screen entirely. Constrained with
         `height(IntrinsicSize.Min)`; the gate is also scrollable now.
      3. The gate never advanced once both permissions were granted, and never noticed the
         overlay grant at all — `canDrawOverlays` has no content URI. Added a 700ms poll while
         collected, plus an onAllGranted hand-off out of the gate.
  - POST_NOTIFICATIONS is now actually requested at runtime (Android 13+); it never was.
  - SampleData timestamps now anchor to the current clock — the fixed epoch made a seeded app
    read "52w ago". Seeded one run per case so the list shows real outcomes, not a wall of Draft.
Verified on an emulator: gate → grant either permission in either order → auto-advance to the
  cases list, no crash, correct relative times and statuses.

Broke:
  - Nothing new. Note that `adb install` revokes the accessibility grant every time.

Next:
  - Unchanged: M0 spike 1, still blocked on golden app selection.

Needs my decision:
  - Unchanged (golden apps, decision #14, Room-vs-fixtures).

### 2026-08-25 — session 2
Did:
  - Imported the Claude Design canvas ("Replay - Screens.dc.html") and implemented all nine
    screens plus the component sheet and the ongoing-run notification.
  - Stood up the full 8-module graph: settings.gradle.kts, per-module build files, Hilt/KSP
    convention plugin. `./gradlew build` is green; `:app:assembleDebug` produces an APK.
  - :core:designsystem — dark + light token sets lifted from the canvas, the type scale, ~20
    hand-drawn Canvas glyphs (no icon dependency), and every component on the sheet.
  - :domain — models from section 4, ports, pure describe/format use cases, SampleData corpus.
    13 unit tests, zero Android deps.
  - :feature:cases / :recording / :execution — each screen a stateless function of one immutable
    UiState with @HiltViewModel + Route wrappers and @Preview per canvas variant.
  - :data — in-memory repositories seeded from SampleData. :engine — real PackageManager app
    inventory and permission observation.
  - Folded in the updated spec: Action.SensitiveInput replaces TypeText(masked), CredentialVault
    and CaseArchive ports added, "last exported"/"never exported" surfaced on the case detail and
    as an unexported-cases warning on suite detail, app version in the run report, and
    data_extraction_rules.xml excluding DB + screenshots + vault prefs.
  - Added the INTERNET-permission build check and verified it fails and passes correctly.

Broke:
  - AGP 9 rejects a hand-applied Kotlin plugin; convention plugins needed rewiring.
  - The INTERNET check was wired to `assemble` inside onVariants and silently never ran. Fixed
    with tasks.matching(...).configureEach and verified in both directions.

Next:
  - M0 spike 1 (node dumps from the golden apps) — still the real blocker, and several open
    decisions depend on its numbers.
  - Spike 3 will settle decision #6 and give the overlay composables a real WindowManager host.
  - Compose stability config + screenshot tests to close out M6.

Needs my decision:
  - Golden apps still TBD (section 7). Spike 1 cannot start without them.
  - Decision #14 (org-wide distribution) still open.
  - Whether to keep the in-memory repositories until M1 Room work, or wire Room next.

### YYYY-MM-DD — session N
Did:
Broke:
Next:
Needs my decision:
```

---

## 12. CURRENT STATE

**Milestone:** M1 complete and re-verified on device; M2 started (overlay done, decision 6 closed)
**Next task:** the tap-recording fork (blocks real use), then screenshots and the fixture corpus
**Blocked on:** golden app selection (section 7) for the regression corpus, not for progress

Nothing is fixture-backed any more. A tap recorded in another app is mapped off `AccessibilityNodeInfo`
inside `:engine`, normalised by a pure use case, stored in Room, and replayed as a real dispatched
gesture onto a cold-started app, producing a pass/fail report. Session 5 proved this again from
scratch rather than trusting the claim: a case recorded in that session, replayed onto a
force-stopped app, landing where only an injected touch could have put it, checked against the
database rather than against the UI's rendering of it.

What is deliberately still hollow: no overlay bubble, no screenshots, no suites, no healing beyond
the resolver's own scoring, and a plaintext vault behind the right port. Each is named in the
progress log above with the reason.

Known and unfixed, all named in session 5's entry: the app picker's "All" tab excludes system apps
(awaiting a decision on what that tab means), `screenGroup` reads "FRAMELAYOUT" on in-app tab
switches, and the report renders "null" for an app with no `versionName`.

`./gradlew build` is green. All three architecture guards were verified by breaking them, not by
reading them — note the wrinkle on the `:domain` purity guard in session 5. 45 domain tests, no
Android dependencies anywhere near them, 0 lint errors across all 8 modules.
