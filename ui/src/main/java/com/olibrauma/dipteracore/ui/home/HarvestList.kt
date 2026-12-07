package com.olibrauma.dipteracore.ui.home

import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.ui.common.PageStretch
import com.olibrauma.dipteracore.ui.common.ApartGap
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.harvest.HarvestEntry
import com.olibrauma.dipteracore.engine.sim.servesGroup
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.LoadFailedState
import com.olibrauma.dipteracore.ui.common.loadFailedHint
import com.olibrauma.dipteracore.ui.common.CardMargin
import com.olibrauma.dipteracore.ui.common.SectionLabelInset
import com.olibrauma.dipteracore.ui.settings.SectionLabel
import com.olibrauma.dipteracore.ui.theme.pageBackground
import com.olibrauma.dipteracore.ui.common.CompactMeta
import com.olibrauma.dipteracore.ui.common.Headline
import com.olibrauma.dipteracore.ui.common.Hint
import com.olibrauma.dipteracore.ui.common.IconValueRow
import com.olibrauma.dipteracore.ui.common.RecordCard
import com.olibrauma.dipteracore.ui.common.rememberDateFormat
import com.olibrauma.dipteracore.ui.common.rememberDisplayLocale
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.viewmodel.HomeViewModel
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import com.olibrauma.dipteracore.ui.common.Spinner

/**
 * Lists the sent data that reached Harvest, newest first. The body of the home screen.
 *
 * Whether what was sent arrived is known only by what remained on Soracom's side. What appears here is the actual
 * data via the metadata service. Near the bottom it loads more automatically. Pull-to-refresh belongs to the screen
 * ([HomeScreen]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HarvestList(
    refresh: HarvestRefresh,
    /**
     * Shows no cards, while home overlays an empty state instead of the list ([com.olibrauma.dipteracore.ui.common.pageEmpty]).
     */
    hidden: Boolean,
    /** The screen's stretch ([com.olibrauma.dipteracore.ui.common.PageStretch]). The screen owns the outer attachment. */
    stretch: PageStretch,
    /** A read failure shown below the cards already read, which stay ([com.olibrauma.dipteracore.ui.common.recordsFailure]). */
    failure: Problem?,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
    contentPadding: PaddingValues = PaddingValues(),
) {
    val loaded by viewModel.harvestEntries.collectAsStateWithLifecycle()
    val entries = if (hidden) emptyList() else loaded
    val loading by viewModel.harvestLoading.collectAsStateWithLifecycle()
    val atEnd by viewModel.harvestAtEnd.collectAsStateWithLifecycle()
    val error by viewModel.harvestError.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    // Whether connected is decided by the same decision as whether to send reads ([Link]).
    val connected by viewModel.link
        .collectAsStateWithLifecycle()
        .let { state -> remember { derivedStateOf { state.value == Link.UP } } }
    // Which cards are expanded. The key is the receive time (unique within the list). Saved across configuration
    // changes, so the list holds it rather than the cards.
    val expanded = rememberSaveable(saver = ExpandedSaver) { mutableStateMapOf<Long, Boolean>() }
    val reachable by viewModel.metadataReachable.collectAsStateWithLifecycle()
    val access by viewModel.metadataAccess.collectAsStateWithLifecycle()
    // No group means no Harvest. Fetching again gives the same result, so do not fetch.
    val servedByGroup = access.servesGroup


    // The first load and the follow-up read after each send. Runs only while this list is shown.
    val loadedOnce by viewModel.harvestLoadedOnce.collectAsStateWithLifecycle()
    // Reconnecting reads again from the newest ([HarvestRepository.load], same as pull-to-refresh). The list returns to
    // the newest page, so the position returns to the top too. Staying at the end would keep the shortened list's end
    // in view, and the signal for loading older entries (the moment the end comes into view) would never come.
    LaunchedEffect(loadedOnce) { if (!loadedOnce) listState.scrollToItem(0) }
    LaunchedEffect(viewModel) { viewModel.followHarvest() }

    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                ?: return@derivedStateOf false
            last >= listState.layoutInfo.totalItemsCount - PREFETCH_DISTANCE
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { nearEnd }
            .distinctUntilChanged()
            .filter { it }
            .collect { viewModel.loadMoreHarvestData() }
    }

    val chrome = rememberCardIcons()
    val locale = rememberDisplayLocale()
    val dateFormat = rememberDateFormat(R.string.date_format, locale)
    val dateFormatSameYear = rememberDateFormat(R.string.record_date_format_same_year, locale)
    val timeFormat = rememberDateFormat(R.string.record_time_format, locale)
    // Group by day, keeping newest first (groupBy keeps first-appearance order). The year is omitted for this year.
    val byDate = remember(entries, dateFormat, dateFormatSameYear) {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        val year = Calendar.getInstance()
        entries.groupBy { entry ->
            year.timeInMillis = entry.timeMillis
            val format = if (year.get(Calendar.YEAR) == thisYear) dateFormatSameYear else dateFormat
            format.format(Date(entry.timeMillis))
        }
    }

    // The position spring is removed only while expanding or collapsing. The push-down when a new card is added is
    // needed, but applied during expand/collapse it chases a moving target and cards slip under the heading.
    var placementAnimated by remember { mutableStateOf(true) }
    var toggleCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(toggleCount) {
        if (toggleCount == 0) return@LaunchedEffect
        delay(ExpandSettleMillis)
        placementAnimated = true
    }
    val onToggled = {
        placementAnimated = false
        toggleCount++
    }
    val placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()

    stretch.follow(listState)
    LazyColumn(state = listState, modifier = modifier, contentPadding = contentPadding, overscrollEffect = stretch.effect) {
        byDate.forEach { (date, sameDay) ->
            stickyHeader(key = date) { DateHeader(date) }
            // Cards from the same day form one group (the same shape and spacing as groups on settings screens).
            itemsIndexed(sameDay, key = { _, entry -> entry.timeMillis }) { index, entry ->
                HarvestCard(
                    shape = ListItemDefaults.segmentedShapes(index = index, count = sameDay.size).shape,
                    entry = entry,
                    time = timeFormat.format(Date(entry.timeMillis)),
                    chrome = chrome,
                    expanded = expanded[entry.timeMillis] == true,
                    onExpandedChange = {
                        onToggled()
                        expanded[entry.timeMillis] = it
                    },
                    modifier = Modifier
                        .animateItem(placementSpec = if (placementAnimated) placementSpec else null)
                        .padding(
                            start = CardMargin,
                            end = CardMargin,
                            top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp,
                            // The gap to the next date heading. Together with the padding above headings, it separates dates.
                            bottom = if (index == sameDay.lastIndex) DayGap else 0.dp,
                        ),
                )
            }
        }
        item {
            // Check loading first. A refresh starts by emptying the list, so checking the count first would flash
            // "Nothing sent yet".
            // The failure shown below cards already read uses the same component as settings screens ([LoadFailedState]).
            when {
                // While an empty state is overlaid, take up space so it can be pulled.
                hidden -> Spacer(Modifier.fillParentMaxSize())
                failure != null -> LoadFailedState(failure.loadFailedHint())
                loading -> if (!refresh.isRefreshing) Footer { Spinner() }
                // While waiting for the route to come up. Show neither "none" nor "failed".
                !loadedOnce -> if (connected) Footer { Spinner() }
                entries.isEmpty() -> Footer { Hint(stringResource(R.string.harvest_empty)) }
                atEnd -> Footer { Hint(stringResource(R.string.harvest_end)) }
            }
        }
    }
}

/** Saves the expanded cards as a LongArray of their receive times. */
private val ExpandedSaver = Saver<SnapshotStateMap<Long, Boolean>, LongArray>(
    save = { map -> map.filterValues { it }.keys.toLongArray() },
    restore = { keys -> mutableStateMapOf<Long, Boolean>().apply { keys.forEach { put(it, true) } } },
)

/**
 * A date heading. The same component as settings screens' section headings ([SectionLabel]); it sticks to the top until
 * pushed off by the next date. It has no action (a list subheader is a dividing label). The background is filled so it
 * does not overlap the text of cards passing under it.
 */
@Composable
private fun DateHeader(date: String) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.pageBackground)) {
        SectionLabel(date, inset = CardMargin + SectionLabelInset, top = DateHeaderTop)
    }
}

/** The padding below one day's group. */
private val DayGap = 8.dp

/** The padding above a date heading. With the padding below ([SectionLabel]'s 8dp), it keeps the sticky height small. */
private val DateHeaderTop = 8.dp

/** The card for one send. Meta information is the category and Content-Type; the position stays even when empty. */
@Composable
private fun HarvestCard(
    entry: HarvestEntry,
    time: String,
    chrome: CardIcons,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val rawTime = entry.timeMillis.toString()
    RecordCard(
        rawTime = rawTime,
        prettyContent = entry.prettyContent,
        contentKey = entry.timeMillis,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        modifier = modifier,
        shape = shape,
        identity = { card ->
            // While expanded, two layers cross-fade with the swipe.
            if (card.expanded) {
                Box {
                    Headline(time, Modifier.graphicsLayer { alpha = 1f - card.rawness() })
                    Headline(rawTime, Modifier.graphicsLayer { alpha = card.rawness() })
                }
            } else {
                Headline(if (card.raw) rawTime else time)
            }
        },
        meta = { card ->
            CompactMeta(
                painter = chrome.category,
                faint = card.faint,
                label = R.string.harvest_desc_category,
                value = entry.category.orEmpty(),
                wrap = card.expanded,
                modifier = Modifier.weight(1f),
            )
            CompactMeta(
                painter = chrome.contentType,
                faint = card.faint,
                label = R.string.harvest_desc_content_type,
                value = entry.contentType,
                wrap = card.expanded,
                modifier = Modifier.weight(1f),
            )
        },
        summary = { pageModifier -> HarvestFields(entry = entry, modifier = pageModifier) },
    )
}

/**
 * A summary of the body. Always shows just four items: battery, location, acceleration and temperature. It is for
 * comparing cards side by side, so items that did not arrive keep their rows with empty values. Keys not picked up are
 * all in the raw JSON shown by swiping horizontally.
 *
 * **Values are shown as received.** No units added, no rounding. Even the same `bat` is a percentage on some models and
 * a step from 1 to 3 on others, which cannot be told from the record alone.
 */
@Composable
private fun HarvestFields(entry: HarvestEntry, modifier: Modifier = Modifier) {
    val empty = stringResource(R.string.value_empty)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val values = entry.fields.toMap()
        fun read(vararg keys: String): List<String> =
            if (keys.any { values[it]?.isNotBlank() == true }) {
                keys.map { values[it] ?: empty }
            } else {
                emptyList()
            }
        IconValueRow(R.drawable.ic_battery_android_full, R.string.sensor_battery, read("bat"))
        IconValueRow(R.drawable.ic_location_on, R.string.sensor_location, read("lat", "lon"))
        IconValueRow(R.drawable.ic_mobile_rotate, R.string.sensor_acceleration, read("x", "y", "z"))
        IconValueRow(R.drawable.ic_thermometer, R.string.sensor_temperature, read("temp"))
    }
}

/** Icons passed to every card. Looked up once in the list rather than once per card. */
@Immutable
private class CardIcons(val category: Painter, val contentType: Painter)

@Composable
private fun rememberCardIcons(): CardIcons {
    val category = painterResource(R.drawable.ic_category)
    val contentType = painterResource(R.drawable.ic_info_outline)
    return remember(category, contentType) { CardIcons(category, contentType) }
}


/** How many entries from the end to start loading more. */
private const val PREFETCH_DISTANCE = 5

/** The expected time for the expand/collapse spring to settle. The position spring is removed only during this. */
private const val ExpandSettleMillis = 700L

/** Short things centered at the bottom of the list (waiting, empty, end). */
@Composable
private fun Footer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(ApartGap), contentAlignment = Alignment.Center) { content() }
}

/**
 * The load state of sent data, in the form passed to [com.olibrauma.dipteracore.ui.common.pageEmpty]. Also shown as
 * loading during a refresh or a reachability recheck (to keep the previous failure until there is a response).
 */
@Composable
internal fun harvestRead(viewModel: HomeViewModel, refresh: HarvestRefresh): EditState {
    val loading by viewModel.harvestLoading.collectAsStateWithLifecycle()
    val error by viewModel.harvestError.collectAsStateWithLifecycle()
    val checking by viewModel.metadataChecking.collectAsStateWithLifecycle()
    return when {
        loading || refresh.isRefreshing || checking -> EditState.Running
        else -> error?.let { EditState.Failure(it) } ?: EditState.Idle
    }
}
