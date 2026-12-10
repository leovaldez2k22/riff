package com.musicglass.desktop

import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.*
import java.time.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal data class MoodPhoto(val mood:String,val id:String,val day:String,val file:File,val author:String,val license:String,val page:String,val licenseUrl:String)

/** Owner-approved public daily lookup; no account or library fields, bounded files, last success retained. */
internal class DailyMoodPhotos(private val directory:File,private val today:()->String={photoDay()},private val nowMillis:()->Long=System::currentTimeMillis,private val fetch:((URI,Boolean)->ByteArray)?=null,private val beforeMetadataCommit:()->Unit={}) {
    private val gate=Mutex()
    private val attempted=mutableMapOf<String,Long>()
    // Owner, 10 December 2026 (start-up lag): built by the first fetch, not while Home is first composed (TLS set-up took ~1 s on the UI thread).
    private val http by lazy{HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).followRedirects(HttpClient.Redirect.NEVER).build()}
    private fun key(mood:String)=com.musicglass.data.SqliteLibraryRepository.digest(mood)
    private fun allowedImage(uri:URI)=uri.scheme=="https"&&uri.userInfo==null&&(uri.port==-1||uri.port==443)&&
        (uri.host.orEmpty().endsWith(".staticflickr.com")||uri.host in setOf("upload.wikimedia.org","thumb.wikimedia.org","images.unsplash.com"))
    private fun get(uri:URI,image:Boolean=false):ByteArray {
        require(if(image)allowedImage(uri)else uri.scheme=="https"&&uri.host in setOf("api.openverse.org","commons.wikimedia.org"))
        fetch?.let{return it(uri,image).also{bytes->require(bytes.size<=2_000_000)}}
        val request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(25)).header("User-Agent","Riff/${checkNotNull(DesktopBuildIdentity.version())} (Desktop; daily licensed mood photographs)").GET().build()
        val response=http.send(request,HttpResponse.BodyHandlers.ofInputStream())
        return response.body().use {input->
            check(response.statusCode()==200){"Photo service HTTP ${response.statusCode()}"}
            require(response.headers().firstValueAsLong("Content-Length").orElse(0)<=2_000_000)
            val bytes=input.readNBytes(2_000_001);require(bytes.size<=2_000_000);bytes
        }
    }
    private fun read(mood:String):MoodPhoto?=runCatching {
        val meta=File(directory,key(mood)+".json");if(!meta.isFile||meta.length()>16384)return@runCatching null
        val o=Json.parseToJsonElement(meta.readText(Charsets.UTF_8)).jsonObject
        fun text(k:String)=o[k]?.textOrNull.orEmpty()
        val name=text("file");require(name.matches(Regex("[a-f0-9]{64}\\.jpg")))
        val file=File(directory,name);if(!file.isFile)return@runCatching null
        MoodPhoto(mood,text("id"),text("day"),file,text("author"),text("license"),text("page"),text("licenseUrl"))
    }.getOrNull()
    suspend fun obtain(mood:String):MoodPhoto?=withContext(Dispatchers.IO){gate.withLock {
        require(mood.isNotBlank()&&mood.length<=200)
        check(directory.mkdirs()||directory.isDirectory)
        val old=read(mood);val day=today();val now=nowMillis()
        if(old?.day==day)return@withLock old
        if(attempted[mood]?.let{now-it<3_600_000}==true)return@withLock old
        attempted.entries.removeIf{now-it.value>=3_600_000}
        attempted[mood]=now
        var pendingFile:File?=null
        try {
            val q=URLEncoder.encode(moodPhotoQuery(mood),Charsets.UTF_8)
            val open=URI("https://api.openverse.org/v1/images/?q=$q&license=cc0,pdm,by,by-sa&extension=jpg&category=photograph&aspect_ratio=wide&page_size=20")
            val first=runCatching{parseOpenversePhotos(Json.parseToJsonElement(get(open).toString(Charsets.UTF_8)).jsonObject)}.getOrDefault(emptyList())
            val candidates=if(first.isNotEmpty())first else {
                val query=URLEncoder.encode(moodPhotoQuery(mood)+" filetype:bitmap -drawing -illustration -painting -logo -map -diagram",Charsets.UTF_8)
                val uri=URI("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrsearch=$query&gsrnamespace=6&gsrlimit=12&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata&iiurlwidth=1280")
                parseCommonsMoodPhotos(Json.parseToJsonElement(get(uri).toString(Charsets.UTF_8)).jsonObject)
            }
            val byId=candidates.associateBy{it.id}
            for(id in photoChoiceOrder(byId.keys.toList(),old?.id,mood,day).take(6)) {
                currentCoroutineContext().ensureActive()
                val candidate=byId.getValue(id)
                val bytes=runCatching{get(URI(candidate.url),true)}.getOrNull()?:continue
                var imageBytes=bytes
                val valid=ImageIO.createImageInputStream(bytes.inputStream()).use {stream->
                    val readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())false else {
                        val reader=readers.next()
                        try {reader.input=stream;val w=reader.getWidth(0);val h=reader.getHeight(0)
                            if(w<600||h<400||w.toLong()*h>16_000_000||reader.formatName.lowercase() !in setOf("jpg","jpeg"))false
                            else {
                                if(maxOf(w,h)>1280) {
                                    val options=reader.defaultReadParam;val sample=maxOf(1,maxOf(w,h)/1280);options.setSourceSubsampling(sample,sample,0,0)
                                    val original=reader.read(0,options);val scale=1280.0/maxOf(original.width,original.height)
                                    val resized=java.awt.image.BufferedImage((original.width*scale).toInt().coerceAtLeast(1),(original.height*scale).toInt().coerceAtLeast(1),java.awt.image.BufferedImage.TYPE_INT_RGB)
                                    val graphics=resized.createGraphics();try{graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);graphics.drawImage(original,0,0,resized.width,resized.height,null)}finally{graphics.dispose()}
                                    val output=java.io.ByteArrayOutputStream();check(ImageIO.write(resized,"jpg",output));imageBytes=output.toByteArray()
                                }
                                imageBytes.size<=2_000_000
                            }
                        }
                        finally{reader.dispose()}
                    }
                }
                if(!valid)continue
                val name=key(mood+":"+id+":"+day)+".jpg";val file=File(directory,name);val temp=File.createTempFile("photo-",".partial",directory)
                try{temp.writeBytes(imageBytes);Files.move(temp.toPath(),file.toPath(),REPLACE_EXISTING,ATOMIC_MOVE)}finally{temp.delete()}
                pendingFile=file
                fun clean(value:String)=value.replace(Regex("<[^>]+>"),"").replace("&amp;","&").take(1000)
                val photo=MoodPhoto(mood,id,day,file,clean(candidate.author),candidate.license.take(200),candidate.page.take(4096),candidate.licenseUrl.take(4096))
                val json=buildJsonObject{put("file",name);put("id",id);put("day",day);put("author",photo.author);put("license",photo.license);put("page",photo.page);put("licenseUrl",photo.licenseUrl)}
                val meta=File(directory,key(mood)+".json");val mt=File.createTempFile("photo-meta-",".partial",directory)
                try{mt.writeText(json.toString(),Charsets.UTF_8);beforeMetadataCommit();Files.move(mt.toPath(),meta.toPath(),REPLACE_EXISTING,ATOMIC_MOVE)}finally{mt.delete()}
                pendingFile=null
                if(old?.file!=null&&old.file!=file)old.file.delete()
                directory.listFiles{f->f.extension=="json"}.orEmpty().sortedByDescending{it.lastModified()}.drop(64).forEach{f->
                    runCatching{Json.parseToJsonElement(f.readText(Charsets.UTF_8)).jsonObject["file"]?.textOrNull}.getOrNull()?.takeIf{it.matches(Regex("[a-f0-9]{64}\\.jpg"))}?.let{File(directory,it).delete()};f.delete()
                }
                return@withLock photo
            }
        }catch(cancel:CancellationException){pendingFile?.takeIf{it!=old?.file}?.delete();throw cancel}catch(_:Exception){pendingFile?.takeIf{it!=old?.file}?.delete();return@withLock old}
        old
    }}
}

internal fun parseCommonsMoodPhotos(root:JsonObject):List<PhotoCandidate> {
    val pages=(root["query"] as? JsonObject)?.get("pages") as? JsonObject?:return emptyList()
    return pages.values.mapNotNull {value->
        val page=value as? JsonObject?:return@mapNotNull null
        val info=(page["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject?:return@mapNotNull null
        fun text(k:String)=info[k]?.textOrNull.orEmpty()
        fun metadata(k:String)=((info["extmetadata"] as? JsonObject)?.get(k) as? JsonObject)?.get("value")?.textOrNull.orEmpty()
        val title=page["title"]?.textOrNull.orEmpty()+metadata("ImageDescription");val license=metadata("LicenseShortName")
        val width=text("width").toIntOrNull()?:0;val height=text("height").toIntOrNull()?:1
        val url=text("thumburl");val host=runCatching{URI(url).host}.getOrNull()
        if(text("mime")!="image/jpeg"||width<1000||height<600||width.toFloat()/height !in .9f..2.6f||host !in setOf("upload.wikimedia.org","thumb.wikimedia.org")||
            Regex("drawing|illustration|painting|diagram|map of|logo|AI.generated",RegexOption.IGNORE_CASE).containsMatchIn(title)||
            !Regex("^(CC BY(?:-SA)?(?: [0-9.]+)?(?: [a-z]{2})?|CC0|Public domain)$",RegexOption.IGNORE_CASE).matches(license))return@mapNotNull null
        PhotoCandidate("wc-"+page["pageid"]?.textOrNull,url,metadata("Artist"),license,text("descriptionurl"),metadata("LicenseUrl"))
    }
}
