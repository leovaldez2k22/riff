package com.musicglass.desktop

import com.metrolist.innertubex.extraction.PlayerConfig
import com.metrolist.innertubex.extraction.YtConfigParser

/**
 * Ported from Android `PlainPlayers` (`ae64d0ef`). YouTube hands out each version of its player in two builds, at
 * random: player_ias and player_ias_tcl (seen on 5 December 2026, half and half). The library cannot read the
 * challenges of the second, so a station was "not reached" on every other start and a song's lookup had to go on to
 * another client. Every config therefore names the first, with its timestamp: the second's is the same number with
 * three digits behind it, and YouTube signs for the timestamp it is asked with.
 */
internal class PlainPlayers(private val source: YtConfigParser) : YtConfigParser {
    override suspend fun fetchConfig(videoId: String, useLoginCookies: Boolean) = plainPlayer(source.fetchConfig(videoId, useLoginCookies))
    override suspend fun fetchEmbeddedConfig(videoId: String, useLoginCookies: Boolean) = plainPlayer(source.fetchEmbeddedConfig(videoId, useLoginCookies))
}
internal fun plainPlayer(config: PlayerConfig): PlayerConfig = if (SECOND !in config.playerUrl) config else
    config.copy(playerUrl = config.playerUrl.replace(SECOND, ".vflset/"), signatureTimestamp = config.signatureTimestamp?.let { if (it >= 1_000_000) it / 1_000 else it })
private const val SECOND = "_tcl.vflset/"
