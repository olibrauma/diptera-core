package com.olibrauma.dipteracore.engine.concurrent

import android.os.Process
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher

/**
 * Where networking and heavy computation run. **Lower priority than drawing the screen.**
 *
 * Threads of `Dispatchers.IO` and `Dispatchers.Default` have the same priority as the main thread, so
 * when the CPU is busy they compete with drawing. Work here can be late without harm, but drawing one
 * frame late shows as jank.
 *
 * Holds threads only while running and returns spare ones to the OS.
 */
val BackgroundDispatcher: CoroutineDispatcher by lazy {
    Executors.newCachedThreadPool { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "diptera-background").apply { isDaemon = true }
    }.asCoroutineDispatcher()
}
