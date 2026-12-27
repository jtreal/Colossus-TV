// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.net.Uri
import kotlinx.coroutines.*
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal data class Marker(val intro:Boolean,val start:Long,val stop:Long)
/** Prefer the item’s own art. An episode can also inherit its series or season poster. */
internal fun jellyfinArt(base: String, row: JSONObject): String {
    val valid = Regex("[a-zA-Z0-9_-]{1,90}")
    val id = row.optString("Id").takeIf { valid.matches(it) } ?: return ""
    val tags = row.optJSONObject("ImageTags")
    fun image(key: String, type: String) = "$base/Items/$key/Images/$type?maxWidth=360"
    if (tags?.has("Primary") == true) return image(id,"Primary")
    if (tags?.has("Thumb") == true) return image(id,"Thumb")
    if (row.optJSONArray("BackdropImageTags")?.length()?.let { it > 0 } == true) return image(id,"Backdrop")
    for (field in listOf("ParentThumbItemId","SeriesId","SeasonId","ParentBackdropItemId")) {
        val parent = row.optString(field).takeIf { it != "null" && valid.matches(it) } ?: continue
        return image(parent, when(field) {
            "ParentThumbItemId" -> "Thumb"
            "ParentBackdropItemId" -> "Backdrop"
            else -> "Primary"
        })
    }
    return ""
}

internal fun Sources.jellyfinPage(s:Source,parent:Title?,term:String="",recent:Boolean=false):List<Title> {
    val query=term.trim()
    val offset=parent?.type?.toIntOrNull() ?: 0
    val limit=if(ViewingOptions.load(app).lowMemory) 36 else 72
    val base=s.address
    val user=Uri.encode(s.user)
    val artwork = "enableImages=true&imageTypeLimit=1&enableImageTypes=Primary,Thumb,Backdrop&fields=PrimaryImageAspectRatio"
    val args="userId=$user&enableUserData=true&$artwork"
    val url=when {
        recent -> "$base/Users/$user/Items/Latest?limit=12&includeItemTypes=Movie,Episode&groupItems=false&$artwork"
        parent==null && query.isBlank() -> "$base/UserViews?userId=$user&$artwork"
        parent==null || parent.kind=="results" -> "$base/Items?$args&recursive=true&includeItemTypes=Movie,Episode,Series&searchTerm=${Uri.encode(parent?.link ?: query)}&limit=$limit&startIndex=$offset"
        else -> "$base/Items?$args&parentId=${Uri.encode(parent.link)}&sortBy=SortName&limit=$limit&startIndex=$offset"
    }
    val raw=fetch(url,s)
    val response=if(recent) JSONObject().put("Items",JSONArray(raw)) else JSONObject(raw)
    val entries=response.optJSONArray("Items").rows()
    val result=entries.mapNotNull { row ->
        val id=row.optString("Id").takeIf { it.matches(Regex("[a-zA-Z0-9_-]{1,90}")) } ?: return@mapNotNull null
        val type=row.optString("Type")
        val folder=row.optBoolean("IsFolder") || type in setOf("CollectionFolder","Folder","Series","Season","BoxSet","UserView")
        if(!folder && row.optString("MediaType")!="Video" && type !in setOf("Movie","Episode","Video","MusicVideo")) return@mapNotNull null
        val poster=jellyfinArt(base, row)
        val u=row.optJSONObject("UserData")
        val pos=(u?.optLong("PlaybackPositionTicks") ?: 0L)/10000L
        val number=if(type=="Episode") row.optInt("IndexNumber") else 0
        val season=if(type=="Episode") row.optString("SeasonId").ifBlank {
            val show=row.optString("SeriesId").ifBlank { row.optString("SeriesName") }
            if(show.isBlank()) "" else show+"|"+row.optInt("ParentIndexNumber")
        } else ""
        val name=row.optString("Name")
        val episode=if(type=="Episode") listOfNotNull(row.optString("SeriesName").takeIf{it.isNotBlank()},
            "S${row.optInt("ParentIndexNumber")} E$number",name).joinToString(" · ") else name
        val link=if(folder) id else "$base/Videos/$id/stream?static=true"
        Title(name,if(folder) "folder" else "play",link,
            listOf(type,row.optString("ProductionYear"),row.optString("SeriesName"),
                row.optDouble("CommunityRating").takeIf { it > 0 }?.let { "★ $it" }.orEmpty()
            ).filter{it.isNotBlank() && it != "null"}.joinToString(" · "),
            poster,source=s.id,position=pos,watched=u?.optBoolean("Played")==true,
            duration=row.optLong("RunTimeTicks")/10000L,order=number,display=episode,season=season)
    }
    val newOffset=offset+entries.size
    if(!recent && entries.isNotEmpty() && newOffset<response.optInt("TotalRecordCount")) {
        val more=parent ?: if(query.isNotBlank()) Title("More titles","results",query,source=s.id) else return result
        return result+more.copy(name="More titles",type=newOffset.toString(),detail="Next page")
    }
    return result
}

internal suspend fun Sources.markers(s:Source,id:String):List<Marker> = withContext(Dispatchers.IO) {
    val body=JSONObject(fetch("${s.address}/MediaSegments/$id",s))
    body.optJSONArray("Items").rows().mapNotNull {
        val type=it.optString("Type")
        if(type !in setOf("Intro","Outro","Credits")) return@mapNotNull null
        val a=it.optLong("StartTicks")/10000L
        val b=it.optLong("EndTicks")/10000L
        if(a<0 || b<=a) null else Marker(type=="Intro",a,b)
    }
}

internal suspend fun Sources.report(s:Source,id:String,event:String,pos:Long,paused:Boolean,session:String) =
    withContext(Dispatchers.IO) {
        val payload=JSONObject().put("ItemId",id).put("PlaySessionId",session)
            .put("PositionTicks",pos.coerceAtLeast(0L)*10000L).put("IsPaused",paused)
            .put("PlayMethod","DirectPlay").put("CanSeek",true)
        val request=Request.Builder().url("${s.address}/Sessions/Playing$event")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        playerClient(s).newCall(request).execute().use { it.isSuccessful }
    }

internal suspend fun Sources.serverProgress(s:Source,id:String):Pair<Long,Boolean>?=withContext(Dispatchers.IO) {
    val u=JSONObject(fetch("${s.address}/Users/${Uri.encode(s.user)}/Items/$id",s)).optJSONObject("UserData")
    u?.let { it.optLong("PlaybackPositionTicks")/10000 to it.optBoolean("Played") }
}

internal suspend fun Sources.jellySubtitle(s:Source,id:String,language:String):String?=withContext(Dispatchers.IO) {
    if(language=="off") return@withContext null
    val info=JSONObject(fetch("${s.address}/Users/${Uri.encode(s.user)}/Items/$id?fields=MediaSources,MediaStreams",s))
    val item=info.optJSONArray("MediaSources").rows().firstOrNull()
    val before=item?.optString("Id")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,90}")) } ?: id
    val tag=when(language) { "en"->"eng"; "ja"->"jpn"; "es"->"spa"; "fr"->"fra"; "de"->"deu";else->language }
    val track=(item?.optJSONArray("MediaStreams") ?: info.optJSONArray("MediaStreams")).rows().firstOrNull {
        it.optString("Type")=="Subtitle" && it.optBoolean("IsExternal") && it.optInt("Index",-1)>=0 &&
            it.optString("Language").lowercase() in setOf(language,tag)
    } ?: return@withContext null
    "${s.address}/Videos/$id/$before/Subtitles/${track.getInt("Index")}/Stream.vtt"
}
