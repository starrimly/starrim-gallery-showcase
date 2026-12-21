package com.inferno.gallery.ui

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.inferno.gallery.R
import com.inferno.gallery.data.*
import com.inferno.gallery.data.db.StudioPhoto
import kotlinx.coroutines.*
import kotlin.math.abs

@Composable
internal fun ReviewPhoto(
    current:StudioPhoto, list:List<StudioPhoto>, siblings:List<StudioPhoto>,
    portfolio:Boolean, unreviewed:Boolean, marked:Boolean, toggleMark:()->Unit, onOpen:(Long)->Unit,
    onRate:(Int,String)->Unit, onSimilar:()->Unit
) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val files=remember(context){PhotoFiles(context)}
    val f=current.facts
    val pos = remember(list, f.mediaId) { list.indexOfFirst { it.facts.mediaId == f.mediaId } }
    val haptic = LocalHapticFeedback.current
    val pair=siblings.firstOrNull { it.facts.format!=f.format && it.facts.format in listOf("JPEG","NEF") }
    var pin by remember { mutableStateOf<Long?>(null) }
    val reference = remember(list, pin) {
        pin?.let { id -> list.firstOrNull { it.facts.mediaId == id } }
    }
    var sliding by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var autoColor by remember { mutableStateOf(true) }
    var frame by remember { mutableIntStateOf(0) }
    val targetTint by produceState(Color.Black,current.uri,autoColor) {
        value=if(autoColor) Color(files.tint(Uri.parse(current.uri), f.format == "NEF")) else Color.Black
    }
    val tint by animateColorAsState(targetTint, tween(280), label="photo backdrop")
    fun step(diff:Int) {
        if (list.isNotEmpty()) {
            val start = if (pos < 0 && diff < 0) 0 else pos
            onOpen(list[Math.floorMod(start + diff, list.size)].facts.mediaId)
        }
    }
    LaunchedEffect(sliding,f.mediaId) {
        if(sliding && list.size>1) {delay(2800);step(1)}
    }
    val handleGesture by rememberUpdatedState<(Offset)->Unit>({ offset ->
        if(abs(offset.x)>abs(offset.y)) step(if(offset.x<0) 1 else -1)
        else {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (offset.y < 0) onRate(maxOf(1, f.rating), if (f.stage=="reject") "" else f.stage)
            else onRate(f.rating, "reject")
        }
    })
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().drawBehind { drawRect(tint) }.padding(8.dp),
            verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if(reference!=null) {
                PhotoCanvas(reference,Modifier.weight(1f),0) {}
            }
            PhotoCanvas(current,Modifier.weight(1f),frame,handleGesture)
        }
        Column(Modifier.heightIn(max=272.dp).verticalScroll(rememberScrollState()).padding(horizontal=12.dp,vertical=4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={step(-1)},enabled=list.size>1) { Text(str(R.string.photo_prev)) }
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(listOf(f.model.ifBlank { current.folder },f.format).joinToString(" · "),
                        maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
                    Text(f.parameters().ifEmpty { f.localDate().toString() },style=MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick={step(1)},enabled=list.size>1) { Text(str(R.string.photo_next)) }
            }
            if(pair!=null || (portfolio && list.size>1)) Row(verticalAlignment=Alignment.CenterVertically) {
                if(pair!=null) TextButton(onClick={onOpen(pair.facts.mediaId)}) {
                    Text(str(R.string.photo_pair)+" · "+str(R.string.photo_swap))
                }
                if(portfolio && list.size>1) TextButton(onClick={sliding=!sliding}) {
                    Text(str(if(sliding) R.string.photo_stop else R.string.photo_slide))
                }
            }
            if (unreviewed) Text(str(R.string.photo_review_hint), style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant, modifier=Modifier.padding(horizontal=8.dp, vertical=3.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                for(star in 1..5) IconButton(onClick={
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRate(if(f.rating==star)0 else star,if (f.stage=="reject") "" else f.stage)
                }) {
                    val emphasis by animateFloatAsState(if(star<=f.rating) 1.14f else .93f, tween(160),label="star")
                    Icon(painterResource(if(star<=f.rating) R.drawable.ic_ms_star_filled else R.drawable.ic_ms_star),
                        str(R.string.photo_rank,star),Modifier.graphicsLayer { scaleX=emphasis;scaleY=emphasis },tint=if(star<=f.rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                }
                IconToggleButton(checked=marked,onCheckedChange={toggleMark()}) {
                    Icon(painterResource(if(marked) R.drawable.ic_ms_check_circle else R.drawable.ic_ms_download),
                        str(if(marked) R.string.photo_transfer_selected else R.string.photo_selection_label))
                }
            }
            LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(reference!=null,{
                        if(reference!=null) pin=null else {pin=f.mediaId;step(1)}
                    },label={Text(str(if(reference==null) R.string.photo_compare else R.string.photo_uncompare))},enabled=list.size>1)
                }
                for((stage,title) in listOf("edit" to R.string.photo_edit,"done" to R.string.photo_done,"reject" to R.string.photo_reject)) {
                    item { FilterChip(f.stage==stage,{onRate(f.rating,if(f.stage==stage) "" else stage)},label={Text(str(title))}) }
                }
            }
            LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                item { FilterChip(autoColor,{autoColor=!autoColor},label={Text(str(R.string.photo_colors))}) }
                item { FilterChip(frame!=0,{frame=(frame+1)%3},label={
                    Text(str(when(frame){1->R.string.photo_white;2->R.string.photo_black;else->R.string.photo_paper}))
                }) }
                if(frame!=0) item {
                    AssistChip(enabled=!saving,onClick={
                        val dark=frame==2
                        scope.launch {
                            saving=true
                            try {
                                withContext(Dispatchers.IO){files.frame(current,dark)}
                                Toast.makeText(context,R.string.photo_saved,Toast.LENGTH_SHORT).show()
                            } catch(e:CancellationException){throw e}
                            catch(_:Exception){Toast.makeText(context,R.string.photo_fail,Toast.LENGTH_LONG).show()}
                            finally{saving=false}
                        }
                    },label={Text(str(R.string.photo_save))})
                }
                item { AssistChip(onSimilar,label={Text(str(R.string.photo_similarity))}) }
            }
        }
    }
}

@Composable
private fun PhotoCanvas(photo:StudioPhoto, modifier:Modifier, frame:Int, swipe:(Offset)->Unit) {
    var zoom by remember(photo.uri){mutableFloatStateOf(1f)}
    var offset by remember(photo.uri){mutableStateOf(Offset.Zero)}
    val action by rememberUpdatedState(swipe)
    val reveal = remember(photo.uri) { Animatable(.78f) }
    LaunchedEffect(photo.uri) { reveal.animateTo(1f, tween(180)) }
    var feedback by remember(photo.uri) { mutableIntStateOf(0) }
    val bg=if(frame==1) Color.White else Color.Black
    val ink=if(frame==1) Color.Black else Color.White
    val f=photo.facts
    Box(modifier.fillMaxWidth().clipToBounds()
        .pointerInput(photo.uri) {
            detectTapGestures(onDoubleTap={zoom=if(zoom>1f)1f else 2.5f;offset=Offset.Zero})
        }
        .pointerInput(photo.uri) {
            var drag=Offset.Zero
            var multi=false
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false)
                drag=Offset.Zero
                multi=zoom>1f
                do {
                    val event=awaitPointerEvent()
                    if(event.changes.size>1) multi=true
                    zoom=(zoom*event.calculateZoom()).coerceIn(1f,6f)
                    val pan=event.calculatePan()
                    if(multi){
                        val x=size.width*(zoom-1f)/2
                        val y=size.height*(zoom-1f)/2
                        feedback = 0
                        offset=Offset((offset.x+pan.x).coerceIn(-x,x),(offset.y+pan.y).coerceIn(-y,y))
                    } else {
                        drag+=pan
                        feedback = when {
                            abs(drag.y) <= abs(drag.x) || abs(drag.y) < 50.dp.toPx() -> 0
                            drag.y < 0 -> R.string.photo_pick
                            else -> R.string.photo_reject
                        }
                    }
                }while(event.changes.any { it.pressed })
                feedback = 0
                if (!multi && maxOf(abs(drag.x), abs(drag.y)) > 50.dp.toPx()) action(drag)
            }
        },contentAlignment=Alignment.Center) {
        Column(Modifier.fillMaxWidth().graphicsLayer {
            alpha = reveal.value
            scaleX=zoom;scaleY=zoom;translationX=offset.x;translationY=offset.y
        }.then(if(frame!=0) Modifier.background(bg).padding(10.dp) else Modifier)) {
            AsyncImage(Uri.parse(photo.uri),f.filename,Modifier.fillMaxWidth().weight(1f,fill=false),contentScale=ContentScale.Fit)
            if(frame!=0) Row(Modifier.fillMaxWidth().padding(top=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(f.model.ifEmpty{"Gallery"},Modifier.weight(1f),color=ink,style=MaterialTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(f.parameters().ifEmpty{f.localDate().toString()},color=ink,style=MaterialTheme.typography.labelSmall)
            }
        }
        if (feedback != 0) {
            Surface(shape=RoundedCornerShape(24.dp), color=if (feedback==R.string.photo_pick)
                MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer) {
                Text(str(feedback), Modifier.padding(horizontal=24.dp, vertical=12.dp),
                    style=MaterialTheme.typography.titleMedium)
            }
        }
    }
}
