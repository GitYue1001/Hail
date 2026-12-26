package com.aistra.hail.ui.settings

import android.Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.DocumentsContract
import android.view.*
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.BackupApp
import com.aistra.hail.app.BackupData
import com.aistra.hail.app.BackupTag
import com.aistra.hail.app.HailApi
import com.aistra.hail.app.HailData
import com.aistra.hail.databinding.DialogInputBinding
import com.aistra.hail.ui.main.MainActivity
import com.aistra.hail.ui.main.MainFragment
import com.aistra.hail.ui.theme.AppTheme
import com.aistra.hail.utils.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textview.MaterialTextView
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.compose.preference.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import rikka.shizuku.Shizuku

private data class RestoreUiState(
    val data: BackupData,
    val current: List<BackupApp>,
    val installed: Set<String>,
    val labels: Map<String, String>
)

private data class WebDavDialogState(
    val server: String,
    val directory: String,
    val fileName: String,
    val userAgent: String,
    val user: String,
    val password: String,
    val credentialUnavailable: Boolean
)

private class OpenBackupDocument : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
            .apply {
                if (input != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, input)
                }
            }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

class SettingsFragment : MainFragment(), MenuProvider {
    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var backupFolderRevision by mutableStateOf(0)
    private val chooseBackupFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        val result = runCatching { LocalBackupStore.takeAccess(uri) }
        if (result.isFailure) {
            result.exceptionOrNull()?.let(HLog::e)
            HUI.showToast(R.string.msg_backup_folder_permission_failed, true)
            return@registerForActivityResult
        }
        HailData.localBackupFolder = uri.toString()
        HailData.localBackupFolderName = runCatching { LocalBackupStore.displayName(uri) }
            .getOrNull().orEmpty()
        backupFolderRevision++
    }
    private val createBackup = registerForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val json = buildBackupJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    requireActivity().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Output stream unavailable")
                }.isSuccess
            }
            HUI.showToast(if (ok) R.string.msg_backup_success else R.string.operation_failed, "Backup", true)
        }
    }
    private val openBackup = registerForActivityResult(OpenBackupDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    requireActivity().contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (text == null) HUI.showToast(R.string.operation_failed) else prepareRestore(text)
        }
    }
    private var restoreState by mutableStateOf<RestoreUiState?>(null)
    private var webdavDialog by mutableStateOf<WebDavDialogState?>(null)
    private var webdavSaving by mutableStateOf(false)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val menuHost = requireActivity() as MenuHost
        menuHost.addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    ProvidePreferenceLocals {
                        SettingsScreen()
                        restoreState?.let { state ->
                            RestoreAppsDialog(
                                data = state.data,
                                current = state.current,
                                installed = state.installed,
                                labels = state.labels,
                                onConfirm = { selectedNew, conflictsUseBackup ->
                                    applyRestore(state.data, state.current, selectedNew, conflictsUseBackup)
                                },
                                onDismiss = { restoreState = null }
                            )
                        }
                        webdavDialog?.let { state ->
                            WebDavSettingsDialog(
                                initialServer = state.server,
                                initialDirectory = state.directory,
                                initialFileName = state.fileName,
                                initialUserAgent = state.userAgent,
                                initialUser = state.user,
                                initialPassword = state.password,
                                credentialUnavailable = state.credentialUnavailable,
                                saving = webdavSaving,
                                onSave = { server, directory, fileName, userAgent, user, password ->
                                    webdavSaving = true
                                    lifecycleScope.launch {
                                        val saved = withContext(Dispatchers.IO) {
                                            runCatching {
                                                HWebDavCredentials.save(WebDavCredentials(user, password))
                                            }
                                        }
                                        if (saved.isFailure) {
                                            saved.exceptionOrNull()?.let(HLog::e)
                                            HUI.showToast(R.string.msg_webdav_save_failed, true)
                                        } else {
                                            HailData.webdavUrl = server
                                            HailData.webdavDirectory = directory
                                            HailData.webdavFileName = fileName
                                            HailData.webdavUserAgent = userAgent
                                            val tested = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    HWebDav.ensureDirectory(
                                                        server, directory, user, password, userAgent
                                                    )
                                                    val probeUrl = WebDavUrl.buildDirectoryUrl(server, directory)
                                                    HWebDav.check(probeUrl, user, password, userAgent)
                                                }
                                            }
                                            if (tested.isSuccess) {
                                                webdavDialog = null
                                            } else {
                                                tested.exceptionOrNull()?.let(HLog::e)
                                                HUI.showToast(
                                                    R.string.operation_failed,
                                                    webDavErrorMessage(tested.exceptionOrNull()),
                                                    true
                                                )
                                            }
                                        }
                                        webdavSaving = false
                                    }
                                },
                                onDismiss = { webdavDialog = null }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val autoFreezeAfterLock = rememberPreferenceState(HailData.AUTO_FREEZE_AFTER_LOCK, false)
        val backupFolderLabel = remember(backupFolderRevision) { currentBackupFolderLabel() }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            listPreference(
                key = HailData.WORKING_MODE,
                defaultValue = HailData.MODE_DEFAULT,
                onValueChange = ::onWorkingModeChange,
                values = HailData.WORKING_MODE_VALUES,
                entriesId = R.array.working_mode_entries,
                titleId = R.string.working_mode,
                icon = Icons.Outlined.Adb,
                type = ListPreferenceType.ALERT_DIALOG
            )
            switchPreference(
                key = HailData.BIOMETRIC_LOGIN,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value) resetDynamicShortcuts()
                    true
                },
                titleId = R.string.action_biometric,
                icon = Icons.Outlined.Fingerprint
            )
            horizontalDivider()
            preferenceCategory(key = "customize", title = { Text(text = stringResource(R.string.title_customize)) })
            listPreference(
                key = HailData.APP_THEME,
                defaultValue = HailData.FOLLOW_SYSTEM,
                onValueChange = { _, value ->
                    app.setAppTheme(value)
                    true
                },
                values = HailData.APP_THEME_VALUES,
                entriesId = R.array.app_theme_entries,
                titleId = R.string.app_theme,
                icon = Icons.Outlined.DarkMode
            )
            listPreference(
                key = HailData.ICON_PACK,
                defaultValue = HailData.ACTION_NONE,
                onValueChange = { _, _ ->
                    AppIconCache.clear()
                    true
                },
                values = mutableListOf(HailData.ACTION_NONE).apply {
                    addAll(Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME").let {
                        if (HTarget.T) app.packageManager.queryIntentActivities(
                            it, PackageManager.ResolveInfoFlags.of(0)
                        ) else app.packageManager.queryIntentActivities(it, 0)
                    }.map { it.activityInfo.packageName })
                },
                titleId = R.string.icon_pack,
                icon = Icons.Outlined.Palette,
                summary = { iconPackName(it) },
                valueToText = ::iconPackName
            )
            switchPreference(
                key = HailData.GRAYSCALE_ICON,
                defaultValue = true,
                titleId = R.string.grayscale_icon,
                icon = Icons.Outlined.FilterBAndW
            )
            switchPreference(
                key = HailData.COMPACT_ICON,
                defaultValue = false,
                titleId = R.string.compact_icon,
                icon = Icons.Outlined.Apps
            )
            switchPreference(
                key = HailData.SYNTHESIZE_ADAPTIVE_ICONS,
                defaultValue = false,
                titleId = R.string.synthesize_adaptive_icons,
                icon = Icons.Outlined.Layers
            )
            sliderPreference(
                key = HailData.HOME_FONT_SIZE,
                defaultValue = 14f,
                title = { Text(text = stringResource(R.string.home_font_size)) },
                valueRange = 11f..16f,
                valueSteps = 4,
                icon = { Icon(imageVector = Icons.Outlined.TextFields, contentDescription = null) },
                valueText = { Text(text = "%.0f".format(it)) },
            )
            switchPreference(
                key = HailData.FUZZY_SEARCH,
                defaultValue = false,
                titleId = R.string.fuzzy_search,
                icon = Icons.AutoMirrored.Outlined.ManageSearch
            )
            switchPreference(
                key = HailData.NINE_KEY_SEARCH,
                defaultValue = false,
                titleId = R.string.nine_key,
                icon = Icons.Outlined.Dialpad
            )
            listPreference(
                key = HailData.TILE_ACTION,
                defaultValue = HailData.tileAction,
                values = HailData.TILE_ACTION_VALUES,
                entriesId = R.array.tile_action_entries,
                titleId = R.string.tile_action,
                icon = Icons.Outlined.DashboardCustomize
            )
            horizontalDivider()
            preferenceCategory(key = "auto_freeze", title = { Text(text = stringResource(R.string.auto_freeze)) })
            switchPreference(
                rememberState = { autoFreezeAfterLock },
                onValueChange = { _, value ->
                    if (value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val alarmManager = requireContext().getSystemService(AlarmManager::class.java)
                        if (alarmManager != null && !alarmManager.canScheduleExactAlarms()) {
                            startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${app.packageName}")
                                )
                            )
                        }
                    }
                    app.setAutoFreezeService(value)
                    true
                },
                titleId = R.string.auto_freeze_after_lock,
                icon = Icons.Outlined.ScreenLockPortrait
            )
            sliderPreference(
                key = HailData.AUTO_FREEZE_DELAY,
                defaultValue = 0f,
                title = { Text(text = stringResource(R.string.auto_freeze_delay)) },
                valueRange = 0f..30f,
                valueSteps = 29,
                enabled = { autoFreezeAfterLock.value },
                icon = { Icon(imageVector = Icons.Outlined.LockClock, contentDescription = null) },
                valueText = { Text(text = "%.0f".format(it)) },
            )
            switchPreference(
                key = HailData.SKIP_WHILE_CHARGING,
                defaultValue = false,
                titleId = R.string.skip_while_charging,
                enabled = autoFreezeAfterLock.value,
                icon = Icons.Outlined.BatteryChargingFull
            )
            switchPreference(
                key = HailData.SKIP_FOREGROUND_APP,
                defaultValue = false,
                onValueChange = { _, value ->
                    if (value && !HSystem.checkOpUsageStats(requireContext())) {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else true
                },
                titleId = R.string.skip_foreground_app,
                enabled = autoFreezeAfterLock.value,
                icon = Icons.Outlined.Android
            )
            switchPreference(
                key = HailData.SKIP_NOTIFYING_APP,
                defaultValue = false,
                onValueChange = { _, value ->
                    val isGranted = NotificationManagerCompat.getEnabledListenerPackages(requireContext())
                        .contains(requireContext().packageName)
                    if (value && !isGranted) {
                        app.setAutoFreezeServiceEnabled(true)
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        false
                    } else true
                },
                titleId = R.string.skip_notifying_app,
                enabled = autoFreezeAfterLock.value,
                icon = Icons.Outlined.NotificationsActive
            )
            horizontalDivider()
            preferenceCategory(key = "shortcuts", title = { Text(text = stringResource(R.string.title_shortcuts)) })
            preference(
                key = "add_pin_shortcut",
                title = { Text(text = stringResource(R.string.action_add_pin_shortcut)) },
                icon = { Icon(imageVector = Icons.AutoMirrored.Outlined.Shortcut, contentDescription = null) },
                onClick = ::addPinShortcut
            )
            listPreference(
                key = HailData.DYNAMIC_SHORTCUT_ACTION,
                defaultValue = HailData.ACTION_NONE,
                onValueChange = { _, action ->
                    HShortcuts.removeAllDynamicShortcuts()
                    HShortcuts.addDynamicShortcutAction(action)
                    true
                },
                values = HailData.DYNAMIC_SHORTCUT_ACTIONS,
                entriesId = R.array.dynamic_shortcut_entries,
                titleId = R.string.dynamic_shortcut_action,
                icon = Icons.Outlined.AppShortcut
            )
            preference(
                key = "clear_dynamic_shortcuts",
                title = { Text(text = stringResource(R.string.action_clear_dynamic_shortcuts)) },
                icon = { Icon(imageVector = Icons.Outlined.CleaningServices, contentDescription = null) },
                onClick = ::resetDynamicShortcuts
            )
            horizontalDivider()
            preferenceCategory(key = "backup", title = { Text(text = stringResource(R.string.title_backup)) })
            preference(
                key = "backup_folder",
                title = { Text(text = stringResource(R.string.action_backup_folder)) },
                icon = { Icon(imageVector = Icons.Outlined.Folder, contentDescription = null) },
                summary = { Text(text = backupFolderLabel) },
                onClick = { chooseBackupFolder.launch(null) }
            )
            preference(
                key = "local_backup",
                title = { Text(text = stringResource(R.string.action_local_backup)) },
                icon = { Icon(imageVector = Icons.Outlined.FileDownload, contentDescription = null) },
                onClick = ::onLocalBackup
            )
            preference(
                key = "local_restore",
                title = { Text(text = stringResource(R.string.action_local_restore)) },
                icon = { Icon(imageVector = Icons.Outlined.FileUpload, contentDescription = null) },
                onClick = ::onLocalRestore
            )
            preference(
                key = "webdav_settings",
                title = { Text(text = stringResource(R.string.action_webdav_settings)) },
                icon = { Icon(imageVector = Icons.Outlined.Cloud, contentDescription = null) },
                onClick = ::openWebDavSettings
            )
            preference(
                key = "webdav_backup",
                title = { Text(text = stringResource(R.string.action_webdav_backup)) },
                icon = { Icon(imageVector = Icons.Outlined.CloudUpload, contentDescription = null) },
                onClick = ::onWebDavBackup
            )
            preference(
                key = "webdav_restore",
                title = { Text(text = stringResource(R.string.action_webdav_restore)) },
                icon = { Icon(imageVector = Icons.Outlined.CloudDownload, contentDescription = null) },
                onClick = ::onWebDavRestore
            )
        }
    }

    private fun LazyListScope.horizontalDivider() = item { HorizontalDivider() }

    private fun LazyListScope.switchPreference(
        rememberState: @Composable () -> MutableState<Boolean>,
        onValueChange: (MutableState<Boolean>, Boolean) -> Boolean = { _, _ -> true },
        @StringRes titleId: Int,
        enabled: Boolean = true,
        icon: ImageVector,
    ) = item(key = titleId, contentType = "SwitchPreference") {
        val state = rememberState()
        SwitchPreference(
            value = state.value,
            onValueChange = { if (onValueChange(state, it)) state.value = it },
            title = { Text(text = stringResource(titleId)) },
            enabled = enabled,
            icon = { Icon(imageVector = icon, contentDescription = null) })
    }

    private fun LazyListScope.switchPreference(
        key: String,
        defaultValue: Boolean,
        onValueChange: (MutableState<Boolean>, Boolean) -> Boolean = { _, _ -> true },
        @StringRes titleId: Int,
        enabled: Boolean = true,
        icon: ImageVector,
    ) = switchPreference(
        rememberState = { rememberPreferenceState(key, defaultValue) },
        onValueChange = onValueChange,
        titleId = titleId,
        enabled = enabled,
        icon = icon
    )

    private fun LazyListScope.listPreference(
        key: String,
        defaultValue: String,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @StringRes titleId: Int,
        icon: ImageVector,
        summary: @Composable (String) -> String,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU,
        valueToText: (String) -> String
    ) = item(key = key, contentType = "ListPreference") {
        val state = rememberPreferenceState(key, defaultValue)
        ListPreference(
            value = state.value,
            onValueChange = { if (onValueChange(state, it)) state.value = it },
            values = values,
            title = { Text(text = stringResource(titleId)) },
            icon = { Icon(imageVector = icon, contentDescription = null) },
            summary = { Text(text = summary(state.value)) },
            type = type,
            valueToText = { AnnotatedString(valueToText(it)) })
    }

    private fun LazyListScope.listPreference(
        key: String,
        defaultValue: String,
        onValueChange: (MutableState<String>, String) -> Boolean = { _, _ -> true },
        values: List<String>,
        @ArrayRes entriesId: Int,
        @StringRes titleId: Int,
        icon: ImageVector,
        type: ListPreferenceType = ListPreferenceType.DROPDOWN_MENU
    ) = listPreference(
        key = key,
        defaultValue = defaultValue,
        onValueChange = onValueChange,
        values = values,
        titleId = titleId,
        icon = icon,
        summary = { it.toEntry(values, entriesId) },
        type = type,
        valueToText = { it.toEntry(values, entriesId) })

    private fun String.toEntry(values: List<String>, @ArrayRes entriesId: Int): String =
        resources.getStringArray(entriesId)[values.indexOf(this)]

    private fun resetDynamicShortcuts() {
        HShortcuts.removeAllDynamicShortcuts()
        HShortcuts.addDynamicShortcutAction(HailData.dynamicShortcutAction)
    }

    private fun iconPackName(pack: String): String = if (pack == HailData.ACTION_NONE) getString(R.string.action_none)
    else HPackages.getApplicationInfoOrNull(pack)?.loadLabel(app.packageManager)?.toString() ?: pack

    private fun addPinShortcut() {
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_add_pin_shortcut)
            .setItems(R.array.pin_shortcut_entries) { _, which ->
                when (which) {
                    0 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_freeze_tag)
                        .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_frozen_shortcut
                                )!!,
                                HailApi.ACTION_FREEZE_TAG + tag,
                                tag,
                                HailApi.getIntentForTag(HailApi.ACTION_FREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    1 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_unfreeze_tag)
                        .setItems(HailData.tags.map { it.first }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_unfrozen_shortcut
                                )!!,
                                HailApi.ACTION_UNFREEZE_TAG + tag,
                                tag,
                                HailApi.getIntentForTag(HailApi.ACTION_UNFREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    2 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_ALL,
                        getString(R.string.action_freeze_all),
                        Intent(HailApi.ACTION_FREEZE_ALL)
                    )

                    3 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_unfrozen_shortcut
                        )!!,
                        HailApi.ACTION_UNFREEZE_ALL,
                        getString(R.string.action_unfreeze_all),
                        Intent(HailApi.ACTION_UNFREEZE_ALL)
                    )

                    4 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_NON_WHITELISTED,
                        getString(R.string.action_freeze_non_whitelisted),
                        Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED)
                    )

                    5 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!, HailApi.ACTION_LOCK, getString(R.string.action_lock), Intent(HailApi.ACTION_LOCK)
                    )

                    6 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!,
                        HailApi.ACTION_LOCK_FREEZE,
                        getString(R.string.action_lock_freeze),
                        Intent(HailApi.ACTION_LOCK_FREEZE)
                    )
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    fun onWorkingModeChange(rememberState: MutableState<String>, mode: String): Boolean {
        // Show/hide terminal menu.
        activity.invalidateOptionsMenu()
        when {
            mode.startsWith(HailData.OWNER) -> if (!HPolicy.isDeviceOwnerActive) {
                MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.title_set_owner)
                    .setMessage(getString(R.string.msg_set_owner, HPolicy.ADB_COMMAND))
                    .setPositiveButton(android.R.string.ok, null)
                    .setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(HPolicy.ADB_COMMAND) }.show()
                    .findViewById<MaterialTextView>(android.R.id.message)?.setTextIsSelectable(true)
                return false
            }

            mode.startsWith(HailData.DHIZUKU) -> return runCatching {
                Dhizuku.init(app)
                when {
                    Dhizuku.isPermissionGranted() -> true
                    else -> {
                        lifecycleScope.launch {
                            val result = callbackFlow {
                                Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
                                    override fun onRequestPermission(grantResult: Int) {
                                        trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                                    }
                                })
                                awaitClose()
                            }.first()
                            if (result) {
                                rememberState.value = mode
                                if (HTarget.O) HDhizuku.setDelegatedScopes()
                            }
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.permission_denied)
                false
            }

            mode.startsWith(HailData.SU) -> if (!HShell.checkSU) {
                HUI.showToast(R.string.permission_denied)
                return false
            }

            mode == HailData.MODE_JAILBREAK_DISABLE -> if (
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    CHANGE_COMPONENT_ENABLED_STATE
                ) == PackageManager.PERMISSION_DENIED
                && !HShell.grantPermission(requireContext().packageName, CHANGE_COMPONENT_ENABLED_STATE)
            ) {
                HUI.showToast(R.string.permission_denied)
                return false
            }

            mode.startsWith(HailData.SHIZUKU) -> return runCatching {
                when {
                    Shizuku.isPreV11() -> throw IllegalStateException("unsupported shizuku version")
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> true
                    Shizuku.shouldShowRequestPermissionRationale() -> {
                        HUI.showToast(R.string.permission_denied)
                        false
                    }

                    else -> {
                        lifecycleScope.launch {
                            val result = callbackFlow {
                                val shizukuRequestCode = 0
                                val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                                    if (requestCode != shizukuRequestCode) return@OnRequestPermissionResultListener
                                    trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                                }
                                Shizuku.addRequestPermissionResultListener(listener)
                                Shizuku.requestPermission(shizukuRequestCode)
                                awaitClose {
                                    Shizuku.removeRequestPermissionResultListener(listener)
                                }
                            }.first()
                            if (result) rememberState.value = mode
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.shizuku_missing)
                false
            }

            mode.startsWith(HailData.ISLAND) -> return runCatching {
                when {
                    mode == HailData.MODE_ISLAND_HIDE && HIsland.freezePermissionGranted() -> true
                    mode == HailData.MODE_ISLAND_SUSPEND && HIsland.suspendPermissionGranted() -> true
                    else -> {
                        lifecycleScope.launch {
                            requestPermissionLauncher.launch(
                                if (mode == HailData.MODE_ISLAND_HIDE) HIsland.PERMISSION_FREEZE_PACKAGE
                                else HIsland.PERMISSION_SUSPEND_PACKAGE
                            )
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.permission_denied)
                false
            }.also {
                if (it) {
                    HIsland.checkOwnerApp()
                }
            }

            mode.startsWith(HailData.PRIVAPP) -> if (!HPackages.isPrivilegedApp(app.packageName)) {
                HUI.showToast(R.string.permission_denied)
                return false
            }
        }

        return true
    }

    private suspend fun onTerminalResult(exitValue: Int, msg: String?) = withContext(Dispatchers.Main) {
        if (exitValue == 0 && msg.isNullOrBlank()) return@withContext
        MaterialAlertDialogBuilder(requireActivity()).apply {
            if (!msg.isNullOrBlank()) {
                if (exitValue != 0) {
                    setTitle(getString(R.string.operation_failed, exitValue.toString()))
                }
                setMessage(msg)
                setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(msg) }
            } else if (exitValue != 0) {
                setMessage(getString(R.string.operation_failed, exitValue.toString()))
            }
        }.setPositiveButton(android.R.string.ok, null).show().findViewById<MaterialTextView>(android.R.id.message)
            ?.setTextIsSelectable(true)
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_terminal -> showTerminalDialog()
            R.id.action_remove_owner -> (requireActivity() as MainActivity).ownerRemoveDialog()
            R.id.action_help -> HUI.openLink(HailData.URL_README)
        }
        return false
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_settings, menu)
    }

    override fun onPrepareMenu(menu: Menu) {
        super.onPrepareMenu(menu)
        if (HailData.workingMode.startsWith(HailData.SU) || HailData.workingMode.startsWith(
                HailData.SHIZUKU
            )
        ) menu.findItem(R.id.action_terminal).isVisible = true
        else if (HPolicy.isDeviceOwnerActive) menu.findItem(R.id.action_remove_owner).isVisible = true
    }

    private fun showTerminalDialog() {
        val binding = DialogInputBinding.inflate(layoutInflater)
        binding.inputLayout.setHint(R.string.command)
        binding.editText.run {
            setSingleLine()
            filters = arrayOf()
        }
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_terminal).setView(binding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val result = AppManager.execute(binding.editText.text.toString())
                    onTerminalResult(result.first, result.second)
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun buildBackupJson(): String = BackupData.Codec.encode(
        BackupData(
            exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date()),
            workingMode = HailData.workingMode,
            tags = HailData.tags.map { BackupTag(it.first, it.second) },
            apps = HailData.checkedList.map {
                BackupApp(it.packageName, it.modeScope, it.pinned, it.whitelisted, it.tagIdList.toList())
            }
        )
    )

    private fun onLocalBackup() {
        val folder = currentBackupFolderUri()
        if (folder == null) {
            createBackup.launch(LocalBackupStore.FILE_NAME)
            return
        }
        lifecycleScope.launch {
            val json = buildBackupJson()
            val result = withContext(Dispatchers.IO) {
                runCatching { LocalBackupStore.writeBackup(folder, json) }
            }
            result.exceptionOrNull()?.let(HLog::e)
            HUI.showToast(if (result.isSuccess) R.string.msg_backup_success else R.string.operation_failed, "Backup", true)
        }
    }

    private fun onLocalRestore() {
        openBackup.launch(currentBackupFolderUri())
    }

    private fun currentBackupFolderUri(): Uri? {
        val raw = HailData.localBackupFolder
        if (raw.isBlank()) return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        return uri.takeIf { runCatching { LocalBackupStore.hasAccess(it) }.getOrDefault(false) }
    }

    private fun currentBackupFolderLabel(): String = if (currentBackupFolderUri() != null) {
        HailData.localBackupFolderName.ifBlank { getString(R.string.msg_backup_folder_selected) }
    } else {
        getString(R.string.msg_backup_folder_none)
    }

    private fun onWebDavBackup() {
        val location = currentWebDavLocation()
        val url = location?.let { (server, directory, fileName) ->
            runCatching { WebDavUrl.buildFileUrl(server, directory, fileName) }.getOrNull()
        }
        if (location == null || url == null) {
            HUI.showToast(R.string.msg_webdav_invalid_url, true)
            return
        }
        lifecycleScope.launch {
            val credentials = withContext(Dispatchers.IO) {
                HWebDavCredentials.load()
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.msg_webdav_credentials_unavailable, true)
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val username = credentials?.username.orEmpty()
                    val password = credentials?.password.orEmpty()
                    HWebDav.ensureDirectory(
                        location.first, location.second, username, password, currentWebDavUserAgent()
                    )
                    HWebDav.upload(
                        url,
                        username,
                        password,
                        buildBackupJson(),
                        currentWebDavUserAgent()
                    )
                }
            }
            result.onSuccess { HUI.showToast(R.string.msg_backup_success) }
                .onFailure {
                    HLog.e(it)
                    HUI.showToast(R.string.operation_failed, webDavErrorMessage(it), true)
                }
        }
    }

    private fun onWebDavRestore() {
        val url = currentWebDavFileUrl()
        if (url == null) {
            HUI.showToast(R.string.msg_webdav_invalid_url, true)
            return
        }
        lifecycleScope.launch {
            val credentials = withContext(Dispatchers.IO) {
                HWebDavCredentials.load()
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.msg_webdav_credentials_unavailable, true)
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    HWebDav.download(
                        url,
                        credentials?.username.orEmpty(),
                        credentials?.password.orEmpty(),
                        currentWebDavUserAgent()
                    )
                }
            }
            result.onSuccess(::prepareRestore).onFailure {
                HLog.e(it)
                HUI.showToast(R.string.operation_failed, "WebDAV: ${it.message}", true)
            }
        }
    }

    private fun openWebDavSettings() {
        if (webdavDialog != null) return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { HWebDavCredentials.load() }
            result.exceptionOrNull()?.let(HLog::e)
            val credentials = result.getOrNull()
            val legacyUrl = HailData.webdavUrl
            val (server, directory, fileName) = if (!HailData.hasWebDavLocation && legacyUrl.isNotBlank()) {
                runCatching { WebDavUrl.splitLegacyUrl(legacyUrl) }.getOrNull()
                    ?: Triple(legacyUrl, "", WebDavUrl.DEFAULT_FILE_NAME)
            } else {
                Triple(legacyUrl, HailData.webdavDirectory, HailData.webdavFileName)
            }
            webdavDialog = WebDavDialogState(
                server = server,
                directory = directory,
                fileName = fileName,
                userAgent = HailData.webdavUserAgent,
                user = credentials?.username.orEmpty(),
                password = credentials?.password.orEmpty(),
                credentialUnavailable = result.isFailure
            )
        }
    }

    private fun currentWebDavUserAgent(): String = HailData.webdavUserAgent

    private fun webDavErrorMessage(error: Throwable?): String = when (error) {
        is HWebDav.DirectoryException -> getString(R.string.msg_webdav_directory_failed, error.statusCode)
        else -> "WebDAV: ${error?.message}"
    }

    private fun currentWebDavLocation(): Triple<String, String, String>? = runCatching {
        val raw = HailData.webdavUrl
        if (!HailData.hasWebDavLocation) {
            WebDavUrl.splitLegacyUrl(raw)
        } else {
            Triple(raw, HailData.webdavDirectory, HailData.webdavFileName)
        }
    }.getOrNull()

    private fun currentWebDavFileUrl(): String? = currentWebDavLocation()?.let { (server, directory, fileName) ->
        runCatching { WebDavUrl.buildFileUrl(server, directory, fileName) }.getOrNull()
    }

    private fun prepareRestore(text: String) {
        val backup = runCatching { BackupData.Codec.decode(text) }.getOrNull()
        if (backup == null) {
            HUI.showToast(R.string.operation_failed, "Backup", true)
            return
        }
        val current = HailData.checkedList.map {
            BackupApp(it.packageName, it.modeScope, it.pinned, it.whitelisted, it.tagIdList.toList())
        }
        lifecycleScope.launch {
            val (installed, labels) = withContext(Dispatchers.IO) {
                val pm = app.packageManager
                @Suppress("DEPRECATION")
                val installedPackages = pm.getInstalledApplications(0).map { it.packageName }.toSet()
                val packages = (backup.apps.map { it.packageName } + current.map { it.packageName }).toSet()
                val appLabels = packages.associate { pkg ->
                    pkg to if (pkg in installedPackages)
                        HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(pm)?.toString() ?: pkg
                    else pkg
                }
                installedPackages to appLabels
            }
            restoreState = RestoreUiState(backup, current, installed, labels)
        }
    }

    private fun applyRestore(
        data: BackupData,
        current: List<BackupApp>,
        selectedNew: Set<String>,
        conflictsUseBackup: Set<String>
    ) {
        val resolved = BackupData.Logic.resolve(current, data.apps, selectedNew, conflictsUseBackup)
        HailData.checkedList.clear()
        HailData.checkedList.addAll(resolved.map {
            AppInfo(it.packageName, it.pinned, it.whitelisted, it.tagIdList.toMutableList(), it.modeScope)
        })
        HailData.saveApps()
        if (data.tags.isNotEmpty()) {
            HailData.tags.clear()
            HailData.tags.addAll(data.tags.map { it.name to it.id })
            if (HailData.tags.none { it.second == 0 }) {
                HailData.tags.add(0, app.getString(R.string.label_default) to 0)
            }
            HailData.saveTags()
        }
        app.setAutoFreezeService()
        restoreState = null
        HUI.showToast(R.string.msg_restore_success, (selectedNew.size + conflictsUseBackup.size).toString())
        activity.recreate()
    }
}
