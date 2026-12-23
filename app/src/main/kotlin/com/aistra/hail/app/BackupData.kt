package com.aistra.hail.app

import org.json.JSONArray
import org.json.JSONObject

data class BackupApp(
    val packageName: String,
    val modeScope: String = HailData.MODE_SCOPE_ALL,
    val pinned: Boolean = false,
    val whitelisted: Boolean = false,
    val tagIdList: List<Int> = listOf(0)
)

data class BackupTag(val name: String, val id: Int)

data class BackupData(
    val version: Int = 1,
    val exportedAt: String = "",
    val workingMode: String = "",
    val tags: List<BackupTag> = emptyList(),
    val apps: List<BackupApp> = emptyList()
) {
    object Codec {
        private const val KEY_VERSION = "version"
        private const val KEY_EXPORTED_AT = "exported_at"
        private const val KEY_WORKING_MODE = "working_mode"
        private const val KEY_TAGS = "tags"
        private const val KEY_NAME = "name"
        private const val KEY_ID = "id"
        private const val KEY_APPS = "apps"
        private const val KEY_PACKAGE = "package"
        private const val KEY_MODE_SCOPE = "mode_scope"
        private const val KEY_PINNED = "pinned"
        private const val KEY_WHITELISTED = "whitelisted"
        private const val KEY_TAG_IDS = "tags"
        private const val SUPPORTED_VERSION = 1

        fun encode(data: BackupData): String = JSONObject().run {
            put(KEY_VERSION, SUPPORTED_VERSION)
            put(KEY_EXPORTED_AT, data.exportedAt)
            put(KEY_WORKING_MODE, data.workingMode)
            put(KEY_TAGS, JSONArray().also { array ->
                data.tags.forEach { tag ->
                    array.put(JSONObject().put(KEY_NAME, tag.name).put(KEY_ID, tag.id))
                }
            })
            put(KEY_APPS, JSONArray().also { array ->
                data.apps.forEach { app ->
                    array.put(JSONObject()
                        .put(KEY_PACKAGE, app.packageName)
                        .put(KEY_MODE_SCOPE, app.modeScope)
                        .put(KEY_PINNED, app.pinned)
                        .put(KEY_WHITELISTED, app.whitelisted)
                        .put(KEY_TAG_IDS, JSONArray(app.tagIdList))
                    )
                }
            })
            toString()
        }

        fun decode(text: String): BackupData = JSONObject(text).run {
            val version = optInt(KEY_VERSION, SUPPORTED_VERSION)
            require(version == SUPPORTED_VERSION) { "Unsupported backup version: $version" }
            val tags = optJSONArray(KEY_TAGS).let { array ->
                List(array?.length() ?: 0) { index ->
                    array!!.getJSONObject(index).let { obj ->
                        BackupTag(obj.getString(KEY_NAME), obj.optInt(KEY_ID))
                    }
                }
            }
            val apps = optJSONArray(KEY_APPS).let { array ->
                List(array?.length() ?: 0) { index ->
                    array!!.getJSONObject(index).let { obj ->
                        val tagArray = obj.optJSONArray(KEY_TAG_IDS)
                        BackupApp(
                            packageName = obj.getString(KEY_PACKAGE),
                            modeScope = obj.optString(KEY_MODE_SCOPE, HailData.MODE_SCOPE_ALL),
                            pinned = obj.optBoolean(KEY_PINNED),
                            whitelisted = obj.optBoolean(KEY_WHITELISTED),
                            tagIdList = if (tagArray == null || tagArray.length() == 0) listOf(0)
                            else List(tagArray.length()) { i -> tagArray.getInt(i) }
                        )
                    }
                }
            }
            BackupData(
                version = version,
                exportedAt = optString(KEY_EXPORTED_AT),
                workingMode = optString(KEY_WORKING_MODE),
                tags = tags,
                apps = apps
            )
        }
    }

    data class RestoreConflict(
        val packageName: String,
        val localMode: String,
        val backupMode: String
    )

    object Logic {
        val MODE_ORDER = listOf(
            HailData.STOP, HailData.DISABLE, HailData.HIDE, HailData.SUSPEND, HailData.MODE_SCOPE_ALL
        )

        fun group(apps: List<BackupApp>): List<Pair<String, List<BackupApp>>> = MODE_ORDER.mapNotNull { mode ->
            apps.filter { it.modeScope == mode }.takeIf { it.isNotEmpty() }?.let { mode to it }
        }

        fun missingCount(apps: List<BackupApp>, installed: Set<String>): Int =
            apps.count { it.packageName !in installed }

        /** Splits incoming apps into new packages and mode conflicts against the current list. */
        fun classify(
            current: List<BackupApp>, incoming: List<BackupApp>
        ): Pair<List<BackupApp>, List<RestoreConflict>> {
            val localByPackage = current.associateBy { it.packageName }
            val newApps = incoming.filter { it.packageName !in localByPackage }
            val conflicts = incoming.mapNotNull { item ->
                localByPackage[item.packageName]?.let { local ->
                    if (local.modeScope != item.modeScope)
                        RestoreConflict(item.packageName, local.modeScope, item.modeScope)
                    else null
                }
            }
            return newApps to conflicts
        }

        /** Applies chosen new apps and user-resolved conflicts, keeping everything else intact. */
        fun resolve(
            current: List<BackupApp>,
            incoming: List<BackupApp>,
            selectedNew: Set<String>,
            conflictsUseBackup: Set<String>
        ): List<BackupApp> {
            val result = current.toMutableList()
            incoming.forEach { item ->
                val index = result.indexOfFirst { it.packageName == item.packageName }
                if (index >= 0) {
                    if (item.packageName in conflictsUseBackup) result[index] = item
                } else if (item.packageName in selectedNew) {
                    result.add(item)
                }
            }
            return result
        }
    }
}
