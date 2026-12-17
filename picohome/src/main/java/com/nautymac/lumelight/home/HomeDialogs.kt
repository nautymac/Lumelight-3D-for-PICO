package com.nautymac.lumelight.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.windows.AlertDialog

/** Whatever the app has to ask: one of a list, a few lines to fill in, a yes, or nothing at all. */
@Composable
internal fun HomeDialogWindow(dialog: HomeDialog, dismiss: () -> Unit) {
    val values = remember(dialog) { mutableStateListOf(*dialog.fields.map { it.value }.toTypedArray()) }
    AlertDialog(
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
        onDismissRequest = dismiss,
        title = { Text(dialog.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        content = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (dialog.message.isNotEmpty()) {
                    Text(
                        dialog.message,
                        style = PicoTheme.typography.bodyMediumMultiline,
                        modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    )
                }
                if (dialog.options.isNotEmpty()) {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(dialog.options) { index, option ->
                            ListItem(
                                modifier =
                                    Modifier.fillMaxWidth().clickable {
                                        // Closed first: choosing often opens the next question.
                                        dismiss()
                                        dialog.choice?.onChosen(index)
                                    },
                                headlineContent = {
                                    Text(option, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                },
                                trailingContent = {
                                    if (index == dialog.selected) {
                                        Icon(
                                            painterResource(com.nautymac.picostereo.R.drawable.picostereo_check),
                                            contentDescription = null,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
                dialog.fields.forEachIndexed { index, field ->
                    TextField(
                        value = values[index],
                        onValueChange = { values[index] = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(field.hint) },
                        keyboardOptions =
                            if (field.number) KeyboardOptions(keyboardType = KeyboardType.Number)
                            // The keyboard would come up in the language typed last.
                            else KeyboardOptions(keyboardType = KeyboardType.Uri, hintLocales = LocaleList("en")),
                    )
                }
            }
        },
        buttons = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = dismiss,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Regular,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillSecondary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                ) {
                    val readOnly = dialog.confirm == null && dialog.options.isEmpty()
                    Text(stringResource(if (readOnly) R.string.home_close else R.string.home_cancel))
                }
                dialog.confirm?.let { label ->
                    Button(
                        onClick = {
                            dismiss()
                            dialog.answer?.onAnswered(values.toTypedArray())
                        },
                        modifier = Modifier.weight(1f),
                        size = ButtonDefaults.Regular,
                    ) {
                        Text(label)
                    }
                }
            }
        },
    )
}
