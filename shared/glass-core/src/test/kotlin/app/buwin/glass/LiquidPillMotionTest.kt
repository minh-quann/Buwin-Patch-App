package app.buwin.glass

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*
import kotlin.math.abs

/** Deterministic animation-core regression tests; no sleep, wall clock or GPU. */
private class Frames(val hz: Int) {
    private val clock = BroadcastFrameClock()
    private var failure: Throwable? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock +
        CoroutineExceptionHandler { _, error -> failure = error })
    private var nanos = 0L
    val motion = LiquidPillMotion(scope, 0f, 0f..3f, 0.001f, 1f, 1.45f)
    suspend fun step() {
        nanos += 1_000_000_000L / hz
        clock.sendFrame(nanos)
        Snapshot.sendApplyNotifications()
        yield()
        failure?.let { throw it }
    }
    suspend fun advance(ms: Int) { repeat((ms * hz / 1000).coerceAtLeast(1)) { step() } }
    fun close() = scope.cancel()
}

private fun near(actual: Float, expected: Float, message: String, tolerance: Float = 0.003f) {
    check(abs(actual - expected) <= tolerance) { "$message: $actual != $expected" }
}

fun main() = runBlocking {
    var passed = 0
    for (hz in listOf(60, 120)) {
        suspend fun scenario(name: String, block: suspend Frames.() -> Unit) {
            val frames = Frames(hz)
            try { frames.block(); passed++; println("PASS $hz Hz $name") }
            finally { frames.close() }
        }
        scenario("initial native echo stays at rest") {
            motion.animateToValue(0f)
            repeat(hz) { step(); near(motion.scaleX, 1f, "startup width"); near(motion.pressProgress, 0f, "startup pressure") }
        }
        scenario("Chat to Menu retains liquid bulge and settles without ringing") {
            motion.press(); motion.updateValue(3f); advance(40); motion.animateToValue(3f); motion.release()
            var peak = motion.scaleX
            var descending = false
            repeat(hz * 2) {
                step()
                check(motion.value >= -0.001f && motion.value <= 3.001f)
                val width = motion.scaleX
                if (width < peak - 0.00001f) descending = true
                if (descending) check(width <= peak + 0.00002f) { "release re-expanded: $peak -> $width" }
                peak = width
            }
            near(motion.value, 3f, "destination"); near(motion.scaleX, 1f, "width"); near(motion.scaleY, 1f, "height")
            near(motion.velocity, 0f, "residual velocity"); near(motion.pressProgress, 0f, "pressure")
        }
        scenario("same-target native echoes do not excite the lens") {
            motion.animateToValue(3f)
            advance(1000)
            repeat(hz) { motion.animateToValue(3f); motion.release(); step(); near(motion.scaleX, 1f, "echo width") }
        }
        scenario("native echoes during travel have identical frame trajectory") {
            val reference = Frames(hz)
            try {
                motion.animateToValue(3f); reference.motion.animateToValue(3f)
                repeat(hz * 2) {
                    motion.animateToValue(3f); motion.release()
                    step(); reference.step()
                    near(motion.value, reference.motion.value, "echo position", 0.00001f)
                    near(motion.scaleX, reference.motion.scaleX, "echo shape", 0.00001f)
                    near(motion.pressProgress, reference.motion.pressProgress, "echo pressure", 0.00001f)
                }
            } finally { reference.close() }
        }
        scenario("new touch cancels an old delayed release") {
            motion.press(); motion.updateValue(3f); advance(32); motion.animateToValue(3f)
            advance(32); motion.press(); motion.updateValue(1f)
            advance(1300)
            near(motion.pressProgress, 1f, "held pressure"); near(motion.scaleX, 1.45f, "held width")
            motion.animateToValue(1f); advance(1000); near(motion.scaleX, 1f, "released width")
        }
        scenario("rapid retarget and reversal settle at latest native selection") {
            for (target in listOf(3f, 0f, 2f, 1f, 3f, 0f)) {
                motion.press(); motion.updateValue(target); advance(32); motion.animateToValue(target)
                motion.animateToValue(target); advance(32)
            }
            advance(1600)
            near(motion.value, 0f, "latest target"); near(motion.scaleX, 1f, "width"); near(motion.scaleY, 1f, "height")
            near(motion.velocity, 0f, "velocity"); near(motion.pressProgress, 0f, "pressure")
        }
        scenario("stationary finger updates do not restart expansion") {
            motion.press()
            repeat(hz) { motion.updateValue(2f); step() }
            near(motion.scaleX, 1.45f, "stable hold"); near(motion.value, 2f, "stable position")
            motion.animateToValue(2f); advance(1000); near(motion.scaleX, 1f, "settle")
        }
        scenario("retarget preserves travel momentum") {
            motion.press(); motion.updateValue(3f); advance(80)
            val before = motion.velocity
            check(before > 0.1f)
            motion.updateValue(2f)
            near(motion.velocity, before, "velocity continuity", 0.0001f)
            motion.animateToValue(2f); advance(1000); near(motion.value, 2f, "retarget")
        }
    }
    println("$passed motion regressions passed")
}
