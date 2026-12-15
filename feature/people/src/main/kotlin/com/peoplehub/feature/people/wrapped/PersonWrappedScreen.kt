package com.peoplehub.feature.people.wrapped

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.domain.person.PersonStats
import com.peoplehub.core.ui.components.BarSegment
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.DisplayTitle
import com.peoplehub.core.ui.components.EmptyView
import com.peoplehub.core.ui.components.ErrorView
import com.peoplehub.core.ui.components.FloatingScene
import com.peoplehub.core.ui.components.GlassIconButton
import com.peoplehub.core.ui.components.GoldDivider
import com.peoplehub.core.ui.components.KpiBlock
import com.peoplehub.core.ui.components.KpiRow
import com.peoplehub.core.ui.components.SceneArt
import com.peoplehub.core.ui.components.SegmentBar
import com.peoplehub.core.ui.components.UiStateContent
import com.peoplehub.core.ui.components.VellutoBackground
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.riseIn
import com.peoplehub.core.ui.state.UiState
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.people.R
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

private enum class Slide { FIRST, RHYTHM, WEEK, COMPANY, MOMENTS, SUMMARY }

@Composable
internal fun PersonWrappedScreen(onBack: () -> Unit, viewModel: PersonWrappedViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val story = (state as? UiState.Success)?.data
    val slides = Slide.entries.filter { it != Slide.MOMENTS || story?.stats?.hasOtherMoments == true }
    var selected by rememberSaveable { mutableStateOf(Slide.FIRST) }
    val index = slides.indexOf(selected).coerceAtLeast(0)
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    VellutoBackground(secondGlow = true) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = spacing.heroInset, vertical = spacing.m)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                repeat(if (story?.stats == null) 1 else slides.size) { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(spacing.xxs)
                            .background(if (i <= index) c.accent else c.track, VellutoShapes.Pill),
                    )
                }
            }
            Row(Modifier.padding(top = spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = story?.name ?: stringResource(R.string.detail_stats),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GlassIconButton(VellutoIcons.X, stringResource(R.string.detail_close), onBack)
            }
            UiStateContent(
                state = state,
                emptyContent = {
                    EmptyView(
                        title = stringResource(R.string.wrapped_missing),
                        description = stringResource(R.string.wrapped_missing_hint),
                        icon = VellutoIcons.Users,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    )
                },
                errorContent = { ErrorView(stringResource(R.string.detail_load_error)) },
            ) { data ->
                val stats = data.stats
                if (stats == null) {
                    EmptyView(
                        title = stringResource(R.string.wrapped_empty),
                        description = stringResource(R.string.wrapped_empty_hint),
                        icon = VellutoIcons.ChartNoAxesColumn,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    )
                    return@UiStateContent
                }
                val previous = { selected = slides[(index - 1).coerceAtLeast(0)] }
                val next = { selected = slides[(index + 1).coerceAtMost(slides.lastIndex)] }
                key(slides[index]) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .pointerInput(slides) {
                                    detectTapGestures { if (it.x < size.width / 2f) previous() else next() }
                                }.verticalScroll(rememberScrollState())
                                .padding(vertical = spacing.xl)
                                .riseIn(),
                        verticalArrangement = Arrangement.spacedBy(spacing.xl, Alignment.CenterVertically),
                    ) {
                        StorySlide(slides[index], stats)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(VellutoIcons.ChevronLeft, stringResource(R.string.wrapped_previous), previous, enabled = index > 0)
                    Text(
                        stringResource(R.string.wrapped_position, index + 1, slides.size),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = c.text2,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (index == slides.lastIndex) {
                        GlassIconButton(VellutoIcons.Check, stringResource(R.string.detail_close), onBack)
                    } else {
                        GlassIconButton(VellutoIcons.ChevronRight, stringResource(R.string.wrapped_next), next)
                    }
                }
            }
        }
    }
}

@Composable
private fun StorySlide(slide: Slide, stats: PersonStats) {
    val locale = LocalConfiguration.current.locales[0]
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    val c = PeopleHubTheme.colors
    val days = stats.daysSinceFirst
    when (slide) {
        Slide.FIRST -> {
            FloatingScene(SceneArt.Rings)
            DisplayTitle(stringResource(R.string.wrapped_first))
            Text(date.format(stats.firstDay), style = MaterialTheme.typography.headlineLarge, color = c.text)
            GoldDivider(diamond = true)
            KpiBlock(
                value = days.toString(),
                label = pluralStringResource(R.plurals.wrapped_since, days.toInt()),
                style = PeopleHubTheme.type.kpiLarge,
                valueColor = c.accentText,
            )
        }
        Slide.RHYTHM -> {
            FloatingScene(SceneArt.Hourglass)
            DisplayTitle(stringResource(R.string.wrapped_rhythm))
            val gap = stats.longestGap
            if (gap.days == 0L) {
                Text(stringResource(R.string.wrapped_one_day), style = MaterialTheme.typography.titleMedium, color = c.text)
            } else {
                KpiRow(
                    listOf(
                        number.format(stats.averageDays) to stringResource(R.string.wrapped_average),
                        number.format(stats.medianDays) to stringResource(R.string.wrapped_median),
                    ),
                )
                GoldDivider()
                KpiBlock(gap.days.toString(), stringResource(R.string.wrapped_pause), valueColor = c.accentText)
                Text(stringResource(R.string.wrapped_range, date.format(gap.from), date.format(gap.to)), color = c.text2)
            }
        }
        Slide.WEEK -> {
            DisplayTitle(stringResource(R.string.wrapped_week))
            WeekdayBars(stats)
            GoldDivider()
            CapsLabel(stringResource(R.string.wrapped_record))
            val month = stats.recordMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            Text(month, style = MaterialTheme.typography.displaySmall, color = c.accentText)
            KpiBlock(stats.recordCount.toString(), stringResource(R.string.wrapped_outings))
        }
        Slide.COMPANY -> {
            DisplayTitle(stringResource(R.string.wrapped_company))
            SegmentBar(
                segments = listOf(BarSegment(stats.together.toFloat(), c.accent), BarSegment(stats.groups.toFloat(), c.text2)),
                description = stringResource(R.string.wrapped_split, stats.together, stats.groups),
                height = PeopleHubTheme.spacing.xxl,
            )
            KpiRow(
                listOf(
                    stats.together.toString() to stringResource(R.string.wrapped_together),
                    stats.groups.toString() to stringResource(R.string.wrapped_groups),
                ),
            )
            if (stats.companions.isNotEmpty()) {
                GoldDivider()
                CapsLabel(stringResource(R.string.wrapped_friends))
                stats.companions.forEach { Text(it, style = MaterialTheme.typography.headlineLarge, color = c.text) }
            }
        }
        Slide.MOMENTS -> {
            FloatingScene(SceneArt.Gift)
            DisplayTitle(stringResource(R.string.wrapped_moments))
            KpiBlock(stats.events.toString(), stringResource(R.string.wrapped_events))
            KpiBlock(stats.remindersDone.toString(), stringResource(R.string.wrapped_reminders))
            KpiBlock(stats.answers.toString(), stringResource(R.string.wrapped_answers))
        }
        Slide.SUMMARY -> {
            DisplayTitle(stringResource(R.string.wrapped_summary))
            KpiBlock(
                value = stats.total.toString(),
                label = stringResource(R.string.wrapped_outings),
                style = PeopleHubTheme.type.kpiHero,
                valueColor = c.accentText,
            )
            GoldDivider(diamond = true)
            stats.hours?.let { KpiBlock(number.format(it), stringResource(R.string.wrapped_hours)) }
            if (stats.longestGap.days > 0) KpiBlock(number.format(stats.averageDays), stringResource(R.string.wrapped_average))
            KpiBlock(stats.groups.toString(), stringResource(R.string.wrapped_groups))
        }
    }
}

@Composable
private fun WeekdayBars(stats: PersonStats) {
    val locale = LocalConfiguration.current.locales[0]
    val spacing = PeopleHubTheme.spacing
    val c = PeopleHubTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        DayOfWeek.values().forEach { day ->
            val count = stats.weekdays[day] ?: 0
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s),
            ) {
                Text(
                    day.getDisplayName(TextStyle.SHORT, locale),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.text,
                )
                SegmentBar(
                    segments =
                        listOf(
                            BarSegment(count.toFloat(), c.accent),
                            BarSegment((stats.peakWeekdayCount - count).toFloat(), c.track),
                        ),
                    description = stringResource(R.string.wrapped_day_count, day.getDisplayName(TextStyle.FULL, locale), count),
                    modifier = Modifier.weight(4f),
                    height = spacing.ml,
                )
                Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = c.text)
            }
        }
    }
}
