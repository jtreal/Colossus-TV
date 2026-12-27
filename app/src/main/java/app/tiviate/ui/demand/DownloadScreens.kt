// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tiviate.ui.glass.*
import app.tiviate.ui.components.FocusSurface
import kotlinx.coroutines.*

internal fun OfflineItem.request(ctx:Context,owner:Source,episodes:List<Title>) =
    PlayRequest(owner,ref.copy(link=Uri.fromFile(file(ctx)).toString()),ref,episodes,offline=this)

internal fun fileSize(n:Long):String=if(n<1024*1024) "${n/1024} KB" else if(n<1024L*1024*1024)
    "%.1f MB".format(n/1048576.0) else "%.2f GB".format(n/1073741824.0)

@Composable
internal fun DownloadPage(
    ctx:Context,limit:Int,wifi:Boolean,profile:Long,rows:List<OfflineItem>,sources:List<Source>,offline:Offline,
    options:()->Unit,play:(PlayRequest)->Unit,work:(suspend ()->Unit)->Unit
) {
    val local=rows.filter{it.profile==profile}
    val used=rows.sumOf{it.bytes}
    var confirm by remember {mutableStateOf<String?>(null)}
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=28.dp)){
        item {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Column(Modifier.weight(1f)) {
                    Copy("${fileSize(used)} of $limit GB",20)
                    Copy(if(wifi) "Wi-Fi only · App storage" else "Any network · App storage",15,colour=Mist)
                }
                Pill("Options",Icons.Rounded.Tune,small=true,action=options)
            }
        }
        if(local.isEmpty()) item {Copy("Choose Download on a Jellyfin film, episode or a catalogue file offered for offline use.",18,colour=Mist,lines=4)}
        items(local,key={it.id}) { row->
            val owner=sources.find{it.id==row.ref.source && it.enabled}
            val available=row.ready && row.file(ctx).exists()
            Column(Modifier.fillMaxWidth().background(Pane,androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Copy(row.ref.display.ifBlank{row.ref.name},20,lines=2)
                val amount=if(row.total>0) "${fileSize(row.bytes)} / ${fileSize(row.total)}" else fileSize(row.bytes)
                Copy("${row.state} · ${row.option.label} · $amount",16,colour=Mist,lines=2)
                if(row.total>0 && !row.ready) Box(Modifier.fillMaxWidth().height(4.dp).background(Pane)) {
                    Box(Modifier.fillMaxWidth((row.bytes.toFloat()/row.total).coerceIn(0f,1f)).fillMaxHeight().background(Mist))
                }
                if(row.note.isNotEmpty()) Copy(row.note,15,colour=Mist,lines=3)
                SourceActions(true) {
                    if(owner==null) Copy("Source disabled",15,colour=Mist)
                    else if(available) Pill("Play offline",Icons.Rounded.PlayArrow,true,true) {
                        val group=local.filter {it.ready && it.ref.source==row.ref.source && it.ref.order>0 &&
                            it.ref.season==row.ref.season}
                            .sortedBy{it.ref.order}.map{it.ref}
                        play(row.request(ctx,owner,group))
                    } else if(row.active) Pill("Pause",Icons.Rounded.Pause,small=true){work{offline.stop(row,false)}}
                    else if(!row.ready) Pill(if(row.state=="Paused") "Resume" else "Retry",Icons.Rounded.Refresh,true,true) {
                        work {offline.enqueue(profile,row.ref,row.option)}
                    }
                    if(confirm==row.id){
                        Pill("Delete file",Icons.Rounded.Delete,true,true){work{offline.stop(row,true); confirm=null}}
                        Pill("Keep",Icons.Rounded.Close,small=true){confirm=null}
                    } else Pill(if(row.ready) "Delete" else "Cancel",Icons.Rounded.Close,small=true){confirm=row.id}
                }
            }
        }
    }
}

@Composable
internal fun DownloadChoice(target:List<Title>,source:Source,queue:(List<Title>,SaveOption)->Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        val single=target.size==1
        val first=target.first()
        Copy(if(single) first.display.ifBlank{first.name} else "Download season",23,lines=2)
        Copy("Choose a file to save in the app. Your server must allow downloads. Embedded audio and subtitle tracks stay in the file.",17,colour=Mist,lines=4)
        first.downloadsFor(source).forEach { option->
            Pill("Download · ${option.label}",Icons.Rounded.Download,true,true) { queue(target,option) }
        }
    }
}

@Composable
internal fun OptionPage(opts:ViewingOptions,save:(ViewingOptions)->Unit) {
    fun <T> cycle(set:List<T>,v:T):T=set[(set.indexOf(v)+1)%set.size]
    fun name(code:String)=when(code){"en"->"English";"ja"->"Japanese";"es"->"Spanish";"fr"->"French";"de"->"German";"auto"->"Automatic";else->"Off"}
    val langs=listOf("en","ja","es","fr","de")
    @Composable fun line(label:String,value:String,onClick:()->Unit) {
        FocusSurface(onClick=onClick,modifier=Modifier.fillMaxWidth(),container=Pane,scale=1.01f) {
            Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=14.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Copy(label,17,Modifier.weight(1f),lines=2)
                Copy(value,17,colour=Mist)
            }
        }
    }
    @Composable fun toggle(label:String,value:Boolean,onClick:()->Unit) = line(label,if(value) "On" else "Off",onClick)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(4.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Copy("Playback",20)
        line("Preferred audio",name(opts.audio)){save(opts.copy(audio=cycle(langs+"auto",opts.audio)))}
        line("Subtitles",name(opts.subtitles)){save(opts.copy(subtitles=cycle(langs+"off",opts.subtitles)))}
        line("Adaptive video quality",if(opts.quality==0)"Auto" else "Up to ${opts.quality}p"){save(opts.copy(quality=cycle(listOf(0,480,720,1080,2160),opts.quality)))}
        toggle("Play next episode",opts.autoNext){save(opts.copy(autoNext=!opts.autoNext))}
        toggle("Try another video server on failure",opts.failover){save(opts.copy(failover=!opts.failover))}
        toggle("Gotaku and Re:ANIME web players",opts.discovery){save(opts.copy(discovery=!opts.discovery))}
        toggle("Show poster rows for other providers",opts.providerRows){save(opts.copy(providerRows=!opts.providerRows))}
        toggle("Show playback diagnostics",opts.diagnostics){save(opts.copy(diagnostics=!opts.diagnostics))}
        toggle("Low-memory mode",opts.lowMemory){save(opts.copy(lowMemory=!opts.lowMemory))}
        toggle("Sync playback progress with Jellyfin",opts.sync){save(opts.copy(sync=!opts.sync))}
        Copy("When enabled, online playback updates the connected Jellyfin account. Local viewing progress is kept separately for each profile.",15,colour=Mist,lines=4)
        Copy("Downloads",20,Modifier.padding(top=8.dp))
        toggle("Wi-Fi only",opts.wifi){save(opts.copy(wifi=!opts.wifi))}
        line("Storage limit for this device","${opts.limitGb} GB"){save(opts.copy(limitGb=cycle(listOf(1,2,4,8,16,32,64,128),opts.limitGb)))}
        toggle("Delete downloads after playback finishes",opts.deleteWatched){save(opts.copy(deleteWatched=!opts.deleteWatched))}
        Copy("Limits apply to new transfers. To manage profile PINs or update notifications, open Settings → Profiles or About.",15,colour=Mist,lines=4)
    }
}
