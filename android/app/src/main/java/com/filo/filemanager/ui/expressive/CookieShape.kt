package com.filo.filemanager.ui.expressive

import android.content.Context
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.filo.filemanager.IconShapeType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * A scalloped "cookie" shape with soft lobes.
 */
class CookieShape(
    val lobes: Int = 8,
    val amplitude: Float = 0.07f
) : Shape {
    private data class CacheKey(val lobes: Int, val ampBits: Int, val wBits: Int, val hBits: Int)

    companion object {
        private val sharedOutlineCache = LruCache<CacheKey, Outline>(64)
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect.Zero)
        }
        val key = CacheKey(lobes, amplitude.toRawBits(), size.width.toRawBits(), size.height.toRawBits())
        sharedOutlineCache.get(key)?.let { return it }

        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rx = (size.width / 2f) / (1f + amplitude)
        val ry = (size.height / 2f) / (1f + amplitude)
        val steps = lobes * 6

        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * Math.PI.toFloat()
            val lobeFactor = 1f + amplitude * cos(lobes * angle)
            val x = cx + rx * lobeFactor * cos(angle)
            val y = cy + ry * lobeFactor * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val outline = Outline.Generic(path)
        sharedOutlineCache.put(key, outline)
        return outline
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CookieShape) return false
        return lobes == other.lobes && amplitude == other.amplitude
    }

    override fun hashCode(): Int = 31 * lobes + amplitude.hashCode()
}

/**
 * Superellipse shape |x/a|^n + |y/b|^n = 1
 */
class SuperellipseShape(
    val n: Float = 5f,
    private val steps: Int = 48
) : Shape {
    private data class CacheKey(val nBits: Int, val steps: Int, val wBits: Int, val hBits: Int)

    companion object {
        private val sharedOutlineCache = LruCache<CacheKey, Outline>(32)
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect.Zero)
        }
        val key = CacheKey(n.toRawBits(), steps, size.width.toRawBits(), size.height.toRawBits())
        sharedOutlineCache.get(key)?.let { return it }

        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val a = size.width / 2f
        val b = size.height / 2f
        val power = 2.0 / n.toDouble()

        for (i in 0..steps) {
            val t = (i.toFloat() / steps) * 2f * Math.PI.toFloat()
            val cosT = cos(t)
            val sinT = sin(t)
            val x = cx + a * sign(cosT) * abs(cosT).toDouble().pow(power).toFloat()
            val y = cy + b * sign(sinT) * abs(sinT).toDouble().pow(power).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val outline = Outline.Generic(path)
        sharedOutlineCache.put(key, outline)
        return outline
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SuperellipseShape) return false
        return n == other.n
    }

    override fun hashCode(): Int = n.hashCode()
}

/**
 * Compose [Shape] wrapper around an androidx.graphics.shapes [RoundedPolygon] (normalized to [-1..1] or [0..1]).
 */
class RoundedPolygonShape(
    private val polygon: RoundedPolygon
) : Shape {
    private val outlineCache = LruCache<Long, Outline>(16)
    private val bounds: FloatArray by lazy { polygon.calculateBounds() }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect.Zero)
        }
        val key = (size.width.toRawBits().toLong() shl 32) or (size.height.toRawBits().toLong() and 0xFFFFFFFFL)
        outlineCache.get(key)?.let { return it }

        val bw = (bounds[2] - bounds[0]).coerceAtLeast(0.001f)
        val bh = (bounds[3] - bounds[1]).coerceAtLeast(0.001f)
        val path = android.graphics.Path()
        polygon.toPath(path)
        val matrix = Matrix().apply {
            postTranslate(-bounds[0], -bounds[1])
            postScale(size.width / bw, size.height / bh)
        }
        path.transform(matrix)
        val outline = Outline.Generic(path.asComposePath())
        outlineCache.put(key, outline)
        return outline
    }
}

class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect.Zero)
        }
        val path = android.graphics.Path()
        morph.toPath(progress, path)
        val matrix = Matrix().apply {
            // Normalized polygons returned from RoundedPolygon.circle / star occupy [-1..1]
            postTranslate(1f, 1f)
            postScale(size.width / 2f, size.height / 2f)
        }
        path.transform(matrix)
        return Outline.Generic(path.asComposePath())
    }
}

/**
 * Orion-Store style expressive polygonal shapes backed by androidx.graphics:graphics-shapes.
 */
object OrionShapes {
    val CirclePolygon: RoundedPolygon by lazy { RoundedPolygon.circle(numVertices = 12) }

    val Cookie6Sided: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 6,
            radius = 1f,
            innerRadius = 0.82f,
            rounding = CornerRounding(0.28f),
            innerRounding = CornerRounding(0.24f)
        )
    }

    val Cookie9Sided: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 9,
            radius = 1f,
            innerRadius = 0.84f,
            rounding = CornerRounding(0.26f),
            innerRounding = CornerRounding(0.22f)
        )
    }

    val Cookie12Sided: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 12,
            radius = 1f,
            innerRadius = 0.86f,
            rounding = CornerRounding(0.22f),
            innerRounding = CornerRounding(0.20f)
        )
    }

    val Sunny: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 8,
            radius = 1f,
            innerRadius = 0.78f,
            rounding = CornerRounding(0.22f),
            innerRounding = CornerRounding(0.18f)
        )
    }

    val Clover4Leaf: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 4,
            radius = 1f,
            innerRadius = 0.68f,
            rounding = CornerRounding(0.42f),
            innerRounding = CornerRounding(0.15f)
        )
    }

    val Pentagon: RoundedPolygon by lazy {
        RoundedPolygon(
            numVertices = 5,
            radius = 1f,
            rounding = CornerRounding(0.24f)
        )
    }

    val Flower: RoundedPolygon by lazy {
        RoundedPolygon.star(
            numVerticesPerRadius = 7,
            radius = 1f,
            innerRadius = 0.76f,
            rounding = CornerRounding(0.32f),
            innerRounding = CornerRounding(0.16f)
        )
    }

    val Gem: RoundedPolygon by lazy {
        RoundedPolygon(
            numVertices = 6,
            radius = 1f,
            rounding = CornerRounding(0.20f)
        )
    }

    val BlobPolygons: List<RoundedPolygon> by lazy {
        listOf(Cookie9Sided, Sunny, Clover4Leaf, Cookie6Sided, Pentagon, Flower, Gem)
    }

    val Cookie6Shape: Shape by lazy { RoundedPolygonShape(Cookie6Sided) }
    val Cookie9Shape: Shape by lazy { RoundedPolygonShape(Cookie9Sided) }
    val Cookie12Shape: Shape by lazy { RoundedPolygonShape(Cookie12Sided) }
    val SunnyShape: Shape by lazy { RoundedPolygonShape(Sunny) }
    val Clover4Shape: Shape by lazy { RoundedPolygonShape(Clover4Leaf) }
    val PentagonShape: Shape by lazy { RoundedPolygonShape(Pentagon) }
    val FlowerShape: Shape by lazy { RoundedPolygonShape(Flower) }
    val GemShape: Shape by lazy { RoundedPolygonShape(Gem) }

    private val polygonShapeCache = HashMap<RoundedPolygon, Shape>()
    fun shapeOf(polygon: RoundedPolygon): Shape =
        polygonShapeCache.getOrPut(polygon) { RoundedPolygonShape(polygon) }
}

/** Stable lobe count (6–12) from a name hash. */
fun cookieLobesForName(name: String): Int {
    val hash = abs(name.hashCode())
    return 6 + (hash % 7)
}

object AutoIconShapeSession {
    @Volatile
    var sessionAutoShape: IconShapeType = IconShapeType.fixedShapes.random()
        private set

    fun refresh(context: Context): IconShapeType {
        val prefs = context.getSharedPreferences("sift_prefs", Context.MODE_PRIVATE)
        val last = prefs.getString("last_auto_shape", null)
        val candidates = IconShapeType.fixedShapes.filter { it.name != last }
        val chosen = (if (candidates.isNotEmpty()) candidates else IconShapeType.fixedShapes).random()
        prefs.edit().putString("last_auto_shape", chosen.name).apply()
        sessionAutoShape = chosen
        return chosen
    }
}

object CookieShapes {
    val Small = CookieShape(lobes = 8, amplitude = 0.06f)
    val Medium = CookieShape(lobes = 10, amplitude = 0.07f)
    val Large = CookieShape(lobes = 12, amplitude = 0.07f)
    val Fab = CookieShape(lobes = 10, amplitude = 0.08f)
}

object IconShapes {
    val Circle: Shape = CircleShape
    val Square: Shape = RoundedCornerShape(4.dp)
    val RoundedSquare: Shape = RoundedCornerShape(percent = 28)
    val Ios: Shape = SuperellipseShape(n = 5.0f)
    val OneUi: Shape = SuperellipseShape(n = 3.2f)

    private val cookieCache = LruCache<Long, CookieShape>(16)

    fun cookieShape(lobes: Int = 8, amplitude: Float = 0.07f): CookieShape {
        val key = (lobes.toLong() shl 32) or (amplitude.toRawBits().toLong() and 0xFFFFFFFFL)
        cookieCache.get(key)?.let { return it }
        val s = CookieShape(lobes, amplitude)
        cookieCache.put(key, s)
        return s
    }

    fun forType(type: IconShapeType, lobes: Int = 8, amplitude: Float = 0.07f): Shape {
        return when (type) {
            IconShapeType.COOKIE -> cookieShape(lobes, amplitude)
            IconShapeType.CIRCLE -> Circle
            IconShapeType.SQUARE -> Square
            IconShapeType.ROUNDED_SQUARE -> RoundedSquare
            IconShapeType.IOS -> Ios
            IconShapeType.ONE_UI -> OneUi
            IconShapeType.AUTO -> forType(AutoIconShapeSession.sessionAutoShape, lobes, amplitude)
        }
    }
}

val LocalIconShapeType = staticCompositionLocalOf<IconShapeType> { IconShapeType.COOKIE }

@Composable
fun rememberIconShape(
    type: IconShapeType = LocalIconShapeType.current,
    lobes: Int = 8,
    amplitude: Float = 0.07f
): Shape {
    return remember(type, lobes, amplitude) {
        IconShapes.forType(type, lobes = lobes, amplitude = amplitude)
    }
}
