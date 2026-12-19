package app.reelbox

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Home as HomeOutlined
import androidx.compose.material.icons.outlined.Settings as SettingsOutlined
import androidx.compose.material.icons.outlined.VideoLibrary as LibraryOutlined
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import com.kashif_e.backdrop.backdrops.layerBackdrop
import com.kashif_e.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val TABS: List<Pair<String, ImageVector>> = listOf("Home" to Icons.Filled.Home, "Library" to Icons.Filled.VideoLibrary, "Settings" to Icons.Filled.Settings)
val TABS_OUT: List<ImageVector> = listOf(Icons.Outlined.HomeOutlined, Icons.Outlined.LibraryOutlined, Icons.Outlined.SettingsOutlined)

fun Modifier.dotGrid(color: Color): Modifier = drawBehind {
    val step = 18.dp.toPx()
    val radius = 1.2.dp.toPx()
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) { drawCircle(color, radius, Offset(x, y)); x += step }
        y += step
    }
}

@Composable
fun FilterTag(selected: Boolean, label: String, onClick: () -> Unit) {
    if (LocalDesign.current.expressive) ToggleButton(checked = selected, onCheckedChange = { onClick() }) { Text(label) }
    else FilterChip(selected, onClick, { Text(label) })
}

@Composable
fun Cta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (LocalDesign.current.expressive) Button(onClick, shapes = ButtonDefaults.shapes(), modifier = modifier, enabled = enabled) { Text(text) }
    else Button(onClick, modifier, enabled = enabled) { Text(text) }
}

@Composable
fun TikTokTab(label: String, on: Boolean, modifier: Modifier, click: () -> Unit) =
    Box(modifier.fillMaxHeight().clickable(onClick = click), Alignment.Center) {
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (on) 1f else .55f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
    }

@Composable
fun PlusButton(onClick: () -> Unit) = Box(Modifier.size(46.dp, 30.dp).clickable(onClick = onClick)) {
    Box(Modifier.fillMaxSize().offset(x = (-3).dp).background(Color(0xFF25F4EE), RoundedCornerShape(8.dp)))
    Box(Modifier.fillMaxSize().offset(x = 3.dp).background(Color(0xFFFE2C55), RoundedCornerShape(8.dp)))
    Box(Modifier.fillMaxSize().background(Color.White, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Filled.Add, "Open library", Modifier.size(20.dp), tint = Color.Black) }
}

/* Each design composes its own app shell around the same content */
@Composable
fun Shell(d: Design, tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit, content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    val tick = rememberHaptics()
    val tabbed: (Int) -> Unit = { if (it != tab) tick(false); onTab(it) }
    if (!glass.nav && !glass.volume) { PlainShell(d, tab, tabbed, onAdd, content); return }
    val backdrop = rememberLayerBackdrop()
    val activity = LocalContext.current as MainActivity
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { if (glass.nav) content() else PlainShell(d, tab, tabbed, onAdd, content) }
        if (glass.nav) GlassNav(d, tab, tabbed, backdrop, Modifier.align(Alignment.BottomCenter))
        if (glass.volume) VolumePanel(activity, backdrop)
    }
}

@Composable
fun PlainShell(d: Design, tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    when (d.nav) {
        Nav.Bar -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            NavigationBar { TABS.forEachIndexed { i, (l, ic) -> NavigationBarItem(tab == i, { onTab(i) }, { GlyphIcon(d.glyphs().nav(i, tab == i), null) }, label = { Text(l) }) } }
        }
        Nav.Toolbar -> Box(Modifier.fillMaxSize()) {
            content()
            HorizontalFloatingToolbar(expanded = true, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
                TABS.forEachIndexed { i, (l, ic) ->
                    ToggleButton(checked = tab == i, onCheckedChange = { onTab(i) }) {
                        GlyphIcon(d.glyphs().nav(i, tab == i), if (tab == i) null else l)
                        if (tab == i) { Spacer(Modifier.width(8.dp)); Text(l) }
                    }
                }
            }
        }
        Nav.Minimal -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            HorizontalDivider(color = scheme.outlineVariant)
            NavigationBar(containerColor = scheme.background, tonalElevation = 0.dp) {
                TABS.forEachIndexed { i, (l, ic) -> NavigationBarItem(tab == i, { onTab(i) }, { Icon(ic, l) }, alwaysShowLabel = false) }
            }
        }
        Nav.Tabs -> Box(Modifier.fillMaxSize()) { content(); TopTabs(d, tab, onTab) }
        Nav.Rail -> if (LocalConfiguration.current.screenWidthDp >= 600) Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = scheme.surfaceContainer) {
                Spacer(Modifier.weight(1f))
                TABS.forEachIndexed { i, (l, ic) -> NavigationRailItem(tab == i, { onTab(i) }, { Icon(if (tab == i) ic else TABS_OUT[i], null) }, label = { Text(l) }) }
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.weight(1f)) { content() }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            HorizontalDivider(color = scheme.outlineVariant)
            Row(Modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding()) {
                TABS.forEachIndexed { i, (l, ic) ->
                    val on = tab == i
                    val tint = if (on) scheme.primary else scheme.onSurfaceVariant
                    Column(Modifier.weight(1f).clickable { onTab(i) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (on) ic else TABS_OUT[i], null, tint = tint)
                        Text(l, color = tint, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Nav.Header -> Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF161616)).statusBarsPadding()) {
                Text("Reelsbox", Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TABS.forEachIndexed { i, (l, _) ->
                        Column(Modifier.clickable { onTab(i) }.padding(horizontal = 8.dp)) {
                            Text(l, Modifier.padding(vertical = 10.dp), color = Color.White.copy(alpha = if (tab == i) 1f else .6f), style = MaterialTheme.typography.labelLarge)
                            Box(Modifier.height(3.dp).fillMaxWidth().background(if (tab == i) Color(0xFF4589FF) else Color.Transparent))
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) { content() }
        }
        Nav.Floating -> Box(Modifier.fillMaxSize()) {
            content()
            Surface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 32.dp, vertical = 12.dp),
                shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainer.copy(alpha = .94f), shadowElevation = 8.dp,
                border = BorderStroke(.5.dp, scheme.outlineVariant)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    TABS.forEachIndexed { i, (l, ic) ->
                        val tint = if (tab == i) scheme.primary else scheme.onSurfaceVariant
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { onTab(i) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            GlyphIcon(d.glyphs().nav(i, tab == i), null, tint = tint)
                            Text(l, color = tint, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Nav.TikTok -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            Row(Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                TikTokTab(TABS[0].first, tab == 0, Modifier.weight(1f)) { onTab(0) }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PlusButton { onTab(1) } }
                TikTokTab(TABS[2].first, tab == 2, Modifier.weight(1f)) { onTab(2) }
            }
        }
        Nav.IconBar -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            Row(Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding().height(52.dp)) {
                TABS.forEachIndexed { i, (l, ic) ->
                    Box(Modifier.weight(1f).fillMaxHeight().clickable { onTab(i) }, Alignment.Center) {
                        GlyphIcon(d.glyphs().nav(i, tab == i), l, Modifier.size(28.dp), scheme.onSurface)
                    }
                }
            }
        }
        Nav.Dock -> Box(Modifier.fillMaxSize()) {
            content()
            val g = d.glyphs()
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)
                .clip(CircleShape).background(scheme.background).border(1.dp, scheme.onSurface.copy(alpha = .45f), CircleShape).padding(6.dp), Arrangement.spacedBy(6.dp)) {
                TABS.forEachIndexed { i, (l, _) ->
                    val on = tab == i
                    Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) scheme.onSurface else Color.Transparent).clickable { onTab(i) }, Alignment.Center) {
                        GlyphIcon(g.nav(i, on), l, Modifier.size(26.dp), if (on) scheme.background else scheme.onSurface)
                        if (on) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(7.dp).clip(CircleShape).background(Color(0xFFD71921)))
                    }
                }
            }
        }
    }
}

@Composable
fun TopTabs(d: Design, tab: Int, onTab: (Int) -> Unit) {
    val onVideo = tab == 0
    val ink = if (onVideo) Color.White else MaterialTheme.colorScheme.onSurface
    val bg = if (onVideo) Color.Transparent else MaterialTheme.colorScheme.background
    Row(Modifier.fillMaxWidth().background(bg).statusBarsPadding().height(48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        TABS.forEachIndexed { i, (label, _) ->
            val on = tab == i
            Box(Modifier.clip(MaterialTheme.shapes.small).border(1.dp, if (on) ink else ink.copy(alpha = .25f), MaterialTheme.shapes.small).clickable { onTab(i) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(label, color = if (on) ink else ink.copy(alpha = .6f), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun LibraryList(shown: List<Video>, d: Design, picked: Set<Long>, bottom: Dp, hold: (Video) -> Unit, open: (Video) -> Unit) {
    when (d.browse) {
        Browse.Grid -> LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(bottom = bottom), horizontalArrangement = Arrangement.spacedBy(d.gap), verticalArrangement = Arrangement.spacedBy(d.gap)) {
            items(shown, key = { it.id }) { v -> VideoCell(v, v.id in picked, { hold(v) }) { open(v) } }
        }
        Browse.Table -> LazyColumn(contentPadding = PaddingValues(bottom = bottom)) {
            items(shown, key = { it.id }) { v ->
                Row(Modifier.fillMaxWidth().background(if (v.id in picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .combinedClickable(onLongClick = { hold(v) }, onClick = { open(v) }).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(v, Modifier.size(44.dp).clip(MaterialTheme.shapes.small))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(listOf(v.source) .plus(v.tags.map { "#$it" }).joinToString("  "), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${v.size / 1_000_000} MB", fontFamily = if (d.mono) FontFamily.Monospace else null, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun Preview(d: Design, dark: Boolean) {
    val c = d.scheme(dark)
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.size(56.dp, 100.dp).clip(shape).background(c.background).border(1.dp, c.outline.copy(alpha = .6f), shape)) {
        Box(Modifier.align(Alignment.Center).size(30.dp, 44.dp).clip(RoundedCornerShape(2.dp)).background(c.surfaceContainer))
        when (d.nav) {
            Nav.Bar -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp).background(c.surfaceContainer)) { Box(Modifier.align(Alignment.Center).size(18.dp, 7.dp).clip(CircleShape).background(c.secondaryContainer)) }
            Nav.Minimal, Nav.IconBar -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) { Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline)); Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp).size(4.dp).clip(CircleShape).background(c.primary)) }
            Nav.Tabs -> Row(Modifier.padding(6.dp), Arrangement.spacedBy(4.dp)) { repeat(3) { Box(Modifier.size(10.dp, 4.dp).border(.5.dp, c.onSurfaceVariant, RoundedCornerShape(2.dp))) } }
            Nav.Rail -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp).background(c.surfaceContainer)) { Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline)) }
            Nav.Header -> Box(Modifier.fillMaxWidth().height(16.dp).background(Color(0xFF161616))) { Box(Modifier.align(Alignment.BottomStart).padding(start = 4.dp).size(12.dp, 2.dp).background(Color(0xFF4589FF))) }
            Nav.Floating, Nav.Toolbar, Nav.Dock -> Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(40.dp, 12.dp).clip(CircleShape).background(c.surfaceContainer).border(.5.dp, c.outline, CircleShape))
            Nav.TikTok -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp).background(c.background)) { Box(Modifier.align(Alignment.Center).size(14.dp, 8.dp).background(Color(0xFFFE2C55), RoundedCornerShape(2.dp))) }
        }
    }
}

@Composable
fun DesignPicker(store: Store, close: () -> Unit) {
    val dark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
    val current = store.get("design", "m3")
    GlassSheet(close) {
        LazyColumn {
            item { Text("Design", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge) }
            items(DESIGNS, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().clickable { store.set("design", d.id) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Preview(d, dark)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(if (d.id == "m3") d.name else "${d.name}  (beta)", style = MaterialTheme.typography.titleMedium)
                        Text(d.note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    RadioButton(current == d.id, { store.set("design", d.id) })
                }
            }
        }
    }
}
