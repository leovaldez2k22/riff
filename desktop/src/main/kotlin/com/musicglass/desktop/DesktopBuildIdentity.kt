package com.musicglass.desktop

import java.io.InputStream

/** Generated from the same Gradle value as nativeDistributions.packageVersion. No Android version fallback. */
internal object DesktopBuildIdentity {
    const val displayName = "Riff"
    const val platformName = "Windows 10 (22H2) or 11, x64"
    fun version(): UpdateVersion? = try {
        javaClass.getResourceAsStream("/META-INF/riff-desktop.properties")?.use { read(it) }
    } catch (_: java.io.IOException) { null }
      catch (_: SecurityException) { null }
    fun lastFmConfiguration():LastFmConfiguration=runCatching {
        javaClass.getResourceAsStream("/META-INF/riff-lastfm.properties")?.use {input->
            val bytes=input.readNBytes(16385);require(bytes.size<=16384)
            val props=java.util.Properties().apply{load(bytes.inputStream())}
            fun decode(k:String)=java.util.Base64.getDecoder().decode(props.getProperty(k,"")).toString(Charsets.UTF_8).also{require(it.length<=4096)}
            LastFmConfiguration(decode("key64"),decode("secret64"))
        }?:LastFmConfiguration()
    }.getOrElse{LastFmConfiguration()}
    internal fun read(input: InputStream): UpdateVersion? {
        val bytes=input.readNBytes(65)
        if(bytes.size > 64 || bytes.any { it.toInt() !in 10..126 }) return null
        val text=bytes.toString(Charsets.US_ASCII)
        if(!text.startsWith("version=") || !text.endsWith('\n')) return null
        val version=UpdateVersion.parse(text.removePrefix("version=").removeSuffix("\n")) ?: return null
        return version.takeIf { text == "version=$it\n" }
    }
}