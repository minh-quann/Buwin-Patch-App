/* Kyant0 component customized in MEBIECO; source hash in third-party/kyant0-backdrop/mebieco.sha256.json. */
package app.morphe.extension.tiktok.glass.mebieco.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import app.buwin.glass.GlassTabGesture
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import app.buwin.glass.DampedDragAnimation
import app.buwin.glass.InteractiveHighlight
import com.kyant.capsule.ContinuousCapsule
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }
        // Horizontal padding in px for pill area (matches padding(horizontal = 4.dp))
        val horizontalPaddingPx = with(density) { 4f.dp.toPx() }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 67f / 48f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    animateToValue(targetIndex.toFloat())
                    onTabSelected(targetIndex)
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            )
        }

        var submittedTabIndex by remember { mutableIntStateOf(selectedTabIndex()) }
        val targetTabIndex = selectedTabIndex()
        LaunchedEffect(targetTabIndex) {
            if (submittedTabIndex != targetTabIndex) {
                submittedTabIndex = targetTabIndex
                dampedDragAnimation.animateToValue(targetTabIndex.toFloat())
            }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, offset ->
                    Offset(
                        if (offset != Offset.Zero) offset.x + panelOffset
                        else if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        Box(Modifier.fillMaxWidth().height(56.dp)
            .background(Color(0xFF101010), ContinuousCapsule)
            .border(0.5.dp, Color(0xFF383838), ContinuousCapsule))
        Box(Modifier.padding(horizontal = 4.dp).graphicsLayer {
            translationX = if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                else size.width * (tabsCount - 1) - dampedDragAnimation.value * tabWidth + panelOffset
            scaleX = dampedDragAnimation.scaleX
            scaleY = dampedDragAnimation.scaleY
        }.fillMaxWidth(1f / tabsCount).height(48.dp)
            .background(Color(0xFF292929), ContinuousCapsule)
            .border(0.5.dp, Color(0xFF505050), ContinuousCapsule)
            .then(interactiveHighlight.modifier))
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, content = content)

        // Touch overlay: captures touch anywhere on the tab bar,
        // moves pill to finger position continuously, switches tab only on release
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(tabWidth, isLtr, tabsCount) {
                    awaitEachGesture {
                        // Wait for initial touch
                        val down = awaitFirstDown(requireUnconsumed = false)

                        // Convert touch X to fractional tab value (continuous, not snapped)
                        fun xToTabValue(x: Float): Float {
                            val clampedX = (x - horizontalPaddingPx)
                                .coerceIn(0f, tabWidth * tabsCount)
                            val raw = if (isLtr) {
                                clampedX / tabWidth - 0.5f
                            } else {
                                (tabWidth * tabsCount - clampedX) / tabWidth - 0.5f
                            }
                            return raw.fastCoerceIn(0f, (tabsCount - 1).toFloat())
                        }

                        down.consume()
                        val gesture = GlassTabGesture(down.position.x, down.position.y, viewConfiguration.touchSlop)
                        // Follow a touch anywhere immediately, with position-only
                        // spring travel. Only subsequent finger movement creates velocity.
                        dampedDragAnimation.beginPointer(xToTabValue(down.position.x), down.uptimeMillis)
                        interactiveHighlight.onDragStart(down.position)

                        // Track finger movement
                        val pointerId = down.id
                        var committed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } > 1) break
                                val change = event.changes
                                    .fastFirstOrNull { it.id == pointerId }
                                    ?: break

                                if (change.changedToUpIgnoreConsumed()) {
                                    // Finger released: snap to nearest tab and switch
                                    val finalValue = xToTabValue(change.position.x)
                                    val targetIndex = finalValue
                                        .fastRoundToInt()
                                        .fastCoerceIn(0, tabsCount - 1)
                                    submittedTabIndex = targetIndex
                                    dampedDragAnimation.endPointer(targetIndex.toFloat())
                                    committed = true
                                    onTabSelected(targetIndex)
                                    break
                                }

                                if (!change.pressed) break
                                if (gesture.move(change.position.x, change.position.y)) {
                                    dampedDragAnimation.movePointer(xToTabValue(change.position.x), change.uptimeMillis)
                                    interactiveHighlight.onDrag(change.position)
                                }
                                change.consume()
                            }
                        } finally {
                            // Cancellation (window lost, host replaced, second pointer)
                            // returns the lens to the native selection without navigation.
                            // Every DOWN owns a held press, including a stationary
                            // hold. Cancel returns it without clicking a native tab.
                            if (!committed) {
                                submittedTabIndex = selectedTabIndex()
                                dampedDragAnimation.endPointer(submittedTabIndex.toFloat())
                            }
                            interactiveHighlight.onDragEnd()
                        }
                    }
                }
        )
    }
}
