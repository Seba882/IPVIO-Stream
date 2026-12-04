package com.ipvio.stream

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

object ZapContext {
    var list: List<Item> = emptyList()
    /** Category from which playback was started (e.g. own channel list "L:3") – the player shows it when switching channels. */
    var key: String? = null
}

/** How long the focus must rest on a category before the channel column switches to it (ms). */
// T-069d: 140 ms (before 220 ms); still longer than the key repeat, so holding Down builds no list on the way
private const val CAT_REST_MS = 140L

/** Remembers the last chosen category / list in Live TV (also across a restart). */
object LiveMemory {
    fun sel(c: android.content.Context): String? = Profiles.sp(c, "ipvio_live").getString("sel", null)
    fun setSel(c: android.content.Context, k: String) { if (!PrivateCats.isPrivate(Kind.LIVE, k)) Profiles.sp(c, "ipvio_live").edit().putString("sel", k).apply() }
}

/** Entering a name (new channel list, rename). */
private class NameAsk(val title: String, val initial: String, val onSave: (String) -> Unit)


/** Held Up/Down key in the channel list: time of the last repeat event (plain field, not state, so writing it never recomposes). */
object LiveHold {
    @Volatile var lastRepeat = 0L
    /** True while the key is held (a repeat arrived within the last 300 ms). */
    fun active(): Boolean = android.os.SystemClock.uptimeMillis() - lastRepeat < 300
    /** Time of the last repeat that was let through to the list (key-repeat throttle). */
    @Volatile var lastStep = 0L
}

/**
 * While Up/Down is held, the list jumps to the focused row at once instead of animating every step: the scroll animation of
 * one step takes longer than the pause between two held steps, so the list was animating without a break while new rows
 * were built. Single key presses keep the soft scrolling. Does nothing when the row is already fully visible.
 */
internal suspend fun holdJump(state: LazyListState, index: Int) {
    if (!LiveHold.active()) return
    val info = state.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val peek = 90   // same margin as the app-wide soft scrolling
    if (row.offset < info.viewportStartOffset) state.scrollToItem(index, -peek)
    else if (row.offset + row.size > info.viewportEndOffset) state.scrollToItem(index, -(info.viewportEndOffset - peek - row.size).coerceAtLeast(0))
}

/** T-069: filtered channel lists of the last visit (playlist filter, private categories); emptied by [ScreenCaches]. */
internal object LiveListCache {
    val live = LastResults<List<Item>>(max = 1)
    val groups = LastResults<Map<String, List<Item>>>(max = 1)
    /** Channels by id, only built when an own channel list needs it */
    val byId = LastResults<Map<String, Item>>(max = 1)
    fun clear() { live.clear(); groups.clear(); byId.clear() }
}

/** Last read recordings (session only), shown while the folder is read again in the background. */
private object LiveRecCache {
    @Volatile var items: List<Item> = emptyList()
}

/** Reads the focused channel only here, so a focus change recomposes the backdrop and not the whole Live TV tab. */
@Composable
private fun FocusedBackdrop(focused: State<Item?>, modifier: Modifier) { LiveBackdrop(focused.value, modifier) }

@Composable
private fun FocusedNowPanel(focused: State<Item?>, fallback: Item?, compact: Boolean = false) { LiveNowPanel(focused.value ?: fallback, compact = compact) }

@Composable
fun LiveTab(liveAll: List<Item>, groupsAll: Map<String, List<Item>>, favsAll: List<Item>, onOpen: (Item) -> Unit, onPlayNow: (Item) -> Unit, onGuide: () -> Unit) {
    val ctx = LocalContext.current
    // Several playlists: switch source with one press (All → Playlist 1 → Playlist 2 → …)
    val srcNames = PlaylistStore.sourceNames
    var plOpen by remember { mutableStateOf(false) }
    var plBack by remember { mutableStateOf(false) }
    val plFocus = remember { FocusRequester() }
    // After closing the selection bring the focus back to the row (otherwise it gets lost)
    LaunchedEffect(plBack) { if (plBack) { plBack = false; runCatching { plFocus.requestFocus() } } }
    val plScope = rememberCoroutineScope()
    // Playlists used by Live TV (T-051): source indices, empty = all shown playlists
    val srcVer = AreaSource.version
    val srcK = remember(srcVer, srcNames, PlaylistMode.version) { AreaSource.sources(ctx, SectionSourceLogic.SECTION_LIVE) }
    // Private categories (T-028) stay in their own category only: not in "All channels", genres, search, Multi view
    // T-069: the filtered lists come from LiveListCache, so every visit of Live TV gets the same list objects back: the genre
    // rows (LiveGenre.split, a pass with patterns over all channels) and the bundles are then found in their caches instead of
    // being computed again on the main thread each time the tab opens with a playlist filter or private categories.
    val live = remember(liveAll, srcK, PrivateCats.version) {
        LiveListCache.live.get(liveAll, srcK to PrivateCats.version) { PrivateCats.filter(if (srcK.isEmpty()) liveAll else liveAll.filter { it.src in srcK }) }
    }
    // Categories that differ only by picture quality ("… HD", "… UHD") become one, with the same setting as the channels
    val groups0 = remember(groupsAll, srcK) {
        if (srcK.isEmpty()) groupsAll else LiveListCache.groups.get(groupsAll, srcK) {
            LinkedHashMap<String, List<Item>>().also { m ->
                for ((g, l) in groupsAll) { val f = l.filter { it.src in srcK }; if (f.isNotEmpty()) m[g] = f }
            }
        }
    }
    val groups = remember(groups0, General.bundleLive) { if (General.bundleLive) CatBundleLogic.merge(groups0) else groups0 }
    // Genres (sports, movies, documentary, kids, news, music) – detected by category and channel name
    val genres = remember(live, AppSettings.ipvioFilter) { LiveGenre.listed(live, AppSettings.ipvioFilter) }
    val favs = remember(favsAll, srcK, PrivateCats.version) { PrivateCats.filter(if (srcK.isEmpty()) favsAll else favsAll.filter { it.src in srcK }) }
    CatFavs.init(ctx)
    ChannelLists.init(ctx)
    LaunchedEffect(ctx) { LiveQuality.init(ctx) }
    // Last chosen category / list (round 14): the same one again after Back from the player and after a restart
    // The tab opens on "Start" (home), except when coming back from a stream: then the last category with its channel list.
    // LastFocus.pending is set exactly in that case (MainActivity, back from the player).
    var sel by remember { mutableStateOf(if (LastFocus.pending != null) LiveMemory.sel(ctx) ?: "HOME" else "HOME") }
    // The highlighted category follows the focus at once; the channel column (and everything computed from it) follows
    // [sel] only after the focus has rested for a moment. Holding Down in the category column used to rebuild the channel
    // list (grouping, quality bundling, all rows) for every category it passed, which made the scrolling stutter.
    var hot by remember { mutableStateOf(sel) }
    LaunchedEffect(sel) { if (hot != sel) hot = sel }   // other places set [sel] directly (menus, new list, search)
    LaunchedEffect(hot) { if (hot != sel) { kotlinx.coroutines.delay(CAT_REST_MS); sel = hot } }
    HiddenCats.init(ctx)
    CatOrder.init(ctx)
    // Channel name search ("SEARCH" entry): text is kept while the tab is open
    var query by remember { mutableStateOf("") }
    var showMulti by remember { mutableStateOf(false) }
    if (showMulti) MultiViewScreen(live) { showMulti = false }
    val searchReq = remember { FocusRequester() }
    // First key of the on-screen keyboard shown in the search (right side)
    val kbFirst = remember { FocusRequester() }
    val favCats = CatFavs.list.filter { it in groups && it !in HiddenCats.list }
    val myLists = ChannelLists.lists.toList()
    val hiddenGroups = HiddenCats.list.toSet()
    val polsatBox = remember(live, hiddenGroups) {
        ChannelOverlayCache.polsatBox.get(live, hiddenGroups) { PolsatBoxOrder.channels(live, hiddenGroups) }
    }
    // Only built when an own channel list needs it (thousands of channels, not needed for opening the tab)
    val byIdLazy = remember(live) { lazy { LiveListCache.byId.get(live) { live.associateBy { it.id } } } }
    // Order: favorites, own channel lists, "New channel list", all channels, categories
    // Recordings (round 20): own category as soon as there are any
    // Reading the recordings folder (also USB storage) is file I/O: done in the background, the last result shows meanwhile
    val recs by produceState(LiveRecCache.items, Recorder.active.size, sel == "REC") {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Recorder.list(ctx).map { Recorder.itemOf(it) } }
        LiveRecCache.items = value
    }
    remember { LiveSettings.init(ctx); 0 }   // #96: switch for the automatic genre categories
    // T-077: genre rows take part in the category order (they can be moved); default order unchanged: genres, favourites, providers
    val genreKeys = LiveGenreLogic.visible(genres.keys, HiddenCats.list, LiveSettings.genres)
    val liveOrderKeys = (genreKeys + favCats + groups.keys.toList()).distinct()
    // Every move saves the whole own order: include hidden categories and genre rows, or they would be dropped (T-077)
    val liveMoveKeys = (liveOrderKeys + groupsAll.keys.toList()).distinct()
    val names = (if (PlaylistStore.lists.size > 1) listOf("PL") else emptyList()) + listOf("HOME", "GUIDE", "SEARCH", "MULTI", FAV_CAT) +
        (if (recs.isNotEmpty()) listOf("REC") else emptyList()) + myLists.map { ChannelListLogic.key(it) } + listOf("NEW", "ALL") +
        listOfNotNull(PolsatBoxOrder.KEY.takeIf { polsatBox.isNotEmpty() }) +
        CatOrder.sorted(CatOrder.LIVE, liveOrderKeys).filter { it !in HiddenCats.list } +
        (if (HiddenCats.list.any { it in groups || it in genres }) listOf("HIDDEN") else emptyList())
    val catKeys = remember(names) { val seen = HashSet<String>(); names.mapIndexed { i, n -> if (seen.add(n)) n else "$n#$i" } }
    val curList = ChannelLists.byKey(sel)
    // Own list currently being filled (OK on a channel adds it); declared early because bundling depends on it
    var addTo by remember { mutableStateOf<Int?>(null) }
    // Adding channels opens the name search (stays open: add several channels, change the search text in between)
    var addFocusTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(addFocusTick) { if (addFocusTick > 0) { kotlinx.coroutines.delay(300); runCatching { kbFirst.requestFocus() } } }
    // Name search in the background: typing stays smooth, the previous hits stay visible until the new ones are there
    val searchOn = sel == "SEARCH"
    val searchRes by produceState(if (addTo != null && query.isBlank()) live else emptyList(), live, query, addTo, searchOn) {
        if (!searchOn) return@produceState
        // Short pause while typing: a new letter cancels the pending search instead of queueing a full pass over all channels
        if (query.isNotBlank()) kotlinx.coroutines.delay(120)
        value = if (addTo != null && query.isBlank()) live
            else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ChannelSearch.filter(live, query) }
    }
    val rawList = when {
        sel == FAV_CAT -> favs
        sel == "ALL" -> live
        sel == PolsatBoxOrder.KEY -> polsatBox
        sel == "SEARCH" -> searchRes
        sel == "HOME" -> emptyList()
        LiveGenre.isGenreKey(sel) -> genres[sel].orEmpty()
        sel == "REC" -> recs
        curList != null -> ChannelListLogic.resolve(curList, byIdLazy.value)
        else -> groups[sel].orEmpty()
    }
    // Quality variants of one channel as a single row (not in favorites, own lists, recordings or while filling a list)
    val bundleOn = General.bundleLive && sel != FAV_CAT && sel != "REC" && curList == null && addTo == null
    val bundled = remember(rawList, bundleOn) { if (bundleOn) LiveBundleLogic.bundle(rawList) else null }
    val list = bundled?.list ?: rawList
    val variantsOf = bundled?.variants.orEmpty()
    // requestFocus() returns false (no exception) when the row is not composed (scrolled away). Check that result,
    // otherwise runCatching reports success and no retry happens.
    fun focusOk(r: FocusRequester): Boolean = runCatching { r.requestFocus() }.getOrDefault(false)
    val firstChan = remember { FocusRequester() }
    // Back from the player: the last watched channel gets the focus (not the sidebar)
    val chanState = remember { LazyListState() }
    val restoreReq = remember { FocusRequester() }
    // Up/Down wrap-around at the ends of the channel list (#107): last row requester and the focused row index
    val lastChan = remember { FocusRequester() }
    var chanFocusIdx by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    fun wrapChan(target: Int) {
        plScope.launch {
            chanState.scrollToItem(target)
            val req = if (target == 0) firstChan else lastChan
            // The target row is composed after the scroll; retry briefly until its focus requester is attached
            repeat(20) {
                if (focusOk(req)) return@launch
                kotlinx.coroutines.delay(30)
            }
        }
    }
    val restoreId = remember { LastFocus.pending }
    LaunchedEffect(Unit) {
        val id = restoreId ?: return@LaunchedEffect
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return@LaunchedEffect
        runCatching { chanState.scrollToItem(maxOf(i - 2, 0)) }
        repeat(15) {
            kotlinx.coroutines.delay(80)
            if (focusOk(restoreReq)) { LastFocus.pending = null; return@LaunchedEffect }
        }
    }
    var askDelete by remember { mutableStateOf(false) }
    val catState = remember { LazyListState() }
    // Focus is in the channel list (set by enterChannels, cleared when the focus goes back to the categories)
    var inChannels by remember { mutableStateOf(false) }
    // Like Movies/Series ("Mit Hoch/Runter verschieben"): the category floats, Up/Down move it, OK or Back puts it down
    var floatingCat by remember { mutableStateOf<String?>(null) }
    // Issue 15: Right (like OK) on a category enters the channel list. The first row is not composed when the list is still
    // scrolled from another category; then scroll to the top first and focus it once it is laid out.
    fun enterChannels() {
        inChannels = true
        if (sel != hot) {
            // Right/OK before the channel column caught up with the focused category: show it now, then focus its first row
            sel = hot
            plScope.launch {
                kotlinx.coroutines.delay(40)
                runCatching { chanState.scrollToItem(0) }
                repeat(15) { kotlinx.coroutines.delay(30); if (focusOk(firstChan)) return@launch }
            }
            return
        }
        if (focusOk(firstChan)) return
        plScope.launch {
            runCatching { chanState.scrollToItem(0) }
            repeat(10) { kotlinx.coroutines.delay(30); if (focusOk(firstChan)) return@launch }
        }
    }
    // Issue 14: Left from the channel list goes back to the chosen category, not to whatever row is next to the focused channel.
    // The chosen row may be scrolled out of the category column: bring it into view first. False = let the default handle it.
    fun backToCategory(): Boolean {
        inChannels = false
        val idx = names.indexOf(hot)
        if (idx < 0) return false
        if (catState.layoutInfo.visibleItemsInfo.any { it.index == idx } && focusOk(ContentFocus.req)) return true
        plScope.launch {
            runCatching { catState.scrollToItem(maxOf(idx - 3, 0)) }
            repeat(10) { kotlinx.coroutines.delay(30); if (focusOk(ContentFocus.req)) return@launch }
        }
        return true
    }
    // Focus is in the channel list: BACK goes to the chosen category like Left does, instead of opening the sidebar.
    // Not while an own list is being filled (there BACK finishes adding, see BackHandler below).
    androidx.activity.compose.BackHandler(enabled = inChannels && addTo == null) { backToCategory() }
    // Floating category: Back puts it down (does not leave the tab)
    androidx.activity.compose.BackHandler(enabled = floatingCat != null) { floatingCat = null }
    // Keep the floating category in view while it moves (moving to the top or bottom jumps far)
    LaunchedEffect(names, floatingCat) {
        val f = floatingCat ?: return@LaunchedEffect
        val j = names.indexOf(f)
        if (j >= 0 && catState.layoutInfo.visibleItemsInfo.none { it.index == j }) runCatching { catState.scrollToItem(maxOf(j - 3, 0)) }
    }
    var ask by remember { mutableStateOf<NameAsk?>(null) }
    SideEffect { ContentFocus.tab = 3 }
    // Selection points to a deleted list: back to "All channels"
    LaunchedEffect(sel, myLists.size) { if (ChannelListLogic.idOfKey(sel) != null && curList == null) sel = "ALL" }
    // #96: the selected automatic genre category is switched off: back to "All channels"
    LaunchedEffect(sel, LiveSettings.genres) { if (!LiveSettings.genres && LiveGenre.isGenreKey(sel)) sel = "ALL" }

    // Add a channel to an own list: in "All channels"/categories OK adds the channel (instead of starting it)
    val addList = addTo?.let { id -> myLists.firstOrNull { it.id == id } }
    fun finishAdd() { val id = addTo; addTo = null; if (id != null) sel = ChannelListLogic.PREFIX + id }
    androidx.activity.compose.BackHandler(enabled = addList != null) { finishAdd() }

    // Without a window and without a keyboard: the list is created right away with a default name (renaming works any time)
    fun newList(first: String?) {
        val id = ChannelLists.create(ctx, Lang.tr("Senderliste " + (myLists.size + 1)), first)
        sel = ChannelListLogic.PREFIX + id
        if (first == null) Toast.makeText(ctx, Lang.tr("Liste angelegt. Mit „Sender hinzufügen“ füllen."), Toast.LENGTH_SHORT).show()
    }

    // Round 17b: the selected channel determines the background and the big display on the right ("What is on now")
    // Kept as State and read only in FocusedBackdrop / FocusedNowPanel (see there)
    val focusedState = remember { mutableStateOf<Item?>(null) }
    // 17c: switch only after a short dwell (no loading of logo and program while paging quickly)
    var focusTarget by remember { mutableStateOf<Item?>(null) }
    // snapshotFlow instead of LaunchedEffect(focusTarget): reading the state in composition would recompose the whole tab on every focus move
    // (held Down key = dozens of recompositions per second on a Fire TV stick)
    LaunchedEffect(Unit) {
        // T-069d: the info follows after 200 ms of rest (before 300 ms)
        snapshotFlow { focusTarget }.collectLatest { t -> if (focusedState.value != null) kotlinx.coroutines.delay(200); focusedState.value = t }
    }
    Box(Modifier.fillMaxSize()) {
        FocusedBackdrop(focusedState, Modifier.fillMaxSize())
        Row(Modifier.fillMaxSize().padding(top = 20.dp)) {
            // Up on the first category goes to the last one and Down on the last goes to the first (like the channel list, #107).
            // Same pattern as the channel list: one key handler on the list, the focused row index is tracked.
            val firstCat = remember { FocusRequester() }
            val lastCat = remember { FocusRequester() }
            var catFocusIdx by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
            fun wrapCat(target: Int) {
                plScope.launch {
                    catState.scrollToItem(target)
                    val req = if (target == 0) firstCat else lastCat
                    // The target row is composed after the scroll; retry briefly until its focus requester is attached
                    repeat(20) {
                        if (focusOk(req)) return@launch
                        kotlinx.coroutines.delay(30)
                    }
                }
            }
            LazyColumn(
                Modifier.width(270.dp).fillMaxHeight().padding(start = 24.dp, end = 8.dp).onPreviewKeyEvent { e ->
                    // Edge wrap only when no category is being moved (a moved category uses Up/Down itself)
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp) && e.nativeKeyEvent.repeatCount == 0 && floatingCat == null &&
                        GuideWrapLogic.wrapTarget(catFocusIdx, names.size, e.key == Key.DirectionDown)?.let { wrapCat(it) } != null) true
                    else false
                },
                state = catState, verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Stable keys: after moving a category, focus and menu state move with the row (duplicates get an index suffix)
                itemsIndexed(names, key = { i, n -> catKeys.getOrElse(i) { "$n#$i" } }) { i, n ->
                    val ml = ChannelLists.byKey(n)
                    if (n == "GUIDE") {
                        CatRow("TV-Guide", -1, false, Modifier, onFocus = { catFocusIdx = i }, onRight = onGuide, onFav = {}, icon = AIcon.Grid, onClick = onGuide)
                        return@itemsIndexed
                    }
                    if (n == "MULTI") {
                        CatRow(Lang.tr("Mehrfachansicht"), -1, false, Modifier, onFocus = { catFocusIdx = i }, onRight = { enterChannels() }, onFav = {}, icon = AIcon.Layers, raw = true) { showMulti = true }
                        return@itemsIndexed
                    }
                    if (n == "SEARCH") {
                        CatRow(
                            Lang.tr("Sender suchen") + if (query.isNotBlank()) ": $query" else "", -1, hot == "SEARCH",
                            if (hot == "SEARCH") Modifier.focusRequester(ContentFocus.req) else Modifier,
                            onFocus = { hot = "SEARCH"; sel = "SEARCH"; catFocusIdx = i },
                            onRight = { runCatching { kbFirst.requestFocus() } },
                            onFav = {}, icon = AIcon.Edit, raw = true
                        ) { hot = "SEARCH"; sel = "SEARCH"; runCatching { kbFirst.requestFocus() } }   // touch: no focus change on tap
                        return@itemsIndexed
                    }
                    if (n == "PL") {
                        // Choose playlists (T-051): tick several shown playlists, "All", or activate one that is not shown yet
                        var plChanged by remember { mutableStateOf(false) }
                        val lbl = Lang.tr("Playlist") + ": " + sectionPlaylistValue(ctx, SectionSourceLogic.SECTION_LIVE, AreaSource.selectedKeys(ctx, SectionSourceLogic.SECTION_LIVE))
                        Box {
                            CatRow(lbl, -1, false, Modifier.focusRequester(plFocus), onFocus = { catFocusIdx = i }, onRight = { enterChannels() }, onFav = {}, icon = AIcon.Download, raw = true) { plChanged = false; plOpen = true }
                            if (plOpen) SectionPlaylistPopup(SectionSourceLogic.SECTION_LIVE, onChanged = { plChanged = true }) {
                                plOpen = false; plBack = true
                                // The chosen category may not exist in the new selection: then "All channels"
                                if (plChanged) sel = "ALL"
                            }
                        }
                        return@itemsIndexed
                    }
                    if (n == "SRC") {
                        val lbl = Lang.tr("Quelle") + ": " + (if (srcK.isEmpty()) Lang.tr("Alle") else srcK.sorted().mapNotNull { srcNames.getOrNull(it) }.joinToString(", ").ifEmpty { Lang.tr("Keine Playlist") })
                        CatRow(lbl, -1, false, Modifier, onFocus = { catFocusIdx = i }, onRight = { enterChannels() }, onFav = {}, icon = AIcon.Sliders, raw = true) {
                            // One press: All -> first shown playlist -> next -> ... -> All (same order as before)
                            val cur = if (srcK.size == 1) srcK.first() else -1
                            val next = cur + 1
                            AreaSource.selectSource(ctx, SectionSourceLogic.SECTION_LIVE, if (next >= srcNames.size) -1 else next)
                            // The chosen category may not exist in the other source: then "All channels"
                            if (sel != FAV_CAT && sel != "ALL" && ChannelLists.byKey(sel) == null) sel = "ALL"
                        }
                        return@itemsIndexed
                    }
                    if (n == "HIDDEN") {
                        var hidMenu by remember { mutableStateOf(false) }
                        val hid = HiddenCats.list.filter { it in groups || it in genres }
                        Box {
                            CatRow(Lang.tr("Ausgeblendete") + " (" + hid.size + ")", -1, false, Modifier, onFocus = { catFocusIdx = i }, onRight = {}, onFav = {}, icon = AIcon.Sliders, raw = true) { hidMenu = true }
                            if (hidMenu) OptionPopup(listOf("Alle wieder einblenden") + hid.map { LiveGenre.byKey(it)?.label ?: it }, -1, { hidMenu = false }) { i ->
                                hidMenu = false
                                if (i == 0) HiddenCats.showAll(ctx) else HiddenCats.show(ctx, hid[i - 1])
                            }
                        }
                        return@itemsIndexed
                    }
                    if (n == "NEW") {
                        CatRow("Neue Senderliste", -1, false, Modifier, onFocus = { catFocusIdx = i }, onRight = { enterChannels() }, onFav = {}, icon = AIcon.Plus) { newList(null) }
                        return@itemsIndexed
                    }
                    val label = when {
                        n == FAV_CAT -> "Favoriten"
                        n == "HOME" -> "Start"
                        n == "ALL" -> "Alle Sender"
                        n == PolsatBoxOrder.KEY -> PolsatBoxOrder.LABEL
                        n == "REC" -> "Aufnahmen"
                        LiveGenre.isGenreKey(n) -> LiveGenre.byKey(n)?.label ?: n
                        ml != null -> ml.name
                        else -> n
                    }
                    val icon = when {
                        n == FAV_CAT || n in CatFavs.list -> AIcon.Star
                        n == "REC" -> AIcon.Download
                        n == "HOME" -> AIcon.Live
                        LiveGenre.isGenreKey(n) -> AIcon.Live
                        ml != null || n == PolsatBoxOrder.KEY -> AIcon.Lists
                        else -> null
                    }
                    val count = when {
                        n == FAV_CAT -> favs.size
                        n == "ALL" -> live.size
                        n == PolsatBoxOrder.KEY -> polsatBox.size
                        n == "HOME" -> 0
                        n == "REC" -> recs.size
                        LiveGenre.isGenreKey(n) -> genres[n]?.size ?: 0
                        ml != null -> ChannelListLogic.resolve(ml, byIdLazy.value).size
                        else -> groups[n]?.size ?: 0
                    }
                    var listMenu by remember { mutableStateOf(false) }
                    var catMenu by remember { mutableStateOf(false) }
                    var genMenu by remember { mutableStateOf(false) }
                    val plainCat = ml == null && n != FAV_CAT && n != "ALL" && n != "REC" && n != "HOME" && !LiveGenre.isGenreKey(n) && groups.containsKey(n)
                    // Movable: provider categories and genre rows (T-077)
                    val moveCat = plainCat || LiveGenre.isGenreKey(n)
                    Box {
                        CatRow(
                            label, count, n == hot,
                            (if (n == hot) Modifier.focusRequester(ContentFocus.req) else Modifier).then(
                                if (i == names.lastIndex) Modifier.focusRequester(lastCat) else Modifier
                            ).then(
                                if (i == 0) Modifier.focusRequester(firstCat) else Modifier
                            ).then(
                                if (moveCat && floatingCat == n) Modifier.onPreviewKeyEvent { k ->
                                    // While floating every key belongs to the move: Up/Down move, OK puts it down, Left/Right do nothing
                                    if (k.type != KeyEventType.KeyDown) return@onPreviewKeyEvent k.key != Key.Back
                                    when (k.key) {
                                        Key.DirectionUp -> { CatOrder.move(ctx, CatOrder.LIVE, liveMoveKeys, n, -1); true }
                                        Key.DirectionDown -> { CatOrder.move(ctx, CatOrder.LIVE, liveMoveKeys, n, 1); true }
                                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { floatingCat = null; true }
                                        Key.Back -> false
                                        else -> true
                                    }
                                } else Modifier
                            ),
                            onFocus = { hot = n; inChannels = false; catFocusIdx = i }, onRight = { enterChannels() },
                            onFav = { if (ml != null) listMenu = true else if (plainCat) catMenu = true else if (LiveGenre.isGenreKey(n)) genMenu = true else if (n != FAV_CAT && n != "ALL" && n != "REC" && n != PolsatBoxOrder.KEY && !LiveGenre.isGenreKey(n)) CatFavs.toggle(ctx, n) },
                            icon = icon, raw = ml != null,
                            floating = moveCat && floatingCat == n
                        ) { if (floatingCat == null) { hot = n; enterChannels() } }   // touch: a tap does not move focus, so set the category here
                        // Menu of a provider category: favorite on/off, hide, move, sorting of all categories
                        var sortMenu by remember { mutableStateOf(false) }
                        // Menu of a genre category (Sports, Movies, ...): hide
                        if (genMenu && LiveGenre.isGenreKey(n)) OptionPopup(
                            listOf("Kategorie ausblenden", "Mit Hoch/Runter verschieben", "Nach oben verschieben", "Nach unten verschieben", "An den Anfang verschieben", "Ans Ende verschieben"), -1, { genMenu = false }
                        ) { i ->
                            genMenu = false
                            when (i) {
                                0 -> { if (sel == n) sel = "ALL"; HiddenCats.hide(ctx, n) }
                                1 -> floatingCat = n
                                2 -> CatOrder.move(ctx, CatOrder.LIVE, liveMoveKeys, n, -1)
                                3 -> CatOrder.move(ctx, CatOrder.LIVE, liveMoveKeys, n, 1)
                                4 -> CatOrder.toTop(ctx, CatOrder.LIVE, liveMoveKeys, n)
                                else -> CatOrder.toBottom(ctx, CatOrder.LIVE, liveMoveKeys, n)
                            }
                        }
                        if (catMenu && plainCat) OptionPopup(
                            listOf(
                                if (n in CatFavs.list) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen", "Kategorie ausblenden",
                                if (PrivateCats.isPrivate(Kind.LIVE, n)) "Nicht mehr privat" else "Privat machen",
                                "Mit Hoch/Runter verschieben", "Nach oben verschieben", "Nach unten verschieben", "An den Anfang verschieben", "Ans Ende verschieben", "Kategorien sortieren …"
                            ), -1, { catMenu = false }
                        ) { i ->
                            catMenu = false
                            val all = liveMoveKeys
                            when (i) {
                                0 -> CatFavs.toggle(ctx, n)
                                1 -> { if (sel == n) sel = "ALL"; HiddenCats.hide(ctx, n) }
                                2 -> privateToggle(ctx, Kind.LIVE, n)
                                3 -> floatingCat = n
                                4 -> CatOrder.move(ctx, CatOrder.LIVE, all, n, -1)
                                5 -> CatOrder.move(ctx, CatOrder.LIVE, all, n, 1)
                                6 -> CatOrder.toTop(ctx, CatOrder.LIVE, all, n)
                                7 -> CatOrder.toBottom(ctx, CatOrder.LIVE, all, n)
                                else -> sortMenu = true
                            }
                        }
                        if (sortMenu) OptionPopup(listOf("Anbieter-Reihenfolge", "A–Z", "Eigene Reihenfolge"), CatOrder.mode(CatOrder.LIVE), { sortMenu = false }) { i ->
                            sortMenu = false
                            CatOrder.setMode(ctx, CatOrder.LIVE, i)
                        }
                        // Menu of an own list: rename, delete
                        if (listMenu && ml != null) OptionPopup(listOf("Umbenennen", "Liste löschen"), -1, { listMenu = false }) { i ->
                            listMenu = false
                            if (i == 0) ask = NameAsk("Liste umbenennen", ml.name) { ChannelLists.rename(ctx, ml.id, it) }
                            else { ChannelLists.delete(ctx, ml.id); sel = "ALL" }
                        }
                    }
                }
            }
            // With no live channels at all the plain list shows the hint instead of an empty home
            if (sel == "HOME" && live.isNotEmpty()) Box(Modifier.weight(2f).fillMaxHeight().padding(end = 24.dp)) {
                LiveHome(live, genres.filterKeys { it !in HiddenCats.list && LiveSettings.genres }, favs, firstChan, onOpen = { ch, l -> ZapContext.list = l; ZapContext.key = "ALL"; LiveMemory.setSel(ctx, "HOME"); onOpen(ch) })
            } else {
            Column(Modifier.weight(0.9f).fillMaxHeight().padding(end = 24.dp)) {
                // Own list: rename and delete clearly visible above the channels (before only via long OK on the list)
                if (curList != null) Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIcon(AIcon.Lists, Accent1, size = 22.dp)
                    Text(raw = true, text = curList.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    PillButton("Sender hinzufügen", if (list.isEmpty()) Modifier.focusRequester(firstChan) else Modifier, icon = AIcon.Plus) { addTo = curList.id; query = ""; sel = "SEARCH"; addFocusTick++ }
                    PillButton("Umbenennen", icon = AIcon.Edit) { ask = NameAsk("Liste umbenennen", curList.name) { ChannelLists.rename(ctx, curList.id, it) } }
                    Box {
                        PillButton("Liste löschen", icon = AIcon.Close) { askDelete = true }
                        if (askDelete) OptionPopup(listOf("Löschen", "Abbrechen"), -1, { askDelete = false }, listOf(AIcon.Close, AIcon.Left)) { i ->
                            askDelete = false
                            if (i == 0) { ChannelLists.delete(ctx, curList.id); sel = "ALL"; LiveMemory.setSel(ctx, "ALL") }
                        }
                    }
                }
                if (addList != null) Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIcon(AIcon.Plus, Accent1, size = 22.dp)
                    Text(raw = true, text = Lang.tr("Zu „") + addList.name + Lang.tr("“ hinzufügen: OK auf einem Sender fügt ihn hinzu bzw. entfernt ihn wieder"),
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    PillButton("Fertig", light = true) { finishAdd() }
                }
                if (list.isEmpty()) EmptyState(
                    if (sel == FAV_CAT) AIcon.Heart else AIcon.Live,
                    if (sel == FAV_CAT) "Noch keine Favoriten" else if (sel == "SEARCH") (if (query.isBlank()) "Sender suchen" else "Keine Treffer") else if (curList != null) "Diese Liste ist noch leer" else "Keine Sender",
                    when {
                        sel == "SEARCH" -> "Tippe rechts mit der Tastatur. Gesucht wird im Sendernamen und in der Kategorie."
                        sel == FAV_CAT -> "Auf einem Sender OK gedrückt halten und „Zu Favoriten“ wählen."
                        curList != null -> "In „Alle Sender“ oder einer Kategorie auf einem Sender OK gedrückt halten und „Zu …“ wählen."
                        // The whole playlist has no live channels: most likely the content mode is "movies & series only"
                        live.isEmpty() -> "There are no live channels. If there should be some, check Settings > Playlists: the content mode of this playlist may be set to movies & series only."
                        else -> "In dieser Kategorie gibt es keine Sender. Links eine andere Kategorie wählen."
                    }
                ) else LazyColumn(
                    state = chanState,
                    // Held Down/Up key: at most ~9 steps per second, so a weak box is not flooded with scroll animations and rebinds
                    modifier = Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0 && backToCategory()) true
                        else if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp) && e.nativeKeyEvent.repeatCount == 0 &&
                            GuideWrapLogic.wrapTarget(chanFocusIdx, list.size, e.key == Key.DirectionDown)?.let { wrapChan(it) } != null) true
                        else if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp) && e.nativeKeyEvent.repeatCount > 0) {
                            val now = android.os.SystemClock.uptimeMillis()
                            LiveHold.lastRepeat = now
                            if (now - LiveHold.lastStep < 110) true else { LiveHold.lastStep = now; false }
                        } else false
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 40.dp)
                ) {
                    // In own lists the focus moves along with the channel when moving it (key = channel)
                    itemsIndexed(list, key = if (curList != null) { ix, ch -> ch.id + "#" + ix } else null, contentType = { _, _ -> "ch" }) { i, ch ->
                        ChannelLine(
                            ch, (if (i == 0) Modifier.focusRequester(firstChan) else Modifier)
                                .then(if (ch.id == restoreId) Modifier.focusRequester(restoreReq) else Modifier)
                                .then(if (i == list.lastIndex) Modifier.focusRequester(lastChan) else Modifier)
                                // Favorites: the focus follows a channel that was just moved
                                .then(if (sel == FAV_CAT) Modifier.followFav(ch.id) else Modifier), curList,
                            onNewList = { newList(ch.id) },
                            onFocus = { focusTarget = ch; inChannels = true; chanFocusIdx = i; plScope.launch { holdJump(chanState, i) } },
                            variants = variantsOf[ch.id].orEmpty(),
                            favShown = if (sel == FAV_CAT) list else null,
                            onVariant = { v -> ZapContext.list = LiveBundleLogic.withVariant(list, ch, v); ZapContext.key = sel; LiveMemory.setSel(ctx, sel); onOpen(v) }
                        ) {
                            if (addList != null) {
                                val has = ch.id in addList.ids
                                if (has) ChannelLists.remove(ctx, addList.id, ch.id) else ChannelLists.add(ctx, addList.id, ch.id)
                                Toast.makeText(ctx, (if (has) Lang.tr("Entfernt: ") else Lang.tr("Hinzugefügt: ")) + ch.title, Toast.LENGTH_SHORT).show()
                            } else if (sel == "REC") onPlayNow(ch)   // Recording: play like a movie (seekable)
                            else { ZapContext.list = list; ZapContext.key = sel; LiveMemory.setSel(ctx, sel); onOpen(ch) }
                        }
                    }
                }
            }
            // Right: what is on the selected channel
            Box(Modifier.weight(1.1f).fillMaxHeight().padding(start = dpx(30), end = dpx(60), top = dpx(if (sel == "SEARCH") 70 else 150))) {
                if (sel == "SEARCH") Column(Modifier.fillMaxSize()) {
                    // Compact info on top, then the input field directly above the keyboard (the field has room, the info is smaller)
                    Box(Modifier.weight(1f).fillMaxWidth()) { FocusedNowPanel(focusedState, list.firstOrNull(), compact = true) }
                    Spacer(Modifier.height(10.dp))
                    // Setting "device keyboard" (Wishbox): a normal text field opens Gboard & co. (all languages, voice input)
                    if (AppSettings.systemKeyboard) Field(
                        query, { query = it.take(40) }, "Sender suchen",
                        Modifier.fillMaxWidth().padding(bottom = dpx(24)), inner = Modifier.focusRequester(kbFirst)
                    ) else {
                        Field(
                            query, { query = it.take(40) }, "Sender suchen",
                            Modifier.fillMaxWidth().padding(bottom = 8.dp), inner = Modifier.focusRequester(searchReq)
                        )
                        SearchKeyboard(
                            Modifier.fillMaxWidth().padding(bottom = dpx(24)),
                            onKey = { query = (query + it).take(40) },
                            onSpace = { if (query.isNotEmpty() && !query.endsWith(" ")) query += " " },
                            onDelete = { query = query.dropLast(1) },
                            onClear = { query = "" },
                            onPhone = null, onVoice = null,
                            firstKey = kbFirst, onFocusChange = {}, onRight = { true }
                        )
                    }
                } else FocusedNowPanel(focusedState, list.firstOrNull())
            }
                    }
}
        ask?.let { a -> NameDialog(a.title, a.initial, onDismiss = { ask = null }) { a.onSave(it); ask = null } }
    }
}

/** Small dialog: enter a name (on-screen keyboard), save or cancel. */
@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val fr = remember { FocusRequester() }
    androidx.activity.compose.BackHandler { onDismiss() }
    // Focus on "Save", not in the text field: otherwise the on-screen keyboard opens immediately and "Back" first closes it, only then the window
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(100); runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(520.dp).clip(RoundedCornerShape(DS.RadiusL)).background(Surf).border(1.dp, DS.Overlay3, RoundedCornerShape(DS.RadiusL)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Field(text, { text = it.take(ChannelListLogic.MAX_NAME) }, "Name", onDone = { onSave(text) })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton("Speichern", Modifier.focusRequester(fr), light = true) { onSave(text) }
                PillButton("Abbrechen") { onDismiss() }
            }
        }
    }
}

@Composable
private fun CatRow(
    label: String, count: Int, selected: Boolean, modifier: Modifier,
    onFocus: () -> Unit, onRight: () -> Unit, onFav: () -> Unit, icon: AIcon? = null, raw: Boolean = false, floating: Boolean = false, onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(DS.RadiusS)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .graphicsLayer { if (floating) { scaleX = 1.04f; scaleY = 1.04f } }
            .background(if (floating) Accent2.copy(alpha = 0.30f) else if (f) Color(0x33FFFFFF) else if (selected) Accent1.copy(alpha = 0.16f) else Color.Transparent)
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onFocus() }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight && e.nativeKeyEvent.repeatCount == 0) { onRight(); true } else false
            }
            .favKeys { onFav() }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) AppIcon(icon, if (icon == AIcon.Star) DS.Gold else Color.White, size = 17.dp)
            Text(ShowName.of(label), color = Color.White, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, raw = raw)
        }
        if (floating) AppIcon(AIcon.Sliders, Accent2, size = 16.dp)
        else if (count >= 0) Text("$count", color = Muted, fontSize = 13.sp)
    }
}

/** Dimensions of a channel row for the three sizes of the setting "Senderzeilen" (normal = the former fixed layout). */
private class RowDims(val height: Dp, val pad: Dp, val logo: Dp, val title: TextUnit, val epg: TextUnit, val badge: TextUnit, val gap: Dp, val bar: Dp, val icon: Dp)

private val ROW_DIMS = arrayOf(
    RowDims(72.dp, 8.dp, 40.dp, 16.sp, 11.sp, 10.sp, 1.dp, 2.dp, 16.dp),    // small
    RowDims(100.dp, 12.dp, 56.dp, 19.sp, 13.sp, 11.sp, 3.dp, 3.dp, 20.dp),  // normal
    RowDims(116.dp, 12.dp, 64.dp, 21.sp, 14.sp, 12.sp, 4.dp, 3.dp, 22.dp)   // large
)

@Composable
private fun ChannelLine(item: Item, modifier: Modifier, inList: ChList?, onNewList: () -> Unit, onFocus: () -> Unit = {}, variants: List<Item> = emptyList(), onVariant: (Item) -> Unit = {}, favShown: List<Item>? = null, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Box {
    if (menu) ChannelMenu(item, inList, onNewList, variants, onVariant, favShown) { menu = false }
    val shape = RoundedCornerShape(DS.RadiusM)
    // Wait briefly before loading the guide data: rows that only fly past while scrolling are cancelled and cost nothing
    // While Up/Down is held no guide data is loaded: the row would grow by two lines and the list would re-measure while it scrolls
    // Start with the cached guide data: a row that comes into view is composed once with its program, not first empty
    fun cached() = Epg.peek(item) ?: Xmltv.startupFor(item, variants).orEmpty()
    val epg by produceState(cached(), item.id, variants, Xmltv.revision) {
        value = cached()
        if (Epg.current(value) != null) return@produceState
        kotlinx.coroutines.delay(150)
        while (LiveHold.active()) kotlinx.coroutines.delay(120)
        value = Epg.now(item, variants)
    }
    // Round 17b: the selected channel floats forward as light glass with a shadow (instead of a frame)
    val sc by androidx.compose.animation.core.animateFloatAsState(if (f) focusScale(1.03f) else 1f, label = "chl")
    val dims = ROW_DIMS[General.channelRowSize.coerceIn(0, 2)]
    Row(
        modifier.fillMaxWidth().height(dims.height)   // fixed height: rows no longer grow when guide data arrives, so the list never re-measures while scrolling
            .graphicsLayer { scaleX = sc; scaleY = sc; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
            .clip(shape)
            .background(if (f) Color(0x29FFFFFF) else Color(0x0AFFFFFF))
            .border(1.dp, if (f) Color(0x40FFFFFF) else Color.Transparent, shape)
            .onFocusChanged { f = it.isFocused; if (it.isFocused) onFocus() }
            .menuKeys(onMenu = { menu = true }, onLong = { menu = true })
            .clickable(onClick = onClick)
            .padding(dims.pad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ChannelLineContent(item, epg, variants.size, dims)
    }
    }
}

/**
 * Content of a channel row (logo, title, badges, guide lines, status icons). Own composable that does not read the
 * focus state: a focus change recomposes only the row frame in [ChannelLine] and skips this part, so the time
 * formatting and the favorite, catch-up and dead-link checks do not run again on every focus move.
 */
@Composable
private fun RowScope.ChannelLineContent(item: Item, epg: List<EpgEntry>, variantCount: Int, dims: RowDims) {
    val nowE = Epg.current(epg)
    val nextE = epg.firstOrNull { nowE != null && it.start >= nowE.end }
    ChannelLogo(item.logo, item.title, dims.logo)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(dims.gap)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(raw = true, text = ShowName.of(item.title), color = Tok.TextHi, fontSize = dims.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            val lq = remember(item.id) { LiveQuality.get(item.id) ?: item.quality }
            if (lq != null) Box(Modifier.clip(RoundedCornerShape(DS.RadiusXs)).background(Color(0x26FFFFFF)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text(raw = true, text = lq, color = Accent2, fontSize = dims.badge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            // Bundled channel: show how many quality variants are behind this row
            if (variantCount > 1) Box(Modifier.clip(RoundedCornerShape(DS.RadiusXs)).background(Color(0x26FFFFFF)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text(raw = true, text = "+" + (variantCount - 1), color = Muted, fontSize = dims.badge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        if (nowE != null) {
            val frac = ((System.currentTimeMillis() / 1000 - nowE.start).toFloat() / (nowE.end - nowE.start)).coerceIn(0f, 1f)
            Text(raw = true, text = "${hhmm(nowE.start)}–${hhmm(nowE.end)}  ${nowE.title}", color = Accent2, fontSize = dims.epg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(dims.bar).clip(RoundedCornerShape(50)).background(DS.Overlay3)) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Accent2))
            }
            if (nextE != null) Text(raw = true, text = "${hhmm(nextE.start)}  ${nextE.title}", color = Muted, fontSize = dims.epg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Text(raw = true, text = ShowName.of(item.group), color = Muted, fontSize = dims.epg, maxLines = 1)
    }
    if (Catchup.version >= 0 && Catchup.has(item)) AppIcon(AIcon.Catchup, Accent2, size = dims.icon)
    // DeadLinks.count is read as a change signal (same pattern as Catchup.version): isDead itself is a plain map lookup
    if (DeadLinks.count >= 0 && DeadLinks.isDead(item.url)) AppIcon(AIcon.Warning, DS.Gold, size = dims.icon)
    if (Library.isFav(item.id)) AppIcon(AIcon.Star, DS.Gold, size = dims.icon)
}

/** Logo of a channel row. Own composable with plain String parameters, so a focus change of the row skips it (no new image request). */
@Composable
private fun ChannelLogo(logo: String?, title: String, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(DS.RadiusS)).background(DS.Overlay2), contentAlignment = Alignment.Center) {
        if (logo != null) AsyncImage(logo, null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
        else Text(raw = true, text = ShowName.of(title).take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/**
 * Menu of a channel (menu key or hold OK): favorite, own lists (add/remove),
 * move within the list, new list. [onNewList] = null hides "New channel list" (player).
 */
@Composable
fun ChannelMenu(item: Item, inList: ChList?, onNewList: (() -> Unit)?, variants: List<Item> = emptyList(), onVariant: (Item) -> Unit = {}, favShown: List<Item>? = null, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val acts = ArrayList<Triple<String, AIcon?, () -> Unit>>()
    // Bundled quality variants: pick one to play (best first)
    if (variants.size > 1) for (v in variants.distinctBy(LiveBundleLogic::variantLabel)) {
        acts.add(Triple(Lang.tr("Qualität") + ": " + LiveBundleLogic.variantLabel(v), AIcon.Play) { onVariant(v) })
    }
    acts.add(Triple(if (Library.isFav(item.id)) "Aus Favoriten entfernen" else "Zu Favoriten", AIcon.Star) { Library.toggleFav(ctx, item.id) })
    // In the favorites category of the Live tab: move the channel (favShown = the favorites on screen)
    if (favShown != null) acts.addAll(favMoveActions(ctx, item, favShown))
    if (inList != null) {
        acts.add(Triple("Nach oben", AIcon.Up) { ChannelLists.move(ctx, inList.id, item.id, -1) })
        acts.add(Triple("Nach unten", AIcon.Down) { ChannelLists.move(ctx, inList.id, item.id, 1) })
        acts.add(Triple("Aus „${inList.name}“ entfernen", AIcon.Close) { ChannelLists.remove(ctx, inList.id, item.id) })
    }
    for (l in ChannelLists.lists.toList()) {
        if (l.id == inList?.id) continue
        if (item.id in l.ids) acts.add(Triple("In „${l.name}“ – entfernen", AIcon.Check) { ChannelLists.remove(ctx, l.id, item.id) })
        else acts.add(Triple("Zu „${l.name}“", AIcon.Plus) { ChannelLists.add(ctx, l.id, item.id) })
    }
    if (onNewList != null) acts.add(Triple("Neue Senderliste …", AIcon.Plus, onNewList))
    OptionPopup(acts.map { it.first }, -1, onClose, acts.map { it.second }) { i -> onClose(); acts[i].third() }
}

/**
 * Reminder while the app is open (also in the player): "In 5 min: Tagesschau · Das Erste" with Switch/Close.
 * Disappears by itself after a minute.
 */
@Composable
fun ReminderCard(r: Reminder, modifier: Modifier, onClose: () -> Unit, onSwitch: () -> Unit) {
    val fr = remember { FocusRequester() }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    androidx.activity.compose.BackHandler { onClose() }
    LaunchedEffect(r.key) {
        kotlinx.coroutines.delay(150)
        runCatching { fr.requestFocus() }
        repeat(4) { kotlinx.coroutines.delay(15_000); nowSec = System.currentTimeMillis() / 1000 }
        onClose()
    }
    val shape = RoundedCornerShape(DS.RadiusL)
    Row(
        modifier.widthIn(max = 760.dp).clip(shape).background(Tok.GlassStrong).border(1.dp, Accent2, shape).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppIcon(AIcon.Bell, Accent2, size = 30.dp)
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(raw = true, text = Reminders.whenText(r, nowSec), color = Accent2, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(raw = true, text = r.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(raw = true, text = ShowName.of(r.chTitle), color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillButton("Umschalten", Modifier.focusRequester(fr), light = true) { onSwitch() }
        PillButton("Schließen") { onClose() }
    }
}


/** Start in the Live TV area: last watched, favorites and a row of channels per genre. */
@Composable
private fun LiveHome(live: List<Item>, genres: Map<String, List<Item>>, favs: List<Item>, firstReq: FocusRequester, onOpen: (Item, List<Item>) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // T-069: one pass that keeps only the watched channels, instead of a map of every channel on each visit
    val history = History.ids.toList()
    val recent = remember(live, history) { Parental.filter(ScreenCacheLogic.inOrder(history, live) { it.id }).take(24) }
    val rows = ArrayList<Pair<String, List<Item>>>()
    if (recent.isNotEmpty()) rows.add("Zuletzt gesehen" to recent)
    if (favs.isNotEmpty()) rows.add("Favoriten" to favs.take(40))
    for ((k, l) in genres) rows.add((LiveGenre.byKey(k)?.label ?: k) to l.take(40))
    if (rows.isEmpty()) rows.add("Alle Sender" to live.take(40))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(rows, key = { _, r -> r.first }) { ri, r ->
            Column {
                Text(r.first, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 12.dp))
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(r.second, key = { i, c -> c.id + "#" + i }) { i, c ->
                        // W-009: in "Recently watched" a long OK removes the channel from the history (e.g. adult channels)
                        val onLong: (() -> Unit)? = if (r.second === recent) ({ removeRecent(ctx, c) }) else null
                        LiveCard(c, { onOpen(c, r.second) }, Modifier.width(260.dp).then(if (ri == 0 && i == 0) Modifier.focusRequester(firstReq) else Modifier), onLong)
                    }
                }
            }
        }
    }
}

/** W-009: removes a channel from "Recently watched" (long OK on the card). Playing it again adds it back. */
internal fun removeRecent(ctx: android.content.Context, item: Item) {
    History.remove(ctx, item.id)
    android.widget.Toast.makeText(ctx, Lang.tr("Aus „Zuletzt gesehen“ entfernt"), android.widget.Toast.LENGTH_SHORT).show()
}
