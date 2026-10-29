package app.buwin.glass

/** A tap never enters the velocity-producing drag path. Slop is in physical pixels. */
class GlassTabGesture(private val downX: Float, private val downY: Float, private val slop: Float) {
    var dragging: Boolean = false
        private set
    private var lastX = downX
    private var lastY = downY

    fun move(x: Float, y: Float): Boolean {
        if (x == lastX && y == lastY) return false
        lastX = x
        lastY = y
        if (!dragging) {
            val dx = x - downX
            val dy = y - downY
            dragging = dx * dx + dy * dy > slop * slop
        }
        return dragging
    }
}

/** Native navigation can acknowledge a click a few frames after the overlay does. */
class NativeTabSelection(initial: Int) {
    private var selected = initial
    private var pending = -1
    private var previousNative = -1
    private var deadline = 0L
    private val superseded = mutableSetOf<Int>()

    fun request(index: Int, nativeIndex: Int, now: Long): Int {
        if (pending >= 0 && pending != index) superseded.add(pending)
        selected = index
        previousNative = nativeIndex
        pending = if (index == nativeIndex) -1 else index
        if (pending < 0) superseded.clear()
        deadline = now + 600L
        return selected
    }

    fun observe(nativeIndex: Int, now: Long): Int {
        if (nativeIndex < 0) return selected
        if (pending >= 0) {
            if (nativeIndex == pending || now >= deadline
                || (nativeIndex != previousNative && nativeIndex !in superseded)) {
                pending = -1
                superseded.clear()
            } else {
                return selected
            }
        }
        selected = nativeIndex
        return selected
    }
}
