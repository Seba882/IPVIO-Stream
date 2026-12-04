# Behaviour register

This file lists user-visible behaviours that must not disappear when code changes. It is the record the maintainer asked for after a
Left-key regression (25 Nov 2026): a change to one screen silently broke a behaviour that had worked before.

## Rules

1. **Every new feature or changed behaviour gets an entry** here, in the same change. Entry = expected behaviour, the code marker that
   must stay in the code, and the manual test steps for the device.
2. **Every change to code that has an entry is checked against it.** Run `.claude/scripts/behaviour-check.sh` (read only). It fails when a
   marker is no longer in its file. Then go through the test steps of the touched entries before the change is reported as done.
3. **Removing a behaviour** needs the maintainer's approval (CLAUDE.md section 6). Remove its entry in the same change, and say so in the CHANGELOG.
4. The markers are a tripwire, not a proof. They show that the code is still there; only the device test shows that it works.
   Mark entries that have no device test yet as **not device tested**.

## Entries

Format used by `behaviour-check.sh`: one line `- Marker: \`text\` in \`path\`` per marker. The path is relative to the repository root.

### B-001 Movies and Series, list view: Left from the grid returns to the same category

- Expected: in a category (e.g. "Romance") press Down into the titles grid, then Left in the first column. Focus goes back to the
  category "Romance", not to a neighbour such as "Mystery". Fixed in 25 Nov 2026 with an explicit handler (the spatial focus
  search picked the row at the same height).
- Marker: `fun backToCategory()` in `app/src/main/java/com/ipvio/stream/CategoriesScreen.kt`
- Marker: `ev.key == Key.DirectionLeft && i % cols == 0` in `app/src/main/java/com/ipvio/stream/CategoriesScreen.kt`
- Test steps: Movies > Categories (list view). Move to "Romance", Down into the grid, Left. Expect "Romance". Repeat with Series and with a category that is not first.
- Status: fixed 25 Nov 2026, not device tested.

### B-002 Movies and Series: the selected category is remembered by name

- Expected: leaving a list and coming back restores the category that was selected, also after the list was rebuilt (#65).
- Marker: `CatMemory.selName` in `app/src/main/java/com/ipvio/stream/CategoriesScreen.kt`
- Test steps: select a category other than the first, open a title, go back. The same category is selected and the focus is in it.

### B-003 Live TV: Left from the grid returns to the same category

- Expected: same as B-001 for Live TV. Works since 1.4.x; checked on 25 Nov 2026.
- Expected (wrap, 25 Nov 2026): Up on the first category ("Playlist" or "Home") goes to the last category; Down on the last goes to the first. Same as the channel list and TV guide.
- Marker: `backToCategory()` in `app/src/main/java/com/ipvio/stream/LiveTab.kt`
- Marker: `GuideWrapLogic.wrapTarget(catFocusIdx, names.size` in `app/src/main/java/com/ipvio/stream/LiveTab.kt`
- Marker: `onFocus = { catFocusIdx = i }, onRight` in `app/src/main/java/com/ipvio/stream/LiveTab.kt`
- Test steps: open Own channel lists from the TV guide, select "Sport", enter the channel list, then press Left. Expect "Sport". Wrap: on the first category press Up, expect the last one; on the last press Down, expect the first.

### B-004 Search: picking a recent search keeps the focus in the search screen

- Expected: pick a recent search chip; focus stays on the search screen, not in the sidebar (#101).
- Marker: `Same as #101 above` in `app/src/main/java/com/ipvio/stream/SearchScreen.kt`
- Test steps: Search, empty field, pick a chip. Focus stays in the search screen.

### B-005 Search: "Show all hits" is reachable on an empty category

- Expected: on a category with no hits, Down from the category tiles goes to "Show all hits"; OK shows all hits.
- Marker: `noHitsBtn` in `app/src/main/java/com/ipvio/stream/SearchScreen.kt`
- Test steps: Search "xyzabc"-type word with hits only in another category; select the empty category; Down; OK.

### B-006 Home: "Top rated" shows each TMDB title once

- Expected: the same film from several provider entries appears once, with its best-rated copy (T-073).
- Marker: `TopRatedLogic.distinctByKey` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Test steps: Home, "Top rated" row: no title twice (e.g. The Godfather).

### B-007 Lists: the focused row stays in the middle of the screen

- Expected: moving Up/Down keeps the focused row centred until the list ends (T-074).
- Marker: `FocusCenterLogic.scrollDistance` in `app/src/main/java/com/ipvio/stream/MainActivity.kt`
- Test steps: any long vertical list; move Down and Up; no row jumps or is cut off.

### B-008 Home and Billboard: the kicker above the title shows only the picture quality

- Expected: FHD, 2K or SD above the title, no "Movie"/"Series" word (25 Nov 2026).
- Marker: `qualityOf(c)?.let { Kicker(it.uppercase()) }` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Marker: `qualityOf(c)?.let { Kicker(it.uppercase()) }` in `app/src/main/java/com/ipvio/stream/Billboard.kt`
- Test steps: Home hero and Billboard with a title of known quality.

### B-009 Trakt: automatic sync interval setting

- Expected: "Automatically sync" in the Trakt panel with six choices; default every 6 hours; "Only manually" never syncs at app start (T-075).
- Marker: `TraktSyncLogic.autoDue(System.currentTimeMillis(), lastSyncMs(app), autoInterval(app))` in `app/src/main/java/com/ipvio/stream/TraktSync.kt`
- Marker: `TraktSync.setAutoInterval(ctx, ms)` in `app/src/main/java/com/ipvio/stream/ListImportUi.kt`
- Test steps: T-075 in `docs/tasks/T-073-T-074-user-issues-batch.md`.

### B-012 Movies and Category grids: the same film is shown once (T-076)

- Expected: the same film from several provider entries (e.g. "Der Pate" and "The Godfather", both TMDB 238) appears once in a
  category grid and in "Top rated". Categories use the provider ID or a cached TMDB match and fall back to the title and year.
- Marker: `val bundle = if (k.bundleVod) VodBundle.of` in `app/src/main/java/com/ipvio/stream/BrowseScreen.kt`
- Marker: `TopRatedLogic.keyOf(t.first.tmdb` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Marker: `(f["tmdb"] ?: f["tmdb_id"])` in `app/src/main/java/com/ipvio/stream/XtreamLogic.kt`
- Marker: `const val VERSION = 7` in `app/src/main/java/com/ipvio/stream/PlaylistCacheIO.kt`
- Test steps: reload the Xtream playlist once (the cache is rewritten in version 7). A category with a film in German and English
  shows it once. Old caches (version 6) still load; the titles are then shown as before until the playlist is reloaded.
- Status: JVM tests of the logic pass (T-076). Not device tested.

### B-013 Search: Up from the number row goes to the recent searches; no kind word on result covers (T-077)

- Expected: pressing Up on the on-screen number row (the keyboard's top row) focuses the first recent search, not the category tiles.
  Result covers under a category heading show no "Movie"/"Series" word (the heading already says it).
- Marker: `onUp: () -> Boolean = { false }` in `app/src/main/java/com/ipvio/stream/SearchScreen.kt`
- Marker: `PosterCard(x, { onOpen(x) }, Modifier.width(sk(168)).restoreFocus(x.id).then(fr), kindBadge = false)` in `app/src/main/java/com/ipvio/stream/SearchScreen.kt`
- Marker: `else if (kindBadge) Badge(kindLabel(item.kind), DS.Scrim)` in `app/src/main/java/com/ipvio/stream/Components.kt`
- Test steps: Search with recent searches; on "1" press Up: the first recent search is focused. Open a category (e.g. Movies) with hits: the covers show no kind word.
- Status: not device tested.

### B-014 Settings: the page moves only when a control is cut off; Down at the last control goes to the Back arrow (T-077)

- Expected: on a settings page the page does not move while the focused control is visible; Down at the last control moves
  the focus to the Back arrow next to the page title (no wrap, no jump of the page, cursor stays visible).
- Marker: `if (FocusScrollMode.edgeOnly) FocusCenterLogic.edgeDistance(offset, size, containerSize)` in `app/src/main/java/com/ipvio/stream/MainActivity.kt`
- Marker: `if (!fm.moveFocus(FocusDirection.Down)) runCatching { backFocus.requestFocus() }` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Test steps: Settings > General: press Down to the last control: the page stops moving before it, the Back arrow gets the focus on the next Down. Same on Design > Colors and Sports Hub.
- Status: not device tested. Known limit: the hints under the last control are no longer scrolled into view by Down.

### B-015 Live TV: genre rows (Sport, Movies, Documentaries, Kids, News, Music) can be moved (T-077)

- Expected: a genre row can be moved with Up/Down (floating) or with the menu ("Move up", "Move down", "To the top", "To the bottom").
  The default order is unchanged: genres, favourites, provider categories.
- Marker: `val liveMoveKeys = (liveOrderKeys + groupsAll.keys.toList()).distinct()` in `app/src/main/java/com/ipvio/stream/LiveTab.kt`
- Marker: `val moveCat = plainCat || LiveGenre.isGenreKey(n)` in `app/src/main/java/com/ipvio/stream/LiveTab.kt`
- Test steps: Live TV, on "Sport" press OK and hold or the menu key; move it down two places; restart the app: it keeps the place. The default order is as before.
- Status: not device tested. The switch "Genre categories in Live TV" still turns all of them off.

### B-016 Playlist lists: Left or Right closes them, like Back (T-077)

- Expected: the playlist list opened from the top bar ("Playlist" button on Home, Movies and Series) closes with Left or Right, as well as with Back.
- Marker: `closeOnSide = true` in `app/src/main/java/com/ipvio/stream/Header.kt`
- Marker: `if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)) { onDismiss(); true } else false` in `app/src/main/java/com/ipvio/stream/SectionPlaylistUi.kt`
- Test steps: open the "Playlist" list on Home, press Left: it closes. Same on Movies and Series (the area playlist pill).
- Status: not device tested.

### B-017 Sports Hub: the games of each league appear as soon as the league answers (T-077)

- Expected: the day view shows the games of the leagues that have already answered, instead of waiting for all leagues.
- Marker: `got[l.path] = part` in `app/src/main/java/com/ipvio/stream/SportHub.kt`
- Test steps: open Sports Hub with several leagues on; the first games appear before the slowest league has answered.
- Status: not device tested. Known: the first open after an app start still waits for the first answer (no start-up prefetch yet).

### B-018 Profiles: a new profile can get a PIN at once (T-078)

- Expected: "Add profile" asks for an optional 4-digit PIN, entered twice. With a PIN the new profile is locked: it asks for the PIN
  when it is opened from the picker, and adult content is hidden there. Back leaves it without a PIN.
- Marker: `Parental.setPinFor(ctx, pinFor, p)` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Marker: `fun confirmed(first: String, second: String): Boolean` in `app/src/main/java/com/ipvio/stream/ParentalLogic.kt`
- Test steps: Settings > Profiles > Add profile: enter 1234, then 1235: "PINs do not match". Enter 1234 twice. Back to the picker, open the new profile: the PIN is asked. Wrong PIN refused. Add another profile and press Back at the PIN step: it opens without asking.
- Status: JVM tests of the check pass (`ParentalLogicTest`, `DictT078Test`). Not device tested.

### B-019 Profiles: PIN per profile, lock icon, change PIN (T-079)

- Expected: "Add profile" does not ask for a PIN any more. Each profile row has "Add PIN" (or "Change PIN" when it has one). A profile
  with a PIN shows a lock icon. The PIN prompt names the profile, e.g. "New PIN for „Profile 4“". Change PIN asks the current PIN first.
- Marker: `SmallPill(if (Parental.hasPinFor(ctx, p.id)) "PIN ändern" else "PIN hinzufügen")` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Marker: `if (Parental.hasPinFor(ctx, p.id)) AppIcon(AIcon.Lock, Accent2, size = 22.dp)` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Test steps: Settings > Profiles > Add profile: no PIN prompt. Profile row: "Add PIN", enter a PIN twice; the lock icon appears. "Change PIN": the old PIN first, then the new one twice. A wrong old PIN is refused.
- Status: texts tested (`DictT079Test`). Not device tested.

### B-020 Diagnostics: report to the phone; the log is one scroll area (T-079)

- Expected: "Am Handy öffnen" starts the transfer page (address, QR code and code), where "Letzten Absturzbericht anzeigen" shows the whole report as text to copy.
  The log is one focus stop: Down and Up scroll it, and at the end or the top the focus leaves the box.
- Marker: `PhoneImport { }.apply { crash = { phoneDiagReport(ctx) } }` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Marker: `if (down && scroll.value >= scroll.maxValue) false` in `app/src/main/java/com/ipvio/stream/SettingsHub.kt`
- Test steps: Settings > Diagnostics: "Am Handy öffnen", scan the QR code on the phone, open "Letzten Absturzbericht anzeigen": the whole report is there. On the TV, Down reaches the log box in a few presses and scrolls to the end.
- Status: not device tested.

### B-010 Trakt sign-in on the phone: the login link opens in its own tab

- Expected: the code page stays open; the paste works after the login (not "The sign-in was not accepted").
- Marker: `target="_blank" rel="noopener"` in `app/src/main/java/com/ipvio/stream/PhoneImport.kt`
- Test steps: scan the Trakt QR code on the phone, sign in, paste the code.

### B-011 Sports Hub settings: one "Live results" switch

- Expected: one switch "Live results" on the Sports Hub settings page (25 Nov 2026).
- Marker: `ToggleRow("Live-Ergebnisse"` in `app/src/main/java/com/ipvio/stream/SportSettings.kt`
- Test steps: Settings > Sports Hub: the switch appears once.

### B-021 NexoTV branding in the launcher and app

- Expected: the launcher shows NexoTV with the NexoTV icon and TV banner. Startup, setup and the sidebar show the NexoTV logo. About and the phone pages use the NexoTV name.
- Marker: `android:label="@string/app_name"` in `app/src/main/AndroidManifest.xml`
- Marker: `android:banner="@drawable/banner"` in `app/src/main/AndroidManifest.xml`
- Marker: `painterResource(R.drawable.ic_brand_mark)` in `app/src/main/java/com/ipvio/stream/Brand.kt`
- Marker: `APK_ASSET_NAME: NexoTV.apk` in `.github/workflows/personal-release.yml`
- Test steps: on Android TV, check the app name and banner in the launcher. Open NexoTV and check the startup logo, sidebar and About screen. Open the playlist setup page and scan its phone QR code to check the heading and browser tab.
- Status: not device tested.

### B-022 Category artwork precedes the trailer (T-084)

- Expected: the six-second countdown in the category preview starts when the selected title's artwork finishes loading. The artwork stays visible while YouTube loads. The video plays behind the title, gradients and cards.
- Marker: `TrailerLogic.previewDelayMs(embedded, artworkReady)` in `app/src/main/java/com/ipvio/stream/DetailScreen.kt`
- Marker: `Modifier.fillMaxSize().holeBackground(Bg)` in `app/src/main/java/com/ipvio/stream/BrowseScreen.kt`
- Marker: `content.addView(this, 0, lp)` in `app/src/main/java/com/ipvio/stream/TrailerPreview.kt`
- Test steps: enable "Trailer in the preview" and use Cinema view in a movie category. Select a title with a trailer and a slow-loading background. Check that the artwork appears first and stays visible for at least six seconds. Check that the film plays under the gradients and the entire title and card row stay visible. Move the selection and check the order again. Open the separate detail page and check its two-second trailer delay.
- Status: `TrailerLogicTest` covers the countdown rule. On an Android TV emulator, a background delayed by nine seconds appeared first. The player attached more than six seconds after the image arrived and played under the title and cards, with its edges fading into the background. Real TV hardware remains untested.

### B-023 Filmweb ratings for movies and series (T-084)

- Expected: Filmweb ratings appear on the details of matching movies and series when "Filmweb rating" is enabled. A title with a previously unsuccessful lookup can be retried.
- Marker: `listOf("matchedTitle", "title", "name")` in `app/src/main/java/com/ipvio/stream/FilmwebLogic.kt`
- Marker: `fun ratingUrl(id: Int): String = "$BASE/film/$id/rating"` in `app/src/main/java/com/ipvio/stream/FilmwebLogic.kt`
- Test steps: enable "Filmweb rating" under Settings > General and open Matrix (1999) and Game of Thrones (2011) from a playlist. Check the Filmweb line on both pages. Repeat on a title opened before the fix without clearing app data.
- Status: `FilmwebLogicTest` covers title matching and endpoints. The Android TV emulator displayed Filmweb 7.6 for Matrix and 8.7 for Game of Thrones. Matrix had a cached miss before the fix.

### B-024 The Filmweb badge shares the ratings row (T-085)

- Expected: when "Filmweb rating" is enabled, the Filmweb icon and score appear beside the existing scores on the detail page. Vertical dividers separate rating sources with the same spacing as the year separator. A single score has no divider on either side of its badge.
- Marker: `ScoreRow(m, 17, filmwebRating, spacing = metadataSpacing, showTmdb = true)` in `app/src/main/java/com/ipvio/stream/HomeParts.kt`
- Test steps: open details for a movie with both a Filmweb score and a TMDB or provider score. Verify that both appear on the same line with a vertical divider between them. Turn Filmweb rating off and verify that its badge and divider disappear.
- Status: verified the detail row on an Android TV emulator with a provider score of 8.4 and Filmweb 7.6 for Matrix.

### B-025 Filmweb trailers take priority (T-085)

- Expected: automatic previews and in-app trailer playback try Filmweb first. If Filmweb cannot provide a playable trailer, playback falls back to the existing TMDB or provider trailer. The category artwork wait and background layering still apply.
- Marker: `filmwebMedia = FilmwebCatalog.trailer(item, latestYear)` in `app/src/main/java/com/ipvio/stream/TrailerPreview.kt`
- Marker: `filmwebAttempt(filmwebMedia, preview, blurEdges)?.let(::add)` in `app/src/main/java/com/ipvio/stream/TrailerLogic.kt`
- Test steps: with previews on, open Matrix in Cinema view and check that playback comes from Filmweb in Diagnostics. Move to a title with a TMDB trailer and no Filmweb trailer and check that YouTube plays. Back out and check that the sound stops.
- Status: the emulator played Matrix from Filmweb and a title without a Filmweb match through the existing YouTube player. The fallback key came from the test provider. The JVM tests cover the source order.

### B-026 Movies shows ratings in the featured title (T-085)

- Expected: the featured movie shows the available ratings in its metadata row when entering Movies, just as on Home.
- Marker: `HeroMetaLine(c, visibleMeta, dots = !home, filmwebRating = filmwebRating, showRatings = true)` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Test steps: open Movies from the sidebar. While a featured film with ratings is shown, check the row beneath its title. Check that the separators used for the other metadata remain dots.
- Status: the featured film showed its provider score on the first Movies screen in the Android TV emulator.

### B-027 Filmweb previews with independent ratings (T-086)

- Expected: Home and Movies headers, focused titles, category cinema previews and title details prefer Filmweb's description and artwork. Missing fields and failed images fall back to the existing sources. With "Filmweb rating" enabled, Filmweb and TMDB scores can both appear, including when IMDb or Rotten Tomatoes data is available.
- Marker: `overview = filmweb.overview ?: base.overview` in `app/src/main/java/com/ipvio/stream/FilmwebPreview.kt`
- Marker: `if (showTmdb && meta.tmdbId > 0) return meta.rating` in `app/src/main/java/com/ipvio/stream/FilmwebPreview.kt`
- Test steps: open Matrix in Movies and in its details with both rating sources available. Check the Polish description, the Filmweb backdrop and both scores. Open a title with no Filmweb match and check the existing description, artwork and score. Turn off "Filmweb rating" and check that the Filmweb score disappears.
- Status: verified Filmweb text and artwork, two scores and playlist fallback on an Android TV emulator. The emulator used a playlist fixture for the second score. `FilmwebLogicTest` covers the TMDB score and field fallback.

### B-028 TV opens a guide without starting playback (T-087)

- Expected: Live TV and the TV guide shortcut both open the same standalone guide. Select a group on the left, press Right to enter its channels and press OK to play. Back from playback restores the guide's selected group and channel. The guide toolbar leads to the existing channel list tools.
- Marker: `position = guidePosition, onPosition = onGuidePosition` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Marker: `onPosition(GuidePosition(group, ch.id))` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: open Live TV with a playlist that has two groups. Confirm the guide is visible and no stream starts. Choose a channel from the second group. Press Back and check the same group and channel. Check wrap at both ends of the channel list and Left back to the group. Open Own channel lists and return through TV guide.
- Status: verified with 20 test channels on an Android TV emulator. The local server received a stream request after OK. Back restored the selected channel after playback. Verified wrap, group navigation and the channel list tools.

### B-029 Private categories stay out of public guides (T-087)

- Expected: a private category's channels are absent from All channels, guide search, favorites, genres and the player's channel selector. A private category still appears in the separate channel list tools.
- Marker: `val visible = remember(all, privateVersion) { PrivateCats.filter(all) }` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: mark a category private, open Live TV and check All channels, guide search and automatic genres. Start a channel and check its in-player guide too.
- Status: in the emulator, All channels showed 14 public channels in both guides. The private six-channel group was present in the channel list tools. Guide search receives the filtered channel list.

### B-030 Programme descriptions can be read with the remote (T-088)

- Expected: Read more opens a scrollable description in the guide and the player channel list. Info opens the same window. In the guide, holding OK opens a description and tapping OK plays, reminds or opens the archive as before. Back returns to the previous view.
- Marker: `descriptions?.write(desc)` in `app/src/main/java/com/ipvio/stream/Epg.kt`
- Marker: `ProgrammeDescriptionDialog(channel, programme)` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: load an XMLTV programme with a description longer than the screen. Open Read more, scroll with the remote and check the end of the text. In live playback, open the channel list with Left, move to Read more with Right and press OK. Back closes the description.
- Status: verified the last paragraph, long OK in the guide, and the channel information entry point on an Android TV emulator.

### B-031 Channel qualities appear as one row in the TV guide (T-089)

- Expected: with Bundle channel qualities enabled, provider groups split by resolution merge and a channel appears once in each group. OK starts the highest labelled resolution. Holding OK on the channel name shows the distinct quality choices. Back restores the channel row after manual playback.
- Marker: `CatBundleLogic.merge(ordered)` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Marker: `LiveBundleLogic.withVariant(shown, channel, variant)` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: add TVN24 labelled HD, RAW and UHD in two quality groups. Open the merged category and check that TVN24 and TVN24 BIS have separate entries. Choose RAW using long OK, then check that regular OK starts UHD.
- Status: verified the merged category, three quality choices, manual RAW playback, default UHD playback and restoring the selected row on an Android TV emulator with a synthetic playlist.

### B-032 XMLTV filtering and guide refresh (T-090)

- Expected: unused channel entries and programmes beyond the active schedule window are skipped. A guide refresh publishes the programme list and its channel mappings together. Full descriptions remain readable for retained programmes.
- Marker: `val ch = p.getAttributeValue(null, "channel")?.lowercase()?.takeIf(wanted::contains)` in `app/src/main/java/com/ipvio/stream/Epg.kt`
- Marker: `schedule = Schedule(programmes, red, bi)` in `app/src/main/java/com/ipvio/stream/Epg.kt`
- Test steps: load XMLTV with listed and unlisted channels and entries outside the time window. Confirm the listed channels' current shows and open a long description. Change the XMLTV guide and check that the new schedule appears after reloading it.
- Status: the emulator loaded the listed channels after skipping unwanted and expired entries with nested markup and showed a complete retained description. JVM tests cover the time window and nearby row order.

### B-033 Provider channel variants and the in-player description (T-092)

- Expected: stylised HD, UHD and RAW variants are grouped in the guide and player's channel list. With Hide country prefix enabled, the displayed channel and provider group names omit the country prefix. Read more follows the highlighted channel and remains open while the viewer reads.
- Marker: `internal fun normalizeQualityLabels` in `app/src/main/java/com/ipvio/stream/LiveBundle.kt`
- Marker: `if (showChannels && !channelDescriptionOpen)` in `app/src/main/java/com/ipvio/stream/PlayerScreen.kt`
- Test steps: use a local playlist with TVN24 and TVN 24 variants, stylised quality suffixes and a separate TVN24 BIS. Compare the guide and the player's channel list. Highlight the second channel, press Right and OK, then wait 15 seconds and scroll.
- Status: verified on an Android TV emulator. The guide and player grouped the variants and kept TVN24 BIS separate. The player showed UHD, HD and RAW in the channel menu. Read more opened the TVN24 BIS description from the second row and stayed open while scrolling after the timer.

### B-034 Play shortcut for live programme information (T-092)

- Expected: during live playback, holding Play or Play/Pause opens the current programme description. A short press keeps the media key's playback action.
- Marker: `showLiveProgramme()` in `app/src/main/java/com/ipvio/stream/PlayerScreen.kt`
- Test steps: play a channel with an EPG description. Press Play/Pause briefly and check pause and resume. Hold Play/Pause and verify that the current programme's description appears while the stream keeps playing.
- Status: verified on the Android TV emulator with short and long media key events. AudioTrack reported paused, then started, and remained started after both long Play and long Play/Pause opened the description.

### B-035 Quality order and shared EPG (T-095)

- Expected: regular UHD, FHD and HD variants are offered ahead of RAW, including RAW streams with an explicit resolution. A channel without upcoming EPG uses programme information from another variant in its bundle.
- Marker: `fun liveRank(item: Item): Int` in `app/src/main/java/com/ipvio/stream/LiveBundle.kt`
- Marker: `value = EpgFull.get(ch, variants)` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: load Zoom TV with UHD, FHD, HD and UHD RAW streams, in RAW-first playlist order. Supply EPG only on the FHD stream. In the guide, check the schedule and hold OK on the channel name to inspect the quality order.
- Status: verified the menu order and the FHD schedule on the UHD row on an Android TV emulator.

### B-036 In-player channel list keeps its position as EPG loads (T-095)

- Expected: during live playback, Left opens the channel list. Pressing Down moves focus once. Loading the programme, showing Read more and changing the description keep the channel row positions. Right then OK opens the highlighted channel's full description.
- Marker: `Box(Modifier.fillMaxWidth().height(readRowHeight)` in `app/src/main/java/com/ipvio/stream/PlayerLive.kt`
- Test steps: open the player channel list with Left, with a channel without EPG selected. Press Down to a channel with a delayed description. Compare the highlighted row immediately after the key press and after the button appears.
- Status: verified on an Android TV emulator with the TVN24 to Zoom TV transition and opened Zoom TV's full description.

### B-037 Polsat Box lineup (T-095)

- Expected: when matching channels exist, the guide and player channel list offer the Polsat Box lineup in its satellite order. Repeated positions for the same station use the first position. The layout uses channels visible to the current profile.
- Marker: `if (polsatBox.isNotEmpty()) add(PolsatBoxOrder.KEY` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Marker: `activeCat == PolsatBoxOrder.KEY -> polsatBox` in `app/src/main/java/com/ipvio/stream/PlayerLive.kt`
- Test steps: load a playlist containing Polsat, TV4, TVP 1, TVN7, TVN24 and Zoom TV in shuffled order. Select the lineup, check its order and start playback. Press Left and check that the player shows the same lineup. Choose Back to return to the guide.
- Status: verified the channel order in the guide and the player channel list on an Android TV emulator. JVM tests cover aliases and exclusion of hidden and unmatched channels.

### B-038 Live TV recovers from a stalled stream (T-097)

- Expected: reconnect when live buffering or a stalled video counter persists for about ten seconds. Brief transient connection errors are retried quietly. Paused playback is excluded from the video watchdog.
- Marker: `if (videoWatchdog.stalled(nowT, frames))` in `app/src/main/java/com/ipvio/stream/PlayerScreen.kt`
- Test steps: play a live source with a controllable server. Halt the response and verify that a fresh request arrives. With an HLS test stream, stop sending video frames while audio continues. Verify that recovery happens without switching channels. Pause and seek, and check that both actions leave playback under user control.
- Status: unit tests cover frame progress and retry timing. Physical-device verification is pending.

### B-039 Playlist startup keeps diagnostics and downloads responsive (T-097)

- Expected: background playlist diagnostics are recorded while the sidebar loads. The Downloads entry becomes visible after existing downloads are read.
- Marker: `main.post { history = DiagLogic.append(history, now, msg) }` in `app/src/main/java/com/ipvio/stream/Diag.kt`
- Marker: `if (showDownloads) DownloadStore.manager(ctx)` in `app/src/main/java/com/ipvio/stream/Sidebar.kt`
- Test steps: cold-start with a large playlist whose refresh is due. After loading, open the diagnostics log. Repeat with a saved download, check that the sidebar shows Downloads, and open the saved download.
- Status: physical-device verification is pending.

### B-040 Movie cards across playlists (T-098)

- Expected: Home and Movies rows, category previews and the full title grid show one card per movie with Bundle movie qualities enabled. The details show each available quality and its playlist. Selecting one playlist keeps its own card and category membership. Remakes remain separate.
- Marker: `val identity = VodBundleLogic.Identity(all, cachedId, checkpoint)` in `app/src/main/java/com/ipvio/stream/MovieSourcesLogic.kt`
- Marker: `val cards = bundledMovieCards(list` in `app/src/main/java/com/ipvio/stream/HomeScreen.kt`
- Marker: `bundledMovieCards(source` in `app/src/main/java/com/ipvio/stream/CategoriesScreen.kt`
- Test steps: load two playlists with the same film in FHD, 4K and HD and with different categories. Check Home, Movies, the category preview and its full title list. Check the playlist names and qualities in Sources. Select the FHD playlist alone and open its version. Use a second test with two remakes or conflicting TMDB IDs.
- Status: verified the grouped cards, category membership, three named sources and single-playlist selection on an Android TV emulator. Unit tests verify TMDB aliases, the year fallback and remake separation.

### B-041 Christmas movies with incomplete metadata (T-099)

- Expected: the Christmas shortcut and its title list count grouped films. Undated copies can share a card across playlists when their titles match and no conflicting film is identified. Different release years and conflicting TMDB IDs keep distinct films separate.
- Marker: `val xmasCards = bundledMovieCards(xmas)` in `app/src/main/java/com/ipvio/stream/CategoriesScreen.kt`
- Marker: `when (val match = yearless[movie.movieTitleKey])` in `app/src/main/java/com/ipvio/stream/VodBundleLogic.kt`
- Test steps: load two copies of The Christmas Switch with the same title, with the release year on one entry only. Check that Christmas contains one card with both sources. Add Christmas in Love from 2004 and 2018 and check that both have separate cards. Verify the heading count.
- Status: verified on Android TV with two synthetic playlists, including two undated copies and two films with the same title and different years. Cached aliases are covered by unit tests.

### B-042 Movie catalogue memory with multiple playlists (T-100)

- Expected: only one filtered list per content tab is cached. Movie indexing and grouping do not build several copies at once. Android 11 and newer can show a recent system exit reason in Diagnostics.
- Marker: `Dispatchers.Default.limitedParallelism(1)` in `app/src/main/java/com/ipvio/stream/VodBundle.kt`
- Marker: `getHistoricalProcessExitReasons(app.packageName` in `app/src/main/java/com/ipvio/stream/Mem.kt`
- Test steps: load two large playlists and switch source selections several times. Open a grouped title and verify both sources remain available. On a device with a recorded low-memory exit, open Diagnostics after restart.
- Status: start, navigation, source selection and both movie sources verified with 16,000 synthetic entries on an Android TV emulator. A low-memory exit has not been reproduced on hardware.

### B-043 Intro timing matches the loaded episode (T-100)

- Expected: timing data is fetched for the active seekable source. A different episode or incompatible stream duration is ignored. Rewinding after an automatic intro skip allows the intro to play.
- Marker: `SegLogic.fitsTimeline(durMs` in `app/src/main/java/com/ipvio/stream/Epg.kt`
- Marker: `SegLogic.autoIntroEnd(s, actual, introSkipped)` in `app/src/main/java/com/ipvio/stream/PlayerScreen.kt`
- Marker: `IntroOffsetLogic.apply(rawSegments, introOffset, introDuration)` in `app/src/main/java/com/ipvio/stream/PlayerScreen.kt`
- Test steps: play an episode with valid timings and rewind to the intro after the first skip. Switch to another episode or a cut ending before the returned credits, and check that the old skip does not run.
- Status: JVM tests cover a mismatched cut, current position checks and the one-skip guard. Playback of the affected episode on the reported source is pending.
- Offset check: in the player's settings for Humans, use Later by one minute and Earlier by one second. An intro reported at 2:48–3:33 now spans 3:47–4:32. Play another episode from the same source and check that it retains the correction.

### B-044 Saved XMLTV programme preview (T-101)

- Expected: after a successful import, a restart shows the saved current and next two XMLTV programmes for the matching guide and channel selection. The background refresh replaces that preview with the full guide. A failed refresh leaves the unexpired preview available.
- Marker: `cache.read(key, System.currentTimeMillis() / 1000)` in `app/src/main/java/com/ipvio/stream/Epg.kt`
- Marker: `Xmltv.startupFor(ch, variants)` in `app/src/main/java/com/ipvio/stream/PlayerGuide.kt`
- Test steps: load an XMLTV guide containing at least four upcoming programmes including one long description. Force-stop NexoTV and relaunch it with a slow guide response. Verify that the saved titles appear first and the full listings and description appear after the refresh. Repeat with an unavailable and then a different guide URL.
- Status: verified on an Android TV emulator with two channels, including one matched by name. The preview showed three titles per channel, the full refresh restored the fourth title and the long description, and HTTP 503 preserved the preview. A different guide URL did not display the previous source. Physical Fire TV testing is pending.
