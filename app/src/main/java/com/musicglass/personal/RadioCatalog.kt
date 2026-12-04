package com.musicglass.personal

internal const val LOFI = "Lofi & chill"
internal const val JAZZ = "Jazz & café"
internal const val CLASSICAL = "Classical & piano"
internal const val SLEEP = "Ambient & sleep"
internal const val NATURE = "Nature & soundscapes"
internal const val WORLD = "World & lounge"
internal const val INDIAN = "Indian music"
internal const val HOUSE = "Electronic & house"
internal const val SYNTHWAVE = "Synthwave"
internal const val NEWS = "News & talk"
/** The floors from the top of the building down. */
internal val radioCategories = listOf(LOFI, JAZZ, CLASSICAL, SLEEP, NATURE, WORLD, INDIAN, HOUSE, SYNTHWAVE, NEWS)
/** On these floors every stream of the channel is of the floor's kind, whatever words its title has. */
internal val wholeChannels = setOf(NATURE, WORLD, INDIAN, NEWS)

/** A YouTube channel with live radio. [most]: how many of its streams a floor takes. */
internal data class RadioChannel(val category: String, val name: String, val handle: String, val most: Int = 3)

/** Checked again on 4 December 2026: the ones off air then stay, as dark windows. */
internal val radioChannels = listOf(
    RadioChannel(LOFI, "Lofi Girl", "LofiGirl"),
    RadioChannel(LOFI, "Chillhop Music", "ChillhopMusic"),
    RadioChannel(LOFI, "College Music", "CollegeMusic"),
    RadioChannel(LOFI, "Chill with Taiki", "ChillwithTaiki"),
    RadioChannel(LOFI, "The Jazz Hop Café", "jazzhopcafe"),
    RadioChannel(LOFI, "the bootleg boy", "thebootlegboy"),
    RadioChannel(JAZZ, "Cafe Music BGM", "CafeMusicBGMchannel"),
    RadioChannel(JAZZ, "BGM channel", "BGMchannel"),
    RadioChannel(JAZZ, "Relax Cafe Music", "RelaxCafeMusic"),
    RadioChannel(JAZZ, "Jazz and Blues Experience", "jazznbluesexperience"),
    RadioChannel(JAZZ, "Coffee Jazz Melody", "CoffeeJazzMelodyOfficial"),
    RadioChannel(CLASSICAL, "Relaxing Piano", "RelaxingPiano-m6r"),
    RadioChannel(CLASSICAL, "Odd Eagle", "OddEagleProductions"),
    RadioChannel(CLASSICAL, "HALIDONMUSIC", "HALIDONMUSIC"),
    RadioChannel(CLASSICAL, "Brilliant Classics", "BrilliantClassics"),
    RadioChannel(CLASSICAL, "Classical Tunes", "ClassicalTunes"),
    RadioChannel(SLEEP, "Yellow Brick Cinema", "YellowBrickCinema"),
    RadioChannel(SLEEP, "Soothing Relaxation", "SoothingRelaxation"),
    RadioChannel(SLEEP, "SleepTube", "SleepTube"),
    RadioChannel(SLEEP, "Calmed By Nature", "CalmedByNature"),
    RadioChannel(SLEEP, "Meditative Mind", "MeditativeMind"),
    RadioChannel(NATURE, "Relaxing White Noise", "RelaxingWhiteNoise", 2),
    RadioChannel(NATURE, "Explore Live Nature Cams", "ExploreLiveNatureCams"),
    RadioChannel(NATURE, "EarthCam", "EarthCam"),
    RadioChannel(WORLD, "Café De Anatolia", "CafeDeAnatolia"),
    RadioChannel(WORLD, "Buddha’s Lounge", "BuddhasLounge"),
    RadioChannel(INDIAN, "Akashvani", "akashvaniair"),
    RadioChannel(INDIAN, "Star Music India", "starmusicoffl"),
    RadioChannel(INDIAN, "Saregama Music", "SaregamaMusic"),
    RadioChannel(INDIAN, "T-Series", "tseries"),
    RadioChannel(INDIAN, "Sony Music India", "SonyMusicIndia"),
    RadioChannel(HOUSE, "The Good Life Radio", "TheGoodLifeRadio"),
    RadioChannel(HOUSE, "ChillYourMind", "ChillYourMind"),
    RadioChannel(HOUSE, "Chill Nation", "ChillNation"),
    RadioChannel(HOUSE, "Monstercat", "Monstercat"),
    RadioChannel(HOUSE, "Spinnin’ Records", "SpinninRecords"),
    RadioChannel(HOUSE, "Armada Music TV", "armadamusictv"),
    RadioChannel(SYNTHWAVE, "Nightride FM", "NightrideFM"),
    RadioChannel(SYNTHWAVE, "The Prime Thanatos", "ThePrimeThanatos"),
    RadioChannel(SYNTHWAVE, "Synthwave Radio", "SynthwaveRadio"),
    RadioChannel(NEWS, "Al Jazeera English", "aljazeeraenglish"),
    RadioChannel(NEWS, "Sky News", "SkyNews"),
    RadioChannel(NEWS, "FRANCE 24 English", "France24_en"),
    RadioChannel(NEWS, "DW News", "DWNews"),
    RadioChannel(NEWS, "euronews", "euronews"),
    RadioChannel(NEWS, "NDTV", "NDTV", 2),
    RadioChannel(NEWS, "WION", "WION", 2),
)
