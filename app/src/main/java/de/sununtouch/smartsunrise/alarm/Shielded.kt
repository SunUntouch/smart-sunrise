package de.sununtouch.smartsunrise.alarm

import de.sununtouch.smartsunrise.data.AppLog
import kotlinx.coroutines.CancellationException

/**
 * Runs an extra of an alarm, such as the LED, the vibration or the automatic light, so that its failure only lands in the
 * log and never keeps the alarm from ringing (smart-sunrise#152). A cancellation goes on as usual.
 *
 * It catches every exception on purpose, as nobody can tell what the hardware of a vendor throws.
 *
 * @param failure What the log says if [block] fails.
 * @return What [block] returned, or null if it failed.
 */
internal inline fun <T> shielded(tag: String, failure: String, block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.w(tag, failure, e)
    null
}
