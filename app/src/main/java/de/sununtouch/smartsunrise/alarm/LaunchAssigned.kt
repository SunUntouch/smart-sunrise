package de.sununtouch.smartsunrise.alarm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Launches [block] after handing its job to [assign]. A plain `job = scope.launch { … }` on an immediate dispatcher runs
 * the block before the assignment until it first suspends. That may be never if the database answers fast enough, and
 * then the block finds no job yet, or the assignment replaces a newer job that the block has started.
 */
internal fun CoroutineScope.launchAssigned(assign: (Job) -> Unit, block: suspend CoroutineScope.() -> Unit) {
    val job = launch(start = CoroutineStart.LAZY, block = block)
    assign(job)
    job.start()
}
