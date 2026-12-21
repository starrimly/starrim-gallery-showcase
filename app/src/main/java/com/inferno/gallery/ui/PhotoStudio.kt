package com.inferno.gallery.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.inferno.gallery.R
import com.inferno.gallery.data.*
import com.inferno.gallery.data.db.StudioPhoto
import kotlinx.coroutines.*
import java.time.YearMonth
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val LocalGalleryLocked = staticCompositionLocalOf { false }

private val ReviewFilter.label: Int get() = when (this) {
    ReviewFilter.ALL -> R.string.photo_every
    ReviewFilter.UNREVIEWED -> R.string.photo_unreviewed
    ReviewFilter.PICKS -> R.string.photo_pick
    ReviewFilter.EDIT -> R.string.photo_edit
    ReviewFilter.DONE -> R.string.photo_done
    ReviewFilter.REJECTED -> R.string.photo_reject
    ReviewFilter.PHONE -> R.string.source_phone
    ReviewFilter.NIKON -> R.string.photo_z30
    ReviewFilter.PENDING -> R.string.photo_preview_list
}

@Composable
private fun IndexStatus(store: PhotographyStore) {
    val count by store.scanned.collectAsState()
    val paused by store.paused.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp).clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(start=14.dp,end=6.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if (!paused) CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
        Text(str(if (paused) R.string.photo_scan_paused else R.string.photo_scan_count, count),
            Modifier.padding(horizontal = 8.dp).weight(1f), style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={ store.paused.value = !paused }) {
            Text(str(if(paused) R.string.photo_resume else R.string.ai_btn_pause))
        }
    }
}

private enum class StudioTab(val label:Int) {
    REVIEW(R.string.photo_select), PORTFOLIO(R.string.photo_portfolio), CALENDAR(R.string.photo_calendar),
    SESSIONS(R.string.photo_moments), STATS(R.string.photo_stats), TRANSFER(R.string.photo_backup)
}

@Composable
internal fun PhotoStudio(store:PhotographyStore, initial:Long?, close:()->Unit) {
    val catalog by store.catalog.collectAsState()
    val photos = catalog.photos
    val indexing by store.indexing.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(StudioTab.REVIEW) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ReviewFilter.ALL) }
    var selected by rememberSaveable { mutableStateOf(initial) }
    var matches by remember { mutableStateOf<List<Long>?>(null) }
    var session by remember { mutableStateOf<Set<Long>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf(setOf<ShotKey>()) }
    var transferBusy by remember { mutableStateOf(false) }
    var lastChange by remember { mutableStateOf<StudioPhoto?>(null) }
    var savingReview by remember { mutableStateOf(false) }
    var columns by rememberSaveable { mutableIntStateOf(3) }
    val filters = remember(catalog.hasZ30) {
        ReviewFilter.entries.filter { catalog.hasZ30 || it != ReviewFilter.NIKON && it != ReviewFilter.PENDING }
    }
    LaunchedEffect(catalog.hasZ30, filter) {
        if (filter !in filters && catalog !== StudioCatalog.Empty) filter = ReviewFilter.ALL
    }
    var appliedQuery by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(170)
        appliedQuery = query
    }
    val gridState = key(tab, filter, session, matches, appliedQuery) { rememberLazyGridState() }
    val filterScroll = rememberLazyListState()
    val tabScroll = rememberLazyListState()
    val list by produceState(emptyList<StudioPhoto>(), catalog, appliedQuery, filter, tab, matches, session) {
        val ids = matches
        val restrict = session
        val term = appliedQuery
        val mode = filter
        val page = tab
        val snapshot = catalog
        value = withContext(Dispatchers.Default) {
            when {
                page != StudioTab.REVIEW && page != StudioTab.PORTFOLIO -> emptyList()
                ids != null -> ids.mapNotNull { snapshot.byId[it] }
                page == StudioTab.REVIEW && restrict == null && mode == ReviewFilter.ALL && term.isBlank() ->
                    snapshot.photos
                else -> {
                    val search = PhotoSearch(term)
                    snapshot.photos.filterIndexed { i, shot ->
                        if (i % 256 == 0) ensureActive()
                        val f = shot.facts
                        val visible = when {
                            page == StudioTab.PORTFOLIO -> f.rating >= 4 && f.stage != "reject"
                            restrict != null -> f.mediaId in restrict
                            else -> mode.accepts(f, snapshot.pending)
                        }
                        visible && (term.isBlank() || search.matches(shot))
                    }
                }
            }
        }
    }
    val current = selected?.let { catalog.byId[it] }
    val paired = catalog.paired
    val queue by produceState(emptyList<StudioPhoto>(), marked, catalog) {
        val keys = marked
        val snapshot = catalog
        value = if (keys.isEmpty()) emptyList() else withContext(Dispatchers.Default) { snapshot.queue(keys) }
    }
    fun toggle(photo: StudioPhoto) {
        val key = photo.key()
        marked = if (key in marked) marked - key else marked + key
    }
    fun review(photo: StudioPhoto, stars: Int, flag: String, undo: Boolean = false) {
        if (savingReview) return
        val f = photo.facts
        if (!undo && stars == f.rating && flag == f.stage) return
        val advance = !undo && filter == ReviewFilter.UNREVIEWED && matches == null && session == null
        val next = if (advance) list.getOrNull(list.indexOfFirst { it.facts.mediaId == f.mediaId } + 1) else null
        savingReview = true
        scope.launch {
            try {
                if (store.rate(photo, stars, flag)) {
                    lastChange = if (undo) null else photo
                    if (advance && selected == f.mediaId) selected = next?.facts?.mediaId
                    if (undo && tab == StudioTab.REVIEW && filter == ReviewFilter.UNREVIEWED) selected = f.mediaId
                } else {
                    lastChange = null
                    Toast.makeText(context,R.string.photo_unavailable,Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(context,R.string.photo_fail,Toast.LENGTH_SHORT).show() }
            finally { savingReview = false }
        }
    }
    fun openGroup(ids:Set<Long>?) {
        session=ids;matches=null;query="";appliedQuery="";filter=ReviewFilter.ALL;tab=StudioTab.REVIEW;selected=null
    }
    fun back() {
        if (transferBusy) return
        when {
            selected!=null -> selected=null
            matches!=null || session!=null -> openGroup(null)
            tab!=StudioTab.REVIEW -> openGroup(null)
            else -> close()
        }
    }
    if (LocalGalleryLocked.current) return
    Dialog(onDismissRequest={back()}, properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        BackHandler { back() }
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={back()},enabled=!transferBusy) { Icon(painterResource(R.drawable.ic_ms_arrow_back),str(R.string.photo_back)) }
                    Text(current?.facts?.filename ?: str(if(matches!=null) R.string.photo_similar_title else R.string.photo_studio),
                        modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                    lastChange?.let { previous ->
                        if (!transferBusy && tab == StudioTab.REVIEW) {
                            TextButton(enabled = !savingReview, onClick = {
                                review(previous, previous.facts.rating, previous.facts.stage, undo = true)
                            }) { Text(str(R.string.action_undo)) }
                        }
                    }
                    if(busy || (indexing && selected!=null)) CircularProgressIndicator(Modifier.padding(10.dp).size(21.dp),strokeWidth=2.dp)
                    if(queue.isNotEmpty() && !transferBusy && tab!=StudioTab.TRANSFER) TextButton(onClick={selected=null; tab=StudioTab.TRANSFER}) {
                        Text(str(R.string.photo_marked,queue.size))
                    }
                }
                if(selected!=null) {
                    if(current==null) {
                        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                            Text(str(if(indexing || catalog === StudioCatalog.Empty) R.string.photo_load else R.string.photo_none))
                        }
                    } else {
                        val id=current.facts.mediaId
                        ReviewPhoto(current,list,paired[current.facts.pairKey].orEmpty(),tab==StudioTab.PORTFOLIO,
                            filter==ReviewFilter.UNREVIEWED && matches==null && session==null,
                            current.key() in marked,{toggle(current)},
                            onOpen={selected=it},onRate={stars,flag->review(current, stars, flag)},
                            onSimilar={
                                if(!busy) scope.launch {
                                    busy=true
                                    try {
                                        val ids=store.similar(current)
                                        if(selected!=id) return@launch
                                        if(ids.isEmpty()) Toast.makeText(context,R.string.photo_similar_empty,Toast.LENGTH_LONG).show()
                                        else {matches=ids;session=null;selected=null;tab=StudioTab.REVIEW}
                                    } catch(e:CancellationException) { throw e }
                                    catch(_:Exception) { Toast.makeText(context,R.string.photo_fail,Toast.LENGTH_SHORT).show() }
                                    finally {busy=false}
                                }
                            })
                    }
                } else {
                    LazyRow(state=tabScroll,contentPadding=PaddingValues(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        items(StudioTab.entries.toList()) { page ->
                            FilterChip(selected=tab==page,enabled=!transferBusy,onClick={
                                openGroup(null);tab=page
                            },label={Text(str(page.label))})
                        }
                    }
                    AnimatedVisibility(indexing && tab == StudioTab.REVIEW,
                        enter=expandVertically() + fadeIn(),exit=shrinkVertically() + fadeOut()) {
                        IndexStatus(store)
                    }
                    when(tab) {
                        StudioTab.TRANSFER -> {
                            TransferView(store,queue,catalog.imports,
                                {marked=emptySet()},{transferBusy=it},{openGroup(null)})
                        }
                        StudioTab.CALENDAR -> CalendarView(photos,::openGroup)
                        StudioTab.SESSIONS -> SessionView(photos,::openGroup)
                        StudioTab.STATS -> Statistics(photos,::openGroup)
                        else -> {
                            if(tab==StudioTab.REVIEW && matches==null) {
                                OutlinedTextField(value=query,onValueChange={query=it},singleLine=true,
                                    modifier=Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=4.dp),shape=RoundedCornerShape(26.dp),
                                    placeholder={Text(str(if (catalog.hasZ30) R.string.photo_shutter_hint else R.string.photo_query),maxLines=1,overflow=TextOverflow.Ellipsis)},
                                    leadingIcon={Icon(painterResource(R.drawable.ic_ms_search),null)},
                                    trailingIcon={if(query.isNotEmpty()) IconButton(onClick={query=""}) {
                                        Icon(painterResource(R.drawable.ic_ms_close),str(R.string.photo_clear))
                                    }})
                                if(session==null) LazyRow(state=filterScroll,contentPadding=PaddingValues(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    items(filters.size) { i ->
                                        val option = filters[i]
                                        FilterChip(selected = filter == option, onClick = { filter = option },
                                            label = { Text(str(option.label)) })
                                    }
                                }
                            }
                            Row(Modifier.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(str(R.string.photo_cnt,list.size),style=MaterialTheme.typography.labelLarge,modifier=Modifier.weight(1f))
                                if(matches!=null || session!=null) TextButton({ openGroup(null) }) {Text(str(R.string.photo_clear))}
                                if (tab == StudioTab.REVIEW) {
                                    IconButton(onClick={columns=if(columns==4) 2 else columns+1}) {
                                        Icon(painterResource(R.drawable.ic_ms_grid_view),str(R.string.photo_columns,columns))
                                    }
                                }
                                TextButton(enabled=appliedQuery==query && !busy && (list.isNotEmpty() || marked.isNotEmpty()),onClick={
                                    if(marked.isNotEmpty()) marked=emptySet()
                                    else {
                                        val displayed = list
                                        scope.launch {
                                            busy = true
                                            try {
                                                val keys = withContext(Dispatchers.Default) { displayed.mapTo(mutableSetOf()) { it.key() } }
                                                if(displayed === list) marked=keys
                                            } finally { busy = false }
                                        }
                                    }
                                }) {
                                    Text(str(if(marked.isEmpty()) R.string.photo_all_selected else R.string.photo_clear))
                                }
                            }
                            if(list.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp),contentAlignment=Alignment.Center) {
                                Text(str(if(indexing || catalog === StudioCatalog.Empty) R.string.photo_load else if(tab==StudioTab.PORTFOLIO) R.string.photo_empty_portfolio else R.string.photo_none))
                            } else {
                                LazyVerticalGrid(GridCells.Fixed(if(tab==StudioTab.PORTFOLIO) 2 else columns),state=gridState,
                                    contentPadding=PaddingValues(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp),
                                    horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                    items(list,key={it.facts.mediaId}) { photo ->
                                        val f=photo.facts
                                        val checked = photo.key() in marked
                                        val scale by animateFloatAsState(if(checked) .89f else 1f,
                                            tween(175),label="selected thumbnail")
                                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                            .background(if(checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                                            .combinedClickable(onClick={ if(marked.isEmpty()) selected=f.mediaId else toggle(photo) },
                                                onLongClick={ toggle(photo) })) {
                                            Thumbnail(photo,Modifier.fillMaxSize().graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                            }.clip(RoundedCornerShape(10.dp)))
                                            val label=buildList {
                                                if(f.stage=="reject") add(str(R.string.photo_reject))
                                                else if(f.rating>0) add("★ "+f.rating)
                                                if(f.stage=="edit") add(str(R.string.photo_edit))
                                                if(f.stage=="done") add(str(R.string.photo_done))
                                                if(f.format=="NEF") add("NEF")
                                                else if(paired[f.pairKey]?.any{it.facts.format=="NEF"}==true) add("RAW + J")
                                                else if(f.source==PhotoSource.Z30) add(if(f.pixels in 1L..2500000L) "Z30 · ≤2.5 MP" else "Z30")
                                            }.joinToString("  ")
                                            if(label.isNotEmpty()) Text(label,Modifier.align(Alignment.BottomStart).padding(5.dp)
                                                .background(Color.Black.copy(.6f),RoundedCornerShape(6.dp)).padding(4.dp),
                                                color=Color.White,style=MaterialTheme.typography.labelSmall)
                                            if(checked) Icon(painterResource(R.drawable.ic_ms_check_circle),
                                                str(R.string.photo_transfer_selected),Modifier.align(Alignment.TopEnd).padding(4.dp)
                                                    .background(MaterialTheme.colorScheme.primary,RoundedCornerShape(50)),tint=MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(photo:StudioPhoto, modifier:Modifier) {
    AsyncImage(Uri.parse(photo.uri),photo.facts.filename,modifier,contentScale=ContentScale.Crop)
}

@Composable
private fun CalendarView(photos:List<StudioPhoto>,open:(Set<Long>)->Unit) {
    var selectedMonth by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(selectedMonth)
    val groups by produceState<Map<java.time.LocalDate,List<StudioPhoto>>>(emptyMap(), photos) {
        value = withContext(Dispatchers.Default) { photos.groupBy { it.facts.localDate() } }
    }
    val offset=month.atDay(1).dayOfWeek.value-1
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
        TextButton({selectedMonth=month.minusMonths(1).toString()}) {Text(str(R.string.photo_prev))}
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(month.toString(),style=MaterialTheme.typography.titleLarge)
            if (month != YearMonth.now()) TextButton(onClick = { selectedMonth = YearMonth.now().toString() }) {
                Text(str(R.string.photo_jump_today))
            }
        }
        TextButton({selectedMonth=month.plusMonths(1).toString()}) {Text(str(R.string.photo_next))}
    }
    LazyVerticalGrid(GridCells.Fixed(7),Modifier.padding(8.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
        items(7) { Text(java.time.DayOfWeek.of(it+1).getDisplayName(java.time.format.TextStyle.NARROW,java.util.Locale.getDefault()),Modifier.padding(8.dp)) }
        items(offset) { Spacer(Modifier.aspectRatio(1f)) }
        items(month.lengthOfMonth()) { i ->
            val day=groups[month.atDay(i+1)].orEmpty()
            Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(enabled=day.isNotEmpty()) {open(day.mapTo(mutableSetOf()){it.facts.mediaId})},contentAlignment=Alignment.Center) {
                day.maxByOrNull { it.facts.rating }?.let { Thumbnail(it,Modifier.fillMaxSize());Box(Modifier.fillMaxSize().background(Color.Black.copy(.36f))) }
                Text((i+1).toString(),color=if(day.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
            }
        }
    }
}

@Composable
private fun SessionView(photos:List<StudioPhoto>,open:(Set<Long>)->Unit) {
    val sessions by produceState<List<List<StudioPhoto>>>(emptyList(), photos) {
        value = withContext(Dispatchers.Default) {
        val chunks=mutableListOf<MutableList<StudioPhoto>>()
        photos.filter{it.facts.source in 1..2}.forEach { p ->
            val last=chunks.lastOrNull()?.lastOrNull()?.facts
            if(last==null || last.taken-p.facts.taken>10800 || last.localDate()!=p.facts.localDate()) chunks.add(mutableListOf())
            chunks.last().add(p)
        }
        chunks
        }
    }
    val date=DateTimeFormatter.ofPattern("yyyy-MM-dd  HH:mm").withZone(ZoneId.systemDefault())
    LazyColumn(contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(sessions.isEmpty()) item { Text(str(R.string.photo_none)) }
        items(sessions) { group ->
            val cover=group.maxBy { it.facts.rating }
            Card(onClick={open(group.mapTo(mutableSetOf()){it.facts.mediaId})}) {
                Thumbnail(cover,Modifier.fillMaxWidth().height(132.dp))
                Text(date.format(Instant.ofEpochSecond(group.last().facts.taken))+"  ·  "+str(R.string.photo_cnt,group.size),Modifier.padding(14.dp))
            }
        }
    }
}

@Composable
private fun Statistics(photos:List<StudioPhoto>,open:(Set<Long>)->Unit) {
    val fields=listOf(R.string.photo_model,R.string.photo_lens,R.string.photo_focal,R.string.photo_month,R.string.photo_album)
    var field by rememberSaveable { mutableIntStateOf(0) }
    val groups by produceState<List<Pair<String,List<StudioPhoto>>>>(emptyList(), photos, field) {
        val dimension = field
        value = withContext(Dispatchers.Default) {
        photos.filter { it.facts.source in 1..2 || it.facts.model.isNotBlank() }.groupBy {
            val f=it.facts
            when(dimension) {
                0 -> f.model.ifBlank { it.folder }
                1 -> f.lens
                2 -> if(f.focal>0) "${f.focal} mm" else ""
                3 -> YearMonth.from(f.localDate()).toString()
                else -> it.folder
            }
        }.filterKeys { it.isNotBlank() }.toList().sortedByDescending { it.second.size }
        }
    }
    LazyRow(contentPadding=PaddingValues(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        items(fields.size) { i -> FilterChip(field==i,{field=i},label={Text(str(fields[i]))}) }
    }
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        if(groups.isEmpty()) item { Text(str(R.string.photo_none)) }
        items(groups, key={it.first}) { (name,group) ->
            val goal = group.size.toFloat() / (groups.firstOrNull()?.second?.size ?: group.size)
            val bar by animateFloatAsState(goal.coerceIn(0f, 1f), tween(300), label="distribution")
            Column(Modifier.fillMaxWidth().clickable { open(group.mapTo(mutableSetOf()){it.facts.mediaId}) }.padding(vertical=6.dp)) {
                Row {
                    Text(name,Modifier.weight(1f))
                    Text(str(R.string.photo_cnt,group.size))
                }
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(progress={bar},modifier=Modifier.fillMaxWidth())
            }
        }
    }
}
