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

/** A YouTube channel with live radio. [id]: what YouTube calls it, for asking in few bytes. [most]: how many of its streams a floor takes. */
internal data class RadioChannel(val category: String, val name: String, val handle: String, val id: String = "", val most: Int = 3)

/** Checked again on 4 December 2026: the ones off air then stay, as dark windows. */
internal val radioChannels = listOf(
    RadioChannel(LOFI, "Lofi Girl", "LofiGirl", "UCSJ4gkVC6NrvII8umztf0Ow"),
    RadioChannel(LOFI, "Chillhop Music", "ChillhopMusic", "UCOxqgCwgOqC2lMqC5PYz_Dg"),
    RadioChannel(LOFI, "College Music", "CollegeMusic", "UCWzZ5TIGoZ6o-KtbGCyhnhg"),
    RadioChannel(LOFI, "Chill with Taiki", "ChillwithTaiki", "UCKdURsjh1xT1vInYBy82n6g"),
    RadioChannel(LOFI, "The Jazz Hop Café", "jazzhopcafe", "UCi8wqezBudeAiTdKOX571ug"),
    RadioChannel(LOFI, "the bootleg boy", "thebootlegboy", "UC0fiLCwTmAukotCXYnqfj0A"),
    RadioChannel(JAZZ, "Cafe Music BGM", "CafeMusicBGMchannel", "UCJhjE7wbdYAae1G25m0tHAA"),
    RadioChannel(JAZZ, "BGM channel", "BGMchannel", "UCpxo5aIrgrKeV6KB8hMrRxA"),
    RadioChannel(JAZZ, "Relax Cafe Music", "RelaxCafeMusic", "UCaCE5pzy49M8nQ59plgmFOA"),
    RadioChannel(JAZZ, "Jazz and Blues Experience", "jazznbluesexperience", "UCLue5AhDOIpePYzlc3rOVVQ"),
    RadioChannel(JAZZ, "Coffee Jazz Melody", "CoffeeJazzMelodyOfficial", "UCKvKjZ3l9azWz4F49q2R3tQ"),
    RadioChannel(CLASSICAL, "Relaxing Piano", "RelaxingPiano-m6r", "UC1XBO4cetmBNb-IRRXPagRA"),
    RadioChannel(CLASSICAL, "Odd Eagle", "OddEagleProductions", "UCFd5q5UWWV0RpSpPkTFOtRg"),
    RadioChannel(CLASSICAL, "HALIDONMUSIC", "HALIDONMUSIC", "UCyOfqgtsQaM3S-VZnsYnHjQ"),
    RadioChannel(CLASSICAL, "Brilliant Classics", "BrilliantClassics", "UC9B6J4qn5M_TLMh7zX0ISBA"),
    RadioChannel(CLASSICAL, "Classical Tunes", "ClassicalTunes", "UCvQI6QKWZ0wQuRx3JcIWfmQ"),
    RadioChannel(SLEEP, "Yellow Brick Cinema", "YellowBrickCinema", "UCwobzUc3z-0PrFpoRxNszXQ"),
    RadioChannel(SLEEP, "Soothing Relaxation", "SoothingRelaxation", "UCjzHeG1KWoonmf9d5KBvSiw"),
    RadioChannel(SLEEP, "SleepTube", "SleepTube", "UCJkWqlhR1-tJpygPdylMl8A"),
    RadioChannel(SLEEP, "Calmed By Nature", "CalmedByNature", "UCJuMbdKSMThk2RpALASyXVQ"),
    RadioChannel(SLEEP, "Meditative Mind", "MeditativeMind", "UCM0YvsRfYfsniGAhjvYFOSA"),
    RadioChannel(NATURE, "Relaxing White Noise", "RelaxingWhiteNoise", "UCbunYN0o9Yaid7zHaor_UHA", 2),
    RadioChannel(NATURE, "Explore Live Nature Cams", "ExploreLiveNatureCams", "UC-2KSeUU5SMCX6XLRD-AEvw"),
    RadioChannel(NATURE, "EarthCam", "EarthCam", "UC6qrG3W8SMK0jior2olka3g"),
    RadioChannel(WORLD, "Café De Anatolia", "CafeDeAnatolia", "UC1Tr6S-XLBk1NzNX1jErWMg"),
    RadioChannel(WORLD, "Buddha’s Lounge", "BuddhasLounge", "UCWaZJ2Mu5zjfhZoEEMxs1MQ"),
    RadioChannel(INDIAN, "Akashvani", "akashvaniair", "UCdwm5QNss1TpY_whBkql0dw"),
    RadioChannel(INDIAN, "Star Music India", "starmusicoffl", "UCd460WUL4835Jd7OCEKfUcA"),
    RadioChannel(INDIAN, "Saregama Music", "SaregamaMusic", "UC_A7K2dXFsTMAciGmnNxy-Q"),
    RadioChannel(INDIAN, "T-Series", "tseries", "UCq-Fj5jknLsUf-MWSy4_brA"),
    RadioChannel(INDIAN, "Sony Music India", "SonyMusicIndia", "UC56gTxNs4f9xZ7Pa2i5xNzg"),
    RadioChannel(HOUSE, "The Good Life Radio", "TheGoodLifeRadio", "UChs0pSaEoNLV4mevBFGaoKA"),
    RadioChannel(HOUSE, "ChillYourMind", "ChillYourMind", "UCmDM6zuSTROOnZnjlt2RJGQ"),
    RadioChannel(HOUSE, "Chill Nation", "ChillNation", "UCM9KEEuzacwVlkt9JfJad7g"),
    RadioChannel(HOUSE, "Monstercat", "Monstercat", "UCJ6td3C9QlPO9O_J5dF4ZzA"),
    RadioChannel(HOUSE, "Spinnin’ Records", "SpinninRecords", "UCpDJl2EmP7Oh90Vylx0dZtA"),
    RadioChannel(HOUSE, "Armada Music TV", "armadamusictv", "UCGZXYc32ri4D0gSLPf2pZXQ"),
    RadioChannel(SYNTHWAVE, "Nightride FM", "NightrideFM", "UCJ80_CMnIOrKtMyFbIFIQ7A"),
    RadioChannel(SYNTHWAVE, "The Prime Thanatos", "ThePrimeThanatos", "UCmYTgpKxd-QOJCPDrmaXuqQ"),
    RadioChannel(SYNTHWAVE, "Synthwave Radio", "SynthwaveRadio", "UCgsHUEVNTGpMpvIv7ef0e1w"),
    RadioChannel(NEWS, "Al Jazeera English", "aljazeeraenglish", "UCNye-wNBqNL5ZzHSJj3l8Bg"),
    RadioChannel(NEWS, "Sky News", "SkyNews", "UCoMdktPbSTixAyNGwb-UYkQ"),
    RadioChannel(NEWS, "FRANCE 24 English", "France24_en", "UCQfwfsi5VrQ8yKZ-UWmAEFg"),
    RadioChannel(NEWS, "DW News", "DWNews", "UCknLrEdhRCp1aegoMqRaCZg"),
    RadioChannel(NEWS, "euronews", "euronews", "UCSrZ3UV4jOidv8ppoVuvW9Q"),
    RadioChannel(NEWS, "NDTV", "NDTV", "UCZFMm1mMw0F81Z37aaEzTUA", 2),
    RadioChannel(NEWS, "WION", "WION", "UC_gUM8rL-Lrg6O3adPW9K1g", 2),
)
