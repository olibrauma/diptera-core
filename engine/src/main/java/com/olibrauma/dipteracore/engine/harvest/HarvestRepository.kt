package com.olibrauma.dipteracore.engine.harvest

import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.sim.SimKnowledge
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sent data stored in Harvest. **The main content of the home screen.**
 *
 * It is read from the metadata service through the tunnel (`/v1/subscriber/data`). The epoch is shared with
 * the SIM side ([SimKnowledge]), so data for the previous SIM that arrives after switching vSIMs is not mixed in.
 */
class HarvestRepository(
    private val client: MetadataClient,
    private val known: SimKnowledge,
    private val scope: CoroutineScope,
    /**
     * Whether the metadata service is reachable ([com.olibrauma.dipteracore.engine.sim.SimRepository.link]).
     * **Do not send unless [Link.UP].** With no vSIM or when disconnected, a request would only fail after a wait.
     */
    /** Whether the list of sent data may be loaded ([com.olibrauma.dipteracore.engine.state.AppState.canLoad]). */
    private val canLoad: () -> Boolean,
    /** Where parsing the list runs. */
    private val default: CoroutineDispatcher = BackgroundDispatcher,
) {

    private val _entries = MutableStateFlow<List<HarvestEntry>>(emptyList())
    val entries: StateFlow<List<HarvestEntry>> = _entries.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** Cannot go further back (read to the end, or hit the limit). */
    private val _atEnd = MutableStateFlow(false)
    val atEnd: StateFlow<Boolean> = _atEnd.asStateFlow()

    private val _error = MutableStateFlow<Problem?>(null)
    val error: StateFlow<Problem?> = _error.asStateFlow()

    /**
     * Whether the first load since becoming reachable has finished ([follow]). Until then, the screen reports
     * neither "none" nor a failure and waits. Cleared when it becomes unreachable.
     */
    private val _loadedOnce = MutableStateFlow(false)
    val loadedOnce: StateFlow<Boolean> = _loadedOnce.asStateFlow()

    /** How many records are being requested now. Grows each time it goes further back. */
    private var limit = 0

    /** Whether an incremental fetch is running. Do not send overlapping ones. */
    private var polling = false

    /** The epoch of the list fetch in flight. Used to tell which endpoint may clear the loading flag. */
    private var fetchEpoch = -1

    /**
     * Reloads from the newest.
     *
     * **Keep what is shown now.** Clearing it before fetching would make the list vanish for a moment on every
     * pull to refresh and then show the same content again. Replacing it once the response arrives moves only
     * what changed (the new records).
     */
    fun load() {
        limit = 0
        _atEnd.value = false
        fetch(PAGE_SIZE)
    }

    /**
     * After each send, fetches only what was added.
     *
     * **How many to fetch: one.** This API can only return "the newest N" (everything but `limit` is ignored;
     * measured). It is called once per send, so only one record has been added.
     *
     * Overlap could detect gaps (with two, check whether the older one matches the head of the local list), but
     * carrying one extra record every time is not worth it. A missed record can be fetched again by pulling
     * down at the top. **Automatic catch-up stays light; recovering misses is manual.**
     *
     * **How often to fetch.** No need to poll at a fixed interval. This app is the one sending, so **once right
     * after each successful send** is enough. vSIMs are billed by usage, and the HTTP/TLS round trip of one
     * request is larger than the data itself.
     *
     * Nothing is shown on screen: no indicator, no "Loading", and failures silently wait for the next time
     * (the user did not ask for it, so there is no reason to show an error).
     */
    fun pollLatest() {
        if (_loading.value || polling) return
        if (!canLoad()) return
        polling = true
        val epoch = known.currentEpoch()
        scope.launch {
            val result = client.getData(POLL_WINDOW)
            // If the endpoint has changed, this is the previous SIM's data. Do not mix it in. Clear the loading
            // flag (otherwise this device would never fetch increments again).
            if (known.isCurrent(epoch) && result is MetadataResult.Success) {
                // Parse off the main thread. This runs on every send, so on the UI thread it would delay
                // drawing by a beat each time.
                merge(withContext(default) { HarvestEntry.parseList(result.body) })
            }
            // Do nothing on failure. The next send fetches again, and if that fails too, pull to refresh.
            polling = false
        }
    }

    /** Appends the fetched records to the local list. */
    private fun merge(page: List<HarvestEntry>) {
        mergeEntries(_entries.value, page)?.let { _entries.value = it }
    }

    /**
     * Discards the list. Call it **when switching to a different vSIM.**
     *
     * Reloading keeps the list, but once the SIM changes, what is shown belongs to someone else. Requests to the
     * previous SIM may still be in flight, but their responses are discarded by the epoch. Unless the loading flag
     * is cleared here, the new SIM's first request would be refused as "already loading".
     */
    fun clear() {
        limit = 0
        _atEnd.value = false
        _entries.value = emptyList()
        _error.value = null
        _loading.value = false
        _loadedOnce.value = false
        polling = false
    }

    /**
     * Called on reaching the end of the list.
     *
     * The metadata service's data honors only `limit` (from/to/last_evaluated_key are ignored; measured), so
     * continuation tokens cannot be used. Increase the requested count and fetch again from the newest; the
     * added records are the "older" ones.
     */
    fun loadMore() {
        // Do not load more until the first page is in. An empty list has its end and start in the same place, so
        // "reached the end" would fire the moment the screen appears. If that ran before the tunnel was up, it
        // would sit in the 10-second connection wait, and the real request that came after the connection would
        // be discarded as "already loading" (measured: 10 seconds from the name appearing to the data appearing).
        if (_entries.value.isEmpty()) return
        if (_loading.value || _atEnd.value) return
        fetch(limit + PAGE_SIZE)
    }

    private fun fetch(limit: Int) {
        if (_loading.value) return
        // History can be read only through the tunnel. If unreachable, pulling does nothing.
        // **Do not set the loading flag ([loading]) either.** The caller checks it to know whether a
        // request was sent.
        if (!canLoad()) return
        val requested = limit.coerceAtMost(MetadataClient.MAX_DATA_LIMIT)
        _loading.value = true
        val epoch = known.currentEpoch()
        fetchEpoch = epoch
        scope.launch {
            val result = client.getData(requested)
            // If the endpoint has changed, success or failure and the content all belong to the previous SIM.
            if (!known.isCurrent(epoch)) {
                // Clear the loading flag only if no one has started a fetch since.
                // If a request for the new SIM has started, the flag belongs to that request.
                if (fetchEpoch == epoch) _loading.value = false
                return@launch
            }
            when (result) {
                is MetadataResult.Success -> {
                    // Parses the whole list, up to [MetadataClient.MAX_DATA_LIMIT] records,
                    // so do not run it on the main thread.
                    val entries = withContext(default) {
                        HarvestEntry.parseList(result.body)
                    }
                    _entries.value = entries
                    _error.value = null
                    this@HarvestRepository.limit = requested
                    _atEnd.value = isAtEnd(received = entries.size, requested = requested)
                }
                is MetadataResult.Failure -> {
                    // Failing to read is shown in the list. Whether Harvest Data is on is decided by the
                    // group settings, not by whether the read worked.
                    _error.value = result.toProblem()
                }
            }
            _loading.value = false
        }
    }

    /**
     * How to load while the home screen is shown. Stops when the calling coroutine stops.
     *
     * The first load waits until the metadata service is actually reachable ([reachable]). When the tunnel
     * reports "connected", the route may not be up yet. Even once reachable, the first attempt can fail (hitting a
     * tunnel reconnect), so it retries silently up to [INITIAL_LOAD_ATTEMPTS] times before recording a failure.
     * Without a group ([served] is false) there is no Harvest, so it does not fetch. When it becomes unreachable,
     * it goes back to "not loaded yet" (so switching vSIMs reloads).
     *
     * After each successful send ([uploaded]), it waits briefly and then fetches what was added. Right after
     * sending, the data cannot be read yet.
     *
     * @param linkUp Whether the connection is up. Tries to reload whenever it changes.
     */
    suspend fun follow(
        reachable: Flow<Boolean>,
        served: Flow<Boolean>,
        linkUp: Flow<Boolean>,
        uploaded: Flow<Any>,
    ): Unit = coroutineScope {
        launch {
            combine(reachable, served, linkUp) { r, s, l -> Triple(r, s, l) }
                .distinctUntilChanged()
                .collectLatest { (isReachable, isServed, _) -> loadFirst(isReachable, isServed) }
        }
        launch {
            uploaded.collectLatest {
                if (!_loadedOnce.value) return@collectLatest
                delay(HARVEST_SETTLE_MILLIS)
                pollLatest()
            }
        }
    }

    private suspend fun loadFirst(reachable: Boolean, served: Boolean) {
        if (!reachable) {
            _loadedOnce.value = false
            return
        }
        if (!served || _loadedOnce.value) return
        repeat(INITIAL_LOAD_ATTEMPTS) {
            load()
            // Nothing was sent, so there is nothing to wait for. Reconnecting changes linkUp and reloads.
            if (!_loading.value) return
            _loading.first { !it }
            if (_error.value == null) {
                _loadedOnce.value = true
                return
            }
            delay(INITIAL_LOAD_RETRY_MILLIS)
        }
        _loadedOnce.value = true
    }

    private companion object {
        /** How many records to add each time the list goes further back. */
        const val PAGE_SIZE = 30

        /** How many to fetch for an increment. Fetched once per send, so one record has been added. */
        const val POLL_WINDOW = 1

        /** How many times to try the first load after startup. */
        const val INITIAL_LOAD_ATTEMPTS = 3
        const val INITIAL_LOAD_RETRY_MILLIS = 2_000L

        /** How long to wait after sending until Soracom can return it. Measured 0.6 to 1.0 seconds, plus a margin. */
        const val HARVEST_SETTLE_MILLIS = 1_200L
    }
}

/**
 * Merges the fetched records ([page]) into the local list ([held]). Sorted newest first, with records at the
 * same time merged into one. **Null if nothing was added** (the list is not replaced).
 */
internal fun mergeEntries(held: List<HarvestEntry>, page: List<HarvestEntry>): List<HarvestEntry>? {
    if (page.all { entry -> held.any { it.timeMillis == entry.timeMillis } }) return null
    return (page + held)
        .distinctBy { it.timeMillis }
        .sortedByDescending { it.timeMillis }
}

/** Whether it cannot go further back. Fewer than requested means that is all. Reaching the limit also ends it. */
internal fun isAtEnd(received: Int, requested: Int): Boolean =
    received < requested || requested >= MetadataClient.MAX_DATA_LIMIT
