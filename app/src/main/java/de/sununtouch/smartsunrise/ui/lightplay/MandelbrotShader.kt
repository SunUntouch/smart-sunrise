package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.MandelbrotCourse
import de.sununtouch.smartsunrise.domain.ScreenLight

/**
 * The extended fractal: the zoom of `MandelbrotZoom`, computed anew for every picture, so that it stays sharp and moves
 * without steps. [MandelbrotCourse] leads the zoom; rings and colors are those of the simple fractal.
 *
 * Each pixel only computes how far it is away from the reference orbit of the course (perturbation). Whenever it comes
 * nearer to 0 than to the orbit, or the orbit ends, it goes on from the start of the orbit with its whole value as the
 * distance. That is exact, as the orbit starts at 0, and avoids the wrong spots that perturbation is known for.
 *
 * Along with each point runs its derivative, which tells how many rings fall into one pixel. Where they are too fine for
 * the picture, the pixel takes their mean instead of any one of them, so that thin threads do not sparkle in the small
 * pictures, and it stops early.
 *
 * Threads thinner than a pixel would still flicker, as every picture hits other ones. So a moving picture is [smoothed]:
 * each one looks at a slightly different spot of every pixel and is mixed with the one before (smart-sunrise#128). The
 * zoom and the turn are known exactly, so the picture before is moved along and leaves no trail.
 */
internal object MandelbrotShader : EffectShader {

    /** The uniforms and helpers up to the height of the wave at a spot. */
    private const val WAVE = """
// The points of the reference orbit, two in each vector.
uniform vec4 uFractalOrbit[${MandelbrotCourse.ORBIT_POINTS / 2}];
uniform float uFractalOrbitLength;
// What the short side of the screen shows of the plane.
uniform float uFractalWidth;
uniform float uFractalCosine;
uniform float uFractalSine;
uniform float uFractalMaxSteps;
uniform float uFractalStepsPerRing;

vec2 fractalOrbit(int index) {
    vec4 pair = uFractalOrbit[index >> 1];
    return (index & 1) == 0 ? pair.xy : pair.zw;
}

vec2 fractalTimes(vec2 a, vec2 b) {
    return vec2(a.x * b.x - a.y * b.y, a.x * b.y + a.y * b.x);
}

// The two largest parts of the inside, which need no steps. A narrow rim is left out, as c is not exact in a float.
bool fractalInside(vec2 c) {
    float x = c.x - 0.25;
    float q = x * x + c.y * c.y;
    return q * (q + x) < 0.25 * c.y * c.y - 1e-5 || (c.x + 1.0) * (c.x + 1.0) + c.y * c.y < 0.0625 - 1e-5;
}

// The height of the wave from 0 inside the set to 1.
float fractalWave(vec2 uv) {
    vec2 size = uAspect < 1.0 ? vec2(1.0, 1.0 / uAspect) : vec2(uAspect, 1.0);
    // From the center, with y down like the picture of the simple fractal.
    vec2 p = (uv - 0.5) * size * vec2(1.0, -1.0);
    vec2 offset = uFractalWidth * vec2(uFractalCosine * p.x + uFractalSine * p.y, uFractalCosine * p.y - uFractalSine * p.x);
    float pixel = uFractalWidth * size.x * abs(dFdx(uv.x));
    if (fractalInside(fractalOrbit(1) + offset)) return 0.0;

    int maxSteps = int(uFractalMaxSteps);
    int last = int(uFractalOrbitLength) - 1;
    int index = 0;
    vec2 reference = vec2(0.0);
    vec2 delta = vec2(0.0);
    vec2 z = vec2(0.0);
    // How far z moves from one pixel to the next.
    vec2 slope = vec2(0.0);
    float square = 0.0;
    int steps = 0;
    float limit = 0.49 * uFractalStepsPerRing * uFractalStepsPerRing;
    for (int i = 1; i <= ${MandelbrotCourse.MAX_STEPS}; i++) {
        if (i > maxSteps) break;
        slope = 2.0 * fractalTimes(z, slope) + vec2(pixel, 0.0);
        delta = fractalTimes(reference + z, delta) + offset;
        index++;
        reference = fractalOrbit(index);
        z = reference + delta;
        square = dot(z, z);
        if (square > 256.0) {
            steps = i;
            break;
        }
        // At least 0.7 rings per pixel once it escapes, which ends in the mean anyway.
        if (dot(slope, slope) > limit * (1.0 + square * square / 16.0)) return 0.5;
        if (square < dot(delta, delta) || index == last) {
            delta = z;
            index = 0;
            reference = vec2(0.0);
        }
    }

    float wave = 0.0;
    float ringsPerPixel = length(slope) / uFractalStepsPerRing;
    if (steps > 0) {
        float logarithm = 0.5 * log(square);
        // The fraction removes the visible steps between the whole numbers.
        float smoothSteps = float(steps) + 1.0 - log2(logarithm / log(2.0));
        ringsPerPixel /= sqrt(square) * logarithm * log(2.0);
        wave = abs(mod(smoothSteps / uFractalStepsPerRing, 2.0) - 1.0);
        // Rings that the growing number of steps has just reached come out of the dark.
        wave *= clamp((uFractalMaxSteps - smoothSteps) / 12.0, 0.0, 1.0);
    }
    return mix(wave, 0.5, smoothstep(0.2, 0.7, ringsPerPixel));
}
"""

    /** The color for the height of the wave. */
    private const val COLOR = """
uniform float uFractalContrast;

vec3 fractalColor(float height) {
    float wave = mix(0.5, height, uFractalContrast);
    // The pulse lifts the rings towards the brightest color, never above, and leaves the set itself dark.
    wave += min(0.4 * uLevel + 0.5 * uBeat, 1.0) * wave * (1.0 - wave);
    // The colors of WavePalette.
    vec3 color = mix(uStartColor, uEndColor, clamp(wave + uProgress * 1.7 - 1.0, 0.0, 1.0));
    return color * uProgress * (0.45 + 0.55 * wave);
}
"""

    override val source = WAVE + COLOR + """
vec3 effect(vec2 uv) {
    return fractalColor(fractalWave(uv));
}
"""

    /** Only the height of the wave is kept, so that the pulse and the colors of the sunrise follow at once. */
    override val smoothed = SmoothedSource(
        step = WAVE + """
// How much of the picture before stays.
uniform float uFractalKeep;
// The spot of the pixel this picture looks at, in pixels from its center.
uniform float uFractalShift[2];
// From this picture to the one before: the turn as cosine and sine, times the zoom.
uniform float uFractalBack[2];

// The picture before at uv, read with a Catmull-Rom filter over 4 x 4 pixels. A linear one would blur it a little more with
// every picture. The two middle pixels of each axis come from one linear read between them.
float fractalKept(vec2 uv) {
    vec2 size = vec2(textureSize(uKept, 0));
    vec2 center = floor(uv * size - 0.5) + 0.5;
    vec2 f = uv * size - center;
    vec2 first = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 second = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 third = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 last = f * f * (-0.5 + 0.5 * f);
    vec2 middle = second + third;
    vec2 a = (center - 1.0) / size;
    vec2 b = (center + third / middle) / size;
    vec2 c = (center + 2.0) / size;
    float sum = first.y * (first.x * texture(uKept, a).r + middle.x * texture(uKept, vec2(b.x, a.y)).r + last.x * texture(uKept, vec2(c.x, a.y)).r);
    sum += middle.y * (first.x * texture(uKept, vec2(a.x, b.y)).r + middle.x * texture(uKept, b).r + last.x * texture(uKept, vec2(c.x, b.y)).r);
    sum += last.y * (first.x * texture(uKept, vec2(a.x, c.y)).r + middle.x * texture(uKept, vec2(b.x, c.y)).r + last.x * texture(uKept, c).r);
    // The filter can overshoot at hard edges.
    return clamp(sum, 0.0, 1.0);
}

float effectStep(vec2 uv) {
    vec2 size = uAspect < 1.0 ? vec2(1.0, 1.0 / uAspect) : vec2(uAspect, 1.0);
    vec2 p = (uv - 0.5) * size;
    vec2 before = vec2(uFractalBack[0] * p.x - uFractalBack[1] * p.y, uFractalBack[1] * p.x + uFractalBack[0] * p.y);
    vec2 pixel = vec2(dFdx(uv.x), dFdy(uv.y));
    float wave = fractalWave(uv + pixel * vec2(uFractalShift[0], uFractalShift[1]));
    return mix(wave, fractalKept(before / size + 0.5), uFractalKeep);
}
""",
        show = COLOR + """
vec3 effect(vec2 uv) {
    return fractalColor(texture(uKept, uv).r);
}
""",
    )

    /**
     * How much of the picture before stays in the next one. Measured on a computer at 24 pictures per second (#128): strong
     * jumps fall from 5.9 to 0.7 % of the pixels. With 0.9 there are still fewer, but the threads get softer.
     */
    private const val KEEP = 0.8f

    /**
     * The spots of a pixel the pictures look at in turn, spread evenly (Halton sequence of 2 and 3), as x and y. They cover
     * half of its width, as the whole width made the threads too soft.
     */
    private val SHIFTS = arrayOf(
        floatArrayOf(0f, -1 / 12f), floatArrayOf(-1 / 8f, 1 / 12f), floatArrayOf(1 / 8f, -7 / 36f), floatArrayOf(-3 / 16f, -1 / 36f),
        floatArrayOf(1 / 16f, 5 / 36f), floatArrayOf(-1 / 16f, -5 / 36f), floatArrayOf(3 / 16f, 1 / 36f), floatArrayOf(-7 / 32f, 7 / 36f),
    )

    override fun scene(light: ScreenLight, seed: Int): EffectScene = Scene(MandelbrotCourse(light, seed))

    private class Scene(private val course: MandelbrotCourse) : EffectScene {

        /** Whether the picture kept by the renderer shows this course. */
        private var kept = false
        private var shift = 0
        private val back = FloatArray(2)

        override fun write(frame: EffectFrame, uniforms: UniformWriter) {
            course.advance(frame.timeMillis)
            uniforms.vectors("uFractalOrbit", course.orbit)
            uniforms.float("uFractalOrbitLength", course.orbitLength.toFloat())
            uniforms.float("uFractalWidth", course.width)
            uniforms.float("uFractalCosine", course.cosine)
            uniforms.float("uFractalSine", course.sine)
            uniforms.float("uFractalMaxSteps", course.maxSteps)
            uniforms.float("uFractalStepsPerRing", course.stepsPerRing)
            uniforms.float("uFractalContrast", course.contrast)
        }

        override fun writeStep(frame: EffectFrame, uniforms: UniformWriter) {
            val target = course.target
            val width = course.width
            val cosine = course.cosine
            val sine = course.sine
            write(frame, uniforms)
            // The picture of another place is of no use. Both are one even color where the places change, so nothing jumps.
            val keeps = kept && frame.hasKept && course.target === target
            kept = true
            val zoom = course.width / width
            back[0] = zoom * (course.cosine * cosine + course.sine * sine)
            back[1] = zoom * (course.sine * cosine - course.cosine * sine)
            shift = (shift + 1) % SHIFTS.size
            uniforms.float("uFractalKeep", if (keeps) KEEP else 0f)
            uniforms.floats("uFractalShift", SHIFTS[shift])
            uniforms.floats("uFractalBack", back)
        }

        override fun continueFrom(previous: EffectScene) {
            if (previous !is Scene) return
            val goesOn = course.continueFrom(previous.course)
            // Another depth or other rings make another picture, which must not mix with the old one.
            val same = course.width == previous.course.width && course.stepsPerRing == previous.course.stepsPerRing
            kept = previous.kept && goesOn && same
        }
    }
}
