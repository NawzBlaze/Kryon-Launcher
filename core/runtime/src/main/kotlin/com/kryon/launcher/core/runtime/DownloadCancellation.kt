package com.kryon.launcher.core.runtime

import java.util.concurrent.CancellationException

/**
 * Raised by runtime/engine download loops when the player cancels a setup.
 *
 * It extends [CancellationException] (not [java.io.IOException]) so
 * `NetworkRetry.retrying` aborts immediately instead of backing off and retrying
 * a cancelled download, and so callers can distinguish a deliberate cancel from
 * a failed download. The staging/temp cleanup in each download manager's
 * `finally` block still runs, leaving the on-disk state unchanged.
 */
class DownloadCancelledException : CancellationException("Setup cancelled")

object DownloadCancellation {
    fun check(isCancelled: () -> Boolean) {
        if (isCancelled()) throw DownloadCancelledException()
    }
}
