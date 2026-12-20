package nl.frankkie.commodorephonelabs.leds

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.EnumMap

data class LedsUiState(
    val brightnessByChannel: Map<LedChannel, Int> = LedChannel.allOff(),
    val diagnostics: LedDiagnostics? = null,
    val isCheckingHardware: Boolean = true,
    val activeAnimation: LedAnimation? = null,
    val animationSpeed: Float = 1.0f,
    val lastError: String? = null,
    val lastErrorDetail: String? = null,
    val hardwareWriteSucceeded: Boolean? = null
)

class LedsController(
    private val scope: CoroutineScope,
    private val backend: LedHardwareBackend = SysfsAw91xxxLedBackend(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    var uiState by mutableStateOf(LedsUiState())
        private set

    private val ioMutex = Mutex()
    private val pendingLock = Any()
    private val pendingWrites = EnumMap<LedChannel, Int>(LedChannel::class.java)
    private var drainJob: Job? = null
    private var animationJob: Job? = null
    private var hwenEnsureAttempted = false

    fun refreshDiagnostics() {
        uiState = uiState.copy(isCheckingHardware = true)
        scope.launch {
            val inspected = withContext(ioDispatcher) {
                ioMutex.withLock {
                    val initial = backend.inspect()
                    if (initial.status == HardwareStatus.READY && initial.hwenValue == "0") {
                        backend.ensureEnabled()
                        hwenEnsureAttempted = true
                        backend.inspect()
                    } else {
                        initial
                    }
                }
            }
            uiState = uiState.copy(
                diagnostics = inspected,
                isCheckingHardware = false,
                lastError = if (inspected.status == HardwareStatus.READY) null else uiState.lastError,
                lastErrorDetail = if (inspected.status == HardwareStatus.READY) null else uiState.lastErrorDetail
            )
        }
    }

    fun dismissDiagnostics() {
        uiState = uiState.copy(diagnostics = uiState.diagnostics?.copy(isVisible = false))
    }

    fun setChannelBrightness(channel: LedChannel, brightness: Int) {
        stopAnimationInternal(turnOff = false)
        val clamped = LedChannel.clampBrightness(brightness)
        val updated = uiState.brightnessByChannel.toMutableMap().apply {
            put(channel, clamped)
        }
        uiState = uiState.copy(brightnessByChannel = updated)
        enqueueWrite(mapOf(channel to clamped))
    }

    fun toggleChannel(channel: LedChannel, onBrightness: Int = DEFAULT_TOGGLE_BRIGHTNESS) {
        val current = uiState.brightnessByChannel[channel] ?: 0
        val next = if (current > 0) 0 else onBrightness
        setChannelBrightness(channel, next)
    }

    fun turnAllOn(brightness: Int = LedChannel.MAX_BRIGHTNESS) {
        stopAnimationInternal(turnOff = false)
        val values = LedChannel.allAt(brightness)
        uiState = uiState.copy(brightnessByChannel = values)
        enqueueWrite(values)
    }

    fun turnAllOff() {
        stopAnimationInternal(turnOff = false)
        val values = LedChannel.allOff()
        uiState = uiState.copy(brightnessByChannel = values)
        enqueueWrite(values)
    }

    fun setAnimationSpeed(speed: Float) {
        uiState = uiState.copy(animationSpeed = speed.coerceIn(0.4f, 2.5f))
    }

    fun startOrToggleAnimation(animation: LedAnimation) {
        if (uiState.activeAnimation == animation) {
            stopAnimation(turnOff = true)
            return
        }
        startAnimation(animation)
    }

    fun startAnimation(animation: LedAnimation) {
        stopAnimationInternal(turnOff = false)
        synchronized(pendingLock) {
            pendingWrites.clear()
        }
        uiState = uiState.copy(
            activeAnimation = animation,
            lastError = null,
            lastErrorDetail = null
        )

        animationJob = scope.launch {
            var frameIndex = 0
            var previousHardwareFrame: Map<LedChannel, Int>? = null
            var hardwareEnabledForAnimation = true

            try {
                while (isActive) {
                    val frame = LedAnimationEngine.frameFor(animation, frameIndex)
                    uiState = uiState.copy(brightnessByChannel = frame)

                    if (hardwareEnabledForAnimation) {
                        val delta = computeDelta(previousHardwareFrame, frame)
                        if (delta.isNotEmpty()) {
                            val result = withContext(ioDispatcher) {
                                ioMutex.withLock {
                                    ensureEnabledOnceIfNeeded()
                                    backend.setAllBrightness(delta)
                                }
                            }
                            when (result) {
                                is LedWriteResult.Success -> {
                                    previousHardwareFrame = frame
                                    if (uiState.hardwareWriteSucceeded != true || uiState.lastError != null) {
                                        uiState = uiState.copy(
                                            hardwareWriteSucceeded = true,
                                            lastError = null,
                                            lastErrorDetail = null
                                        )
                                    }
                                }

                                is LedWriteResult.Failure -> {
                                    // Avoid hammering failing sysfs calls every frame; keep UI preview alive.
                                    hardwareEnabledForAnimation = false
                                    uiState = uiState.copy(
                                        hardwareWriteSucceeded = false,
                                        lastError = result.message,
                                        lastErrorDetail = result.technicalDetail
                                    )
                                }
                            }
                        }
                    }

                    frameIndex++
                    delay(LedAnimationEngine.frameDelayMs(animation, uiState.animationSpeed))
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun stopAnimation(turnOff: Boolean = true) {
        stopAnimationInternal(turnOff = turnOff)
    }

    fun onActivityStop() {
        if (uiState.activeAnimation != null) {
            stopAnimationInternal(turnOff = true)
        }
    }

    private fun stopAnimationInternal(turnOff: Boolean) {
        animationJob?.cancel()
        animationJob = null
        if (uiState.activeAnimation != null) {
            uiState = uiState.copy(activeAnimation = null)
        }
        if (turnOff) {
            val allOff = LedChannel.allOff()
            uiState = uiState.copy(brightnessByChannel = allOff)
            enqueueWrite(allOff)
        }
    }

    private fun enqueueWrite(updates: Map<LedChannel, Int>) {
        synchronized(pendingLock) {
            pendingWrites.putAll(updates)
        }
        if (drainJob?.isActive == true) return

        drainJob = scope.launch {
            while (isActive) {
                val batch: Map<LedChannel, Int> = synchronized(pendingLock) {
                    if (pendingWrites.isEmpty()) {
                        emptyMap()
                    } else {
                        val copy = LinkedHashMap<LedChannel, Int>(pendingWrites.size)
                        for (channel in LedChannel.entries) {
                            pendingWrites[channel]?.let { copy[channel] = it }
                        }
                        pendingWrites.clear()
                        copy
                    }
                }
                if (batch.isEmpty()) break

                val result = withContext(ioDispatcher) {
                    ioMutex.withLock {
                        ensureEnabledOnceIfNeeded()
                        backend.setAllBrightness(batch)
                    }
                }

                when (result) {
                    is LedWriteResult.Success -> {
                        uiState = uiState.copy(
                            hardwareWriteSucceeded = true,
                            lastError = null,
                            lastErrorDetail = null
                        )
                    }

                    is LedWriteResult.Failure -> {
                        uiState = uiState.copy(
                            hardwareWriteSucceeded = false,
                            lastError = result.message,
                            lastErrorDetail = result.technicalDetail
                        )
                    }
                }
            }
        }
    }

    private fun ensureEnabledOnceIfNeeded() {
        if (!hwenEnsureAttempted) {
            hwenEnsureAttempted = true
            backend.ensureEnabled()
        }
    }

    private fun computeDelta(
        previous: Map<LedChannel, Int>?,
        current: Map<LedChannel, Int>
    ): Map<LedChannel, Int> {
        if (previous == null) return current
        val delta = LinkedHashMap<LedChannel, Int>()
        for ((channel, value) in current) {
            if (previous[channel] != value) {
                delta[channel] = value
            }
        }
        return delta
    }

    companion object {
        const val DEFAULT_TOGGLE_BRIGHTNESS: Int = 128
    }
}
