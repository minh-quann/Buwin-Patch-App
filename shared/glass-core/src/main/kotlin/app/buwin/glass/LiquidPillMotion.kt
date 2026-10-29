/* Buwin motion lifecycle for Kyant0-style glass tabs (Apache-2.0). */
package app.buwin.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One owner per animation channel. Native selection echoes must not re-press the lens. */
class LiquidPillMotion(
    private val scope: CoroutineScope,
    initialValue: Float,
    private val valueRange: ClosedRange<Float>,
    private val visibilityThreshold: Float,
    private val initialScale: Float,
    private val pressedScale: Float,
) {
    private val position = Animatable(initialValue, visibilityThreshold)
    private val pressure = Animatable(0f, 0.001f)
    private val width = Animatable(initialScale, 0.001f)
    private val height = Animatable(initialScale, 0.001f)
    private val travel = spring<Float>(1f, 1000f, visibilityThreshold)
    private val pressSpec = spring<Float>(1f, 1000f, 0.001f)
    private val expandX = spring<Float>(0.6f, 250f, 0.001f)
    private val expandY = spring<Float>(0.7f, 250f, 0.001f)
    // Retain elastic expansion, but discharge without a second ringing oscillator.
    private val settle = spring<Float>(1f, 250f, 0.001f)
    private val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    private var destination = initialValue
    private var touching = false
    private var feedbackJob: Job? = null
    private var releaseJob: Job? = null

    val value: Float get() = position.value
    val targetValue: Float get() = destination
    val progress: Float get() = (value - valueRange.start) / span
    val pressProgress: Float get() = pressure.value
    val scaleX: Float get() = width.value
    val scaleY: Float get() = height.value
    // Analytical derivative of the travel spring. No wall-clock velocity estimator,
    // per-frame child jobs or underdamped spring chasing another spring's velocity.
    val velocity: Float get() = position.velocity / span

    fun press() {
        if (touching) return
        touching = true
        releaseJob?.cancel()
        animateFeedback(expand = true)
    }

    private fun animateFeedback(expand: Boolean) {
        // Cancelling a Job resets Animatable.velocity. Carry its derivative into
        // the replacement so rapid taps do not introduce a jump in momentum.
        val pressureVelocity = pressure.velocity
        val widthVelocity = width.velocity
        val heightVelocity = height.velocity
        feedbackJob?.cancel()
        feedbackJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch { pressure.animateTo(if (expand) 1f else 0f, pressSpec, pressureVelocity) }
            launch { width.animateTo(if (expand) pressedScale else initialScale,
                if (expand) expandX else settle, widthVelocity) }
            launch { height.animateTo(if (expand) pressedScale else initialScale,
                if (expand) expandY else settle, heightVelocity) }
        }
    }

    fun updateValue(value: Float) = moveTo(value.coerceIn(valueRange))

    private fun moveTo(target: Float) {
        if (destination == target) return
        destination = target // Publish before launch, so a same-frame native echo is a no-op.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            position.animateTo(target, travel)
        }
    }

    fun release() {
        if (!touching) return
        touching = false
        releaseJob?.cancel()
        releaseJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Keep the liquid bulge while travelling. A new press cancels the
            // old waiter, and replaces the single feedback animation owner.
            snapshotFlow { abs(position.value - destination) }
                .first { it <= maxOf(visibilityThreshold, span * 0.025f) }
            animateFeedback(expand = false)
        }
    }

    fun animateToValue(value: Float) {
        val target = value.coerceIn(valueRange)
        if (touching) {
            moveTo(target)
            release()
        } else if (destination != target) {
            press()
            moveTo(target)
            release()
        }
    }
}
