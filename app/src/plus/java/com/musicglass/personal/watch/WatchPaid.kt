package com.musicglass.personal.watch

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.ContentProblem
import com.musicglass.personal.R
import com.musicglass.personal.httpsAddress
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/*
 * What costs money at YouTube: a channel's membership, a Super Thanks, and things that are for sale. Riff shows what YouTube
 * tells of them and takes no money: each goes on at YouTube's or the shop's own page in the browser, and that is said before.
 */

// ---- what YouTube sends

/** A channel offers a membership; [offers] is what its levels are asked with, for someone signed in. */
@Immutable internal data class JoinAsk(val offers: String? = null)
@Immutable internal data class MemberPerk(val title: String, val about: String = "", val pictures: List<String> = emptyList())
@Immutable internal data class MemberLevel(val title: String, val price: String, val about: String = "", val perks: List<MemberPerk> = emptyList())
/** [badges] are what members wear beside their name: how long for, and the picture. */
@Immutable internal data class Membership(val title: String, val about: String, val levels: List<MemberLevel>, val perks: List<MemberPerk>, val badges: List<Pair<String, String>>)
/** [before] is what it cost before, [note] what stands in place of a price, as "Unavailable". */
@Immutable internal data class WatchProduct(val title: String, val price: String, val seller: String, val url: String, val picture: String? = null, val before: String = "", val note: String = "")

/** The button "Join" in a head or beside a channel's name; null where there is none. */
internal fun readJoin(node: JsonElement?): JoinAsk? { val offers = node.first("ypcGetOffersEndpoint")["params"].string
    return if (offers != null || node.first("membershipButton") != null || node.first("sponsorButton") != null || node.every("targetId").any { it.string == "sponsorships-button" } || node.every("iconName").any { it.string == "SPONSORSHIP_STAR" }) JoinAsk(offers) else null }
/** The button "Thanks" among what can be done with a video. */
internal fun offersThanks(actions: JsonElement?): Boolean = (actions.every("iconName") + actions.every("iconType")).any { it.string == "MONEY_HEART" || it.string.orEmpty().contains("SUPER_THANKS") }

/** Every value whose name [fits], in order; a match is not searched for more inside itself. */
private fun JsonElement?.named(fits: (String) -> Boolean): List<JsonElement> = when (this) { is JsonArray -> flatMap { it.named(fits) }; is JsonObject -> entries.flatMap { (name, value) -> if (fits(name)) listOf(value) else value.named(fits) }; else -> emptyList() }
private fun shape(name: String) = name.endsWith("Renderer") || name.endsWith("ViewModel")
private fun JsonElement?.secure(): String? = picture(this)?.takeIf { it.startsWith("https://") }
/** The levels of a membership with their prices, perks and badges. Null when the answer names neither a level nor a perk. */
internal fun readMembership(root: JsonElement?): Membership? { val offer = root.first("sponsorshipsOfferRenderer") ?: root.first("sponsorshipsOfferViewModel") ?: root
    fun perks(of: JsonElement?) = of.named { it == "sponsorshipsPerkRenderer" || it == "sponsorshipsPerkViewModel" }.mapNotNull { one -> val title = words(one["title"]).trim(); val pictures = one["images"].list.mapNotNull { it.secure() } + one["emojis"].list.mapNotNull { it.first("image").secure() }
        if (title.isEmpty()) null else MemberPerk(title, words(one["description"]).trim(), pictures.distinct()) }.distinct()
    val levels = offer.named { "Tier" in it && shape(it) && "Tiers" !in it }.mapNotNull { one -> val title = words(one["title"]).trim()
        val price = one.named { it.contains("price", ignoreCase = true) }.firstNotNullOfOrNull { said -> (if (said is JsonPrimitive) said.string.orEmpty() else words(said)).trim().takeIf { it.any(Char::isDigit) } } ?: words(one["subtitle"]).trim()
        if (title.isEmpty()) null else MemberLevel(title, price, words(one["description"]).trim(), perks(one)) }.distinct()
    val shared = perks(offer).filter { one -> levels.none { one in it.perks } }
    val badges = offer.named { it == "sponsorshipsLoyaltyBadgeRenderer" || it == "sponsorshipsLoyaltyBadgeViewModel" }.mapNotNull { one -> (one["icon"] ?: one["image"]).secure()?.let { words(one["title"]).trim() to it } }.distinct()
    return if (levels.isEmpty() && shared.isEmpty()) null else Membership(words(offer["title"]).trim(), words(offer["subtitle"] ?: offer["description"]).trim(), levels, shared, badges) }

/** What is for sale: on a channel's shop, or marked in a video. Only what leads to a page of its own. */
internal fun readProducts(root: JsonElement?): List<WatchProduct> = root.named { it in PRODUCTS }.mapNotNull { one -> val title = words(one["title"]).trim()
    val url = (one["navigationEndpoint"] ?: one["onClickCommand"] ?: one["onTap"] ?: one["buttonCommand"] ?: one).every("urlEndpoint").firstNotNullOfOrNull { it["url"].string }?.let { if (it.startsWith("//")) "https:$it" else if (it.startsWith("/")) "https://www.youtube.com$it" else it }?.takeIf { it.startsWith("https://") }
    if (title.isEmpty() || url == null) null else WatchProduct(title, words(one["price"]).trim(), listOf("merchantName", "vendorName", "fromMerchantText", "fromVendorText").firstNotNullOfOrNull { words(one[it]).trim().ifBlank { null } }.orEmpty(), url,
        one["thumbnail"].secure() ?: one["image"].secure(), words(one.at("dealsData", "salesData", "originalPrice")).trim(), words(one["priceReplacementText"]).trim()) }.distinctBy { it.url to it.title }
private val PRODUCTS = setOf("verticalProductCardRenderer", "productListItemRenderer", "productListItemViewModel", "compactProductRenderer", "merchandiseItemRenderer")

/** The levels behind a channel's button "Join". Asking for them buys nothing. */
internal suspend fun WatchActs.levels(ask: String): Result<Membership?> = send("ypc/get_offers", false, { put("params", ask) }) { root -> readMembership(root).also { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "join levels=${it?.levels?.size} perks=${it?.perks?.size} badges=${it?.badges?.size}") } }

// ---- the way out

/** Opens a page in the browser and nowhere else: Riff itself takes YouTube's addresses, so a browser is found by what only a browser takes. False when there is none. */
internal fun openInBrowser(context: Context, url: String): Boolean { val page = httpsAddress(url) ?: return false
    val to = Intent(Intent.ACTION_VIEW, page).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { selector = Intent(Intent.ACTION_VIEW, Uri.fromParts("http", "", null)).addCategory(Intent.CATEGORY_BROWSABLE) }
    return try { context.startActivity(to); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false } }
internal fun toShop(context: Context, model: WatchModel, url: String) { if (!openInBrowser(context, url)) model.notice(string(R.string.watch_no_browser)) }

@Composable private fun Plain(words: String, modifier: Modifier = Modifier) = Text(words, color = WatchLook.dim, style = WatchLook.body, modifier = modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop))

// ---- a membership

/** A channel's membership: its levels, what each costs and brings, and the way to YouTube's own page for joining. */
@Composable internal fun WatchJoinScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) { val context = LocalContext.current; val asks = model.signedIn && watchActs
    var channel by remember(route.id) { mutableStateOf<WatchChannel?>(null) }; var offer by remember(route.id) { mutableStateOf<Membership?>(null) }; var asked by remember(route.id) { mutableStateOf(false) }; var failed by remember(route.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(route.id, tries) { if (asked) return@LaunchedEffect; failed = null
        model.catalog.channel(route.id).onSuccess { page -> channel = page.channel; val ask = page.joins?.offers; if (ask != null && asks) model.acts.levels(ask).onSuccess { offer = it; asked = true }.onFailure { failed = it } else asked = true }.onFailure { failed = it } }
    UnderTop(string(R.string.watch_join), "watch_join_title", nav, padding, "watch_join_page") {
        item("who") { Row(Modifier.fillMaxWidth().padding(WatchLook.edge), Arrangement.spacedBy(WatchLook.chipEdge), Alignment.CenterVertically) { WatchFace(channel?.avatar, channel?.name ?: route.title, WatchLook.face); Text(channel?.name ?: route.title, color = White, style = WatchLook.title, modifier = Modifier.weight(1f).semantics { heading() }) } }
        if (failed != null) item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }
        else if (!asked) { item("waiting") { WatchRowsWaiting(3) }; return@UnderTop }
        val known = offer
        if (known == null) { if (failed == null) item("none") { Plain(string(if (asks) R.string.watch_join_unread else R.string.watch_join_signed_out)) } }
        else { if (known.about.isNotBlank()) item("about") { Plain(known.about) }
            items(known.levels.size, { "level:$it" }) { at -> val one = known.levels[at]; Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop).clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.pill).padding(WatchLook.badgeEdge).testTag("watch_join_level:$at"), Arrangement.spacedBy(WatchLook.gap)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) { Text(one.title, color = White, style = WatchLook.heading, modifier = Modifier.weight(1f)); if (one.price.isNotBlank()) Text(one.price, color = White, style = WatchLook.button) }
                if (one.about.isNotBlank()) Text(one.about, color = WatchLook.dim, style = WatchLook.body); one.perks.forEach { PerkLine(it) } } }
            if (known.perks.isNotEmpty()) { item("perks") { WatchHeading(string(R.string.watch_join_perks), "watch_join_perks") }; items(known.perks) { Box(Modifier.padding(horizontal = WatchLook.edge, vertical = WatchLook.headingTop)) { PerkLine(it) } } }
            if (known.badges.isNotEmpty()) { item("badges") { WatchHeading(string(R.string.watch_join_badges), "watch_join_badges") }; item("badge row") { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.inset)) {
                known.badges.forEach { (name, address) -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.badgePadV)) { AsyncImage(address, null, Modifier.size(WatchLook.chip)); Text(name, color = WatchLook.dim, style = WatchLook.small, maxLines = 1) } } } } } }
        item("go") { Column(Modifier.padding(top = WatchLook.gap)) { Plain(string(R.string.watch_join_help)); GreyPill(string(R.string.watch_join_go), "watch_join_go", Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge), WatchSigns.Open) { toShop(context, model, "https://www.youtube.com/channel/${route.id}/join") } } }
    }
}
@Composable private fun PerkLine(perk: MemberPerk) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.badgePadV)) { Text(perk.title, color = White, style = WatchLook.body); if (perk.about.isNotBlank()) Text(perk.about, color = WatchLook.dim, style = WatchLook.small)
    if (perk.pictures.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(WatchLook.gap)) { perk.pictures.take(PERK_PICTURES).forEach { AsyncImage(it, null, Modifier.size(WatchLook.chip)) } } }
private const val PERK_PICTURES = 24

// ---- a Super Thanks

/** What a Super Thanks is, before it goes on at YouTube. */
@Composable internal fun WatchThanksSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) { val context = LocalContext.current
    WatchWideSheet("watch_thanks_sheet", onClose) { close -> Text(string(R.string.watch_thanks), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() }); Plain(string(R.string.watch_thanks_help))
        BellRow(WatchSigns.Open, string(R.string.watch_on_youtube), "watch_thanks_go") { close { toShop(context, model, "https://www.youtube.com/watch?v=${video.id}") } } } }

// ---- things for sale

/** Opens a product at its shop, without what follows whoever goes there when the setting says so. */
private fun visit(context: Context, model: WatchModel, one: WatchProduct) = toShop(context, model, if (model.choices.on(WatchSwitch.Straight)) straightened(one.url) else one.url)

/** What is for sale in the video, under it: a few of them beside each other, and the way to all. */
@Composable internal fun ProductShelf(all: List<WatchProduct>, model: WatchModel, onAll: () -> Unit) { val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(bottom = WatchLook.inset).testTag("watch_products")) { WatchHeading(string(R.string.watch_products), "watch_products_title", onAll = onAll)
        Text(string(R.string.watch_shop_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.badgeRise)) { all.take(SHELF).forEach { one -> Column(Modifier.width(WatchLook.continueCard).clip(RoundedCornerShape(WatchLook.rowCorner)).clickable(onClickLabel = string(R.string.watch_shop_open), role = Role.Button) { uiHaptic(); visit(context, model, one) }.semantics(mergeDescendants = true) { }) {
            ProductPicture(one, Modifier.fillMaxWidth()); ProductWords(one, Modifier.padding(top = WatchLook.headingTop)) } } } } }
private const val SHELF = 12
@Composable private fun ProductPicture(one: WatchProduct, modifier: Modifier) = Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(WatchLook.rowCorner)).background(WatchLook.slot)) { if (one.picture != null) AsyncImage(one.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
@Composable private fun ProductWords(one: WatchProduct, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(WatchLook.badgePadV)) { Text(one.title, color = White, style = WatchLook.button, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val cost = one.note.ifBlank { one.price }; if (cost.isNotBlank()) Text(if (one.before.isBlank() || one.before == cost || one.note.isNotBlank()) cost else string(R.string.watch_price_before, cost, one.before), color = White, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (one.seller.isNotBlank()) Text(one.seller, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }

/** What a channel or a video sells. */
@Composable internal fun WatchShopScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) { val context = LocalContext.current; val video = isVideoId(route.id)
    var all by remember(route.id) { mutableStateOf(model.known?.takeIf { it.video.id == route.id }?.products?.ifEmpty { null }) }; var failed by remember(route.id) { mutableStateOf<Throwable?>(null) }; var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(route.id, tries) { if (all != null) return@LaunchedEffect; failed = null; (if (video) model.catalog.details(route.id).map { it.products } else model.catalog.channel(route.id, SHOP_TAB).map { it.products }).onSuccess { all = it }.onFailure { failed = it } }
    UnderTop(route.title.ifBlank { string(R.string.watch_store) }, "watch_shop_title", nav, padding, "watch_shop") {
        if (failed != null) { item("failed") { ContentProblem(failed?.message, { tries++ }, Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        val shown = all; if (shown == null) { item("waiting") { WatchRowsWaiting() }; return@UnderTop }
        if (shown.isEmpty()) { item("none") { ContentEmpty(string(R.string.watch_shop_none), Modifier.padding(horizontal = WatchLook.edge)) }; return@UnderTop }
        item("help") { Plain(string(R.string.watch_shop_help)) }
        items(shown.size, { "$it:${shown[it].url}" }) { at -> val one = shown[at]; Row(arrives().fillMaxWidth().heightIn(min = WatchLook.touch).clickable(onClickLabel = string(R.string.watch_shop_open), role = Role.Button) { uiHaptic(); visit(context, model, one) }.padding(horizontal = WatchLook.edge, vertical = WatchLook.gap).semantics(mergeDescendants = true) { }.testTag("watch_product:$at"), Arrangement.spacedBy(WatchLook.rowGap), Alignment.CenterVertically) {
            ProductPicture(one, Modifier.width(WatchLook.sheetPicture)); ProductWords(one, Modifier.weight(1f)) } }
    }
}
/** YouTube's own name for the tab with a channel's shop. */
private const val SHOP_TAB = "EgVzdG9yZfIGBAoCGgA%3D"
