// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.demand

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tiviate.data.LibraryRepository
import app.tiviate.data.db.*
import app.tiviate.data.sync.*
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Test
import org.junit.runner.RunWith

/** No external requests, saved accounts or persistent database. */
@RunWith(AndroidJUnit4::class)
class SourceRoutingTest {
    @Test
    fun mixedPlaylist() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(context,TiviateDatabase::class.java).build()
        try {
            val http=HttpClients.create()
            val repo=LibraryRepository(db,http)
            val id=db.playlists().insert(PlaylistEntity(name="Mixed",type=PlaylistType.M3U_FILE,url="local"))
            val p=db.playlists().get(id)!!
            var input="""#EXTM3U
#EXTINF:-1 group-title="Movies" tvg-id="film.tv",24h Movies
https://example.org/live/3.ts
#EXTINF:-1 group-title="Films",Film Night
https://example.org/movie/f.mp4
#EXTINF:-1 group-title="Drama",North S02E04 Second
https://example.org/series/b.mkv
#EXTINF:-1 group-title="Drama",North S01E12 First
https://example.org/series/a.mkv
"""
            val sync=PlaylistSyncer(db,http,{input.byteInputStream()})
            repeat(2) {
                check(sync.sync(id).channels == 1)
                LibrarySyncer(db,http).sync(id)
                check(db.channels().allInPlaylist(id).single().name=="24h Movies")
                check(repo.shownCount(id).first()==2)
                val movie=db.vod().moviesIn(id,"Films",10).first().single()
                check(repo.moviePlay(p,movie,0).url.endsWith("/f.mp4"))
                val show=db.vod().seriesIn(id,"Drama",10).first().single()
                check(show.name=="North")
                val episodes=repo.seriesInfo(p,show.seriesId).episodes
                check(episodes.map { it.season to it.episode }==listOf(1 to 12,2 to 4))
                val first=repo.episodePlay(p,show.seriesId,show.name,episodes.first(),null,0)
                check(first.url.endsWith("/a.mkv") && repo.nextEpisode(first)?.url?.endsWith("/b.mkv")==true)
            }
            input="#EXTM3U\n"
            check(runCatching{sync.sync(id)}.isFailure)
            check(repo.shownCount(id).first()==2)
            input="#EXTM3U\n#EXTINF:-1,Live only\nhttps://example.org/live/1.ts\n"
            check(sync.sync(id).channels==1 && repo.shownCount(id).first()==0)
        } finally { db.close() }
    }

    @Test
    fun directFallbackAndProxyOnly() {
        val parent = HttpClients.create()
        val hits=AtomicInteger()
        val via=AtomicInteger()
        fun serve(s:ServerSocket,proxy:Boolean){
            thread(isDaemon=true) { runCatching {
                while(!s.isClosed) s.accept().use { peer ->
                    peer.soTimeout=5000
                    val input=peer.getInputStream().bufferedReader()
                    val path=input.readLine() ?: return@use
                    while(!input.readLine().isNullOrEmpty()){}
                    val response=when {
                        proxy -> { via.incrementAndGet(); "200 OK" }
                        else -> {hits.incrementAndGet(); when {
                            "/down" in path->"503 Unavailable"
                            "/denied" in path->"403 Denied"
                            else->"200 OK"
                        }}
                    }
                    peer.getOutputStream().write("HTTP/1.1 $response\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }}
        }
        val loopback=InetAddress.getByName("127.0.0.1")
        ServerSocket(0,10,loopback).use { origin -> ServerSocket(0,10,loopback).use { proxy ->
            serve(origin, false)
            serve(proxy, true)
            val port=proxy.localPort
            val settings=ProxySettings(RouteMode.AUTO,"127.0.0.1:$port")
            fun get(mode:RouteMode,path:String,originPort:Int=origin.localPort):Int {
                val req=Request.Builder().url("http://127.0.0.1:$originPort/$path").build()
                return settings.copy(mode=mode).client(parent).newCall(req).execute().use { it.code }
            }
            check(get(RouteMode.DIRECT,"ok")==200 && hits.get()==1 && via.get()==0)
            check(get(RouteMode.AUTO,"ok")==200 && hits.get()==2 && via.get()==0)
            check(get(RouteMode.AUTO,"down")==200 && hits.get()==3 && via.get()==1)
            check(get(RouteMode.AUTO,"denied")==403 && hits.get()==4 && via.get()==1)
            check(get(RouteMode.MANUAL,"ok")==200 && hits.get()==4 && via.get()==2)
            check(get(RouteMode.AUTO,"ok",ServerSocket(0,1,loopback).use{it.localPort})==200 && via.get()==3)
            proxy.close()
            check(runCatching { get(RouteMode.MANUAL, "ok") }.isFailure && hits.get() == 4)
        }}
    }
}
