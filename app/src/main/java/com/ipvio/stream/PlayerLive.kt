package com.ipvio.stream

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import coil.compose.AsyncImage

/** Channel info block: logo, number, name, running show with progress and "Next". */
@Composable
fun LiveInfoBlock(item: Item?, title: String, number: Int, epg: List<EpgEntry>, modifier: Modifier = Modifier) {
    val nowE = Epg.current(epg)
    val nextE = if (nowE != null) epg.firstOrNull { it.start >= nowE.end } else null
    val logo = item?.logo
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(DS.RadiusM)).background(Color(0x24FFFFFF)),
            contentAlignment = Alignment.Center
        ) {
            if (logo != null) AsyncImage(logo, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
            else Text(raw = true, text = ShowName.of(title).take(2).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (number > 0) Text("$number", color = Accent2, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TNUM)
                Text(raw = true, text = ShowName.of(title), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (nowE != null) {
                val frac = ((System.currentTimeMillis() / 1000 - nowE.start).toFloat() / (nowE.end - nowE.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${hhmm(nowE.start)}–${hhmm(nowE.end)}", color = Accent2, fontSize = 18.sp, fontWeight = FontWeight.Bold, style = TNUM, maxLines = 1)
                    Text(raw = true, text = nowE.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(DS.Overlay3)) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Accent1))
                }
                if (nextE != null) {
                    Text("Danach ${hhmm(nextE.start)}  ${nextE.title}", color = PT.T2, fontSize = 15.sp, style = TNUM, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                val supported = item != null && Epg.supported(item)
                Text(
                    if (supported) "Kein Programm für diesen Sender" else "Kein Programm verfügbar",
                    color = Muted, fontSize = 15.sp, maxLines = 1
                )
            }
        }
    }
}

/**
 * Info bar when switching (1.2): across the full width at the bottom edge, soft dark gradient instead of a box.
 * Logo, LIVE, number, channel, quality, running show with time and progress, "Next" on the right.
 */
@Composable
fun LiveBanner(item: Item?, title: String, number: Int, epg: List<EpgEntry>, modifier: Modifier = Modifier) {
    val nowE = Epg.current(epg)
    val nextE = if (nowE != null) epg.firstOrNull { it.start >= nowE.end } else null
    val logo = item?.logo
    Box(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))) {
        Row(
            Modifier.fillMaxWidth().padding(start = PT.MarginX, end = PT.MarginX, top = 56.dp, bottom = PT.MarginY),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Box(
                Modifier.size(84.dp).clip(RoundedCornerShape(DS.RadiusM)).background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                if (logo != null) AsyncImage(logo, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                else Text(raw = true, text = ShowName.of(title).take(2).uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("LIVE", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE5484D)).padding(horizontal = 12.dp, vertical = 3.dp))
                    if (number > 0) Text("$number", color = Accent2, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = TNUM)
                    Text(raw = true, text = ShowName.of(title), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    item?.quality?.takeIf { it.isNotBlank() }?.let {
                        Text(raw = true, text = it, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x40FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                if (nowE != null) {
                    val frac = ((System.currentTimeMillis() / 1000 - nowE.start).toFloat() / (nowE.end - nowE.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(raw = true, text = nowE.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text("${hhmm(nowE.start)}–${hhmm(nowE.end)}", color = PT.T2, fontSize = 17.sp, style = TNUM, maxLines = 1)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF))) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Accent1))
                    }
                } else {
                    Text(if (item != null && Epg.supported(item)) "Kein Programm für diesen Sender" else "Kein Programm verfügbar", color = PT.T2, fontSize = 16.sp, maxLines = 1)
                }
            }
            if (nextE != null) {
                Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Danach", color = PT.T2, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(raw = true, text = "${hhmm(nextE.start)}  ${nextE.title}", color = Color.White, fontSize = 17.sp, style = TNUM, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Raw channel indexes used by the guide and the player list, emptied by [ScreenCaches]. */
internal object ChannelOverlayCache {
    val byId = LastResults<Map<String, Item>>(max = 1)
    val groups = LastResults<Map<String, List<Item>>>(max = 1)
    val polsatBox = LastResults<List<Item>>(max = 2)
    fun clear() { byId.clear(); groups.clear(); polsatBox.clear() }
}

/**
 * Channel list (Left in the live player): optional category column, channel column and on the right an info window
 * as a flat bar at the bottom of the picture. The behavior is exactly as before – only moved out and redesigned.
 */
@Composable
fun ChannelOverlay(
    liveAll: List<Item>, curId: String, curItem: Item?,
    chanCat: String, onChanCat: (String) -> Unit,
    showCats: Boolean, onShowCats: (Boolean) -> Unit,
    focusedCh: Item?, onFocusedCh: (Item) -> Unit,
    inHeader: Boolean, onInHeader: (Boolean) -> Unit,
    chanFocus: FocusRequester, catsFocus: FocusRequester, headerFocus: FocusRequester,
    onProgrammeDialog: (Boolean) -> Unit, onClose: () -> Unit, onPick: (Item, List<Item>) -> Unit
) {
    val ctx = LocalContext.current
    // T-069: built once per channel list and kept (ChannelOverlayCache): Left in the player opens the list without a pass over all channels
    val byId = remember(liveAll) { ChannelOverlayCache.byId.get(liveAll) { liveAll.associateBy { it.id } } }
    val bundleOn = General.bundleLive
    val autoGenres = LiveSettings.genres && AppSettings.ipvioFilter
    val hiddenNames = HiddenCats.list.toList()
    val hidden = remember(hiddenNames) { hiddenNames.toHashSet() }
    val polsatBox = remember(liveAll, hidden) {
        ChannelOverlayCache.polsatBox.get(liveAll, hidden) { PolsatBoxOrder.channels(liveAll, hidden) }
    }
    val groups = remember(liveAll, bundleOn, LiveSettings.genres, autoGenres, hidden, CatOrder.version) {
        val genres = if (LiveSettings.genres) LiveGenre.listed(liveAll, autoGenres).filterKeys { it !in hidden } else emptyMap()
        if (autoGenres) genres else {
            val raw = ChannelOverlayCache.groups.get(liveAll) { liveAll.groupBy { it.group } }.filterKeys { it !in hidden }
            val ordered = CatOrder.sorted(CatOrder.LIVE, raw.keys.toList()).associateWith { raw.getValue(it) }
            genres + if (bundleOn) CatBundleLogic.merge(ordered).filterKeys { it !in hidden } else ordered
        }
    }
    fun groupLabel(group: String): String = LiveGenre.byKey(group)?.label ?: ShowName.of(group)
    // Remembered: the overlay recomposes on every focus step (focusedCh), the lists only change with their sources
    val favIds = Library.favs.toList()
    val favItems = remember(byId, favIds) { favIds.mapNotNull { byId[it] } }
    val favouriteGroups = CatFavs.list.toList()
    val favCats = remember(groups, favouriteGroups) { favouriteGroups.filter { it in groups } }
    val catNames = remember(groups, favCats) { favCats + groups.keys.filter { it !in favCats } }
    // Own channel lists (created in the Live TV area with the menu key)
    val myLists = ChannelLists.lists.toList()
    val curList = ChannelLists.byKey(chanCat)
    val activeCat = remember(chanCat, curList, groups, bundleOn, polsatBox) {
        if (chanCat == FAV_CAT || chanCat == "ALL" || curList != null || chanCat in groups ||
            (chanCat == PolsatBoxOrder.KEY && polsatBox.isNotEmpty())) chanCat
        else CatBundleLogic.display(chanCat).takeIf { bundleOn && it in groups } ?: "ALL"
    }
    val rawChannels = remember(activeCat, favItems, liveAll, curList, groups, polsatBox) {
        when {
            activeCat == FAV_CAT -> favItems
            activeCat == "ALL" -> liveAll
            activeCat == PolsatBoxOrder.KEY -> polsatBox
            curList != null -> ChannelListLogic.resolve(curList, byId)
            else -> groups[activeCat].orEmpty()
        }
    }
    val bundle = remember(rawChannels, bundleOn) { if (bundleOn) LiveBundleLogic.bundle(rawChannels) else null }
    val chanList = bundle?.list ?: rawChannels
    val variants = bundle?.variants.orEmpty()
    val startIdx = remember(chanList, variants, curId) {
        chanList.indexOfFirst { it.id == curId || variants[it.id].orEmpty().any { option -> option.id == curId } }
    }
    val ls = key(activeCat) { rememberLazyListState(maxOf(startIdx - 2, 0)) }
    val fc = focusedCh ?: curItem
    val guideVariants = variants[fc?.id] ?: if (fc?.id == curId) {
        variants[chanList.getOrNull(startIdx)?.id].orEmpty()
    } else emptyList()
    // Program of the highlighted channel: only after a short pause and not while Up/Down is held (before, every step started a request)
    fun cachedFocus(item: Item) = EpgFull.peek(item) ?: Xmltv.startupFor(item, guideVariants)
    val fe by key(fc?.id) {
        produceState(fc?.let(::cachedFocus), Xmltv.revision, guideVariants) {
            if (fc == null) return@produceState
            value = cachedFocus(fc)
            if (Xmltv.startupFor(fc, guideVariants) != null || Epg.current(value.orEmpty()) != null) return@produceState
            kotlinx.coroutines.delay(250)
            while (LiveHold.active()) kotlinx.coroutines.delay(100)
            value = Xmltv.startupFor(fc, guideVariants) ?: EpgFull.get(fc, guideVariants)
        }
    }
    val nowE = Epg.current(fe.orEmpty())
    val hasDescription = fc != null && nowE?.desc?.isNotBlank() == true
    val readFocus = remember { FocusRequester() }
    var readFocused by remember { mutableStateOf(false) }
    var lastChannelFocus by remember(activeCat) { mutableStateOf(chanFocus) }
    var reading by remember { mutableStateOf<Pair<Item, EpgEntry>?>(null) }
    fun readProgramme(): Boolean {
        if (fc == null || nowE == null || !hasDescription) return false
        reading = fc to nowE
        onProgrammeDialog(true)
        return true
    }
    reading?.let { (channel, programme) ->
        ProgrammeDescriptionDialog(channel, programme) {
            reading = null
            onProgrammeDialog(false)
        }
    }
    val panelShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)

    Row(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown && event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_INFO && readProgramme()
    }) {
        if (showCats) {
            Column(
                Modifier.fillMaxHeight().width(300.dp).background(Color(0xF50C0D16)).padding(16.dp)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) false
                        else if (e.key == Key.DirectionRight) { onShowCats(false); true }
                        else if (e.key == Key.DirectionLeft) true
                        else false
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Kategorien", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("OK halten = Kategorie als Favorit", color = Muted, fontSize = 13.sp)
                LazyColumn {
                    item {
                        PCatRow("Favoriten", favItems.size, activeCat == FAV_CAT, true, if (activeCat == FAV_CAT) Modifier.focusRequester(catsFocus) else Modifier, null, { onChanCat(FAV_CAT) }) { onShowCats(false) }
                    }
                    items(myLists) { l ->
                        val k = ChannelListLogic.key(l)
                        PCatRow(l.name, ChannelListLogic.resolve(l, byId).size, activeCat == k, false, if (activeCat == k) Modifier.focusRequester(catsFocus) else Modifier, null, { onChanCat(k) }, icon = AIcon.Lists, raw = true) { onShowCats(false) }
                    }
                    item {
                        PCatRow("Alle Sender", liveAll.size, activeCat == "ALL", false, if (activeCat == "ALL") Modifier.focusRequester(catsFocus) else Modifier, null, { onChanCat("ALL") }) { onShowCats(false) }
                    }
                    if (polsatBox.isNotEmpty()) item(key = PolsatBoxOrder.KEY) {
                        val selected = activeCat == PolsatBoxOrder.KEY
                        PCatRow(PolsatBoxOrder.LABEL, polsatBox.size, selected, false,
                            if (selected) Modifier.focusRequester(catsFocus) else Modifier,
                            null, { onChanCat(PolsatBoxOrder.KEY) }, icon = AIcon.Lists) { onShowCats(false) }
                    }
                    items(catNames) { g ->
                        PCatRow(groupLabel(g), groups[g]?.size ?: 0, activeCat == g, g in favouriteGroups,
                            if (activeCat == g) Modifier.focusRequester(catsFocus) else Modifier,
                            { CatFavs.toggle(ctx, g) }, { onChanCat(g) }, raw = !LiveGenre.isGenreKey(g)) { onShowCats(false) }
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxHeight().width(430.dp).clip(panelShape)
                .background(PT.PanelBg).padding(16.dp)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) false
                    else if (readFocused && (e.key == Key.DirectionLeft || e.key == Key.DirectionDown)) {
                        runCatching { lastChannelFocus.requestFocus() }
                        true
                    }
                    else if (e.key == Key.DirectionRight && !showCats && !inHeader) {
                        if (readFocused || fc == null || (fe != null && !hasDescription)) onClose()
                        else if (hasDescription) runCatching { readFocus.requestFocus() }
                        true
                    }
                    else if (e.key == Key.DirectionLeft && !showCats && !inHeader) { onShowCats(true); true }
                    else false
                },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconLabel(
                when { activeCat == FAV_CAT -> AIcon.Star; curList != null || activeCat == PolsatBoxOrder.KEY -> AIcon.Lists; else -> null },
                when {
                    activeCat == FAV_CAT -> "Favoriten"
                    activeCat == "ALL" -> "Alle Sender"
                    activeCat == PolsatBoxOrder.KEY -> PolsatBoxOrder.LABEL
                    curList != null -> curList.name
                    else -> groupLabel(activeCat)
                },
                Color.White, 24.sp, FontWeight.ExtraBold, iconSize = 22.dp, iconTint = if (activeCat == FAV_CAT) PT.Gold else Color.White,
                raw = curList != null || (activeCat in groups && !LiveGenre.isGenreKey(activeCat))
            )
            val headerItems = listOf("ALL", FAV_CAT) + myLists.map { ChannelListLogic.key(it) } +
                listOfNotNull(PolsatBoxOrder.KEY.takeIf { polsatBox.isNotEmpty() }) + favCats
            LazyRow(Modifier.onFocusChanged { onInHeader(it.hasFocus) }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(headerItems) { index, name ->
                    val hl = ChannelLists.byKey(name)
                    FilterPill(
                        when (name) {
                            "ALL" -> "Alle"
                            FAV_CAT -> "Favoriten"
                            PolsatBoxOrder.KEY -> PolsatBoxOrder.LABEL
                            else -> hl?.name ?: groupLabel(name)
                        }, activeCat == name,
                        (if (name == activeCat) Modifier.focusRequester(headerFocus) else Modifier).onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) false
                            else if (ev.key == Key.DirectionDown) { runCatching { chanFocus.requestFocus() }; true }
                            else if (index == 0 && ev.key == Key.DirectionLeft) { onShowCats(true); true }
                            else if (index == headerItems.lastIndex && ev.key == Key.DirectionRight) { onClose(); true }
                            else false
                        },
                        aicon = if (name == FAV_CAT || name in CatFavs.list) AIcon.Star else if (hl != null || name == PolsatBoxOrder.KEY) AIcon.Lists else null,
                        raw = hl != null || (name in groups && !LiveGenre.isGenreKey(name))
                    ) { onChanCat(name) }
                }
            }
            val holdOpensMenu = myLists.isNotEmpty() || variants[fc?.id].orEmpty().size > 1
            Text(
                if (holdOpensMenu) "OK = ansehen  ·  halten = Menü  ·  Links = Kategorien"
                else "OK = ansehen  ·  halten = Favorit  ·  Links = Kategorien",
                color = Muted, fontSize = 13.sp
            )
            // Loading the programme must never push the channel list down.
            val readRowHeight = with(LocalDensity.current) { 20.sp.toDp().coerceAtLeast(18.dp) + 14.dp }
            Box(Modifier.fillMaxWidth().height(readRowHeight), contentAlignment = Alignment.CenterStart) {
                if (hasDescription) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallPill("Mehr lesen", Modifier.focusRequester(readFocus).onFocusChanged { readFocused = it.isFocused },
                            icon = AIcon.Info, onClick = { readProgramme() })
                        Text(ShowName.liveChannel(fc, fc.id in variants), color = Muted, fontSize = 13.sp, raw = true,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val jumpScope = androidx.compose.runtime.rememberCoroutineScope()
            LazyColumn(
                state = ls,
                // Held Up/Down: at most ~9 steps per second and no scroll animation per step (as in Live TV)
                modifier = Modifier.onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp) && e.nativeKeyEvent.repeatCount > 0) {
                        val now = android.os.SystemClock.uptimeMillis()
                        LiveHold.lastRepeat = now
                        if (now - LiveHold.lastStep < 110) true else { LiveHold.lastStep = now; false }
                    } else false
                }
            ) {
                itemsIndexed(chanList, key = { i, ch -> "${ch.id}#$i" }, contentType = { _, _ -> "ch" }) { i, it ->
                    val focus = if (i == startIdx || (startIdx < 0 && i == 0)) chanFocus else remember { FocusRequester() }
                    ChannelRow(
                        it, i == startIdx, Modifier.focusRequester(focus),
                        onFocus = { lastChannelFocus = focus; onFocusedCh(it); jumpScope.launch { holdJump(ls, i) } },
                        variants = variants[it.id].orEmpty(),
                        onVariant = { variant -> onPick(variant, LiveBundleLogic.withVariant(chanList, it, variant)) }
                    ) { onPick(it, chanList) }
                }
            }
        }
        // Program info: flat bar at the bottom over the picture (instead of a big card in the middle of the video)
        Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 28.dp, vertical = 28.dp), contentAlignment = Alignment.BottomCenter) {
            if (fc != null) {
                val barShape = RoundedCornerShape(DS.RadiusL)
                Row(
                    Modifier.fillMaxWidth().clip(barShape).background(PT.PanelBg).border(1.dp, PT.PanelBorder, barShape).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(DS.RadiusS)).background(Color(0x24FFFFFF)), contentAlignment = Alignment.Center) {
                        val lg = fc.logo
                        if (lg != null) AsyncImage(lg, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                        else Text(raw = true, text = ShowName.of(fc.title).take(2).uppercase(), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(raw = true, text = ShowName.of(fc.title), color = Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (nowE != null) Text("${hhmm(nowE.start)}–${hhmm(nowE.end)}", color = Accent2, fontSize = 14.sp, fontWeight = FontWeight.Bold, style = TNUM, maxLines = 1)
                        }
                        Text(raw = true, text = nowE?.title ?: Lang.tr(if (fe == null) "lädt …" else "Kein Programm für diesen Sender"),
                            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.padding(top = 3.dp, bottom = 3.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50))) {
                            if (nowE != null) {
                                val frac = ((System.currentTimeMillis() / 1000 - nowE.start).toFloat() / (nowE.end - nowE.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                                Box(Modifier.fillMaxSize().background(DS.Overlay3))
                                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Accent1))
                            }
                        }
                        Text(raw = true, text = nowE?.desc.orEmpty(), color = Tok.TextMid, fontSize = 15.sp,
                            lineHeight = 19.sp, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun PCatRow(
    label: String, count: Int, selected: Boolean, fav: Boolean, modifier: Modifier,
    onFav: (() -> Unit)?, onFocus: () -> Unit, icon: AIcon? = null, raw: Boolean = false, onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(DS.RadiusS)
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp).clip(shape)
            .background(if (f) Color.White else if (selected) DS.Overlay2 else Color.Transparent)
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onFocus() }
            .favKeys { onFav?.invoke() }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val ic = if (fav) AIcon.Star else icon
            if (ic != null) AppIcon(ic, if (f) PT.InkSoft else if (fav) PT.Gold else Color.White, size = 17.dp)
            Text(
                label, color = if (f) PT.Ink else Color.White, fontSize = 16.sp,
                fontWeight = if (selected || f) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, raw = raw
            )
        }
        Text("$count", color = if (f) PT.InkSoft else Muted, fontSize = 13.sp, style = TNUM)
    }
}

@Composable
private fun ChannelRow(
    item: Item, current: Boolean, modifier: Modifier, onFocus: () -> Unit,
    variants: List<Item>, onVariant: (Item) -> Unit, onClick: () -> Unit
) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(DS.RadiusS)
    // Cached program at once; otherwise wait briefly and not while Up/Down is held (rows that fly past load nothing)
    fun cached() = Epg.peek(item) ?: Xmltv.startupFor(item, variants).orEmpty()
    val epg by produceState(cached(), item.id, variants, Xmltv.revision) {
        value = cached()
        if (Epg.current(value) != null) return@produceState
        kotlinx.coroutines.delay(150)
        while (LiveHold.active()) kotlinx.coroutines.delay(120)
        value = Epg.now(item, variants)
    }
    val nowE = Epg.current(epg)
    var menu by remember { mutableStateOf(false) }
    if (menu) Box { ChannelMenu(item, null, null, variants, onVariant) { menu = false } }
    Row(
        modifier.fillMaxWidth().padding(vertical = 3.dp).clip(shape)
            .background(if (f) Color.White else if (current) DS.Overlay2 else Color.Transparent)
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onFocus() }
            .menuKeys(onMenu = { menu = true }, onLong = {
                if (variants.size > 1 || ChannelLists.lists.isNotEmpty()) { menu = true; return@menuKeys }
                val on = !Library.isFav(item.id)
                Library.toggleFav(ctx, item.id)
                android.widget.Toast.makeText(ctx, Lang.tr(if (on) "Zu Favoriten hinzugefügt" else "Aus Favoriten entfernt"), android.widget.Toast.LENGTH_SHORT).show()
            })
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(DS.RadiusXs)).background(if (f) Color(0x14000000) else DS.Overlay2), contentAlignment = Alignment.Center) {
            if (item.logo != null) AsyncImage(item.logo, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                ShowName.liveChannel(item, variants.isNotEmpty()), color = if (f) PT.Ink else Color.White, fontSize = 17.sp,
                fontWeight = if (current || f) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, raw = true
            )
            Text(raw = true, text = nowE?.let { "${hhmm(it.start)}  ${it.title}" } ?: ShowName.of(item.group),
                color = if (f) PT.InkSoft else if (nowE != null) Accent2 else Muted, fontSize = 13.sp,
                style = TNUM, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50))) {
                if (nowE != null) {
                    val frac = ((System.currentTimeMillis() / 1000 - nowE.start).toFloat() / (nowE.end - nowE.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxSize().background(if (f) Color(0x26000000) else DS.Overlay3))
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Accent1))
                }
            }
        }
        if (Catchup.version >= 0 && Catchup.has(item)) AppIcon(AIcon.Catchup, if (f) PT.InkSoft else Accent2, size = 18.dp)
        if (DeadLinks.isDead(item.url)) AppIcon(AIcon.Warning, if (f) PT.InkSoft else PT.Gold, size = 18.dp)
        if (Library.isFav(item.id)) AppIcon(AIcon.Star, if (f) PT.InkSoft else PT.Gold, size = 18.dp)
    }
}

/**
 * Recently watched channels (wish from the Wishbox): a row in the live controls (OK while watching) to switch back quickly.
 * Uses the existing history ([History]); the current channel is left out. Resolved in one pass over the channels in the
 * background, so opening the controls stays fast with very large playlists.
 */
@Composable
fun RecentChannelsRow(liveAll: List<Item>, curId: String, onLabel: (String) -> Unit, onPick: (Item) -> Unit) {
    val recent by produceState(emptyList<Item>(), liveAll, curId, History.ids.size) {
        val want = History.ids.toList().filter { it != curId }.take(40)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val pos = HashMap<String, Int>(want.size * 2)
            want.forEachIndexed { i, id -> pos.putIfAbsent(id, i) }
            val out = arrayOfNulls<Item>(want.size)
            for (x in liveAll) { val p = pos[x.id] ?: continue; if (out[p] == null) out[p] = x }
            out.filterNotNull().take(10)
        }
    }
    if (recent.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Zuletzt gesehen", color = Muted, fontSize = 13.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recent, key = { it.id }) { ch -> RecentChannelChip(ch, onLabel) { onPick(ch) } }
        }
    }
}

@Composable
private fun RecentChannelChip(item: Item, onLabel: (String) -> Unit, onClick: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(DS.RadiusS)
    Row(
        Modifier.height(44.dp).widthIn(max = 220.dp).clip(shape)
            .background(if (f) Color.White else Color(0x24FFFFFF))
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onLabel(item.title) }
            // W-009: long OK removes the channel from "Recently watched"
            .favKeys { removeRecent(ctx, item) }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            val lg = item.logo
            if (lg != null) AsyncImage(lg, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Text(raw = true, text = ShowName.of(item.title).take(2).uppercase(), color = if (f) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(raw = true, text = ShowName.of(item.title), color = if (f) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
