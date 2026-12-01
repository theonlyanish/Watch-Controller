package dev.anish.watchcontroller.input

import kotlin.math.min

enum class Edge { LEFT, RIGHT }

/**
 * A computer's screen as seen from where the user stands: the compass headings of its left and
 * right edges. Compass headings grow clockwise, i.e. to the right, so the span runs clockwise
 * from [left] to [right].
 */
data class ScreenSpan(val left: Float, val right: Float) {
    val width: Float get() = Aim.normalize(right - left)
    val center: Float get() = Aim.normalize(left + width / 2)

    /**
     * How far [heading] is inside the span: positive inside (degrees to the nearer edge),
     * negative outside (degrees past the nearer edge).
     */
    fun inset(heading: Float): Float {
        val fromLeft = Aim.normalize(heading - left)
        return if (fromLeft <= width) min(fromLeft, width - fromLeft)
        else -min(Aim.diff(heading, left), Aim.diff(heading, right))
    }

    fun nearerEdge(heading: Float): Edge =
        if (Aim.diff(heading, left) <= Aim.diff(heading, right)) Edge.LEFT else Edge.RIGHT

    companion object {
        /** From two edge headings in either order: the span is the narrower way round. */
        fun of(a: Float, b: Float): ScreenSpan =
            if (Aim.normalize(b - a) <= 180f) ScreenSpan(Aim.normalize(a), Aim.normalize(b))
            else ScreenSpan(Aim.normalize(b), Aim.normalize(a))
    }
}

/**
 * Carries the cursor from one computer to the next as the arm swings past the edge of the
 * current screen. The watch can't see where the cursor is (reports are relative), so the hop is
 * decided by the arm alone: by the time the arm is past the screen's edge, the cursor is already
 * pinned against it.
 *
 * Hops when the arm is [exitMarginDeg] past the current screen's span and within
 * [entrySlackDeg] of another's. Needing to be inside the target span gives hysteresis for free:
 * after a hop the arm is inside the new screen, so it has to leave it again to hop back.
 *
 * The cursor enters the new screen on the side facing the one it left: leaving past this
 * screen's left edge enters the next one from its right. Going by where the arm lands in the
 * target span instead gets it wrong for narrow or overlapping screens, where the arm can be past
 * the target's middle by the time it has cleared the margin.
 */
class CursorFlow(
    private val exitMarginDeg: Float,
    private val entrySlackDeg: Float,
    private val cooldownMs: Long,
) {
    data class Hop(val target: String, val enterFrom: Edge)

    private var lastHopMs = Long.MIN_VALUE / 2

    fun check(heading: Float, nowMs: Long, current: String, spans: Map<String, ScreenSpan>): Hop? {
        val here = spans[current] ?: return null
        if (nowMs - lastHopMs < cooldownMs) return null
        if (here.inset(heading) > -exitMarginDeg) return null
        val (target, span) = spans.entries
            .filter { it.key != current }
            .maxByOrNull { it.value.inset(heading) }
            ?.toPair() ?: return null
        if (span.inset(heading) < -entrySlackDeg) return null
        lastHopMs = nowMs
        val exitedLeft = here.nearerEdge(heading) == Edge.LEFT
        return Hop(target, if (exitedLeft) Edge.RIGHT else Edge.LEFT)
    }

    /**
     * Call when a hop has landed (or given up). The cooldown runs from here, so an arm that
     * swung back while the switch was still connecting doesn't bounce straight back.
     */
    fun finished(nowMs: Long) { lastHopMs = nowMs }
}
