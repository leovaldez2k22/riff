package com.musicglass.personal

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Roadmap 5.1 (cut down): a piece of glass builds its path, rim and effect only when what they depend on changes. */
class GlassKeyTest {
    private val spec = glassSpec(GlassRole.values().first(), GlassStyle())
    private fun key(width: Float = 200f, zoom: Float = 1f, density: Float = 2.75f, radius: Float = 24f) =
        GlassKey(Size(width, 64f), radius, spec, density, 1f, zoom)

    @Test fun redrawsWithTheSameGeometryAndStyleBuildNothing() {
        val piece = GlassPiece()
        assertTrue("the first draw builds", piece.rebuild(key()))
        repeat(50) { assertFalse("a scroll under the glass or a press builds nothing", piece.rebuild(key())) }
        assertEquals(1, piece.builds)
    }

    @Test fun eachInputItDependsOnBuildsItAgain() {
        val piece = GlassPiece(); piece.rebuild(key())
        assertTrue(piece.rebuild(key(width = 201f)))
        assertTrue(piece.rebuild(key(width = 201f, radius = 12f)))
        assertTrue(piece.rebuild(key(width = 201f, radius = 12f, density = 3f)))
        assertTrue("a zooming lens rebuilds by design", piece.rebuild(key(width = 201f, radius = 12f, density = 3f, zoom = 1.2f)))
        assertTrue(piece.rebuild(key(width = 201f, radius = 12f, density = 3f, zoom = 1.2f).copy(spec = spec.copy(blur = spec.blur + 1f))))
        assertEquals(6, piece.builds)
    }
}
