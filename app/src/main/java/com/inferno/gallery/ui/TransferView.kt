package com.inferno.gallery.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.unit.dp
import com.inferno.gallery.R
import com.inferno.gallery.data.*
import com.inferno.gallery.data.db.StudioPhoto
import kotlinx.coroutines.*

@Composable
internal fun TransferView(store:PhotographyStore, queue:List<StudioPhoto>, local:List<StudioPhoto>,
                         clear:()->Unit, busy:(Boolean)->Unit,select:()->Unit) {
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val files=remember(context){PhotoFiles(context)}
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<TransferResult?>(null) }
    var sync by remember { mutableStateOf(false) }
    var tree by remember { mutableStateOf<Uri?>(null) }
    var showNas by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<Boolean?>(null) }
    fun launch(photos:List<StudioPhoto>,dir:Uri?=null,imports:List<Uri> = emptyList(),both:Boolean=false,paper:Boolean?=null,nas:WebDavBackup?=null) {
        if(job!=null) return
        result=null
        busy(true)
        job=scope.launch {
            try {
                result=files.transfer(store,photos,dir,imports,both,paper,nas) { i,total ->
                    withContext(Dispatchers.Main) { progress=context.getString(R.string.photo_busy,i,total) }
                }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){Toast.makeText(context,R.string.photo_fail,Toast.LENGTH_LONG).show()}
            finally { progress="";busy(false);job=null }
        }
    }
    val chooseTree=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree=it }
    val chooseFiles=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if(uris.isNotEmpty()) launch(emptyList(),imports=uris)
    }
    val enabled=job==null
    val canSend=enabled && queue.isNotEmpty()
    if(showNas) {
        var address by remember { mutableStateOf("https://") }
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={showNas=false},title={Text(str(R.string.nas_backup))},
            text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(str(R.string.photo_cnt,queue.size)+" · "+str(R.string.nas_hint))
                OutlinedTextField(address,{address=it},label={ Text(str(R.string.nas_address)) },singleLine=true)
                OutlinedTextField(user,{user=it},label={ Text(str(R.string.nas_user)) },singleLine=true)
                OutlinedTextField(password,{password=it},label={ Text(str(R.string.nas_password)) },singleLine=true,
                    visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Password))
            }},
            confirmButton={TextButton(enabled=canSend && address.length>8 && user.isNotBlank(),onClick={
                val nas=runCatching { WebDavBackup(address,user,password) }.getOrNull()
                if(nas==null) Toast.makeText(context,R.string.nas_address,Toast.LENGTH_SHORT).show()
                else { showNas=false; launch(queue,nas=nas) }
            }) {Text(str(R.string.nas_send))}},
            dismissButton={TextButton({showNas=false}) { Text(str(R.string.photo_cancel)) }})
    }
    if(tree!=null || frame!=null) AlertDialog(onDismissRequest={tree=null;frame=null},
        title={Text(str(if(frame!=null) R.string.photo_frame_batch else if(sync) R.string.photo_synchronise else R.string.photo_send))},
        text={Text(if(frame!=null) str(R.string.photo_cnt,queue.size) else
            (if(sync) str(R.string.photo_sync_hint)+"\n"+str(R.string.photo_cnt,local.size)
                else str(R.string.photo_cnt,queue.size)+" · "+str(R.string.photo_send_original))+
                "\n"+(tree?.lastPathSegment.orEmpty()))},
        confirmButton={ TextButton(onClick={
            launch(if(sync && frame==null) local else queue,tree,both=sync && frame==null,paper=frame)
            tree=null;frame=null
        }) {Text(str(R.string.photo_confirm))}},
        dismissButton={ TextButton(onClick={tree=null;frame=null}) {Text(str(R.string.photo_cancel))}})
    if(!enabled) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
            Text(progress,Modifier.weight(1f).padding(top=12.dp))
            TextButton(onClick={job?.cancel()}) {Text(str(R.string.photo_cancel))}
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    result?.let { Text(str(R.string.photo_summary,it.saved,it.skipped,it.failed),
        Modifier.padding(16.dp),color=MaterialTheme.colorScheme.primary) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(str(R.string.photo_transfer),style=MaterialTheme.typography.titleLarge)
        Text(str(R.string.photo_transfer_hint),style=MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(enabled=enabled,onClick={if(queue.isEmpty())select() else clear()}) {
                Text(if(queue.isEmpty()) str(R.string.photo_select) else str(R.string.photo_clear)+" · "+queue.size)
            }
            Button(enabled=canSend,onClick={sync=false;chooseTree.launch(null)}) {Text(str(R.string.photo_export))}
        }
        OutlinedButton(enabled=canSend,onClick={showNas=true}) {Text(str(R.string.nas_backup))}
        if(queue.isNotEmpty()) Text(queue.take(6).joinToString("  ·  "){it.facts.filename} + if(queue.size>6)" …" else "",
            style=MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text(str(R.string.photo_import_hint),style=MaterialTheme.typography.bodyMedium)
        FilledTonalButton(enabled=enabled,onClick={chooseFiles.launch(arrayOf("image/*","application/octet-stream"))}) {
            Text(str(R.string.photo_import))
        }
        Text(str(R.string.photo_sync_hint),style=MaterialTheme.typography.bodyMedium)
        OutlinedButton(enabled=enabled,onClick={sync=true;chooseTree.launch(null)}) {Text(str(R.string.photo_synchronise))}
        HorizontalDivider()
        Text(str(R.string.photo_frame_batch),style=MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            OutlinedButton(enabled=canSend,onClick={frame=false}){Text(str(R.string.photo_white))}
            OutlinedButton(enabled=canSend,onClick={frame=true}){Text(str(R.string.photo_black))}
        }
    }
}
