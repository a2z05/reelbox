package app.reelbox

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
    /* an unbounded or NaN size would spin the loops forever */
    if (step <= 0f || !size.width.isFinite() || !size.height.isFinite() || size.minDimension <= 0f) return@drawBehind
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
fun Cta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (LocalDesign.current.expressive) Button(onClick, shapes = ButtonDefaults.shapes(), modifier = modifier) { Text(text) }
    else Button(onClick, modifier) { Text(text) }
}

@Composable
fun TikTokTab(label: String, on: Boolean, modifier: Modifier, click: () -> Unit) =
    Column(modifier.fillMaxHeight().clickable(onClick = click), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (on) 1f else .55f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Box(Modifier.padding(top = 4.dp).size(22.dp, 2.dp).background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent))
    }

@Composable
fun PlusButton(onClick: () -> Unit) = Box(Modifier.size(56.dp, 44.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
    Box(Modifier.size(46.dp, 30.dp)) {
        Box(Modifier.fillMaxSize().offset(x = (-3).dp).background(Color(0xFF25F4EE), RoundedCornerShape(8.dp)))
        Box(Modifier.fillMaxSize().offset(x = 3.dp).background(Color(0xFFFE2C55), RoundedCornerShape(8.dp)))
        Box(Modifier.fillMaxSize().background(Color.White, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Icons.Filled.Add, "Add videos", Modifier.size(20.dp), tint = Color.Black) }
    }
}

/* The add button that sits on every shell except TikTok (own centre plus) and Nothing (dock circle) */
@Composable
fun AddFab(d: Design, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = when (d.nav) {
        Nav.Header -> RoundedCornerShape(0.dp)
        Nav.Tabs -> MaterialTheme.shapes.small
        Nav.Rail -> MaterialTheme.shapes.small
        Nav.Floating -> CircleShape
        Nav.Minimal -> RoundedCornerShape(18.dp)
        else -> RoundedCornerShape(18.dp)
    }
    FloatingActionButton(onClick, modifier, shape = shape,
        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Icon(Icons.Filled.Add, "Add videos", Modifier.size(26.dp))
    }
}

@Composable
private fun DockButton(label: String, on: Boolean, icon: ImageVector, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) scheme.onSurface else scheme.background)
        .border(1.dp, scheme.onSurface.copy(alpha = if (on) 1f else .5f), CircleShape).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, label, tint = if (on) scheme.background else scheme.onSurface)
    }
}

@Composable
private fun RowScope.TabDot(label: String, on: Boolean, icon: ImageVector, iconSize: Dp, dot: Dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (on) icon else TABS_OUT[TABS.indexOfFirst { it.second == icon }], label, Modifier.size(iconSize),
            tint = if (on) scheme.onSurface else scheme.onSurface.copy(alpha = .52f))
        Box(Modifier.padding(top = 4.dp).size(dot).clip(CircleShape).background(if (on) scheme.onSurface else Color.Transparent))
    }
}

/* Each design composes its own app shell around the same content */
@Composable
fun Shell(d: Design, tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    when (d.nav) {
        Nav.Bar -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
            HorizontalDivider(color = scheme.outlineVariant)
            NavigationBar(containerColor = scheme.surfaceContainer, tonalElevation = 0.dp) {
                TABS.forEachIndexed { i, (l, ic) ->
                    val on = tab == i
                    NavigationBarItem(on, { onTab(i) }, { Icon(if (on) ic else TABS_OUT[i], null) },
                        label = { Text(l, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) })
                }
            }
        }
        Nav.Toolbar -> Box(Modifier.fillMaxSize()) {
            content()
            HorizontalFloatingToolbar(expanded = true, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
                TABS.forEachIndexed { i, (l, ic) ->
                    ToggleButton(checked = tab == i, onCheckedChange = { onTab(i) }) {
                        Icon(ic, if (tab == i) null else l)
                        if (tab == i) { Spacer(Modifier.width(8.dp)); Text(l) }
                    }
                }
            }
            if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 98.dp))
        }
        Nav.Minimal -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
            HorizontalDivider(color = scheme.outlineVariant)
            Row(Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding().height(56.dp)) {
                TABS.forEachIndexed { i, (l, ic) -> TabDot(l, tab == i, ic, 24.dp, 4.dp) { onTab(i) } }
            }
        }
        Nav.Tabs -> Box(Modifier.fillMaxSize()) {
            content()
            TopTabs(d, tab, onTab)
            if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 10.dp))
        }
        Nav.Rail -> if (wide) Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = scheme.surfaceContainer) {
                Spacer(Modifier.weight(1f))
                TABS.forEachIndexed { i, (l, ic) ->
                    val on = tab == i
                    NavigationRailItem(on, { onTab(i) }, { Icon(if (on) ic else TABS_OUT[i], null) }, label = { Text(l) })
                }
                Spacer(Modifier.weight(1f))
            }
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
            HorizontalDivider(color = scheme.outlineVariant)
            Row(Modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                TABS.forEachIndexed { i, (l, ic) ->
                    val on = tab == i
                    val tint = if (on) scheme.primary else scheme.onSurfaceVariant
                    Column(Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable { onTab(i) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.clip(CircleShape).background(if (on) scheme.primary.copy(alpha = .16f) else Color.Transparent).padding(horizontal = 16.dp, vertical = 2.dp)) {
                            Icon(if (on) ic else TABS_OUT[i], null, tint = tint)
                        }
                        Text(l, color = tint, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Nav.Header -> Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF161616)).statusBarsPadding()) {
                Text("Reelsbox", Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TABS.forEachIndexed { i, (l, _) ->
                        val on = tab == i
                        Column(Modifier.clickable { onTab(i) }.padding(horizontal = 8.dp).heightIn(min = 48.dp), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(l, Modifier.padding(vertical = 10.dp), color = Color.White.copy(alpha = if (on) 1f else .62f),
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelLarge)
                            Box(Modifier.height(3.dp).fillMaxWidth().background(if (on) Color(0xFF4589FF) else Color.Transparent))
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
        }
        Nav.Floating -> Box(Modifier.fillMaxSize()) {
            content()
            Surface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainer.copy(alpha = .96f), shadowElevation = 10.dp,
                border = BorderStroke(.5.dp, scheme.outlineVariant)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    TABS.forEachIndexed { i, (l, ic) ->
                        val on = tab == i
                        val tint = if (on) scheme.primary else scheme.onSurfaceVariant
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if (on) scheme.primary.copy(alpha = .14f) else Color.Transparent)
                            .clickable { onTab(i) }.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (on) ic else TABS_OUT[i], null, tint = tint)
                            Text(l, color = tint, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 100.dp))
        }
        Nav.TikTok -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            Row(Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                TikTokTab(TABS[0].first, tab == 0, Modifier.weight(1f)) { onTab(0) }
                TikTokTab(TABS[1].first, tab == 1, Modifier.weight(1f)) { onTab(1) }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PlusButton(onAdd) }
                TikTokTab(TABS[2].first, tab == 2, Modifier.weight(1f)) { onTab(2) }
            }
        }
        Nav.IconBar -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content(); if (d.fab) AddFab(d, onAdd, Modifier.align(Alignment.BottomEnd).padding(16.dp)) }
            HorizontalDivider(color = scheme.outlineVariant)
            Row(Modifier.fillMaxWidth().background(scheme.background).navigationBarsPadding().height(56.dp)) {
                TABS.forEachIndexed { i, (l, ic) -> TabDot(l, tab == i, ic, 26.dp, 5.dp) { onTab(i) } }
            }
        }
        Nav.Dock -> Box(Modifier.fillMaxSize()) {
            content()
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                TABS.forEachIndexed { i, (l, ic) ->
                    DockButton(l, tab == i, ic) { onTab(i) }
                    if (i == 1) Box(Modifier.size(52.dp).clip(CircleShape).border(1.dp, scheme.onSurface, CircleShape).clickable(onClick = onAdd), Alignment.Center) {
                        Icon(Icons.Filled.Add, "Add videos", tint = scheme.onSurface)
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
    val selectedText = if (onVideo) Color.Black else MaterialTheme.colorScheme.background
    Row(Modifier.fillMaxWidth().background(bg).statusBarsPadding().height(52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        TABS.forEachIndexed { i, (label, _) ->
            val on = tab == i
            Box(Modifier.clip(MaterialTheme.shapes.small)
                .background(if (on) ink else Color.Transparent)
                .border(1.dp, if (on) ink else ink.copy(alpha = .28f), MaterialTheme.shapes.small)
                .clickable { onTab(i) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(label, color = if (on) selectedText else ink.copy(alpha = .65f), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun LibraryList(shown: List<Video>, d: Design, picked: Set<Long>, hold: (Video) -> Unit, open: (Video) -> Unit) {
    when (d.browse) {
        Browse.Grid -> LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(d.gap), verticalArrangement = Arrangement.spacedBy(d.gap)) {
            items(shown, key = { it.id }) { v -> VideoCell(v, v.id in picked, { hold(v) }) { open(v) } }
        }
        Browse.Table -> LazyColumn {
            items(shown, key = { it.id }) { v ->
                Row(Modifier.fillMaxWidth().background(if (v.id in picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .combinedClickable(onLongClick = { hold(v) }, onClick = { open(v) }).heightIn(min = 62.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(v, Modifier.size(52.dp, 46.dp).clip(MaterialTheme.shapes.small))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(listOfNotNull(v.source.takeIf { it.isNotBlank() }, v.duration.takeIf { it > 0 }?.let(::clock), v.tags.firstOrNull()?.let { "#$it" }).joinToString("  ·  "),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("${v.size / 1_000_000} MB", fontFamily = if (d.mono) FontFamily.Monospace else null, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

private fun previewCaptionLift(d: Design, height: Dp): Dp = when (d.nav) {
    Nav.Bar, Nav.Toolbar, Nav.Floating, Nav.TikTok, Nav.IconBar -> height * .2f + 8.dp
    Nav.Dock -> 26.dp
    Nav.Minimal -> 20.dp
    else -> 8.dp
}

private fun previewFabShape(d: Design): Shape = when (d.nav) {
    Nav.Header -> RoundedCornerShape(0.dp)
    Nav.Floating -> CircleShape
    Nav.Tabs, Nav.Rail -> RoundedCornerShape(3.dp)
    else -> RoundedCornerShape(4.dp)
}

@Composable
private fun FabMark(c: ColorScheme, width: Dp, shape: Shape, modifier: Modifier) {
    Box(modifier.size(width * .23f).clip(shape).background(c.primary), Alignment.Center) {
        Box(Modifier.size(width * .11f, width * .03f).background(c.onPrimary, RoundedCornerShape(1.dp)))
        Box(Modifier.size(width * .03f, width * .11f).background(c.onPrimary, RoundedCornerShape(1.dp)))
    }
}

@Composable
private fun MiniDots(c: ColorScheme, width: Dp, dim: Color = c.onSurfaceVariant, on: Color = c.primary) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(width * .13f)) {
        repeat(3) { i -> Box(Modifier.size(width * .09f).clip(CircleShape).background(if (i == 0) on else dim.copy(alpha = .6f))) }
    }
}

/* A miniature of the actual interface: stage, action rail, captions, nav chrome and add button */
@Composable
fun Preview(d: Design, dark: Boolean, width: Dp = 56.dp, height: Dp = 100.dp) {
    val c = d.scheme(dark)
    val shape = RoundedCornerShape(10.dp)
    val bar = height * .17f
    val stage = if (dark) c.surfaceContainer else c.surfaceContainerHigh
    Box(Modifier.size(width, height).clip(shape).background(c.background).border(1.dp, c.outline.copy(alpha = .8f), shape)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(stage, stage.copy(alpha = .45f), c.background))))
        Box(Modifier.align(Alignment.Center).size(width * .26f).clip(CircleShape).background(c.onSurface.copy(alpha = .16f)), Alignment.Center) {
            Box(Modifier.size(width * .09f).clip(CircleShape).background(c.onSurface.copy(alpha = .6f)))
        }
        /* action rail with the design's like colour */
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 5.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(width * .1f).clip(CircleShape).background(d.like))
            repeat(2) { Box(Modifier.size(width * .07f).clip(CircleShape).background(c.onSurface.copy(alpha = .55f))) }
        }
        /* caption lines above the bottom chrome */
        Column(Modifier.align(Alignment.BottomStart).padding(start = 5.dp, bottom = previewCaptionLift(d, height)), Arrangement.spacedBy(2.dp)) {
            Box(Modifier.size(width * .32f, 3.dp).clip(RoundedCornerShape(1.dp)).background(c.onSurface.copy(alpha = .9f)))
            Box(Modifier.size(width * .46f, 3.dp).clip(RoundedCornerShape(1.dp)).background(c.onSurface.copy(alpha = .45f)))
        }
        when (d.nav) {
            Nav.Bar -> {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar).background(c.surfaceContainer), Alignment.Center) { MiniDots(c, width) }
                Box(Modifier.align(Alignment.BottomCenter).size(width, 1.dp).background(c.outlineVariant))
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = bar + 2.dp))
            }
            Nav.Toolbar -> {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).width(width * .72f).height(bar * .8f).clip(CircleShape)
                    .background(c.surfaceContainer).border(.5.dp, c.outline, CircleShape), Arrangement.Center, Alignment.CenterVertically) { MiniDots(c, width) }
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 6.dp + bar * .8f + 3.dp))
            }
            Nav.Minimal -> {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline))
                    Box(Modifier.fillMaxWidth().height(18.dp), Alignment.Center) { MiniDots(c, width, dim = c.onSurface, on = c.onSurface) }
                }
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 22.dp))
            }
            Nav.Tabs -> {
                Row(Modifier.align(Alignment.TopStart).padding(6.dp), Arrangement.spacedBy(4.dp)) {
                    repeat(3) { i ->
                        Box(Modifier.size(width * .17f, 6.dp).clip(RoundedCornerShape(2.dp)).background(if (i == 0) c.onSurface else Color.Transparent)
                            .border(.5.dp, if (i == 0) c.onSurface else c.onSurfaceVariant.copy(alpha = .5f), RoundedCornerShape(2.dp)))
                    }
                }
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp))
            }
            Nav.Rail -> {
                Column(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(width * .18f).background(c.surfaceContainer).padding(vertical = 8.dp),
                    Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                    repeat(3) { i -> Box(Modifier.size(width * .08f).clip(CircleShape).background(if (i == 0) c.primary else c.onSurfaceVariant.copy(alpha = .6f))) }
                }
                Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(start = width * .18f).width(1.dp).background(c.outline))
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp))
            }
            Nav.Header -> {
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(height * .22f).background(Color(0xFF161616))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
                        repeat(3) { i -> Box(Modifier.size(width * .14f, 3.dp).clip(RoundedCornerShape(1.dp)).background(if (i == 0) Color.White else Color.White.copy(alpha = .45f))) }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), Arrangement.spacedBy(4.dp)) {
                        repeat(3) { i -> Box(Modifier.size(width * .14f, 2.dp).background(if (i == 0) Color(0xFF4589FF) else Color.Transparent)) }
                    }
                }
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp))
            }
            Nav.Floating -> {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).width(width * .74f).height(bar * .82f).clip(CircleShape)
                    .background(c.surfaceContainer.copy(alpha = .96f)).border(.5.dp, c.outline, CircleShape), Arrangement.Center, Alignment.CenterVertically) { MiniDots(c, width) }
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 6.dp + bar * .82f + 4.dp))
            }
            Nav.TikTok -> {
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar).background(c.background), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    repeat(2) { Box(Modifier.size(width * .2f, 4.dp).clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = if (it == 0) .95f else .5f))) }
                    Box(Modifier.size(width * .18f, bar * .5f)) {
                        Box(Modifier.fillMaxSize().offset(x = (-1.5).dp).background(Color(0xFF25F4EE), RoundedCornerShape(2.dp)))
                        Box(Modifier.fillMaxSize().offset(x = 1.5.dp).background(Color(0xFFFE2C55), RoundedCornerShape(2.dp)))
                        Box(Modifier.fillMaxSize().background(Color.White, RoundedCornerShape(2.dp)), Alignment.Center) { Box(Modifier.size(width * .08f, width * .03f).background(Color.Black)) }
                    }
                    repeat(2) { Box(Modifier.size(width * .2f, 4.dp).clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = .5f))) }
                }
            }
            Nav.IconBar -> {
                Box(Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 6.dp).size(width * .3f, 4.dp).clip(RoundedCornerShape(1.dp)).background(Color.White.copy(alpha = .92f)))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(c.outlineVariant))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar).background(c.background), Alignment.Center) { MiniDots(c, width, dim = c.onSurface, on = c.onSurface) }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bar).height(1.dp).background(c.outlineVariant))
                FabMark(c, width, previewFabShape(d), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = bar + 4.dp))
            }
            Nav.Dock -> {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    repeat(4) { i ->
                        Box(Modifier.size(width * .15f).clip(CircleShape).background(if (i == 0) c.onSurface else Color.Transparent)
                            .border(.5.dp, c.onSurface.copy(alpha = if (i == 0) 1f else .5f), CircleShape), Alignment.Center) {
                            /* the dock's add circle, two places after Home */
                            if (i == 2) Box(Modifier.size(width * .045f).clip(CircleShape).background(c.onSurface))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignPicker(store: Store, close: () -> Unit) {
    val dark = when (store.get("mode", "Dark")) { "Light" -> false; "System" -> isSystemInDarkTheme(); else -> true }
    val current = store.get("design", "m3")
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text("Design", style = MaterialTheme.typography.titleLarge)
                    Text("Ten complete looks. Switch any time; your feed and library stay put.",
                        Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(DESIGNS, key = { it.id }) { d ->
                val on = current == d.id
                Surface(onClick = { store.set("design", d.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.padding(12.dp)) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Preview(d, dark, 84.dp, 148.dp) }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            if (on) Icon(Icons.Filled.CheckCircle, "Selected", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(d.note, Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
