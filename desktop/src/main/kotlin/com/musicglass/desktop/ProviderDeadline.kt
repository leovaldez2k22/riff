package com.musicglass.desktop

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

/**
 * Android Cancellation.kt (audited 23 November 2026): a provider request past its deadline is a network failure, not a
 * cancellation. withTimeout ends in a TimeoutCancellationException, which every caller passes on as its own release,
 * so a search, catalog page or library read that hung left its screen loading for good.
 */
internal class ProviderTimeoutException(ms: Long) : java.io.IOException("Provider request took longer than $ms ms")

/** [block] within [ms]; past it a [ProviderTimeoutException], while a cancellation from outside stays one. */
internal suspend fun <T> withinProviderDeadline(ms: Long, block: suspend () -> T): T =
    try { withTimeout(ms) { block() } }
    catch (timeout: TimeoutCancellationException) { currentCoroutineContext().ensureActive(); throw ProviderTimeoutException(ms) }

