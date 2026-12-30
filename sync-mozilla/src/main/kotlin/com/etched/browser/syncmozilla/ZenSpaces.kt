// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class ZenSaveKind { PINNED, NORMAL }

/**
 * Wire format decoder and app-facing snapshot model for the Zen `spaces` Sync collection
 * (SPEC §2–§3, §7.4).
 */
object ZenSpaces {
    class ZenColorValue(
        red: Double,
        green: Double,
        blue: Double,
        alpha: Double = 1.0,
    ) {
        val red = clamp01(red)
        val green = clamp01(green)
        val blue = clamp01(blue)
        val alpha = clamp01(alpha)

        val hexString: String
            get() {
                val r = Math.round(red * 255).toInt()
                val g = Math.round(green * 255).toInt()
                val b = Math.round(blue * 255).toInt()
                return String.format(Locale.ROOT, "#%02x%02x%02x", r, g, b)
            }

        override fun equals(other: Any?): Boolean =
            other is ZenColorValue && other.red == red && other.green == green && other.blue == blue && other.alpha == alpha

        override fun hashCode(): Int =
            (Math.round(red * 255).toInt() * 31 + Math.round(green * 255).toInt()) * 31 + Math.round(blue * 255).toInt()

        companion object {
            private fun clamp01(v: Double): Double = v.coerceIn(0.0, 1.0)

            fun from255(r: Double, g: Double, b: Double, alpha: Double = 1.0) =
                ZenColorValue(r / 255.0, g / 255.0, b / 255.0, alpha)

            fun fromHex(hex: String): ZenColorValue? {
                var text = hex.trim()
                if (text.startsWith("#")) text = text.substring(1)
                if (text.length != 6 && text.length != 8 && text.length != 3) return null
                if (text.length == 3) {
                    text = text.map { "$it$it" }.joinToString("")
                }
                val value = text.toLongOrNull(16) ?: return null
                return if (text.length == 8) {
                    ZenColorValue(
                        red = ((value shr 24) and 0xFF).toDouble() / 255.0,
                        green = ((value shr 16) and 0xFF).toDouble() / 255.0,
                        blue = ((value shr 8) and 0xFF).toDouble() / 255.0,
                        alpha = (value and 0xFF).toDouble() / 255.0,
                    )
                } else {
                    ZenColorValue(
                        red = ((value shr 16) and 0xFF).toDouble() / 255.0,
                        green = ((value shr 8) and 0xFF).toDouble() / 255.0,
                        blue = (value and 0xFF).toDouble() / 255.0,
                    )
                }
            }

            fun fromRgbString(rgbString: String): ZenColorValue? {
                val digits = rgbString.split(Regex("[^0-9]+"))
                    .filter { it.isNotEmpty() }
                    .mapNotNull { it.toDoubleOrNull() }
                if (digits.size < 3) return null
                val a = if (digits.size >= 4) digits[3] else 1.0
                return from255(digits[0], digits[1], digits[2], if (a <= 1.0) a else a / 255.0)
            }
        }
    }

    class ZenThemeDot(
        val color: ZenColorValue,
        val isCustom: Boolean = false,
        val isPrimary: Boolean = false,
        val algorithm: String? = null,
        val lightness: Double? = null,
        val positionX: Double? = null,
        val positionY: Double? = null,
        val type: String? = null,
    ) {
        companion object {
            fun decodeAny(value: Any?): ZenThemeDot? {
                when (value) {
                    is String -> {
                        val color = ZenColorValue.fromHex(value) ?: ZenColorValue.fromRgbString(value)
                        return color?.let { ZenThemeDot(color = it) }
                    }
                    is JSONArray -> {
                        if (value.length() >= 3 && !value.optDouble(0, Double.NaN).isNaN()) {
                            return ZenThemeDot(
                                color = ZenColorValue.from255(value.getDouble(0), value.getDouble(1), value.getDouble(2)),
                            )
                        }
                        return null
                    }
                    is JSONObject -> {
                        var resolved = ZenColorValue(0.5, 0.5, 0.5)
                        when (val c: Any? = value.opt("c")) {
                            is JSONArray -> if (c.length() >= 3) {
                                resolved = ZenColorValue.from255(c.getDouble(0), c.getDouble(1), c.getDouble(2))
                            }
                            is String -> {
                                resolved = ZenColorValue.fromHex(c) ?: ZenColorValue.fromRgbString(c) ?: resolved
                            }
                            else -> {}
                        }
                        val custom = value.optBoolean("isCustom", false)
                        val primary = value.optBoolean("isPrimary", false)
                        val algo = optStringOrNull(value, "algorithm")
                        val light = when (val l: Any? = value.opt("lightness")) {
                            is Number -> l.toDouble()
                            is String -> l.toDoubleOrNull()
                            else -> null
                        }
                        var posX: Double? = null
                        var posY: Double? = null
                        val pos = value.optJSONObject("position")
                        if (pos != null) {
                            posX = pos.optDouble("x", Double.NaN).takeUnless { it.isNaN() }
                            posY = pos.optDouble("y", Double.NaN).takeUnless { it.isNaN() }
                        }
                        return ZenThemeDot(
                            color = resolved,
                            isCustom = custom,
                            isPrimary = primary,
                            algorithm = algo,
                            lightness = light,
                            positionX = posX,
                            positionY = posY,
                            type = optStringOrNull(value, "type"),
                        )
                    }
                    else -> return null
                }
            }
        }

        override fun equals(other: Any?): Boolean = other is ZenThemeDot && other.color == color &&
            other.isCustom == isCustom && other.isPrimary == isPrimary &&
            other.algorithm == algorithm && other.lightness == lightness &&
            other.positionX == positionX && other.positionY == positionY && other.type == type

        override fun hashCode(): Int = color.hashCode()
    }

    class ZenSpaceTheme(
        val type: String?,
        val dots: List<ZenThemeDot>,
        val opacity: Double?,
        val texture: Double?,
        val lightness: Double?,
    ) {
        val gradientColors: List<String>?
            get() = if (dots.isEmpty()) null else dots.map { it.color.hexString }

        val primaryHex: String?
            get() = dots.firstOrNull { it.isPrimary }?.color?.hexString
                ?: dots.firstOrNull()?.color?.hexString

        companion object {
            fun decode(obj: JSONObject): ZenSpaceTheme {
                val type = optStringOrNull(obj, "type")
                val opacity = optDoubleOrNull(obj, "opacity")
                val texture = optDoubleOrNull(obj, "texture")
                val lightness = optDoubleOrNull(obj, "lightness")
                val dots = mutableListOf<ZenThemeDot>()
                val gc = obj.opt("gradientColors")
                if (gc is JSONArray) {
                    for (i in 0 until gc.length()) {
                        ZenThemeDot.decodeAny(gc.opt(i))?.let(dots::add)
                    }
                }
                return ZenSpaceTheme(type, dots, opacity, texture, lightness)
            }

            fun fromGradientColors(
                hexes: List<String>?,
                opacity: Double? = null,
                texture: Double? = null,
                lightness: Double? = null,
            ): ZenSpaceTheme = ZenSpaceTheme(
                type = null,
                dots = hexes.orEmpty().mapNotNull { h -> ZenColorValue.fromHex(h)?.let { ZenThemeDot(color = it) } },
                opacity = opacity,
                texture = texture,
                lightness = lightness,
            )
        }

        override fun equals(other: Any?): Boolean = other is ZenSpaceTheme &&
            other.dots == dots && other.opacity == opacity && other.texture == texture &&
            other.lightness == lightness && other.type == type

        override fun hashCode(): Int = dots.hashCode()
    }

    enum class RecordKind { container, space, tab, folder, split, layout }
    enum class NormalTabsCapability { ABSENT, DISABLED, ENABLED }

    class ZenSpaceRecord(
        val uuid: String,
        val name: String?,
        val icon: String?,
        val theme: ZenSpaceTheme?,
        val containerGuid: String?,
        val children: List<String>?,
    )

    class ZenTabRecord(
        val tabId: String,
        val url: String,
        val title: String?,
        val icon: String?,
        val containerGuid: String?,
        val essential: Boolean?,
        val workspaceUuid: String?,
        val folderId: String?,
        val staticLabel: String?,
        val hasStaticIcon: Boolean?,
        val defaultContainer: Boolean?,
        val pinned: Boolean? = null,
    ) {
        val isNormalTab: Boolean get() = pinned == false
    }

    class ZenFolderRecord(
        val folderId: String,
        val name: String?,
        val icon: String?,
        val workspaceUuid: String?,
        val parentFolderId: String?,
        val children: List<String>?,
        val live: ZenLiveFolder? = null,
    )

    class ZenLiveFolder(
        val type: String?,
        val sourceURL: String?,
    )

    class ZenSplitRecord(
        val splitId: String,
        val gridType: String?,
        val tabs: List<String>?,
        val workspaceUuid: String?,
        val folderId: String?,
        val pinned: Boolean? = null,
    ) {
        val isNormalSplit: Boolean get() = pinned == false
    }

    class ZenLayoutRecord(
        val spaces: List<String>?,
        val essentials: Map<String, List<String>>?,
    )

    data class ZenTab(
        val id: String,
        val url: String,
        val title: String,
        val iconURL: String? = null,
        val icon: String? = null,
        val hasStaticIcon: Boolean? = null,
        val staticLabel: String? = null,
    ) {
        val displayTitle: String
            get() {
                val label = staticLabel?.trim().orEmpty()
                if (label.isNotEmpty()) return label
                val raw = title.trim()
                if (raw.isNotEmpty()) return raw
                val host = runCatching { URI(url).host }.getOrNull().orEmpty()
                return host.ifEmpty { url }
            }
    }

    data class ZenFolder(
        val id: String,
        val name: String,
        val icon: String?,
        val tabs: List<ZenTab>,
        val subfolders: List<ZenFolder>? = null,
        val live: ZenLiveFolder? = null,
    )

    data class ZenSplit(
        val id: String,
        val gridType: String?,
        val tabs: List<ZenTab>,
    )

    sealed class ZenItem {
        abstract val id: String
        data class Tab(val tab: ZenTab) : ZenItem() { override val id: String get() = tab.id }
        data class Folder(val folder: ZenFolder) : ZenItem() { override val id: String get() = folder.id }
        data class Split(val split: ZenSplit) : ZenItem() { override val id: String get() = split.id }
    }

    data class ZenSpace(
        val id: String,
        val name: String,
        val icon: String?,
        val containerGuid: String?,
        val theme: ZenSpaceTheme?,
        val pinned: List<ZenItem>,
        val tabs: List<ZenItem> = emptyList(),
    ) {
        val themeColors: List<String> get() = theme?.gradientColors ?: emptyList()
        val themeOpacity: Double? get() = theme?.opacity
    }

    data class ZenSnapshot(
        val spaces: List<ZenSpace>,
        val essentials: Map<String, List<ZenTab>>,
        val fetchedAtMillis: Long,
        val separateEssentialsPref: Boolean? = null,
        val normalTabsCapability: NormalTabsCapability = NormalTabsCapability.ABSENT,
    ) {
        constructor(spaces: List<ZenSpace>) : this(spaces, emptyMap(), 0L)

        fun space(id: String): ZenSpace? = spaces.firstOrNull { it.id == id }

        val hasSyncedTabs: Boolean
            get() = spaces.any { it.pinned.isNotEmpty() || it.tabs.isNotEmpty() } ||
                essentials.values.any { it.isNotEmpty() }

        val isContainerSpecific: Boolean
            get() = separateEssentialsPref ?: inferContainerSpecific(essentials)

        fun essentialsFor(space: ZenSpace): List<ZenTab> =
            if (isContainerSpecific) containerSpecificEssentials(space) else sharedEssentials()

        private fun containerSpecificEssentials(space: ZenSpace): List<ZenTab> {
            val guid = space.containerGuid
            if (!guid.isNullOrEmpty()) return essentials[guid] ?: emptyList()
            val usedContainers = spaces.mapNotNull { it.containerGuid }.filter { it.isNotEmpty() }.toSet()
            val orphanKeys = essentials.keys
                .filter { it != "default" && it !in usedContainers }
                .sorted()
            return mergedBuckets(listOf("default") + orphanKeys)
        }

        private fun sharedEssentials(): List<ZenTab> {
            val otherKeys = essentials.keys.filter { it != "default" }.sorted()
            return mergedBuckets(listOf("default") + otherKeys)
        }

        private fun mergedBuckets(keys: List<String>): List<ZenTab> {
            val result = mutableListOf<ZenTab>()
            val seen = mutableSetOf<String>()
            val priorURLs = mutableSetOf<String>()
            for (key in keys) {
                val bucketURLs = mutableSetOf<String>()
                for (tab in essentials[key].orEmpty()) {
                    if (!seen.add(tab.id)) continue
                    if (tab.url in priorURLs) continue
                    bucketURLs.add(tab.url)
                    result.add(tab)
                }
                priorURLs.addAll(bucketURLs)
            }
            return result
        }

        companion object {
            const val REFERENCE_EPOCH_MILLIS = 978307200000L
            val empty = ZenSnapshot(emptyList(), emptyMap(), Long.MIN_VALUE)

            fun inferContainerSpecific(buckets: Map<String, List<ZenTab>>): Boolean =
                buckets.any { (key, tabs) -> key != "default" && tabs.isNotEmpty() }
        }
    }

    sealed class DecodedRecord {
        data class Space(val record: ZenSpaceRecord) : DecodedRecord()
        data class Tab(val record: ZenTabRecord) : DecodedRecord()
        data class Folder(val record: ZenFolderRecord) : DecodedRecord()
        data class Split(val record: ZenSplitRecord) : DecodedRecord()
        data class Layout(val record: ZenLayoutRecord) : DecodedRecord()
    }

    fun decode(id: String, cleartext: JSONObject): DecodedRecord? {
        if ((cleartext.opt("deleted") as? Boolean) == true) return null
        val kindRaw = cleartext.optString("kind")
        val kind = RecordKind.entries.firstOrNull { it.name == kindRaw } ?: return null
        val data = cleartext.opt("data") as? JSONObject ?: return null
        return try {
            when (kind) {
                RecordKind.space -> DecodedRecord.Space(decodeSpace(data) ?: return null)
                RecordKind.tab -> DecodedRecord.Tab(decodeTab(data) ?: return null)
                RecordKind.folder -> DecodedRecord.Folder(decodeFolder(data) ?: return null)
                RecordKind.split -> DecodedRecord.Split(decodeSplit(data) ?: return null)
                RecordKind.layout -> DecodedRecord.Layout(decodeLayout(data))
                RecordKind.container -> return null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSpace(data: JSONObject): ZenSpaceRecord? {
        val uuid = optStringOrNull(data, "uuid")
        if (uuid.isNullOrEmpty()) return null
        return ZenSpaceRecord(
            uuid = uuid,
            name = optStringOrNull(data, "name"),
            icon = optStringOrNull(data, "icon"),
            theme = data.optJSONObject("theme")?.let { runCatching { ZenSpaceTheme.decode(it) }.getOrNull() },
            containerGuid = optStringOrNull(data, "containerGuid"),
            children = optStringList(data, "children"),
        )
    }

    private fun decodeTab(data: JSONObject): ZenTabRecord? {
        val tabId = optStringOrNull(data, "tabId") ?: return null
        val url = optStringOrNull(data, "url") ?: return null
        return ZenTabRecord(
            tabId = tabId,
            url = url,
            title = optStringOrNull(data, "title"),
            icon = optStringOrNull(data, "icon"),
            containerGuid = optStringOrNull(data, "containerGuid"),
            essential = parseFlag(data, "essential"),
            workspaceUuid = optStringOrNull(data, "workspaceUuid"),
            folderId = optStringOrNull(data, "folderId"),
            staticLabel = optStringOrNull(data, "staticLabel"),
            hasStaticIcon = if (data.has("hasStaticIcon") && !data.isNull("hasStaticIcon")) data.optBoolean("hasStaticIcon") else null,
            defaultContainer = if (data.has("defaultContainer") && !data.isNull("defaultContainer")) data.optBoolean("defaultContainer") else null,
            pinned = parseFlag(data, "pinned"),
        )
    }

    internal fun parseFlag(obj: JSONObject, key: String): Boolean? =
        when (val value: Any? = obj.opt(key)) {
            is Boolean -> value
            is String -> when (value) {
                "true", "1" -> true
                "false", "0" -> false
                else -> null
            }
            else -> null
        }

    private fun decodeFolder(data: JSONObject): ZenFolderRecord? {
        val folderId = optStringOrNull(data, "folderId") ?: return null
        return ZenFolderRecord(
            folderId = folderId,
            name = optStringOrNull(data, "name"),
            icon = optStringOrNull(data, "icon"),
            workspaceUuid = optStringOrNull(data, "workspaceUuid"),
            parentFolderId = optStringOrNull(data, "parentFolderId"),
            children = optStringList(data, "children"),
            live = decodeLiveFolder(data.optJSONObject("live")),
        )
    }

    private fun decodeLiveFolder(live: JSONObject?): ZenLiveFolder? {
        live ?: return null
        val type = optStringOrNull(live, "type")?.trim()?.takeIf { it.isNotEmpty() }
        val url = live.optJSONObject("state")?.let { optStringOrNull(it, "url") }
        return ZenLiveFolder(type = type, sourceURL = normalizeSourceUrl(url))
    }

    internal fun normalizeSourceUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrEmpty()) return null
        return value
    }

    private fun decodeSplit(data: JSONObject): ZenSplitRecord? {
        val splitId = optStringOrNull(data, "splitId") ?: return null
        return ZenSplitRecord(
            splitId = splitId,
            gridType = optStringOrNull(data, "gridType"),
            tabs = optStringList(data, "tabs"),
            workspaceUuid = optStringOrNull(data, "workspaceUuid"),
            folderId = optStringOrNull(data, "folderId"),
            pinned = parseFlag(data, "pinned"),
        )
    }

    private fun decodeLayout(data: JSONObject): ZenLayoutRecord {
        val spaces = optStringList(data, "spaces")
        var essentials: Map<String, List<String>>? = null
        val rawEssentials = data.opt("essentials")
        if (rawEssentials is JSONObject) {
            val map = linkedMapOf<String, List<String>>()
            for (key in rawEssentials.keys()) {
                val arr = rawEssentials.opt(key)
                if (arr is JSONArray) {
                    val ids = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        (arr.opt(i) as? String)?.let(ids::add)
                    }
                    map[key] = ids
                }
            }
            essentials = map.ifEmpty { null }
        }
        return ZenLayoutRecord(spaces = spaces, essentials = essentials)
    }

    internal fun isLocalUrl(url: String): Boolean {
        val scheme = runCatching { URI(url.trim()).scheme?.lowercase(Locale.ROOT) }.getOrNull() ?: return true
        return scheme in setOf("about", "chrome", "file", "data", "javascript", "blob", "moz-extension", "resource")
    }

    internal fun optStringOrNull(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.opt(key) as? String
    }

    internal fun optDoubleOrNull(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val v: Any? = obj.opt(key)) {
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull()
            else -> null
        }
    }

    private fun optStringList(obj: JSONObject, key: String): List<String>? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val arr = obj.opt(key) as? JSONArray ?: return null
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            (arr.opt(i) as? String)?.let(out::add)
        }
        return out
    }

    fun encodeSnapshot(snapshot: ZenSnapshot): JSONObject {
        val root = JSONObject()
        val spaces = JSONArray()
        for (space in snapshot.spaces) {
            val s = JSONObject()
            s.put("id", space.id)
            s.put("name", space.name)
            space.icon?.let { s.put("icon", it) }
            space.containerGuid?.let { s.put("containerGuid", it) }
            space.theme?.let { theme ->
                val t = JSONObject()
                theme.type?.let { t.put("type", it) }
                val dots = JSONArray()
                theme.dots.forEach { dots.put(it.color.hexString) }
                t.put("gradientColors", dots)
                theme.opacity?.let { t.put("opacity", it) }
                theme.texture?.let { t.put("texture", it) }
                theme.lightness?.let { t.put("lightness", it) }
                s.put("theme", t)
            }
            s.put("themeColors", JSONArray().apply { space.themeColors.forEach(::put) })
            space.themeOpacity?.let { s.put("themeOpacity", it) }
            s.put("pinned", encodeItems(space.pinned))
            s.put("tabs", encodeItems(space.tabs))
            spaces.put(s)
        }
        root.put("spaces", spaces)
        val essentials = JSONObject()
        for ((bucket, tabs) in snapshot.essentials) {
            essentials.put(bucket, JSONArray().apply { tabs.forEach { put(encodeTab(it)) } })
        }
        root.put("essentials", essentials)
        snapshot.separateEssentialsPref?.let { root.put("separateEssentialsPref", it) }
        root.put("normalTabsCapability", snapshot.normalTabsCapability.name.lowercase(Locale.ROOT))
        root.put("fetchedAtMillis", snapshot.fetchedAtMillis)
        return root
    }

    private fun encodeItems(items: List<ZenItem>): JSONArray = JSONArray().apply {
        for (item in items) {
            val entry = JSONObject()
            when (item) {
                is ZenItem.Tab -> entry.put("type", "tab").put("tab", encodeTab(item.tab))
                is ZenItem.Folder -> entry.put("type", "folder").put("folder", encodeFolder(item.folder))
                is ZenItem.Split -> {
                    val s = JSONObject().put("id", item.split.id)
                    item.split.gridType?.let { s.put("gridType", it) }
                    s.put("tabs", JSONArray().apply { item.split.tabs.forEach { put(encodeTab(it)) } })
                    entry.put("type", "split").put("split", s)
                }
            }
            put(entry)
        }
    }

    private fun encodeFolder(folder: ZenFolder): JSONObject {
        val f = JSONObject().put("id", folder.id).put("name", folder.name)
        folder.icon?.let { f.put("icon", it) }
        folder.live?.let { live ->
            val l = JSONObject()
            live.type?.let { l.put("type", it) }
            live.sourceURL?.let { l.put("sourceURL", it) }
            f.put("live", l)
        }
        f.put("tabs", JSONArray().apply { folder.tabs.forEach { put(encodeTab(it)) } })
        folder.subfolders?.takeIf { it.isNotEmpty() }?.let { subs ->
            f.put("subfolders", JSONArray().apply { subs.forEach { put(encodeFolder(it)) } })
        }
        return f
    }

    private fun encodeTab(tab: ZenTab): JSONObject {
        val t = JSONObject().put("id", tab.id).put("url", tab.url).put("title", tab.title)
        tab.iconURL?.let { t.put("iconURL", it) }
        tab.icon?.let { t.put("icon", it) }
        tab.hasStaticIcon?.let { t.put("hasStaticIcon", it) }
        tab.staticLabel?.let { t.put("staticLabel", it) }
        return t
    }

    fun decodeSnapshot(root: JSONObject): ZenSnapshot? = runCatching {
        val spaces = mutableListOf<ZenSpace>()
        val spacesArr = root.optJSONArray("spaces") ?: JSONArray()
        for (i in 0 until spacesArr.length()) {
            val s = spacesArr.optJSONObject(i) ?: continue
            val id = s.optString("id")
            if (id.isEmpty()) continue
            val theme = s.optJSONObject("theme")?.let { runCatching { ZenSpaceTheme.decode(it) }.getOrNull() }
                ?: run {
                    val hexes = mutableListOf<String>()
                    s.optJSONArray("themeColors")?.let { arr ->
                        for (j in 0 until arr.length()) (arr.opt(j) as? String)?.let(hexes::add)
                    }
                    if (hexes.isNotEmpty()) ZenSpaceTheme.fromGradientColors(hexes, optDoubleOrNull(s, "themeOpacity")) else null
                }
            spaces.add(
                ZenSpace(
                    id = id,
                    name = s.optString("name", ""),
                    icon = optStringOrNull(s, "icon"),
                    containerGuid = optStringOrNull(s, "containerGuid"),
                    theme = theme,
                    pinned = decodeItems(s.optJSONArray("pinned")),
                    tabs = decodeItems(s.optJSONArray("tabs")),
                ),
            )
        }
        val essentials = linkedMapOf<String, List<ZenTab>>()
        root.optJSONObject("essentials")?.let { eo ->
            for (key in eo.keys()) {
                val list = mutableListOf<ZenTab>()
                eo.optJSONArray(key)?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { to -> decodeCachedTab(to)?.let(list::add) }
                    }
                }
                if (list.isNotEmpty()) essentials[key] = list
            }
        }
        val fetchedAtMillis = if (root.has("fetchedAtMillis")) root.optLong("fetchedAtMillis", 0L) else 0L
        val capabilityRaw = optStringOrNull(root, "normalTabsCapability")
        val capability = NormalTabsCapability.entries
            .firstOrNull { it.name.equals(capabilityRaw, ignoreCase = true) }
            ?: NormalTabsCapability.ABSENT
        ZenSnapshot(spaces, essentials, fetchedAtMillis, root.opt("separateEssentialsPref") as? Boolean, capability)
    }.getOrNull()

    private fun decodeItems(arr: JSONArray?): List<ZenItem> {
        val items = mutableListOf<ZenItem>()
        arr ?: return items
        for (j in 0 until arr.length()) {
            val entry = arr.optJSONObject(j) ?: continue
            val tabObj = entry.optJSONObject("tab")
            val folderObj = entry.optJSONObject("folder")
            val splitObj = entry.optJSONObject("split")
            when {
                tabObj != null -> decodeCachedTab(tabObj)?.let { items.add(ZenItem.Tab(it)) }
                folderObj != null -> decodeCachedFolder(folderObj)?.let { items.add(ZenItem.Folder(it)) }
                splitObj != null -> {
                    val sid = splitObj.optString("id")
                    if (sid.isNotEmpty()) {
                        val tabs = mutableListOf<ZenTab>()
                        splitObj.optJSONArray("tabs")?.let { ta ->
                            for (k in 0 until ta.length()) {
                                ta.optJSONObject(k)?.let { to -> decodeCachedTab(to)?.let(tabs::add) }
                            }
                        }
                        items.add(ZenItem.Split(ZenSplit(sid, optStringOrNull(splitObj, "gridType"), tabs)))
                    }
                }
            }
        }
        return items
    }

    private fun decodeCachedFolder(folderObj: JSONObject): ZenFolder? {
        val fid = folderObj.optString("id")
        if (fid.isEmpty()) return null
        val tabs = mutableListOf<ZenTab>()
        folderObj.optJSONArray("tabs")?.let { ta ->
            for (k in 0 until ta.length()) {
                ta.optJSONObject(k)?.let { to -> decodeCachedTab(to)?.let(tabs::add) }
            }
        }
        val subfolders = mutableListOf<ZenFolder>()
        folderObj.optJSONArray("subfolders")?.let { sa ->
            for (k in 0 until sa.length()) {
                sa.optJSONObject(k)?.let { fo -> decodeCachedFolder(fo)?.let(subfolders::add) }
            }
        }
        return ZenFolder(
            id = fid,
            name = folderObj.optString("name", ""),
            icon = optStringOrNull(folderObj, "icon"),
            tabs = tabs,
            subfolders = subfolders.takeIf { it.isNotEmpty() },
            live = folderObj.optJSONObject("live")?.let { l ->
                ZenLiveFolder(optStringOrNull(l, "type"), optStringOrNull(l, "sourceURL"))
            },
        )
    }

    private fun decodeCachedTab(t: JSONObject): ZenTab? {
        val id = optStringOrNull(t, "id") ?: return null
        val url = optStringOrNull(t, "url") ?: return null
        return ZenTab(
            id = id,
            url = url,
            title = t.optString("title", ""),
            iconURL = optStringOrNull(t, "iconURL"),
            icon = optStringOrNull(t, "icon"),
            hasStaticIcon = if (t.has("hasStaticIcon") && !t.isNull("hasStaticIcon")) t.optBoolean("hasStaticIcon") else null,
            staticLabel = optStringOrNull(t, "staticLabel"),
        )
    }

    fun newTabRecordId(): String = UUID.randomUUID().toString().lowercase(Locale.ROOT)
}
