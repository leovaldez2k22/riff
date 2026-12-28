package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable

/** What Watch shows in its lists. Texts such as views and age are YouTube's own, already in the reader's language. */
internal sealed interface WatchItem {
    /** Unique among everything a list can hold. */
    val key: String
}

@Immutable
internal data class WatchVideo(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelId: String? = null,
    val avatar: String? = null,
    val views: String = "",
    val age: String = "",
    /** 0 where YouTube shows no length: live, upcoming or unknown. */
    val seconds: Int = 0,
    val live: Boolean = false,
    val upcoming: Boolean = false,
    /** How much of it the account has watched, 0 to 100. */
    val watched: Int = 0,
    /** Only for members of its channel. */
    val members: Boolean = false,
    /** "4K", "CC" and the like. */
    val marks: List<String> = emptyList(),
    /** Tells YouTube that it is not wanted; only on the lists of someone signed in. */
    val refuse: String? = null,
    /** The same for "Don't recommend channel". */
    val refuseMaker: String? = null,
    /** A Short that YouTube lists among ordinary videos. */
    val short: Boolean = false,
    /** When an upcoming one begins, in milliseconds since 1970; 0 when YouTube does not say. [premiere]: a finished video that is shown to all at once then. */
    val startsAt: Long = 0L,
    val premiere: Boolean = false,
    /** YouTube knows its channel to be who it says it is. */
    val verified: Boolean = false,
    /** The ids of everyone who made it, when several channels did; [channelId] is the first of them. */
    val makers: List<String> = emptyList(),
    /** The part of it that fits what was searched for. */
    val moment: WatchMoment? = null,
    /** YouTube's own reminder for one that has not begun; only for someone signed in. */
    val reminder: YouTubeReminder? = null,
    /** The beginning of its description, where a page shows it large. */
    val about: String = "",
    /** Who put it in a list that several people fill, in YouTube's words. */
    val addedBy: String = "",
) : WatchItem {
    override val key get() = "v:$id"
    val picture get() = watchPicture(id)
}

/** A place in a video that YouTube found for a search; [label] is what YouTube calls it, "Matching chapter". */
@Immutable
internal data class WatchMoment(val title: String, val startSeconds: Int, val picture: String? = null, val label: String = "")

@Immutable
internal data class WatchShort(val id: String, val title: String, val views: String = "", val channelId: String? = null) : WatchItem {
    override val key get() = "s:$id"
    val picture get() = "https://i.ytimg.com/vi/$id/oar2.jpg"
}

@Immutable
internal data class WatchChannel(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val handle: String = "",
    val subscribers: String = "",
    /** Null when YouTube did not say, as for someone signed out. */
    val subscribed: Boolean? = null,
    val about: String = "",
    /** "1.8K videos", as YouTube writes it. */
    val videos: String = "",
    /** YouTube knows it to be who it says it is. */
    val verified: Boolean = false,
    /** It is live now; [liveVideo] is what its face leads to then, where YouTube names it. */
    val live: Boolean = false,
    val liveVideo: String? = null,
    /** What YouTube's own bell for it is set to, and the ways to set it; only for someone signed in who follows it. */
    val bell: YouTubeBell? = null,
) : WatchItem {
    override val key get() = "c:$id"
}

/** What a channel tells of itself besides its description; [links] are a name and an address. */
@Immutable
internal data class WatchAbout(val text: String, val facts: List<String>, val links: List<Pair<String, String>>, /** The way to report the channel. */ val report: ReportAsk? = null)

/** Something a channel wrote to its followers, with what it hung on it. */
@Immutable
internal data class WatchPost(
    val id: String,
    val author: String,
    val authorId: String?,
    val avatar: String?,
    val text: String,
    val age: String = "",
    val likes: String = "",
    val pictures: List<String> = emptyList(),
    /** A video or a playlist it speaks of. */
    val shows: WatchItem? = null,
    /** The answers of a poll. */
    val answers: List<String> = emptyList(),
    val votes: String = "",
    val links: List<WatchTextLink> = emptyList(),
    /** "1K" comments, and what opens them. */
    val talk: String = "", val talkToken: String? = null,
    /** The same poll, or a quiz, with all that is needed to vote in it. */
    val poll: WatchPoll? = null,
    /** Somebody else's post that this one passes on. What is liked and said there belongs to that one. */
    val shared: WatchPost? = null,
    /** Whether the account likes it, and what YouTube wants back for a like and for taking it away; only who is signed in is given them. */
    val liked: Boolean = false, val likeAction: String? = null, val unlikeAction: String? = null,
) : WatchItem {
    override val key get() = "o:$id"
}

/** What a choice got: [part] of the votes, 0 to 1, and how YouTube writes that, "45%". */
@Immutable
internal data class WatchShare(val part: Float, val words: String)

/** One answer of a poll. YouTube sends what it got twice, with the account's own vote on it and without, so that a vote shows at once. */
@Immutable
internal data class WatchChoice(
    val text: String,
    val picture: String? = null,
    val chosen: Boolean = false,
    /** What YouTube wants back to vote for it, and to take that back. Null signed out. */
    val vote: String? = null,
    val unvote: String? = null,
    val with: WatchShare? = null,
    val without: WatchShare? = null,
    /** In a quiz: whether it is the right one, and why. */
    val right: Boolean? = null,
    val why: String = "",
)

@Immutable
internal data class WatchPoll(val choices: List<WatchChoice>, /** "80K votes", as YouTube writes it. */ val total: String = "", val quiz: Boolean = false, /** The shares may be shown before a vote: YouTube sent them as they are. */ val told: Boolean = false) {
    val chosen: Int get() = choices.indexOfFirst { it.chosen }
    val voted: Boolean get() = chosen >= 0
    /** What the choice [at] got, once it may be known. */
    fun share(at: Int): WatchShare? = if (!voted && !told) null else choices.getOrNull(at)?.let { if (it.chosen) it.with ?: it.without else it.without ?: it.with }
    /** The same poll with the account's vote on [at], or on none. */
    fun chose(at: Int): WatchPoll = copy(choices = choices.mapIndexed { i, one -> one.copy(chosen = i == at) })
}

@Immutable
internal data class WatchPlaylist(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelId: String? = null,
    /** "13 videos", as YouTube writes it. */
    val count: String = "",
    val picture: String? = null,
    /** The colour of the card that looks out behind its picture. */
    val stack: Int? = null,
    /** Of a mix the video it begins with, as its own card names it ([MixStart.saved]). */
    val start: String = "",
) : WatchItem {
    override val key get() = "p:$id"
    /** YouTube's endless mixes, which belong to nobody. */
    val mix get() = id.startsWith("RD")
    val route get() = WatchRoute.Playlist(id, title, start)
}

/** A run of items; [title] is empty for the main list. [large]: what a channel puts on top of its Home, which stands there as big cards. */
@Immutable
internal data class WatchShelf(val title: String, val items: List<WatchItem>, val large: Boolean = false, /** A row of its own between the videos of a page; null for the main list. */ val section: ShelfKind? = null)
internal enum class ShelfKind { News, Other }

/** One of the topic buttons over a feed. */
@Immutable
internal data class WatchTopic(val title: String, val token: String?, val selected: Boolean = false)

@Immutable
internal data class WatchPage(
    val shelves: List<WatchShelf> = emptyList(),
    /** Asks for more of the main list; null at its end. */
    val next: String? = null,
    val topics: List<WatchTopic> = emptyList(),
    /** What a playlist calls itself. */
    val name: String = "",
    val head: WatchListHead? = null,
    /** Whose a playlist is and how it can be sorted; null for any other page. */
    val own: ListFacts? = null,
    /** What YouTube proposes for a playlist, which has no place in it, and what asks for (more of) it. */
    val proposed: List<WatchVideo> = emptyList(), val proposedOn: String? = null,
) {
    // Asked for many times while a page is drawn and scrolled, so each page puts them together once.
    val items: List<WatchItem> by lazy(LazyThreadSafetyMode.PUBLICATION) { shelves.flatMap { it.items } }
    val videos: List<WatchVideo> by lazy(LazyThreadSafetyMode.PUBLICATION) { items.filterIsInstance<WatchVideo>() }
}

@Immutable
internal data class WatchListHead(val by: String, val channelId: String?, val facts: List<String>, val about: String,
    /** The faces beside the name, and everyone who fills the list where several do. */
    val faces: List<String> = emptyList(), val people: List<WatchChannel> = emptyList(),
    /** Whether the account keeps this list of somebody else's; null where YouTube does not say. */
    val kept: Boolean? = null)

@Immutable
internal data class WatchTab(val title: String, val params: String?, val selected: Boolean)

@Immutable
internal data class WatchChannelPage(val channel: WatchChannel, val banner: String?, val tabs: List<WatchTab>, val page: WatchPage, /** Asks for what the channel tells of itself. */ val more: String? = null,
    /** It offers a membership, or has a shop; [products] are what the shop shows, where that was asked for. */
    val joins: JoinAsk? = null, val shop: Boolean = false, val products: List<WatchProduct> = emptyList())

@Immutable
internal data class WatchChapter(val title: String, val startSeconds: Int, val picture: String? = null)

/** The page under a playing video. */
@Immutable
internal data class WatchDetails(
    val video: WatchVideo,
    val channel: WatchChannel?,
    val likes: String = "",
    val date: String = "",
    val description: String = "",
    val chapters: List<WatchChapter> = emptyList(),
    /** Opens the comments; null when they are turned off. */
    val comments: String? = null,
    /** Opens the live chat; null when there is none. */
    val chat: String? = null,
    val related: WatchPage = WatchPage(),
    /** Where the links in the description go. */
    val links: List<WatchTextLink> = emptyList(),
    /** What the account thought of it. */
    val rating: Rating = Rating.None,
    /** How many comments there are, "9.8K"; empty when YouTube does not say. */
    val talk: String = "",
    /** Everyone who made it, when several channels did. */
    val makers: List<WatchChannel> = emptyList(),
    /** Where viewers look most, bucket after bucket; empty when YouTube does not say. */
    val heat: List<WatchHeat> = emptyList(),
    /** The orders they can stand in, which YouTube names here for a video and with the comments themselves for others. */
    val talkOrders: List<WatchTopic> = emptyList(),
    /** What YouTube's own machine says it is about; empty when it wrote nothing. */
    val summary: String = "",
    /** "2.7K hype points"; empty when nobody hyped it or YouTube does not say. */
    val hype: String = "",
    /** Who or what is spoken of in it, or the music in it, each under YouTube's own heading. */
    val named: List<WatchNamed> = emptyList(),
    /** What YouTube wants known about it: who pays for the channel, or that it was made by a machine. */
    val notes: List<WatchNote> = emptyList(),
    /** What the panel about its hype is asked with. */
    val hypeParams: String? = null,
    /** The way to give it points, where the video's own answer brings one. */
    val hypeGive: HypeCommand? = null,
    /** The animation its like button has instead of the usual one, a ball for a game or a clapperboard for a film. */
    val cheer: String? = null,
    /** Opens the chat of a stream that is over, to be read beside it. */
    val replay: String? = null,
    /** The same video as one to be reminded of, while it has not begun. */
    val waits: WatchVideo? = null,
    /** The way to report it, where the page brings one. */
    val report: ReportAsk? = null,
    /** Its channel offers a membership; it takes a Super Thanks; and what is for sale in it. */
    val joins: JoinAsk? = null,
    val thanks: Boolean = false,
    val products: List<WatchProduct> = emptyList(),
    /** Concerts of whoever plays in it. */
    val tickets: WatchTickets? = null,
    /** What stands under its text, and help for people in need. */
    val under: WatchUnderText = WatchUnderText(),
)
@Immutable internal data class WatchNamed(val title: String, val all: List<WatchNamedOne>)
@Immutable internal data class WatchNamedOne(val name: String, val about: String, val picture: String?)
@Immutable internal data class WatchNote(val title: String, val text: String, val url: String?)

@Immutable
internal data class WatchHeat(val startMs: Long, val endMs: Long, val part: Float)
/** The next moment after [atMs] that viewers look at most, or null: far enough ahead to be worth a jump, and clearly above what lies before it. */
internal fun List<WatchHeat>.ahead(atMs: Long): Long? = filterIndexed { i, one -> one.startMs > atMs + AHEAD_LEAST_MS && one.part >= AHEAD_PART && one.part >= (getOrNull(i - 1)?.part ?: 0f) && one.part >= (getOrNull(i + 1)?.part ?: 0f) }.firstOrNull()?.startMs
private const val AHEAD_LEAST_MS = 20_000L; private const val AHEAD_PART = .45f

@Immutable
internal data class WatchComment(
    val id: String,
    val author: String,
    val authorId: String?,
    val avatar: String?,
    val text: String,
    val age: String = "",
    val likes: String = "",
    val replies: Int = 0,
    val repliesToken: String? = null,
    val byCreator: Boolean = false,
    val verified: Boolean = false,
    val hearted: Boolean = false,
    val pinned: Boolean = false,
    val links: List<WatchTextLink> = emptyList(),
    /** Liked by the account; [likesOwn] is the number with that like in it. */
    val liked: Boolean = false,
    val likesOwn: String = "",
    /** What YouTube wants back to like it, to take that back, and to answer it. Null signed out. */
    val likeAction: String? = null,
    val unlikeAction: String? = null,
    val replyParams: String? = null,
    /** The same for its thumb down. */
    val disliked: Boolean = false,
    val dislikeAction: String? = null,
    val undislikeAction: String? = null,
    /** Written by the account; then YouTube wants these back to change it and to delete it. [answer] tells a reply from a comment. */
    val own: Boolean = false,
    val editParams: String? = null,
    val deleteAction: String? = null,
    val answer: Boolean = false,
    /** How deep it stands: 0 a comment, 1 a reply to it, 2 a reply to that. */
    val level: Int = 0,
    /** The way to report it; null signed out. */
    val report: ReportAsk? = null,
    /** A picture, a voice, what was paid with it: what hangs on it beside its words. */
    val extra: TalkExtra = TalkExtra(),
    /** The second of the video it is about, for one of the comments by moment. Those can be neither liked nor answered from here. */
    val moment: Int? = null,
    /** Whoever made the video answered it. */
    val makerSaid: Boolean = false,
)

@Immutable
internal data class WatchComments(
    val list: List<WatchComment>,
    val next: String? = null,
    /** "5,283", as YouTube writes it; empty on later pages. */
    val count: String = "",
    /** Top first, then Newest. */
    val sorts: List<WatchTopic> = emptyList(),
    /** What YouTube wants back with a new comment. Null signed out, and where nobody may write. */
    val write: String? = null,
)

/** What YouTube thinks was meant; [shown] when these are already its results, [also] when they stand among those for what was [typed]. [exact] asks for the typed words alone. */
@Immutable
internal data class WatchCorrection(val query: String, val shown: Boolean, val also: Boolean = false, val typed: String = "", val exact: String? = null)

@Immutable
internal data class WatchSearch(val page: WatchPage, val around: SearchAround = SearchAround()) { val correction get() = around.correction }

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
internal fun isVideoId(text: String?): Boolean = text != null && VIDEO_ID.matches(text)

/** The 16:9 still of a video, without YouTube's signed resize parameters, which expire. */
/** The moment halfway through, which YouTube keeps of every video, instead of the picture its maker drew. */
internal fun realPicture(id: String, large: Boolean): String = "https://i.ytimg.com/vi/$id/${if (large) "hq720_2" else "hq2"}.jpg"
internal fun watchPicture(id: String, large: Boolean = true): String = if (com.musicglass.personal.ownServer(id)) com.musicglass.personal.jellyfin.JellyfinAccounts.picture(id, large).orEmpty() else "https://i.ytimg.com/vi/$id/${if (large) "hq720" else "mqdefault"}.jpg"
