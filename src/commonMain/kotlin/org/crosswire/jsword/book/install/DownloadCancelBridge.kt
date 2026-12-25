package org.crosswire.jsword.book.install

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import org.crosswire.common.util.KUri

/**
 * Connects a JSword job to the coroutines of the download phase of a suspend install.
 *
 * - The job's canceller (the Progress API, for example the UI's cancel button) cancels only the install-owned
 *   scope that [download] runs in, never the caller's coroutine. [download] then ends with
 *   [DownloadCancelledException] for the given uri while the caller stays active, exactly what the thread
 *   interrupt produced before K5b.
 * - A cancelled caller coroutine passes through as its own CancellationException; the catch blocks of the suspend
 *   functions then cancel the job (the coroutine-to-job direction).
 * - The bridge is disarmed when the download phase ends (the job is not cancelable from then on, and a later
 *   Progress cancel must not touch anything) and before the installer cancels its own job after a failure, so an
 *   internal failure never cancels anything.
 */
class DownloadCancelBridge {
    private val armed = atomic(true)
    private val userCancelled = atomic(false)
    private val scope = atomic<Job?>(null)

    /** Handed to the JSword job. */
    val canceller: () -> Unit = {
        if (armed.value) {
            userCancelled.value = true
            scope.value?.cancel()
        }
    }

    fun disarm() {
        armed.value = false
    }

    /** Runs [block] in an install-owned scope that [canceller] can cancel; a user cancel becomes [DownloadCancelledException]. */
    suspend fun <T> download(uri: KUri?, block: suspend () -> T): T {
        // A failure of the block is carried out of the scope as is: the coroutines stack-trace recovery would
        // otherwise hand the caller a copy of the exception instead of the instance the download threw.
        var failure: Throwable? = null
        var value: T? = null
        try {
            coroutineScope {
                scope.value = coroutineContext[Job]
                if (userCancelled.value) cancel() // pressed before the scope existed
                try {
                    value = block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failure = e
                } finally {
                    armed.value = false // the download phase is over: nothing is cancelable any more
                    scope.value = null
                }
            }
        } catch (e: CancellationException) {
            // Only the inner scope was cancelled and the caller is still active: that is the user's cancel.
            if (userCancelled.value && currentCoroutineContext().isActive) throw DownloadCancelledException(uri)
            throw e
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return value as T
    }
}
