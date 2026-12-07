package com.olibrauma.dipteracore.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/**
 * Advances the clock by [millis] and runs the jobs due by then.
 *
 * What runs in `backgroundScope` does not advance with `advanceUntilIdle` (it stops once there are no foreground jobs).
 * Repositories start jobs in long-lived scopes, so the clock is advanced explicitly. The default is well past the
 * tunnel's handshake wait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun TestScope.settle(millis: Long = 60_000L) {
    advanceTimeBy(millis)
    runCurrent()
}
