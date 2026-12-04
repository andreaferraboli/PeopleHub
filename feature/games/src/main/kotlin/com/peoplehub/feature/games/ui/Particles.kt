package com.peoplehub.feature.games.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// The pure physics of the celebrations drawn in Compose (ConfettiBurst and HeartsBloom in
// Celebrations.kt): plain arrays updated in place, no allocation per frame and no Android types,
// so the JVM tests can step them frame by frame. Lengths are pixels, times seconds.

private const val TWO_PI = (2 * PI).toFloat()
private const val DEG_TO_RAD = (PI / 180).toFloat()
private const val FULL_TURN_DEG = 360f

/** The kinds of confetti piece, and how often each is drawn out of 100. */
internal object ConfettiShape {
    const val RECT = 0
    const val RIBBON = 1
    const val CIRCLE = 2
    const val STAR = 3

    /** Cumulative shares of RECT, RIBBON and CIRCLE; the rest are stars. */
    private const val RECT_SHARE = 0.4f
    private const val RIBBON_SHARE = 0.65f
    private const val CIRCLE_SHARE = 0.85f

    fun pick(roll: Float): Int =
        when {
            roll < RECT_SHARE -> RECT
            roll < RIBBON_SHARE -> RIBBON
            roll < CIRCLE_SHARE -> CIRCLE
            else -> STAR
        }
}

private const val GRAVITY_PER_HEIGHT = 1.26f
private const val AIR_DRAG = 3f
private const val FLUTTER_PER_HEIGHT = 0.07f
private const val DEFAULT_GROUND_FADE = 0.45f

/**
 * The air a confetti field falls through.
 *
 * @property gravity downward acceleration (px/s²).
 * @property drag linear air drag (1/s): a piece of drag 1 falls at most at `gravity / drag`.
 * @property flutter the sideways swing of a falling piece (px/s).
 * @property floor the ground: a piece reaching it lies there and fades out in [groundFade] seconds.
 */
internal data class ConfettiAir(
    val gravity: Float,
    val drag: Float,
    val flutter: Float,
    val floor: Float,
    val groundFade: Float = DEFAULT_GROUND_FADE,
) {
    companion object {
        /**
         * The air of a canvas [height] px tall: a vertical shot at 3.5 heights per second climbs about
         * 85% of it in 0.75 s, then the pieces drift down at about 0.4 heights per second.
         */
        fun forHeight(height: Float): ConfettiAir =
            ConfettiAir(
                gravity = height * GRAVITY_PER_HEIGHT,
                drag = AIR_DRAG,
                flutter = height * FLUTTER_PER_HEIGHT,
                floor = height,
            )
    }
}

/**
 * One shot of confetti: [count] pieces leaving ([x], [y]) towards [angle] degrees (0 = right,
 * -90 = up, 90 = down) give or take [spread], at a speed between [speedMin] and [speedMax] px/s.
 * A non-zero [width] / [depth] turns the point into an area: the pieces start anywhere from [x] to
 * `x + width` and from `y - depth` to [y] (a shower from above the top edge).
 */
internal data class ConfettiSpray(
    val x: Float,
    val y: Float,
    val angle: Float,
    val spread: Float,
    val speedMin: Float,
    val speedMax: Float,
    val count: Int,
    val width: Float = 0f,
    val depth: Float = 0f,
)

private const val MAX_SPIN_DEG = 540f
private const val FLIP_RATE_MIN = 5f
private const val FLIP_RATE_MAX = 14f
private const val SIZE_MIN = 0.7f
private const val SIZE_MAX = 1.3f
private const val DRAG_MIN = 0.8f
private const val DRAG_MAX = 1.25f

/** Round pieces are denser: they fall a little faster than paper. */
private const val CIRCLE_DRAG = 0.75f
private const val WOBBLE_RATE = 4.5f
private const val TILT_RATIO = 0.37f
private const val TILT_BASE = 0.6f
private const val TILT_SWING = 0.4f
private const val GROUND_FRICTION = 7f
private const val NOT_LANDED = -1f

/**
 * A fixed pool of [capacity] confetti pieces. [spray] fills free slots, [step] moves every live piece
 * through the [air] (drag, gravity, the flutter of falling paper, the spin and the flip), lays it on
 * the floor and fades it out there. The flip is a rotation around the piece's own axis: [turn] is its
 * cosine, drawn as scaleX (negative = the back face, see [showsBack]).
 *
 * @param pieceSize the base size of a piece (px); each piece is 0.7..1.3 times it.
 */
internal class ConfettiField(
    val capacity: Int,
    private val colorCount: Int,
    val pieceSize: Float,
) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val vx = FloatArray(capacity)
    val vy = FloatArray(capacity)
    val angle = FloatArray(capacity)
    val size = FloatArray(capacity)
    val shape = IntArray(capacity)
    val color = IntArray(capacity)
    val alive = BooleanArray(capacity)
    private val spin = FloatArray(capacity)
    private val flip = FloatArray(capacity)
    private val flipRate = FloatArray(capacity)
    private val drag = FloatArray(capacity)
    private val wobble = FloatArray(capacity)
    private val ground = FloatArray(capacity)

    var air: ConfettiAir = ConfettiAir.forHeight(1f)
        private set
    var aliveCount: Int = 0
        private set
    var elapsed: Float = 0f
        private set

    /** Empties the field and sets the air of the next run. */
    fun reset(air: ConfettiAir) {
        this.air = air
        alive.fill(false)
        aliveCount = 0
        elapsed = 0f
    }

    /** Adds the pieces of [spray], as many as there are free slots; returns how many were added. */
    fun spray(
        spray: ConfettiSpray,
        random: Random,
    ): Int {
        var added = 0
        var slot = 0
        while (added < spray.count && slot < capacity) {
            if (!alive[slot]) {
                spawn(slot, spray, random)
                added++
            }
            slot++
        }
        return added
    }

    private fun spawn(
        i: Int,
        s: ConfettiSpray,
        random: Random,
    ) {
        val heading = (s.angle + random.between(-s.spread, s.spread)) * DEG_TO_RAD
        val speed = random.between(s.speedMin, s.speedMax)
        x[i] = s.x + random.nextFloat() * s.width
        y[i] = s.y - random.nextFloat() * s.depth
        vx[i] = cos(heading) * speed
        vy[i] = sin(heading) * speed
        angle[i] = random.between(0f, FULL_TURN_DEG)
        spin[i] = random.between(-MAX_SPIN_DEG, MAX_SPIN_DEG)
        flip[i] = random.between(0f, TWO_PI)
        flipRate[i] = random.between(FLIP_RATE_MIN, FLIP_RATE_MAX)
        shape[i] = ConfettiShape.pick(random.nextFloat())
        color[i] = random.nextInt(colorCount.coerceAtLeast(1))
        size[i] = pieceSize * random.between(SIZE_MIN, SIZE_MAX)
        drag[i] = random.between(DRAG_MIN, DRAG_MAX) * if (shape[i] == ConfettiShape.CIRCLE) CIRCLE_DRAG else 1f
        wobble[i] = random.between(0f, TWO_PI)
        ground[i] = NOT_LANDED
        alive[i] = true
        aliveCount++
    }

    /** Moves every live piece by [dt] seconds. */
    fun step(dt: Float) {
        if (dt <= 0f) return
        elapsed += dt
        for (i in 0 until capacity) {
            if (!alive[i]) continue
            if (ground[i] == NOT_LANDED) fly(i, dt) else settle(i, dt)
        }
    }

    private fun fly(
        i: Int,
        dt: Float,
    ) {
        val k = air.drag * drag[i]
        val damping = exp(-k * dt)
        vx[i] *= damping
        vy[i] = vy[i] * damping + air.gravity * dt
        // Falling paper flutters: the closer to its terminal speed, the wider it swings.
        val terminal = if (k > 0f) air.gravity / k else Float.MAX_VALUE
        val falling = (vy[i] / terminal).coerceIn(0f, 1f)
        wobble[i] += WOBBLE_RATE * dt
        x[i] += (vx[i] + sin(wobble[i]) * air.flutter * falling) * dt
        y[i] += vy[i] * dt
        angle[i] += spin[i] * dt
        flip[i] += flipRate[i] * dt
        if (y[i] >= air.floor) {
            y[i] = air.floor
            vy[i] = 0f
            ground[i] = 0f
        }
    }

    private fun settle(
        i: Int,
        dt: Float,
    ) {
        val friction = exp(-GROUND_FRICTION * dt)
        vx[i] *= friction
        spin[i] *= friction
        flipRate[i] *= friction
        x[i] += vx[i] * dt
        angle[i] += spin[i] * dt
        flip[i] += flipRate[i] * dt
        ground[i] += dt
        if (ground[i] >= air.groundFade) {
            alive[i] = false
            aliveCount--
        }
    }

    /** True once the piece lies on the floor. */
    fun landed(i: Int): Boolean = ground[i] != NOT_LANDED

    /** 1 while it flies, fading to 0 while it lies on the floor. */
    fun alpha(i: Int): Float =
        if (ground[i] == NOT_LANDED || air.groundFade <= 0f) 1f else (1f - ground[i] / air.groundFade).coerceIn(0f, 1f)

    /** The flip around the piece's own axis, -1..1, drawn as scaleX. */
    fun turn(i: Int): Float = cos(flip[i])

    /** The slower tilt towards the viewer, 0.2..1, drawn as scaleY. */
    fun tilt(i: Int): Float = TILT_BASE + TILT_SWING * cos(flip[i] * TILT_RATIO + wobble[i])

    /** True while the piece shows its back face (drawn in a darker shade). */
    fun showsBack(i: Int): Boolean = turn(i) < 0f
}

/** The kinds of particle of [HeartsField]. */
internal object HeartKind {
    const val HEART = 0
    const val SPARKLE = 1
}

/**
 * Where and how the hearts of a [HeartsField] rise.
 *
 * @property centerX the centre of the big heart (px).
 * @property centerY the centre of the big heart (px).
 * @property radius the half size of the area the hearts bloom in (px).
 * @property heartSize the half width of a near heart (px); far ones are down to 45% of it.
 * @property rise how fast a near heart rises once up to speed (px/s); far ones are slower (parallax).
 * @property hearts how many hearts a one-shot bloom sends up (ignored by a [loop]).
 * @property loop keeps sending hearts forever, one every [HeartMotion.LOOP_EMIT_SECONDS].
 */
internal data class HeartsConfig(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val heartSize: Float,
    val rise: Float,
    val hearts: Int,
    val loop: Boolean,
)

/**
 * The timing of the hearts: the bloom of each heart (an underdamped spring from 0 to 1 that
 * overshoots, with squash and stretch from its speed), the lub-dub of the big heart with its shock
 * ring, and the fade of the big heart at the end of a one-shot.
 */
internal object HeartMotion {
    const val BLOOM_DAMPING = 0.34f
    const val BLOOM_OMEGA = 16f
    const val CENTRAL_DAMPING = 0.28f
    const val CENTRAL_OMEGA = 12f
    private const val STRETCH_GAIN = 0.3f
    private const val MAX_STRETCH = 0.32f
    private const val MAX_SQUASH = 0.22f

    const val BEAT_START = 0.5f
    const val BEAT_PERIOD = 0.95f
    const val ONE_SHOT_BEATS = 2
    private const val BEAT_WIDTH = 0.06f
    private const val DUB_DELAY = 0.19f
    private const val DUB_SHARE = 0.6f
    private const val BEAT_GAIN = 0.16f
    const val SHOCK_SECONDS = 0.8f

    /** The big heart of a one-shot starts fading after its last beat, and is gone at [CENTRAL_END]. */
    const val CENTRAL_FADE_START = BEAT_START + ONE_SHOT_BEATS * BEAT_PERIOD
    private const val CENTRAL_FADE_SECONDS = 0.45f
    const val CENTRAL_END = CENTRAL_FADE_START + CENTRAL_FADE_SECONDS

    const val EMIT_START = 0.12f
    const val EMIT_WINDOW = 1.1f
    const val LOOP_EMIT_SECONDS = 0.5f

    /** The bloom [t] seconds after birth: 0 at birth, overshooting 1, settling on 1. */
    fun bloom(
        t: Float,
        damping: Float = BLOOM_DAMPING,
        omega: Float = BLOOM_OMEGA,
    ): Float {
        if (t <= 0f) return 0f
        val root = sqrt(1f - damping * damping)
        val wd = omega * root
        val decay = exp(-damping * omega * t)
        return 1f - decay * (cos(wd * t) + damping / root * sin(wd * t))
    }

    /** The speed of [bloom] (1/s). */
    fun bloomSpeed(
        t: Float,
        damping: Float = BLOOM_DAMPING,
        omega: Float = BLOOM_OMEGA,
    ): Float {
        if (t <= 0f) return 0f
        val root = sqrt(1f - damping * damping)
        return omega / root * exp(-damping * omega * t) * sin(omega * root * t)
    }

    /**
     * Squash and stretch from the bloom's speed: above 0 the heart is tall and thin while it shoots
     * up, below 0 wide and flat while it falls back.
     */
    fun stretch(
        t: Float,
        damping: Float = BLOOM_DAMPING,
        omega: Float = BLOOM_OMEGA,
    ): Float = (bloomSpeed(t, damping, omega) / omega * STRETCH_GAIN).coerceIn(-MAX_SQUASH, MAX_STRETCH)

    /** The lub-dub of the big heart: 1 at rest, swelling on each beat (two beats in a one-shot, forever in a loop). */
    fun pulse(
        t: Float,
        loop: Boolean,
    ): Float {
        val local = t - BEAT_START
        val nearest = floor(local / BEAT_PERIOD).toInt()
        var swell = 0f
        for (k in nearest - 1..nearest + 1) {
            if (k < 0 || (!loop && k >= ONE_SHOT_BEATS)) continue
            val p = local - k * BEAT_PERIOD
            swell += bump(p) + DUB_SHARE * bump(p - DUB_DELAY)
        }
        return 1f + BEAT_GAIN * swell
    }

    private fun bump(x: Float): Float {
        val u = x / BEAT_WIDTH
        return exp(-u * u)
    }

    /** How far the shock ring of the latest beat has spread (0..1), or -1 when no ring shows. */
    fun shock(
        t: Float,
        loop: Boolean,
    ): Float {
        val local = t - BEAT_START
        if (local < 0f) return -1f
        var k = floor(local / BEAT_PERIOD).toInt()
        if (!loop) k = k.coerceAtMost(ONE_SHOT_BEATS - 1)
        val u = (local - k * BEAT_PERIOD) / SHOCK_SECONDS
        return if (u in 0f..1f) u else -1f
    }

    /** How far the big heart of a one-shot has faded (0 = whole, 1 = gone); always 0 in a loop. */
    fun centralFade(
        t: Float,
        loop: Boolean,
    ): Float = if (loop) 0f else ((t - CENTRAL_FADE_START) / CENTRAL_FADE_SECONDS).coerceIn(0f, 1f)
}

private const val HEART_LIFE_MIN = 1.8f
private const val HEART_LIFE_MAX = 2.6f
private const val SPARKLE_LIFE_MIN = 0.45f
private const val SPARKLE_LIFE_MAX = 0.85f
private const val SPARKLE_CHANCE = 0.7f
private const val FAR_SIZE = 0.45f
private const val FAR_SPEED = 0.55f
private const val FAR_ALPHA = 0.45f
private const val SPEED_JITTER = 0.15f
private const val SPAWN_SPREAD = 0.8f
private const val SPAWN_DROP_MIN = 0.05f
private const val SPAWN_DROP_MAX = 0.5f
private const val SWAY_MIN = 0.06f
private const val SWAY_MAX = 0.16f
private const val SWAY_RATE_MIN = 2.4f
private const val SWAY_RATE_MAX = 4.2f
private const val SWAY_TILT_DEG = 14f
private const val SPARKLE_REACH = 1.1f
private const val SPARKLE_SIZE_MIN = 0.25f
private const val SPARKLE_SIZE_MAX = 0.45f

/** A heart gets up to speed with this rate (1/s): it leaves slowly, then floats up. */
private const val RISE_EASE = 2.6f
private const val FADE_SHARE = 0.35f

/** A loop rewinds its clock by this much once past twice as far (a whole number of beats: the pulse does not jump). */
private const val LOOP_WRAP_SECONDS = HeartMotion.BEAT_PERIOD * 400

/**
 * A fixed pool of [capacity] hearts and sparkles. Each [step] ages them and sends up new ones on
 * schedule ([HeartsConfig.hearts] over [HeartMotion.EMIT_WINDOW], or forever in a loop). A heart is a
 * pure function of its age: it blooms with squash and stretch, rises easing up to speed, sways and
 * tilts, and fades in its last third; its depth (0 far .. 1 near) sets size, speed and opacity.
 */
internal class HeartsField(
    val capacity: Int,
    private val colorCount: Int,
) {
    val kind = IntArray(capacity)
    val color = IntArray(capacity)
    val depth = FloatArray(capacity)
    val size = FloatArray(capacity)
    val alive = BooleanArray(capacity)
    private val baseX = FloatArray(capacity)
    private val baseY = FloatArray(capacity)
    private val rise = FloatArray(capacity)
    private val age = FloatArray(capacity)
    private val life = FloatArray(capacity)
    private val sway = FloatArray(capacity)
    private val swayRate = FloatArray(capacity)
    private val swayPhase = FloatArray(capacity)

    var config: HeartsConfig = HeartsConfig(0f, 0f, 1f, 1f, 1f, hearts = 0, loop = false)
        private set
    var aliveCount: Int = 0
        private set
    var emitted: Int = 0
        private set
    var elapsed: Float = 0f
        private set
    private var nextEmit = HeartMotion.EMIT_START

    /** True when a one-shot has sent all its hearts, they are gone and the big heart has faded. */
    val finished: Boolean
        get() = !config.loop && emitted >= config.hearts && aliveCount == 0 && elapsed >= HeartMotion.CENTRAL_END

    /** Empties the field for a new bloom. */
    fun reset(config: HeartsConfig) {
        this.config = config
        alive.fill(false)
        aliveCount = 0
        emitted = 0
        elapsed = 0f
        nextEmit = HeartMotion.EMIT_START
    }

    /** Ages everything by [dt] seconds and sends up the hearts that are due. */
    fun step(
        dt: Float,
        random: Random,
    ) {
        if (dt <= 0f) return
        elapsed += dt
        for (i in 0 until capacity) {
            if (!alive[i]) continue
            age[i] += dt
            if (age[i] >= life[i]) {
                alive[i] = false
                aliveCount--
            }
        }
        val interval = if (config.loop) HeartMotion.LOOP_EMIT_SECONDS else HeartMotion.EMIT_WINDOW / config.hearts.coerceAtLeast(1)
        while (elapsed >= nextEmit && (config.loop || emitted < config.hearts)) {
            emitHeart(random)
            if (random.nextFloat() < SPARKLE_CHANCE) emitSparkle(random)
            emitted++
            nextEmit += interval
        }
        if (config.loop && elapsed > 2 * LOOP_WRAP_SECONDS) {
            elapsed -= LOOP_WRAP_SECONDS
            nextEmit -= LOOP_WRAP_SECONDS
        }
    }

    private fun freeSlot(): Int {
        for (i in 0 until capacity) {
            if (!alive[i]) return i
        }
        return -1
    }

    private fun emitHeart(random: Random) {
        val i = freeSlot()
        if (i < 0) return
        val d = random.nextFloat()
        val c = config
        kind[i] = HeartKind.HEART
        color[i] = random.nextInt(colorCount.coerceAtLeast(1))
        depth[i] = d
        size[i] = c.heartSize * lerpF(FAR_SIZE, 1f, d)
        baseX[i] = c.centerX + random.between(-1f, 1f) * c.radius * SPAWN_SPREAD
        baseY[i] = c.centerY + random.between(SPAWN_DROP_MIN, SPAWN_DROP_MAX) * c.radius
        rise[i] = c.rise * lerpF(FAR_SPEED, 1f, d) * random.between(1f - SPEED_JITTER, 1f + SPEED_JITTER)
        life[i] = random.between(HEART_LIFE_MIN, HEART_LIFE_MAX)
        sway[i] = c.radius * random.between(SWAY_MIN, SWAY_MAX)
        swayRate[i] = random.between(SWAY_RATE_MIN, SWAY_RATE_MAX)
        swayPhase[i] = random.between(0f, TWO_PI)
        age[i] = 0f
        alive[i] = true
        aliveCount++
    }

    private fun emitSparkle(random: Random) {
        val i = freeSlot()
        if (i < 0) return
        val c = config
        val a = random.between(0f, TWO_PI)
        val r = sqrt(random.nextFloat()) * c.radius * SPARKLE_REACH
        kind[i] = HeartKind.SPARKLE
        color[i] = random.nextInt(colorCount.coerceAtLeast(1))
        depth[i] = 1f
        size[i] = c.heartSize * random.between(SPARKLE_SIZE_MIN, SPARKLE_SIZE_MAX)
        baseX[i] = c.centerX + cos(a) * r
        baseY[i] = c.centerY + sin(a) * r
        rise[i] = 0f
        life[i] = random.between(SPARKLE_LIFE_MIN, SPARKLE_LIFE_MAX)
        sway[i] = 0f
        swayRate[i] = 0f
        swayPhase[i] = a
        age[i] = 0f
        alive[i] = true
        aliveCount++
    }

    /** The age of particle [i] (s). */
    fun age(i: Int): Float = age[i]

    /** Horizontal position: the birth point plus the sway. */
    fun x(i: Int): Float = baseX[i] + sway[i] * sin(swayPhase[i] + swayRate[i] * age[i])

    /** Vertical position: up from the birth point, easing from rest to [rise] speed. */
    fun y(i: Int): Float {
        val t = age[i]
        return baseY[i] - rise[i] * (t - (1f - exp(-RISE_EASE * t)) / RISE_EASE)
    }

    /** The lean of a heart into its sway (degrees); a sparkle turns slowly instead. */
    fun tilt(i: Int): Float =
        if (kind[i] == HeartKind.SPARKLE) {
            age[i] * FULL_TURN_DEG / 4f
        } else {
            SWAY_TILT_DEG * cos(swayPhase[i] + swayRate[i] * age[i])
        }

    /** The scale of particle [i]: the spring bloom of a heart, the twinkle of a sparkle. */
    fun scale(i: Int): Float =
        if (kind[i] == HeartKind.SPARKLE) {
            sin(PI.toFloat() * (age[i] / life[i]).coerceIn(0f, 1f))
        } else {
            HeartMotion.bloom(age[i])
        }

    /** The squash and stretch of a heart (0 for a sparkle). */
    fun stretch(i: Int): Float = if (kind[i] == HeartKind.SPARKLE) 0f else HeartMotion.stretch(age[i])

    /** Opacity: fainter with distance, fading out over the last part of its life. */
    fun alpha(i: Int): Float {
        val left = ((life[i] - age[i]) / (life[i] * FADE_SHARE)).coerceIn(0f, 1f)
        return if (kind[i] == HeartKind.SPARKLE) left else lerpF(FAR_ALPHA, 1f, depth[i]) * left
    }
}

/** A random float between [from] and [until]. */
internal fun Random.between(
    from: Float,
    until: Float,
): Float = from + nextFloat() * (until - from)

internal fun lerpF(
    start: Float,
    stop: Float,
    fraction: Float,
): Float = start + (stop - start) * fraction
