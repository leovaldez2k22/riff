package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.AccountBeside
import com.musicglass.personal.AccountScope
import com.musicglass.personal.AccountSide
import com.musicglass.personal.AppContainer
import com.musicglass.personal.CacheRules
import com.musicglass.personal.DEVICE_LOCAL_SCOPE_KEY
import com.musicglass.personal.GUEST_SCOPE_KEY
import com.musicglass.personal.R
import com.musicglass.personal.SavedAccount
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.SessionTransition
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY
import com.musicglass.personal.VerifiedSignIn
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.cleanCacheLater
import com.musicglass.personal.usedBy
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Who is signed in on Watch. As long as nobody asked for anything else that is Listen's account, and both sides speak through one
 * session. Once they part, Watch has a session of its own over the same Google cookies: Google keeps several accounts in one
 * sign-in, and each side names the one it means. When both use the same account again, they are one session again.
 *
 * Listen's session is the one the app always had and is never written to by Watch, except where the owner gives Listen an account.
 */
@Stable internal class WatchAccounts internal constructor(private val app: Context, private val container: AppContainer) {
    private val prefs = app.getSharedPreferences("watch_account", Context.MODE_PRIVATE)
    /** Whether Watch goes its own way. */
    var apart by mutableStateOf(prefs.getBoolean(APART, false)); private set
    /** Listen's. */
    val base: YouTubeMusicProvider get() = container.provider
    private val made = lazy { YouTubeMusicProvider(app, container.runtime, STORE) { base.sessionManager } }
    /** Watch's own session; made only once the sides part, or are about to. */
    private val own get() = made.value
    val provider: YouTubeMusicProvider get() = if (apart) own else base
    /** What Watch files its own things under, for who only knows Listen's name for it. */
    fun owner(listen: String): String = if (apart) own.storageScopeKey() else listen
    val asWatch get() = AccountBeside(R.string.watch, R.string.listen, provider)
    val asListen get() = AccountBeside(R.string.listen, R.string.watch, base)

    private fun part(apart: Boolean) { prefs.edit().putBoolean(APART, apart).apply(); this.apart = apart }
    private fun YouTubeMusicProvider.lookAgain() { sessionManager.scope.launch { sessionManager.rejoin() } }

    /**
     * Before the first page is drawn: a session made while one is being drawn could be read by it too early (Q18-051). One that
     * lost its cookies while the app was away looks for its account in Google's list; nothing is asked while all is well.
     */
    fun ready() { if (apart) { own; mend() } }
    /** A session whose cookies were changed under it, by a sign-in that was given up for instance, finds its place again if it can. */
    fun mend() { (if (apart) listOf(base, own) else listOf(base)).forEach { if (it.sessionManager.displaced) it.lookAgain() } }

    /** The app is on the screen: both sides' streams are made ready, for the player may go on with either, and pictures for Watch's. */
    fun seen() { base.warmStreams(); if (apart) { own.warmStreams(); own.sessionManager.checkSessionIfDue() }; provider.warmPictures() }
    fun left() { base.appLeft(); if (apart) own.appLeft() }

    /** Listen's account is about to become [incoming]: Watch stays with the one both used until now. */
    fun listenChanges(incoming: AccountScope) {
        if (apart || !base.signedIn || (incoming is AccountScope.Provider && incoming == base.accountScope())) return
        own.sessionManager.copyFrom(base.sessionManager); part(true)
    }
    /** Listen's change is done, or came to nothing. */
    fun listenChanged() = settle(base)
    /**
     * After a change of [fresh]: one session when both sides use one account or none, and else the other side looks for its place in
     * Google's list anew, because a sign-in can move the accounts there.
     */
    private fun settle(fresh: YouTubeMusicProvider) {
        if (!apart) return
        val same = own.sessionManager.sameAccount(base.sessionManager)
        // A sign-in that works is not given up for one that does not.
        if (!own.signedIn && !base.signedIn || same && (base.sessionManager.usable || !own.sessionManager.usable)) { join(); return }
        val other = if (fresh === own) base else own
        if (other.signedIn && (fresh.signedIn || other.sessionManager.detached)) other.lookAgain()
    }
    /** Watch uses Listen's account from now on, whoever that is. */
    fun join() { if (!apart) return; part(false); own.signOut(keepsCookies = true) }

    /** Where a sign-in begun in Watch belongs: to both sides while neither is signed in, else to Watch alone. */
    fun target(): YouTubeMusicProvider = if (apart || base.signedIn) own else base
    suspend fun enter(target: YouTubeMusicProvider, verified: VerifiedSignIn): SessionTransition {
        if (target === base) return container.sessions.transition("sign_in", base.signInScope(verified)) { base.commitSignIn(verified) }
        val before = provider.session.value
        if (!target.commitSignIn(verified)) return SessionTransition.Rejected(before)
        part(true)
        // The account Listen uses too was signed in anew: Listen's own sign-in, which may have run out, goes on with the new one.
        if (target.sessionManager.sameAccount(base.sessionManager) && !(base.sessionManager.usable && base.sessionManager.sameSeat(target.sessionManager)))
            container.sessions.transition("sign_in", target.accountScope()) { base.sessionManager.copyFrom(target.sessionManager) }
        settle(target)
        val now = provider.session.value
        return SessionTransition.Committed(before, now, before.scope != now.scope)
    }

    /** Watch signs out. Google's cookies go only when Listen does not need them either. */
    fun leave() {
        if (!apart) { if (!base.signedIn) return; own.signOut(keepsCookies = true); part(true); return }
        val gone = own.storageScopeKey()
        own.signOut(keepsCookies = base.signedIn)
        if (gone != base.storageScopeKey()) forget(gone)
        if (!base.signedIn) join()
    }
    suspend fun leaveListen(): Boolean {
        val gone = base.storageScopeKey()
        val done = container.sessions.transition("sign_out", AccountScope.Guest) { listenChanges(AccountScope.Guest); base.signOut(keepsCookies = provider.signedIn); true }
        settle(base)
        if (done !is SessionTransition.Committed) return false
        if (gone != provider.storageScopeKey()) forget(gone)
        return true
    }
    suspend fun leaveBoth(): Boolean {
        val gone = setOf(base.storageScopeKey(), provider.storageScopeKey())
        if (container.sessions.transition("sign_out", AccountScope.Guest) { base.signOut(); true } !is SessionTransition.Committed) return false
        join(); gone.forEach(::forget); return true
    }
    /** What was kept of an account's streams goes with it, as at Listen. */
    private fun forget(scope: String) { if (scope != UNVERIFIED_SCOPE_KEY && scope != DEVICE_LOCAL_SCOPE_KEY && scope != GUEST_SCOPE_KEY) cleanCacheLater(app, "account") { CacheRules.ofScope(it, scope) } }

    /** Listen takes Watch's account. */
    suspend fun giveListen(): Boolean {
        if (!apart) return true
        if (!own.sessionManager.usable) return false
        val moved = container.sessions.transition("sign_in", own.accountScope()) { base.sessionManager.copyFrom(own.sessionManager) }
        if (moved !is SessionTransition.Committed) return false
        join(); return true
    }
    /** Tests only: the app's own live as long as the process. */
    internal fun close() { if (made.isInitialized()) own.close() }

    companion object {
        private const val STORE = "provider_session_watch"; private const val APART = "apart"
        @Volatile private var held: WatchAccounts? = null
        fun get(context: Context): WatchAccounts = of(AppContainer.get(context), context)
        @Synchronized private fun of(container: AppContainer, context: Context): WatchAccounts = held?.takeIf { it.container === container } ?: WatchAccounts(context.applicationContext, container).also { held = it }
        /** The other side of [listen], which is the app's own first session; any other one stands alone. */
        fun beside(context: Context, listen: YouTubeMusicProvider): WatchAccounts? = AppContainer.get(context).takeIf { it.existingProvider() === listen }?.let { of(it, context) }
        /** Watch's session while it has one of its own, for who asks while something plays: nothing is made for it. */
        val apartNow: YouTubeMusicProvider? get() = held?.takeIf { it.apart && it.made.isInitialized() }?.provider
    }
}

/** Watch's side of the sign-in. */
internal class WatchAccountSide(private val accounts: WatchAccounts, private val catalog: (YouTubeMusicProvider) -> WatchCatalog = { WatchCatalog(it.sessionManager) }, private val onClose: () -> Unit, private val onStart: () -> Unit) : AccountSide {
    override val provider get() = accounts.provider
    override fun target() = accounts.target()
    override suspend fun enter(target: YouTubeMusicProvider, verified: VerifiedSignIn) = accounts.enter(target, verified)
    override suspend fun leave(everywhere: Boolean): Boolean = if (everywhere) accounts.leaveBoth() else { accounts.leave(); true }
    override suspend fun remove(account: SavedAccount, accounts: SavedAccounts): Boolean {
        val here = provider.signedIn && usedBy(provider, account); val there = this.accounts.base.signedIn && usedBy(this.accounts.base, account)
        if (here && there) { if (!this.accounts.leaveBoth()) return false } else { if (here) this.accounts.leave(); if (there && !this.accounts.leaveListen()) return false }
        accounts.remove(account.key); return true
    }
    override val beside get() = accounts.asListen
    override suspend fun adopts(account: SavedAccount): Boolean {
        val listen = accounts.base; if (!listen.sessionManager.usable || !usedBy(listen, account)) return false
        accounts.join(); return true
    }
    override suspend fun shareWithBeside() = accounts.giveListen()
    override suspend fun count(first: (Int, Boolean) -> Unit, second: (Int, Boolean) -> Unit) = coroutineScope {
        val from = catalog(provider)
        launch { mineIn(from, WatchList.Channels) { it is WatchChannel }?.let { first(it.first, it.second) } }
        launch { mineIn(from, WatchList.Playlists) { it is WatchPlaylist }?.let { second(it.first, it.second) } }
        Unit
    }
    /** How many there are, and whether there are more than were counted. */
    private suspend fun mineIn(from: WatchCatalog, list: WatchList, mine: (Any) -> Boolean): Pair<Int, Boolean>? {
        var next: String? = null; var many = 0
        repeat(PAGES) { turn -> val page = from.list(list, next).getOrNull() ?: return if (turn == 0) null else many to true
            many += page.items.count(mine); next = page.next ?: return many to false }
        return many to true
    }
    override fun close() { accounts.mend(); onClose() }
    override fun start() = onStart()
    private companion object { const val PAGES = 6 }
}
