// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.tasta.ExcludedWords
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference

private sealed interface ExRow
private data object ExControls : ExRow
private data class ExHeader(val res: Int) : ExRow
private data class ExWord(val word: String, val entry: ExcludedWords.Entry) : ExRow
private data class ExPending(val word: String, val count: Int) : ExRow
private data class ExKept(val word: String, val entry: ExcludedWords.Kept) : ExRow
private data object ExEmpty : ExRow

/** Settings > Text correction > Kept and excluded words */
@Composable
fun ExcludedWordsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    ExcludedWords.init(ctx)
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l = { version++ ; Unit }
        ExcludedWords.addListener(l)
        onDispose { ExcludedWords.removeListener(l) }
    }
    var selected: ExRow? by remember { mutableStateOf(null) }
    var showAdd by remember { mutableStateOf(false) }

    SearchScreen(
        onClickBack = onClickBack,
        title = { Text(stringResource(R.string.tasta_excluded_words)) },
        filteredItems = { term ->
            if (version < 0) return@SearchScreen emptyList<ExRow>() // read version so the list refreshes
            val excluded = ExcludedWords.all().map { ExWord(it.key, it.value) }
            val pending = ExcludedWords.pending().map { ExPending(it.key, it.value) }
            val kept = ExcludedWords.kept().map { ExKept(it.key, it.value) }
            if (term.isNotEmpty())
                return@SearchScreen kept.filter { it.word.contains(term, true) } +
                        pending.filter { it.word.contains(term, true) } +
                        excluded.filter { it.word.contains(term, true) }
            buildList {
                add(ExControls)
                if (kept.isNotEmpty()) {
                    add(ExHeader(R.string.tasta_kept_words_list))
                    addAll(kept)
                }
                if (pending.isNotEmpty()) {
                    add(ExHeader(R.string.tasta_excluded_words_pending))
                    addAll(pending)
                }
                add(ExHeader(R.string.tasta_excluded_words_list))
                if (excluded.isEmpty()) add(ExEmpty) else addAll(excluded)
            }
        },
        itemContent = { row ->
            when (row) {
                ExControls -> Column {
                    Text(
                        stringResource(R.string.tasta_excluded_words_explanation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    SwitchPreference(
                        name = stringResource(R.string.tasta_learn_from_undo),
                        key = ExcludedWords.PREF_LEARN_FROM_UNDO,
                        default = ExcludedWords.DEFAULT_LEARN_FROM_UNDO,
                        description = stringResource(R.string.tasta_learn_from_undo_summary)
                    )
                    SliderPreference(
                        name = stringResource(R.string.tasta_undo_threshold),
                        key = ExcludedWords.PREF_UNDO_THRESHOLD,
                        default = ExcludedWords.DEFAULT_UNDO_THRESHOLD,
                        range = 1f..10f,
                        stepSize = 1,
                        description = { pluralStringResource(R.plurals.tasta_undo_times, it, it) },
                    )
                }
                is ExHeader -> PreferenceCategory(stringResource(row.res))
                ExEmpty -> Text(
                    stringResource(R.string.tasta_excluded_words_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                is ExKept -> WordLine(row.word, row.entry.correctedTo?.let {
                    pluralStringResource(R.plurals.tasta_kept_reason, row.entry.count, row.entry.count, it)
                } ?: stringResource(R.string.tasta_kept_manual)) { selected = row }
                is ExWord -> WordLine(row.word, when (row.entry.reason) {
                    ExcludedWords.REASON_REMOVED -> stringResource(R.string.tasta_reason_removed)
                    else -> stringResource(R.string.tasta_reason_manual)
                }) { selected = row }
                is ExPending -> WordLine(row.word,
                    pluralStringResource(R.plurals.tasta_pending_undone, row.count, row.count, ExcludedWords.threshold(ctx))
                ) { selected = row }
            }
        }
    )
    ExtendedFloatingActionButton(
        onClick = { showAdd = true },
        text = { Text(stringResource(R.string.tasta_exclude_word)) },
        icon = { Icon(painter = painterResource(R.drawable.ic_edit), null) },
        modifier = Modifier.wrapContentSize(Alignment.BottomEnd).padding(all = 12.dp).then(Modifier.safeDrawingPadding())
    )
    when (val row = selected) {
        is ExWord -> ConfirmationDialog(
            onDismissRequest = { selected = null },
            onConfirmed = { ExcludedWords.remove(ctx, row.word) },
            confirmButtonText = stringResource(R.string.tasta_allow_again),
            content = { Text(stringResource(R.string.tasta_allow_again_question, row.word)) }
        )
        is ExPending -> ConfirmationDialog(
            onDismissRequest = { selected = null },
            onConfirmed = { ExcludedWords.keep(ctx, row.word) },
            confirmButtonText = stringResource(R.string.tasta_keep_now),
            neutralButtonText = stringResource(R.string.tasta_reset_count),
            onNeutral = { ExcludedWords.forgetPending(ctx, row.word) },
            content = { Text(row.word) }
        )
        is ExKept -> ConfirmationDialog(
            onDismissRequest = { selected = null },
            onConfirmed = { ExcludedWords.unkeep(ctx, row.word) },
            confirmButtonText = stringResource(R.string.tasta_correct_again),
            content = { Text(stringResource(R.string.tasta_correct_again_question, row.word)) }
        )
        else -> {}
    }
    if (showAdd) {
        TextInputDialog(
            onDismissRequest = { showAdd = false },
            onConfirmed = { ExcludedWords.add(ctx, it, ExcludedWords.REASON_MANUAL) },
            title = { Text(stringResource(R.string.tasta_exclude_word)) },
            checkTextValid = { it.isNotBlank() && !it.trim().contains(' ') }
        )
    }
}

@Composable
private fun WordLine(word: String, details: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 16.dp)
    ) {
        Column {
            Text(word, style = MaterialTheme.typography.bodyLarge)
            Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
