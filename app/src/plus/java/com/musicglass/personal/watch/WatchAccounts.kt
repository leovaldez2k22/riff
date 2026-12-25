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
import com.musicglass.personal.R
import com.musicglass.personal.SavedAccount
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.SessionTransition
import com.musicglass.personal.VerifiedSignIn
import com.musicglass.personal.YouTubeMusicProvider
import com.musicglass.personal.usedBy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Who is signed in on Watch. As long as nobody asked for anything else that is Listen's account, and both sides speak through one
 * session. Once they part, Watch has a session of its own over the same Google cookies: Google keeps several accounts in one
 * sign-in, and each side names the one it means. When both use the same account again, they are one session again.
 */
@Stable internal class WatchAccounts private constructor(private val app: Context, private val container: AppContainer) {
    private val prefs = app.getSharedPreferences("watch_account", Context.MODE_PRIVATE)
    /** Whether Watch goes its own way. */
    var apart by mutableStateOf(prefs.getBoolean(APART, false)); private set
    /** Listen's. */
    val base: YouTubeMusicProvider get() = container.provider
    private val made = lazy { YouTubeMusicProvider(app, container.runtime, STORE) { base.sessionManager } }
    val provider: YouTubeMusicProvider get() = if (apart) made.value else base
    /** Videos Watch asked its own session for; whoever plays them asks there too. */
    private val asked = object : LinkedHashMap<String, Unit>(64, .75f, true) { override fun removeEldestEntry(eldest: Map.Entry<String, Unit>) = size > MOST }

    fun streamsOf(who: YouTubeMusicProvider, videoId: String): YouTubeMusicProvider {
        if (!apart) return who
        val own = made.value
        return synchronized(asked) { if (who === own) { asked[videoId] = Unit; own } else if (asked.containsKey(videoId)) own else who }
    }
    private fun part(apart: Boolean) { prefs.edit().putBoolean(APART, apart).apply(); this.apart = apart }
    private fun scopeOf(who: YouTubeMusicProvider) = (who.accountScope() as? AccountScope.Provider)?.opaqueId
    private fun beside(who: YouTubeMusicProvider, label: Int, here: Int) = AccountBeside(label, here, if (who.signedIn) scopeOf(who) else null, who.accountProfile?.email, who.accountProfile?.name.orEmpty())
    val asWatch get() = beside(provider, R.string.watch, R.string.listen)
    val asListen get() = beside(base, R.string.listen, R.string.watch)

    /** Listen is about to change: Watch stays with the account both used until now. */
    fun listenChanges() { if (!apart && base.signedIn) { made.value.sessionManager.copyFrom(base.sessionManager); part(true) } }
    /** After a change on either side: one session when both use one account, and else each side finds its place in Google's list anew. */
    fun changed(scope: CoroutineScope = made.value.sessionManager.scope) {
        if (!apart) return
        val own = made.value
        if (!own.signedIn && !base.signedIn || own.signedIn && base.signedIn && scopeOf(own) != null && scopeOf(own) == scopeOf(base)) { join(); return }
        scope.launch { if (own.signedIn) own.sessionManager.rejoin(); if (base.signedIn) base.sessionManager.rejoin() }
    }
    /** Watch uses Listen's account from now on. */
    fun join() { if (!apart) return; part(false); synchronized(asked) { asked.clear() }; made.value.signOut(keepsCookies = true) }

    /** Where a sign-in begun in Watch belongs: to both sides as long as neither ever chose, else to Watch alone. */
    fun target(): YouTubeMusicProvider = if (apart || base.signedIn || base.sessionManager.leftOnPurpose) made.value else base
    suspend fun enter(target: YouTubeMusicProvider, verified: VerifiedSignIn): SessionTransition {
        if (target === base) return container.sessions.transition("sign_in", base.signInScope(verified)) { base.commitSignIn(verified) }
        val before = provider.session.value
        if (!target.commitSignIn(verified)) return SessionTransition.Rejected(before)
        part(true); changed()
        return SessionTransition.Committed(before, provider.session.value, before.scope != provider.session.value.scope)
    }
    /** Watch signs out. Google's cookies go only when Listen does not need them either. */
    fun leave() {
        val own = made.value
        if (!apart) { if (!base.signedIn) return; own.signOut(keepsCookies = true); part(true) } else own.signOut(keepsCookies = base.signedIn)
        if (!base.signedIn) join()
    }
    suspend fun leaveListen(): Boolean = container.sessions.transition("sign_out", AccountScope.Guest) { listenChanges(); base.signOut(keepsCookies = provider.signedIn); true }.let { if (it is SessionTransition.Committed) { changed(); true } else false }
    suspend fun leaveBoth(): Boolean {
        val gone = container.sessions.transition("sign_out", AccountScope.Guest) { base.signOut(); true }
        if (gone !is SessionTransition.Committed) return false
        join(); return true
    }
    /** Listen takes Watch's account. */
    suspend fun giveListen(): Boolean {
        if (!apart || !made.value.signedIn) return !apart
        val own = made.value
        val moved = container.sessions.transition("sign_in", own.accountScope()) { base.sessionManager.copyFrom(own.sessionManager) }
        if (moved !is SessionTransition.Committed) return false
        join(); return true
    }

    companion object {
        private const val STORE = "provider_session_watch"; private const val APART = "apart"; private const val MOST = 60
        private var held: WatchAccounts? = null
        @Synchronized fun get(context: Context): WatchAccounts { val container = AppContainer.get(context); return held?.takeIf { it.container === container } ?: WatchAccounts(context.applicationContext, container).also { held = it } }
        /** For who asks while something plays: nothing is made for it. */
        val now: WatchAccounts? get() = held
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
    override suspend fun shareWithBeside() = accounts.giveListen()
    override suspend fun count(first: (Int, Boolean) -> Unit, second: (Int, Boolean) -> Unit) = coroutineScope {
        val from = catalog(provider)
        launch { all(from, WatchList.Channels) { it is WatchChannel }?.let { first(it.first, it.second) } }
        launch { all(from, WatchList.Playlists) { it is WatchPlaylist }?.let { second(it.first, it.second) } }
        Unit
    }
    /** How many there are, and whether there are more than were counted. */
    private suspend fun all(from: WatchCatalog, list: WatchList, mine: (Any) -> Boolean): Pair<Int, Boolean>? {
        var next: String? = null; var many = 0
        repeat(PAGES) { turn -> val page = from.list(list, next).getOrNull() ?: return if (turn == 0) null else many to true
            many += page.items.count(mine); next = page.next ?: return many to false }
        return many to true
    }
    override fun close() = onClose()
    override fun start() = onStart()
    private companion object { const val PAGES = 6 }
}
