package com.musicglass.desktop

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.net.http.HttpConnectTimeoutException
import java.nio.channels.UnresolvedAddressException

/**
 * Owner, 13 Nov (ported from the phone's HomeFeedPolicy): Home's error row leads to Downloads only when the machine
 * has no network at all. YouTube Music failing on a working network is not being offline.
 */
internal fun offlineDownloadsShortcut(error:String?,offline:Boolean):Boolean=error!=null&&offline

/** Whether [error], or a cause up to five levels down, says the network itself was unreachable. */
internal fun isOfflineFailure(error:Throwable):Boolean {
    var current:Throwable?=error
    var depth=0
    while(current!=null&&depth<5) {
        val cause=current
        if(cause is UnknownHostException||cause is ConnectException||cause is NoRouteToHostException||
            cause is HttpConnectTimeoutException||cause is UnresolvedAddressException)return true
        current=cause.cause?.takeIf{it!==cause}
        depth++
    }
    return false
}
