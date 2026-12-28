/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.Deletion
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.imagefolder.FolderContents
import io.github.rastislavpapp.paperrescue.imagefolder.ImageCollection

/** The last used collection is first. Without any collection, this goes straight to naming a new one. */
@Composable
fun ChooseCollectionDialog(
    @StringRes title: Int,
    contents: FolderContents,
    collections: List<ImageCollection>,
    onChoose: (id: String) -> Unit,
    onNew: (name: String) -> Unit,
    onCancel: () -> Unit
) {
    var naming by rememberSaveable { mutableStateOf(collections.isEmpty()) }
    if (naming) {
        NameDialog(R.string.new_collection, R.string.create, onDone = onNew, onCancel = onCancel)
        return
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(title)) },
        text = {
            LazyColumn {
                items(collections, key = { it.id }) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onChoose(it.id) }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(contents.coverOf(it))
                        Text(it.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { naming = true }) { Text(stringResource(R.string.new_collection)) }
        },
        dismissButton = { CancelButton(onCancel) }
    )
}

@Composable
fun NameDialog(
    @StringRes title: Int,
    @StringRes confirm: Int,
    current: String = "",
    onDone: (String) -> Unit,
    onCancel: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.collection_name)) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text(stringResource(confirm)) }
        },
        dismissButton = { CancelButton(onCancel) }
    )
}

@Composable
fun DeleteCollectionDialog(name: String, onDelete: () -> Unit, onCancel: () -> Unit) = DeleteDialog(
    title = stringResource(R.string.delete_collection_question, name),
    explanation = listOf(stringResource(R.string.delete_collection_explanation)),
    onDelete = onDelete,
    onCancel = onCancel
)

@Composable
fun DeleteImagesDialog(
    deletion: Deletion,
    onDeleteOriginals: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) = DeleteDialog(
    title = pluralStringResource(R.plurals.delete_images_question, deletion.images.size, deletion.images.size),
    explanation = listOfNotNull(
        stringResource(R.string.delete_images_explanation),
        if (deletion.collections.isEmpty()) null else {
            stringResource(R.string.delete_images_collections, deletion.collections.joinToString())
        }
    ),
    onDelete = onDelete,
    onCancel = onCancel
) {
    if (deletion.originals.isNotEmpty()) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(deletion.withOriginals, role = Role.Checkbox, onValueChange = onDeleteOriginals)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = deletion.withOriginals, onCheckedChange = null)
            Text(stringResource(R.string.delete_originals_too))
        }
    }
}

/** Asks whether to print although [unreadable] images cannot be read. */
@Composable
fun PrintTheRestDialog(unreadable: Int, onPrint: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(pluralStringResource(R.plurals.print_unreadable, unreadable, unreadable)) },
        text = { Text(stringResource(R.string.print_the_rest_question)) },
        confirmButton = { TextButton(onClick = onPrint) { Text(stringResource(R.string.print)) } },
        dismissButton = { CancelButton(onCancel) }
    )
}

@Composable
private fun DeleteDialog(
    title: String,
    explanation: List<String>,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    options: @Composable () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                explanation.forEach { Text(it) }
                options()
            }
        },
        confirmButton = { TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) } },
        dismissButton = { CancelButton(onCancel) }
    )
}

@Composable
private fun CancelButton(onCancel: () -> Unit) {
    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
}
