package com.manny0730.dango.ui.watchlist

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.AniListScoreFormat
import com.manny0730.dango.data.list.DateOverride
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WATCHLIST_TAB_ORDER
import com.manny0730.dango.data.list.WatchDateRules
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.theme.DangoTheme
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class QuickEditDateField {
    STARTED,
    FINISHED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEditSheet(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode,
    aniListScoreFormat: AniListScoreFormat,
    onDismiss: () -> Unit,
    onSave: (
        status: UnifiedWatchStatus,
        progress: Int,
        progressVolumes: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        startedAtOverride: DateOverride,
        completedAtOverride: DateOverride,
    ) -> Unit,
    onDelete: () -> Unit,
    onOpenLinkSettings: () -> Unit,
    draft: QuickEditDraft? = null,
    autoStampDates: Boolean = true,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        QuickEditSheetContent(
            item = item,
            mode = mode,
            aniListScoreFormat = aniListScoreFormat,
            draft = draft,
            autoStampDates = autoStampDates,
            onSave = onSave,
            onDelete = onDelete,
            onOpenLinkSettings = onOpenLinkSettings,
        )
        Spacer(
            modifier = Modifier.windowInsetsBottomHeight(
                WindowInsets.navigationBars.union(WindowInsets.ime),
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickEditSheetContent(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode,
    aniListScoreFormat: AniListScoreFormat,
    onSave: (
        status: UnifiedWatchStatus,
        progress: Int,
        progressVolumes: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        startedAtOverride: DateOverride,
        completedAtOverride: DateOverride,
    ) -> Unit,
    onDelete: () -> Unit,
    onOpenLinkSettings: () -> Unit,
    modifier: Modifier = Modifier,
    draft: QuickEditDraft? = null,
    autoStampDates: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val todayIso = remember { LocalDate.now().toString() }

    var selectedStatus by remember(item.groupId, draft) {
        mutableStateOf(draft?.initialStatus ?: item.effectiveStatus)
    }
    var progress by remember(item.groupId, draft) {
        mutableIntStateOf(draft?.initialProgress ?: item.effectiveProgress)
    }
    var progressVolumes by remember(item.groupId, draft) {
        mutableIntStateOf(item.effectiveProgressVolumes)
    }
    var scoreNormalized by remember(item.groupId, draft) {
        mutableDoubleStateOf(item.effectiveScoreNormalized10)
    }
    var isRewatching by remember(item.groupId, draft) {
        mutableStateOf(draft?.initialIsRewatching ?: item.effectiveIsRewatching)
    }
    var startedAtIso by remember(item.groupId, draft) {
        mutableStateOf(draft?.initialStartedAtIso ?: item.effectiveStartedAtIso)
    }
    var completedAtIso by remember(item.groupId, draft) {
        mutableStateOf(draft?.initialCompletedAtIso ?: item.effectiveCompletedAtIso)
    }
    var startedAtOverride by remember(item.groupId, draft) {
        mutableStateOf<DateOverride>(DateOverride.Auto)
    }
    var completedAtOverride by remember(item.groupId, draft) {
        mutableStateOf<DateOverride>(DateOverride.Auto)
    }
    var activeDatePickerField by remember(item.groupId, draft) {
        mutableStateOf<QuickEditDateField?>(null)
    }
    var confirmRemove by remember(item.groupId, draft) { mutableStateOf(false) }

    val statusChipScrollState = rememberScrollState()
    LaunchedEffect(item.groupId, draft) {
        if (selectedStatus == UnifiedWatchStatus.COMPLETED || selectedStatus == UnifiedWatchStatus.DROPPED) {
            statusChipScrollState.scrollTo(statusChipScrollState.maxValue)
        }
    }

    val maxUnits = item.effectiveTotalEpisodes
    val maxVolumes = item.effectiveTotalVolumes
    val allowHalfSteps = mode != WatchlistMode.MAL_ONLY &&
        (aniListScoreFormat == AniListScoreFormat.POINT_10_DECIMAL ||
            aniListScoreFormat == AniListScoreFormat.POINT_100)

    val sourceReadout = when {
        item.isLinkedAcrossProviders -> stringResource(R.string.quick_edit_source_both)
        item.malParts.isNotEmpty() -> stringResource(R.string.provider_mal_name)
        else -> stringResource(R.string.provider_anilist_name)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Compact header: poster + title + source readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimePosterThumbnail(
                coverUrl = item.coverUrl,
                title = item.displayTitle,
                modifier = Modifier
                    .width(42.dp)
                    .aspectRatio(2f / 3f),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sourceReadout,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Compact single-row horizontal status chips
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.quick_edit_status_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(statusChipScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WATCHLIST_TAB_ORDER.forEach { status ->
                    val selected = selectedStatus == status
                    val label = WatchlistDisplayHelpers.statusDisplayLabel(
                        status = status,
                        mode = mode,
                        mediaTypeKind = item.mediaTypeKind,
                    )
                    FilterChip(
                        selected = selected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedStatus = status
                            if (status == UnifiedWatchStatus.COMPLETED) {
                                if (maxUnits != null) {
                                    progress = maxUnits
                                }
                                isRewatching = false
                                if (autoStampDates) {
                                    if (completedAtIso == null && completedAtOverride !is DateOverride.Clear) {
                                        completedAtIso = todayIso
                                    }
                                    if (startedAtIso == null && startedAtOverride !is DateOverride.Clear) {
                                        startedAtIso = todayIso
                                    }
                                }
                            } else {
                                if (status != UnifiedWatchStatus.WATCHING) {
                                    isRewatching = false
                                }
                                if (autoStampDates &&
                                    status == UnifiedWatchStatus.WATCHING &&
                                    !isRewatching &&
                                    item.effectiveStatus == UnifiedWatchStatus.PLAN_TO_WATCH &&
                                    startedAtIso == null &&
                                    startedAtOverride !is DateOverride.Clear
                                ) {
                                    startedAtIso = todayIso
                                }
                            }
                        },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            if (selectedStatus == UnifiedWatchStatus.WATCHING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            if (isManga) {
                                R.string.quick_edit_rereading_label
                            } else {
                                R.string.quick_edit_rewatching_label
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = isRewatching,
                        onCheckedChange = { isRewatching = it },
                    )
                }
            }
        }

        // Sleek outlined progress stepper (`- [ 12 / 25 ] +`)
        OutlinedProgressStepper(
            label = stringResource(
                if (isManga) R.string.quick_edit_chapters_label else R.string.quick_edit_episodes_label,
            ),
            value = progress,
            maxValue = maxUnits,
            decrementCd = stringResource(R.string.quick_edit_decrement_cd),
            incrementCd = stringResource(R.string.quick_edit_increment_cd),
            onDecrement = {
                if (progress > 0) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    progress -= 1
                }
            },
            onIncrement = {
                if (maxUnits == null || progress < maxUnits) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    progress += 1
                }
            },
            onSetMax = {
                if (maxUnits != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    progress = maxUnits
                }
            },
        )

        // Optional Volumes stepper for Manga
        if (isManga) {
            OutlinedProgressStepper(
                label = stringResource(R.string.quick_edit_volumes_label),
                value = progressVolumes,
                maxValue = maxVolumes,
                decrementCd = stringResource(R.string.quick_edit_decrement_volume_cd),
                incrementCd = stringResource(R.string.quick_edit_increment_volume_cd),
                onDecrement = {
                    if (progressVolumes > 0) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        progressVolumes -= 1
                    }
                },
                onIncrement = {
                    if (maxVolumes == null || progressVolumes < maxVolumes) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        progressVolumes += 1
                    }
                },
                onSetMax = {
                    if (maxVolumes != null) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        progressVolumes = maxVolumes
                    }
                },
            )
        }

        // Sleek outlined Score slider box with numeric readout
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.quick_edit_score_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (scoreNormalized > 0.0) {
                    TextButton(
                        onClick = { scoreNormalized = 0.0 },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_clear),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Slider(
                        value = scoreNormalized.toFloat(),
                        onValueChange = { raw ->
                            val snapped = if (allowHalfSteps) {
                                (raw * 2f).roundToInt() / 2.0
                            } else {
                                raw.roundToInt().toDouble()
                            }
                            if (snapped != scoreNormalized) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scoreNormalized = snapped
                            }
                        },
                        valueRange = 0f..10f,
                        steps = if (allowHalfSteps) 19 else 9,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatScoreDisplay(scoreNormalized)
                            ?: stringResource(R.string.quick_edit_score_unrated),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }

        // Restrained Start & Finish date row
        QuickEditDatesRow(
            startedAtIso = startedAtIso,
            completedAtIso = completedAtIso,
            onEditStarted = { activeDatePickerField = QuickEditDateField.STARTED },
            onEditFinished = { activeDatePickerField = QuickEditDateField.FINISHED },
        )

        // Merged Mode sync & link row
        if (mode == WatchlistMode.MERGED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val summary = item.mismatch?.let {
                        formatMismatchInlineSummary(it, item.mediaTypeKind, mode)
                    } ?: stringResource(
                        R.string.quick_edit_link_summary,
                        item.malParts.size,
                        item.anilistParts.size,
                    )
                    Text(
                        text = stringResource(R.string.quick_edit_link_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.mismatch != null) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                TextButton(
                    onClick = onOpenLinkSettings,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.quick_edit_link_action),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Compact bottom bar (`Remove` on left, `Save` on right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (confirmRemove) {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(text = stringResource(R.string.quick_edit_confirm_remove))
                }
            } else {
                TextButton(
                    onClick = { confirmRemove = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = stringResource(R.string.action_remove))
                }
            }

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSave(
                        selectedStatus,
                        progress,
                        progressVolumes,
                        scoreNormalized,
                        isRewatching,
                        startedAtOverride,
                        completedAtOverride,
                    )
                },
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        }
    }

    val pickerField = activeDatePickerField
    if (pickerField != null) {
        val currentIso = when (pickerField) {
            QuickEditDateField.STARTED -> startedAtIso
            QuickEditDateField.FINISHED -> completedAtIso
        }
        val initialMillis = remember(pickerField, currentIso, todayIso) {
            WatchDateRules.isoToDatePickerUtcMillis(currentIso)
                ?: WatchDateRules.isoToDatePickerUtcMillis(todayIso)
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { activeDatePickerField = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chosenIso = WatchDateRules.datePickerUtcMillisToIso(
                            datePickerState.selectedDateMillis,
                        )
                        if (chosenIso != null) {
                            when (pickerField) {
                                QuickEditDateField.STARTED -> {
                                    startedAtIso = chosenIso
                                    startedAtOverride = DateOverride.Set(chosenIso)
                                }

                                QuickEditDateField.FINISHED -> {
                                    completedAtIso = chosenIso
                                    completedAtOverride = DateOverride.Set(chosenIso)
                                }
                            }
                        }
                        activeDatePickerField = null
                    },
                ) {
                    Text(text = stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (currentIso != null) {
                        TextButton(
                            onClick = {
                                when (pickerField) {
                                    QuickEditDateField.STARTED -> {
                                        startedAtIso = null
                                        startedAtOverride = DateOverride.Clear
                                    }

                                    QuickEditDateField.FINISHED -> {
                                        completedAtIso = null
                                        completedAtOverride = DateOverride.Clear
                                    }
                                }
                                activeDatePickerField = null
                            },
                        ) {
                            Text(text = stringResource(R.string.action_clear))
                        }
                    }
                    TextButton(onClick = { activeDatePickerField = null }) {
                        Text(text = stringResource(R.string.action_cancel))
                    }
                }
            },
        ) {
            DatePicker(
                state = datePickerState,
                title = {
                    Text(
                        text = stringResource(
                            when (pickerField) {
                                QuickEditDateField.STARTED -> R.string.quick_edit_pick_started_title
                                QuickEditDateField.FINISHED -> R.string.quick_edit_pick_finished_title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun QuickEditDatesRow(
    startedAtIso: String?,
    completedAtIso: String?,
    onEditStarted: () -> Unit,
    onEditFinished: () -> Unit,
) {
    val startedDisplay = remember(startedAtIso) {
        WatchDateRules.formatDisplayDate(startedAtIso)
    } ?: stringResource(R.string.quick_edit_date_not_set)
    val finishedDisplay = remember(completedAtIso) {
        WatchDateRules.formatDisplayDate(completedAtIso)
    } ?: stringResource(R.string.quick_edit_date_not_set)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickEditDateCell(
            label = stringResource(R.string.quick_edit_started_label),
            value = startedDisplay,
            isSet = startedAtIso != null,
            onClick = onEditStarted,
            modifier = Modifier.weight(1f),
        )
        QuickEditDateCell(
            label = stringResource(R.string.quick_edit_finished_label),
            value = finishedDisplay,
            isSet = completedAtIso != null,
            onClick = onEditFinished,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickEditDateCell(
    label: String,
    value: String,
    isSet: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                tint = if (isSet) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isSet) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OutlinedProgressStepper(
    label: String,
    value: Int,
    maxValue: Int?,
    decrementCd: String,
    incrementCd: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onSetMax: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (maxValue != null && value < maxValue) {
                TextButton(
                    onClick = onSetMax,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.quick_edit_units_max, maxValue),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDecrement,
                    enabled = value > 0,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = decrementCd,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "$value / ${maxValue?.toString() ?: "?"}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onIncrement,
                    enabled = maxValue == null || value < maxValue,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = incrementCd,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "Quick Edit Manga Light", showBackground = true)
@Preview(
    name = "Quick Edit Manga Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun QuickEditPreview() {
    val sampleEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.MANGA,
        providerMediaId = 2L,
        idMal = 2L,
        titleRomaji = "Berserk",
        totalEpisodes = 376,
        totalVolumes = 42,
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 120,
        progressVolumes = 14,
        scoreRaw = 9.0,
        scoreNormalized10 = 9.0,
    )
    val item = ReconciledWatchlistItem(
        groupId = "auto:MANGA:mal:2",
        mediaTypeKind = MediaTypeKind.MANGA,
        displayTitle = "Berserk",
        coverUrl = null,
        effectiveStatus = UnifiedWatchStatus.WATCHING,
        effectiveProgress = 120,
        effectiveTotalEpisodes = 376,
        effectiveProgressVolumes = 14,
        effectiveTotalVolumes = 42,
        effectiveScoreNormalized10 = 9.0,
        effectiveIsRewatching = false,
        updatedAtEpochSec = 100L,
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = listOf(LinkedProviderPart(sampleEntry)),
        anilistParts = listOf(LinkedProviderPart(sampleEntry.copy(provider = AuthProvider.ANILIST))),
        mismatch = null,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            QuickEditSheetContent(
                item = item,
                mode = WatchlistMode.MERGED,
                aniListScoreFormat = AniListScoreFormat.POINT_10_DECIMAL,
                onSave = { _, _, _, _, _, _, _ -> },
                onDelete = {},
                onOpenLinkSettings = {},
            )
        }
    }
}
