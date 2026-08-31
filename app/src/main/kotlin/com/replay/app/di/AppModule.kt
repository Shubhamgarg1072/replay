package com.replay.app.di

import android.content.Context
import com.replay.app.BuildConfig
import com.replay.core.common.DefaultDispatcherProvider
import com.replay.core.common.DispatcherProvider
import com.replay.domain.port.AppInventory
import com.replay.domain.port.CredentialVault
import com.replay.domain.port.GesturePort
import com.replay.domain.port.PermissionsPort
import com.replay.domain.port.RecordingController
import com.replay.domain.port.RunController
import com.replay.domain.port.RunRepository
import com.replay.domain.port.ScreenCapture
import com.replay.domain.port.StepNarrator
import com.replay.domain.port.UiTreeSource
import com.replay.domain.usecase.ResolveSelector
import com.replay.domain.usecase.RunCase
import com.replay.engine.AccessibilityGestures
import com.replay.domain.usecase.AbsentNarrator
import com.replay.domain.usecase.FindScreenProblems
import com.replay.engine.AccessibilityScreenCapture
import com.replay.engine.AccessibilityTreeSource
import com.replay.engine.AndroidAppInventory
import com.replay.engine.AndroidPermissions
import com.replay.engine.CaseRunnerEngine
import com.replay.engine.RecordingEngine
import com.replay.engine.ReplayAccessibilityService
import com.replay.feature.execution.report.AppVersion
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The only place interfaces meet implementations.
 *
 * Feature modules see `:domain` ports and nothing else. `:data` and `:engine` now bring their own
 * bindings for what is internal to them — Room lives entirely inside `:data` — so what is left here
 * is the engine's side of the accessibility boundary plus the one use case that spans both.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAppInventory(impl: AndroidAppInventory): AppInventory

    @Binds
    @Singleton
    abstract fun bindPermissions(impl: AndroidPermissions): PermissionsPort

    @Binds
    @Singleton
    abstract fun bindTreeSource(impl: AccessibilityTreeSource): UiTreeSource

    @Binds
    @Singleton
    abstract fun bindGestures(impl: AccessibilityGestures): GesturePort

    @Binds
    @Singleton
    abstract fun bindScreenCapture(impl: AccessibilityScreenCapture): ScreenCapture


    @Binds
    @Singleton
    abstract fun bindRecording(impl: RecordingEngine): RecordingController

    @Binds
    @Singleton
    abstract fun bindRunning(impl: CaseRunnerEngine): RunController
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * No model, and that is the shipping default.
     *
     * Spike 4 established that the emulator cannot run one at all, and a 2.5 GB file has to be
     * side-loaded per device, so most installs get this. Provided rather than bound because
     * `:domain` carries no DI annotations — architecture rule 2 keeps it a pure Kotlin module, and
     * an `@Inject` constructor there would be the thin end of that wedge. Swapping in a real
     * narrator is a one-line change here and touches nothing else, which is the whole point of the
     * port.
     */
    @Provides
    @Singleton
    fun narrator(): StepNarrator = AbsentNarrator()

    /** Pure, stateless, and annotation-free like everything else in `:domain`. */
    @Provides
    @Singleton
    fun screenProblems(): FindScreenProblems = FindScreenProblems()

    @Provides
    @Singleton
    fun dispatchers(): DispatcherProvider = DefaultDispatcherProvider

    /**
     * With no Play Store listing and no `INTERNET` permission there is no auto-update path, so the
     * build that produced a report has to be visible in it — version drift across a QA fleet is an
     * operational fact, not an edge case.
     */
    @Provides
    fun appVersion(): AppVersion = AppVersion(BuildConfig.VERSION_NAME)

    /**
     * The class the permission gate looks for in `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`.
     * `:app` supplies it because `:app` is the module that owns the merged manifest the service is
     * declared in.
     */
    @Provides
    @Singleton
    fun permissions(
        @ApplicationContext context: Context,
    ): AndroidPermissions = AndroidPermissions(context, ReplayAccessibilityService::class.java)

    /**
     * Replay's scoring weights, as one instance shared by the runner.
     *
     * Constructed here rather than defaulted at each call site so that M3's tuning has a single
     * place to change, and so a future settings screen can swap them without touching `:domain`.
     */
    @Provides
    @Singleton
    fun resolveSelector(): ResolveSelector = ResolveSelector()

    /**
     * The replay use case. Pure `:domain` logic handed the two `:engine` ports it needs — this is
     * the one binding where the layers actually meet, and it is a function call, not a dependency.
     */
    @Provides
    @Singleton
    fun runCase(
        trees: UiTreeSource,
        gestures: GesturePort,
        runs: RunRepository,
        vault: CredentialVault,
        resolve: ResolveSelector,
    ): RunCase = RunCase(trees, gestures, runs, vault, resolve)
}
