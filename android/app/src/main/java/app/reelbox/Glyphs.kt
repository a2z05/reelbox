package app.reelbox

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/* A glyph is either a vector icon or a dot-matrix pattern ('#' is a lit dot) */
class Glyph(val vector: ImageVector? = null, val dots: List<String>? = null)

class GlyphSet(
    val like: Glyph, val liked: Glyph, val tag: Glyph, val share: Glyph, val more: Glyph, val search: Glyph,
    private val off: List<Glyph>, private val on: List<Glyph>,
) {
    fun nav(i: Int, selected: Boolean) = if (selected) on[i] else off[i]
}

private fun g(v: ImageVector) = Glyph(v)
private fun dm(vararg rows: String) = Glyph(dots = rows.toList())

private val GL_M3_NAV = listOf(g(Icons.Rounded.Home), g(Icons.Rounded.VideoLibrary), g(Icons.Rounded.Settings))
private val GL_M3 = GlyphSet(g(Icons.Rounded.FavoriteBorder), g(Icons.Rounded.Favorite), g(Icons.Rounded.LocalOffer), g(Icons.Rounded.Share),
    g(Icons.Rounded.MoreVert), g(Icons.Rounded.Search), GL_M3_NAV, GL_M3_NAV)

private val GL_EXPRESSIVE_NAV = listOf(g(Icons.Filled.PlayCircle), g(Icons.Filled.Collections), g(Icons.Filled.Tune))
private val GL_EXPRESSIVE = GlyphSet(g(Icons.Filled.FavoriteBorder), g(Icons.Filled.Favorite), g(Icons.Filled.Sell), g(Icons.AutoMirrored.Filled.Send),
    g(Icons.Filled.MoreHoriz), g(Icons.Filled.Search), GL_EXPRESSIVE_NAV, GL_EXPRESSIVE_NAV)

private val GL_CUPERTINO = GlyphSet(g(Icons.Outlined.FavoriteBorder), g(Icons.Filled.Favorite), g(Icons.Outlined.LocalOffer), g(Icons.Outlined.IosShare),
    g(Icons.Outlined.MoreHoriz), g(Icons.Outlined.Search),
    listOf(g(Icons.Outlined.Home), g(Icons.Outlined.PhotoLibrary), g(Icons.Outlined.Settings)),
    listOf(g(Icons.Filled.Home), g(Icons.Filled.PhotoLibrary), g(Icons.Filled.Settings)))

private val GL_TIKTOK = GlyphSet(g(Icons.Filled.Favorite), g(Icons.Filled.Favorite), g(Icons.Filled.Bookmark), g(Icons.Filled.Share),
    g(Icons.Filled.MoreHoriz), g(Icons.Filled.Search), TABS.map { g(it.second) }, TABS.map { g(it.second) })

private val GL_INSTAGRAM = GlyphSet(g(Icons.Outlined.FavoriteBorder), g(Icons.Filled.Favorite), g(Icons.Outlined.BookmarkBorder), g(Icons.AutoMirrored.Outlined.Send),
    g(Icons.Filled.MoreHoriz), g(Icons.Outlined.Search), TABS_OUT.map { g(it) }, TABS.map { g(it.second) })

private val GL_DOT_HOME = dm("...#...", "..###..", ".#####.", "#######", ".#####.", ".##.##.", ".##.##.")
private val GL_DOT_LIB = dm("#######", "#.....#", "#.#...#", "#.##..#", "#.#...#", "#.....#", "#######")
private val GL_DOT_SET = dm(".......", "##.####", ".......", "####.##", ".......", "#.#####", ".......")
private val GL_NOTHING_NAV = listOf(GL_DOT_HOME, GL_DOT_LIB, GL_DOT_SET)
private val GL_NOTHING = GlyphSet(
    dm(".##.##.", "#..#..#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#..."),
    dm(".##.##.", "#######", "#######", "#######", ".#####.", "..###..", "...#..."),
    dm(".#...#.", ".#...#.", "#######", ".#...#.", "#######", ".#...#.", ".#...#."),
    dm("...#...", "..###..", ".#.#.#.", "...#...", "...#...", "#.....#", "#######"),
    dm(".......", "...#...", ".......", "...#...", ".......", "...#...", "......."),
    dm(".###...", "#...#..", "#...#..", "#...#..", ".###...", ".....#.", "......#"),
    GL_NOTHING_NAV, GL_NOTHING_NAV)

fun Design.glyphs(): GlyphSet = when (id) {
    "expressive" -> GL_EXPRESSIVE
    "cupertino" -> GL_CUPERTINO
    "tiktok" -> GL_TIKTOK
    "instagram" -> GL_INSTAGRAM
    "nothing" -> GL_NOTHING
    else -> GL_M3
}

@Composable
fun GlyphIcon(g: Glyph, desc: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val v = g.vector
    if (v != null) Icon(v, desc, modifier, tint) else DotGlyph(g.dots.orEmpty(), desc, modifier, tint)
}

@Composable
fun DotGlyph(rows: List<String>, desc: String?, modifier: Modifier, tint: Color) {
    Canvas(modifier.size(24.dp).semantics { if (desc != null) contentDescription = desc }) {
        val n = rows.size.coerceAtLeast(1)
        val m = (rows.maxOfOrNull { it.length } ?: 1).coerceAtLeast(1)
        val cell = minOf(size.width / m, size.height / n)
        val ox = (size.width - cell * m) / 2f
        val oy = (size.height - cell * n) / 2f
        rows.forEachIndexed { r, line ->
            line.forEachIndexed { c, ch -> if (ch == '#') drawCircle(tint, cell * .38f, Offset(ox + (c + .5f) * cell, oy + (r + .5f) * cell)) }
        }
    }
}
