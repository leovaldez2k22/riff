package com.musicglass.personal

import androidx.compose.ui.graphics.vector.ImageVector

/** Where the sound plays. A laptop, a TV and casting are outputs too, so every one has its own icon (item 15). */
internal enum class OutputKind(private val labelRes: Int) {
    Phone(R.string.phone_speaker), WirelessEarphones(R.string.earphones), WiredEarphones(R.string.wired_earphones), Headphones(R.string.headphones),
    Speaker(R.string.external_speaker), Laptop(R.string.laptop), Tv(R.string.tv), Cast(R.string.external_speaker);

    val label: String get() = string(labelRes)
    val icon: ImageVector get() = when (this) {
        Phone -> PlayerIcons.Phone
        WirelessEarphones -> PlayerIcons.WirelessEarphones
        WiredEarphones -> PlayerIcons.WiredEarphones
        Headphones -> PlayerIcons.Headphones
        Speaker -> PlayerIcons.Speaker
        Laptop -> PlayerIcons.Laptop
        Tv -> PlayerIcons.Tv
        Cast -> PlayerIcons.Cast
    }
}

private val speakerNames = listOf("speaker", "soundbar", "homepod", "echo", "nest audio", "flip ", "charge ", "boombox", "soundlink")
private val tvNames = listOf("bravia", "chromecast", "smart tv", "android tv", "google tv", "fire tv", "apple tv")
private val laptopNames = listOf("laptop", "macbook", "notebook", "thinkpad")
private val earphoneNames = listOf("airpods", "earbud", "earphone", "buds", "in-ear", "in ear", "wf-", "freebuds", "nothing ear")

/** A clear name wins, since Bluetooth calls most things a headset; the kind of connection decides the rest. The numbers are AudioDeviceInfo's. */
internal fun outputKind(type: Int, name: String): OutputKind {
    val n = name.lowercase(java.util.Locale.ROOT)
    fun named(names: List<String>) = names.any(n::contains)
    return when {
        type in setOf(1, 2) -> OutputKind.Phone
        type in setOf(24, 27) || named(speakerNames) -> OutputKind.Speaker
        // AirPods Max go over the ear.
        "airpods max" in n -> OutputKind.Headphones
        // An earbud's name on a cable is still an earphone on a cable.
        named(earphoneNames) -> if (type in setOf(3, 4, 11, 22)) OutputKind.WiredEarphones else OutputKind.WirelessEarphones
        named(tvNames) || n.endsWith(" tv") || type in setOf(9, 10, 29) -> OutputKind.Tv
        named(laptopNames) -> OutputKind.Laptop
        "headphone" in n -> OutputKind.Headphones
        type == 3 -> OutputKind.WiredEarphones
        type in setOf(4, 8, 22, 26, 23) -> OutputKind.Headphones
        else -> OutputKind.Speaker
    }
}
