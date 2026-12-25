package com.aistra.hail.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aistra.hail.R
import com.aistra.hail.app.BackupApp
import com.aistra.hail.app.BackupData
import com.aistra.hail.utils.WebDavUrl

@Composable
fun RestoreAppsDialog(
    data: BackupData,
    current: List<BackupApp>,
    installed: Set<String>,
    labels: Map<String, String>,
    onConfirm: (Set<String>, Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val (newApps, conflicts) = remember(data, current) {
        BackupData.Logic.classify(current, data.apps)
    }
    val selected = remember {
        mutableStateMapOf<String, Boolean>().apply {
            newApps.forEach { this[it.packageName] = true }
        }
    }
    val adoptBackup = remember {
        mutableStateMapOf<String, Boolean>().apply {
            conflicts.forEach { this[it.packageName] = false }
        }
    }
    val chosenNew = selected.filterValues { it }.keys
    val chosenConflicts = adoptBackup.filterValues { it }.keys
    val missing = BackupData.Logic.missingCount(
        newApps.filter { it.packageName in chosenNew }, installed
    )
    var allSelected by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_restore_apps), fontSize = MaterialTheme.typography.titleMedium.fontSize) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.msg_restore_merge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (missing > 0) pluralStringResource(R.plurals.msg_missing_apps, missing, missing.toString())
                    else stringResource(R.string.msg_no_missing_apps),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missing > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.msg_restore_summary,
                        chosenNew.size.toString(), chosenConflicts.size.toString()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    if (conflicts.isNotEmpty()) {
                        item(key = "header_conflicts") {
                            Text(
                                text = stringResource(R.string.title_conflict_apps, conflicts.size.toString()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        items(conflicts, key = { "conflict_" + it.packageName }) { conflict ->
                            val useBackup = adoptBackup[conflict.packageName] ?: false
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = labels[conflict.packageName] ?: conflict.packageName,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = conflict.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.label_local_mode, modeLabel(conflict.localMode))
                                            + " → " + stringResource(R.string.label_backup_mode, modeLabel(conflict.backupMode)),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        adoptBackup[conflict.packageName] = !useBackup
                                    }) {
                                        Text(
                                            text = stringResource(
                                                if (useBackup) R.string.action_use_backup
                                                else R.string.action_keep_local
                                            ),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                    BackupData.Logic.group(newApps).forEach { (mode, apps) ->
                        item(key = "header_$mode") {
                            Text(
                                text = modeLabel(mode) + " · " + apps.size,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        items(apps, key = { it.packageName }) { app ->
                            val isInstalled = app.packageName in installed
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected[app.packageName] = !(selected[app.packageName] ?: false)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selected[app.packageName] ?: false,
                                    onCheckedChange = { selected[app.packageName] = it }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = labels[app.packageName] ?: app.packageName,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isInstalled) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.label_not_installed),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                    if (conflicts.isEmpty() && newApps.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = stringResource(R.string.msg_no_new_apps),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(chosenNew, chosenConflicts) }) {
                Text(stringResource(R.string.action_restore, (chosenNew.size + chosenConflicts.size).toString()))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    allSelected = !allSelected
                    newApps.forEach { selected[it.packageName] = allSelected }
                }) {
                    Text(stringResource(if (allSelected) R.string.action_deselect else R.string.action_select_all))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        }
    )
}

@Composable
private fun modeLabel(mode: String): String = when (mode) {
    com.aistra.hail.app.HailData.STOP -> stringResource(R.string.label_mode_stop)
    com.aistra.hail.app.HailData.DISABLE -> stringResource(R.string.label_mode_disable)
    com.aistra.hail.app.HailData.HIDE -> stringResource(R.string.label_mode_hide)
    com.aistra.hail.app.HailData.SUSPEND -> stringResource(R.string.label_mode_suspend)
    else -> stringResource(R.string.label_mode_all)
}

@Composable
fun WebDavSettingsDialog(
    initialServer: String,
    initialDirectory: String,
    initialFileName: String,
    initialUserAgent: String,
    initialUser: String,
    initialPassword: String,
    credentialUnavailable: Boolean,
    saving: Boolean,
    onSave: (String, String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var server by remember { mutableStateOf(initialServer) }
    var directory by remember { mutableStateOf(initialDirectory) }
    var fileName by remember { mutableStateOf(initialFileName) }
    var userAgent by remember { mutableStateOf(initialUserAgent) }
    var user by remember { mutableStateOf(initialUser) }
    var password by remember { mutableStateOf(initialPassword) }
    var invalidServer by remember { mutableStateOf(false) }
    var invalidFileName by remember { mutableStateOf(false) }
    val previewUrl = remember(server, directory, fileName) {
        runCatching {
            if (!WebDavUrl.isValid(server) || !WebDavUrl.isValidFileName(fileName)) return@runCatching null
            WebDavUrl.readable(WebDavUrl.buildFileUrl(server, directory, fileName))
        }.getOrNull()
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.action_webdav_settings)) },
        text = {
            Column {
                if (credentialUnavailable) {
                    Text(
                        text = stringResource(R.string.msg_webdav_credentials_unavailable),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = server, onValueChange = {
                        server = it
                        invalidServer = false
                    },
                    label = { Text(stringResource(R.string.webdav_server)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = invalidServer,
                    supportingText = if (invalidServer) {
                        { Text(stringResource(R.string.msg_webdav_invalid_url)) }
                    } else null
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = directory, onValueChange = { directory = it },
                    label = { Text(stringResource(R.string.webdav_directory)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = fileName, onValueChange = {
                        fileName = it
                        invalidFileName = false
                    },
                    label = { Text(stringResource(R.string.webdav_file_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = invalidFileName,
                    supportingText = if (invalidFileName) {
                        { Text(stringResource(R.string.msg_webdav_invalid_file)) }
                    } else null
                )
                Spacer(Modifier.height(8.dp))
                if (previewUrl != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.webdav_final_url),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = previewUrl,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.webdav_user_agent),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = userAgent == com.aistra.hail.app.HailData.WEBDAV_UA_ZOTERO8,
                        onClick = {
                            userAgent = if (userAgent == com.aistra.hail.app.HailData.WEBDAV_UA_ZOTERO8)
                                com.aistra.hail.app.HailData.WEBDAV_UA_DEFAULT
                            else com.aistra.hail.app.HailData.WEBDAV_UA_ZOTERO8
                        },
                        label = { Text(stringResource(R.string.webdav_ua_zotero8)) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = user, onValueChange = { user = it },
                    label = { Text(stringResource(R.string.webdav_user)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text(stringResource(R.string.webdav_password)) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    val trimmedServer = server.trim()
                    val trimmedFileName = fileName.trim()
                    invalidServer = !WebDavUrl.isValid(trimmedServer)
                    invalidFileName = !WebDavUrl.isValidFileName(trimmedFileName)
                    if (!invalidServer && !invalidFileName) {
                        onSave(
                            trimmedServer,
                            directory.trim(),
                            trimmedFileName,
                            userAgent,
                            user.trim(),
                            password
                        )
                    }
                }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
