package com.musicglass.personal

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Whose sign-in the account screens show and change. Listen and Watch each have one: both run through the same screens and the
 * same careful steps over Google's page, and share one list of accounts, but which account a side uses is its own.
 */
internal interface AccountSide {
    /** Who the side uses now. Read anew each time: a change can put another one in its place. */
    val provider: YouTubeMusicProvider
    /** What a sign-in that begins now is for. The account in use stays until it has succeeded. */
    fun target(): YouTubeMusicProvider = provider
    suspend fun enter(target: YouTubeMusicProvider, verified: VerifiedSignIn): SessionTransition
    /** Signs this side out, or with [everywhere] both. False when that could not be done safely. */
    suspend fun leave(everywhere: Boolean): Boolean
    /** Takes an account off the phone's list, and out of every side that uses it. */
    suspend fun remove(account: SavedAccount, accounts: SavedAccounts): Boolean { accounts.remove(account.key); return true }
    /** The other side of the app and who it uses; null when there is no other side. */
    val beside: AccountBeside? get() = null
    /** Uses this side's account on the other side too. */
    suspend fun shareWithBeside(): Boolean = false
    /** The two numbers shown once signed in, each told as it arrives; true with a number that is not the whole. */
    suspend fun count(first: (Int, Boolean) -> Unit, second: (Int, Boolean) -> Unit)
    fun close()
    /** The button that ends the sign-in. */
    fun start()
}

/** The app's other side, as the account screens name it. [scope] is its account's opaque scope, null while it is signed out. */
internal data class AccountBeside(@StringRes val label: Int, @StringRes val here: Int, val scope: String?, val email: String?, val name: String) {
    val signedIn get() = scope != null
    fun uses(account: SavedAccount) = (scope != null && (account.scope == scope || account.key == scope)) || (email != null && account.email.equals(email, ignoreCase = true))
}

/** Listen's sign-in: the app's first session, which its player, downloads and library follow. */
internal class ListenAccount(private val context: Context, private val model: ShellModel, override val provider: YouTubeMusicProvider,
    private val sessions: SessionCoordinator, private val onNotice: (String) -> Unit) : AccountSide {
    override suspend fun enter(target: YouTubeMusicProvider, verified: VerifiedSignIn) =
        // The coordinator stops the outgoing account's playback and transfers before the commit.
        sessions.transition("sign_in", provider.signInScope(verified)) { Edition.accountChanges(context); provider.commitSignIn(verified) }.also { Edition.accountChanged(context) }
    override suspend fun leave(everywhere: Boolean): Boolean {
        val leaving = provider.storageScopeKey()
        val result = sessions.transition("sign_out", AccountScope.Guest) {
            if (!everywhere) Edition.accountChanges(context)
            provider.signOut(keepsCookies = !everywhere && Edition.accountBeside(context)?.signedIn == true); true
        }
        if (result !is SessionTransition.Committed) return false
        if (everywhere) Edition.signOutBeside(context)
        Edition.accountChanged(context)
        // Cache reduction, rule 6: the account's cached songs go with it.
        if (leaving != UNVERIFIED_SCOPE_KEY && leaving != DEVICE_LOCAL_SCOPE_KEY) cleanCacheLater(context, "account") { CacheRules.ofScope(it, leaving) }
        return true
    }
    override suspend fun remove(account: SavedAccount, accounts: SavedAccounts): Boolean {
        // With one side only, an account is taken off the list and nothing else, as it always was.
        if (Edition.accountBeside(context) == null) return super.remove(account, accounts)
        val mine = provider.signedIn && usedBy(provider, account)
        if (mine && !leave(everywhere = false)) return false
        if (Edition.accountBeside(context)?.uses(account) == true) Edition.signOutBeside(context)
        accounts.remove(account.key); return true
    }
    override val beside get() = Edition.accountBeside(context)
    override suspend fun shareWithBeside(): Boolean { Edition.followListen(context); return true }
    override suspend fun count(first: (Int, Boolean) -> Unit, second: (Int, Boolean) -> Unit) { coroutineScope {
        launch { provider.likedSongsCount { so -> first(so, false) }.onSuccess { first(it.total, !it.complete) } }
        launch { provider.scanLibraryPlaylists().onSuccess { second(it.size, it.size >= LIBRARY_PLAYLIST_SCAN_LIMIT) } }
    } }
    override fun close() = model.back()
    override fun start() { onNotice(string(R.string.youtube_music_account_connected)); model.resetRoot("Home"); model.select("Home") }
}

/** Whether [provider] is signed in with [account]. */
internal fun usedBy(provider: YouTubeMusicProvider, account: SavedAccount): Boolean {
    val scope = (provider.accountScope() as? AccountScope.Provider)?.opaqueId; val email = provider.accountProfile?.email
    return (scope != null && (account.scope == scope || account.key == scope)) || account.key == provider.accountScopeKey() || (email != null && account.email.equals(email, ignoreCase = true))
}

/** What the emblem over the sign-in does: the same moments on both sides, drawn as each side likes. */
internal data class SignInMoment(val spinning: Boolean = false, val ring: Float? = null, val grey: Float = 0f, val glow: Float = 0f, val aura: Float = 0f,
    val noSignal: Boolean = false, /** 0..1 while the side is being signed out. */ val leaving: Float = 0f, /** The face of who has just signed in. */ val face: String? = null)

/** What the screens say where the two sides differ. */
internal class SignInWords(@StringRes val bring: Int, @StringRes val account: Int, @StringRes val connected: Int, @StringRes val expired: Int, @StringRes val found: Int, @StringRes val loading: Int,
    @StringRes val first: Int, @StringRes val second: Int, @StringRes val start: Int, @StringRes val keeps: Int?)

/** How the sign-in looks on a side: its colour, its light and its emblem. The panels, buttons and steps are the same. */
internal class SignInLook(val accent: Color, val words: SignInWords, /** How long signing out plays, none for a side without a scene of its own for it. */ val leavesMs: Int,
    val backdrop: @Composable (brightness: Float, modifier: Modifier) -> Unit, val emblem: @Composable (SignInMoment, Modifier) -> Unit)

internal val ListenSignIn = SignInLook(Pink, SignInWords(R.string.signin_bring_music, R.string.your_youtube_music_account, R.string.connected_to_youtube_music, R.string.your_session_has_expired_reconnect_your_yout, R.string.signin_step_found,
    R.string.signin_step_library, R.string.signin_liked_songs, R.string.signin_playlists, R.string.signin_start_listening, R.string.app_saved_online_tracks_stay_on_this), 0,
    { brightness, modifier -> SignInBackdrop(brightness, modifier) },
    { now, modifier -> RiffRecord(modifier, now.spinning, now.ring, now.grey, now.glow, now.aura, now.noSignal) })
internal val LocalSignInLook = staticCompositionLocalOf { ListenSignIn }
