package com.musicglass.desktop
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Fresh isolated provider verification, matching Android account_menu; no shared anonymous/account client. */
internal class DesktopMusicSessionProbe(private val engineFactory:()->io.ktor.client.engine.HttpClientEngine={CIO.create{}}):MusicSessionProbe {
    override suspend fun verify(session: MusicSession): MusicProbeResult = verify(session) {}

    override suspend fun verify(session: MusicSession, rotated: (MusicCookieRotation) -> Unit): MusicProbeResult = withContext(Dispatchers.IO) {
        val engine=engineFactory();val client=HttpClient(engine){followRedirects=false;install(musicCookieRotationPlugin(session, rotated));install(ContentNegotiation){json(Json{ignoreUnknownKeys=true;encodeDefaults=true})};install(HttpTimeout){requestTimeoutMillis=20000;connectTimeoutMillis=10000;socketTimeoutMillis=20000}}
        val tube=InnerTube(client)
        try{withTimeout(25000){
            tube.replaceSession(session.cookie,session.visitor,session.syncId,session.accountIndex,true)
            val response=tube.accountMenu(YouTubeClient.WEB_REMIX)
            val bytes=response.bodyAsChannel().toInputStream().use{it.readNBytes(1000001)}
            if(bytes.size>1000000)return@withTimeout MusicProbeResult.Unverified
            val text=bytes.toString(Charsets.UTF_8);val body=runCatching{Json.parseToJsonElement(text) as? JsonObject}.getOrNull()
            val error=(body?.get("error") as? JsonObject)?.get("status")?.jsonPrimitive?.contentOrNull
            when {
                response.status.value==401||error=="UNAUTHENTICATED"->MusicProbeResult.Refused
                response.status.value in 200..299&&text.contains("activeAccountHeaderRenderer")->MusicProbeResult.Accepted(body?.let(::parseAccountProfile)?:AccountProfile("YouTube Music account"))
                else->MusicProbeResult.Unverified
            }
        }}catch(_:TimeoutCancellationException){MusicProbeResult.Unverified}catch(c:CancellationException){throw c}catch(e:Exception){if(musicAuthenticationRefusal(e))MusicProbeResult.Refused else MusicProbeResult.Unverified}finally{tube.close();client.close();engine.close()}
    }
}
