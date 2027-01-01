package io.github.fiendforge.flauncher

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject

data class AppEntry(
    val pkg: String,
    val label: String,
    val alias: String,
    val hidden: Boolean,
    val iconPng: ByteArray?,
    val priority: Int,
    val lastLaunch: Long,
    // Option-carrying shortcut variant of a base app (0 = base app).
    val shortcutId: Long = 0,
    val action: String = "",
    val data: String = "",
    val extras: String = "",
    val component: String = "",
    val type: String = "",
) {
    val isShortcut: Boolean get() = shortcutId != 0L
}

// App catalog in SQLite. Built once from launchable apps, then only
// refreshed manually from settings so startup never scans PackageManager.
class Store(context: Context) : SQLiteOpenHelper(context, "launcher.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE apps (
                package TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                alias TEXT NOT NULL DEFAULT '',
                hidden INTEGER NOT NULL DEFAULT 0,
                icon BLOB,
                priority INTEGER NOT NULL DEFAULT 0,
                last_launch INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        createShortcuts(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createShortcuts(db)
        if (oldVersion < 3) {
            try {
                db.execSQL("ALTER TABLE shortcuts ADD COLUMN type TEXT NOT NULL DEFAULT ''")
            } catch (e: Exception) { /* fresh table already has it */ }
        }
        if (oldVersion < 4) {
            // priority became priority (manually adjustable, may be
            // negative). RENAME COLUMN needs SQLite 3.25+; fall back to
            // rebuilding the table on older devices.
            renamePriorityColumn(db, "apps",
                "package TEXT PRIMARY KEY, label TEXT NOT NULL, " +
                "alias TEXT NOT NULL DEFAULT '', hidden INTEGER NOT NULL DEFAULT 0, " +
                "icon BLOB, priority INTEGER NOT NULL DEFAULT 0, " +
                "last_launch INTEGER NOT NULL DEFAULT 0",
                "package, label, alias, hidden, icon, priority, last_launch")
            renamePriorityColumn(db, "shortcuts",
                "id INTEGER PRIMARY KEY AUTOINCREMENT, package TEXT NOT NULL, " +
                "label TEXT NOT NULL, alias TEXT NOT NULL DEFAULT '', " +
                "hidden INTEGER NOT NULL DEFAULT 0, action TEXT NOT NULL DEFAULT '', " +
                "data TEXT NOT NULL DEFAULT '', extras TEXT NOT NULL DEFAULT '', " +
                "component TEXT NOT NULL DEFAULT '', type TEXT NOT NULL DEFAULT '', " +
                "priority INTEGER NOT NULL DEFAULT 0, " +
                "last_launch INTEGER NOT NULL DEFAULT 0",
                "id, package, label, alias, hidden, action, data, extras, " +
                "component, type, priority, last_launch")
        }
    }

    private fun createShortcuts(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS shortcuts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                package TEXT NOT NULL,
                label TEXT NOT NULL,
                alias TEXT NOT NULL DEFAULT '',
                hidden INTEGER NOT NULL DEFAULT 0,
                action TEXT NOT NULL DEFAULT '',
                data TEXT NOT NULL DEFAULT '',
                extras TEXT NOT NULL DEFAULT '',
                component TEXT NOT NULL DEFAULT '',
                type TEXT NOT NULL DEFAULT '',
                priority INTEGER NOT NULL DEFAULT 0,
                last_launch INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }


    private fun renamePriorityColumn(
        db: SQLiteDatabase, table: String, columns: String, select: String
    ) {
        try {
            db.execSQL("ALTER TABLE $table RENAME COLUMN launch_count TO priority")
        } catch (e: Exception) {
            db.execSQL("CREATE TABLE ${table}_new ($columns)")
            db.execSQL("INSERT INTO ${table}_new SELECT $select FROM $table")
            db.execSQL("DROP TABLE $table")
            db.execSQL("ALTER TABLE ${table}_new RENAME TO $table")
        }
    }

    fun isEmpty(): Boolean =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM apps", null).use {
            it.moveToFirst() && it.getInt(0) == 0
        }

    // Metadata only by default: icon blobs are the heavy part and are
    // fetched on demand (iconPng) so startup paints text first.
    fun loadAll(includeHidden: Boolean = false, withIcons: Boolean = false): List<AppEntry> {
        val where = if (includeHidden) "" else "WHERE hidden = 0"
        val iconCol = if (withIcons) "icon" else "NULL"
        val out = mutableListOf<AppEntry>()
        readableDatabase.rawQuery(
            "SELECT package, label, alias, hidden, $iconCol, priority, last_launch FROM apps $where",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += AppEntry(
                    pkg = c.getString(0),
                    label = c.getString(1),
                    alias = c.getString(2),
                    hidden = c.getInt(3) != 0,
                    iconPng = if (c.isNull(4)) null else c.getBlob(4),
                    priority = c.getInt(5),
                    lastLaunch = c.getLong(6),
                )
            }
        }
        // Shortcut variants sit beside their base app in the same list.
        val sWhere = if (includeHidden) "" else "WHERE s.hidden = 0"
        val sIcon = if (withIcons) "a.icon" else "NULL"
        readableDatabase.rawQuery(
            """SELECT s.id, s.package, s.label, s.alias, s.hidden, $sIcon,
               s.priority, s.last_launch, s.action, s.data, s.extras, s.component, s.type
               FROM shortcuts s LEFT JOIN apps a ON a.package = s.package $sWhere""",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += AppEntry(
                    pkg = c.getString(1),
                    label = c.getString(2),
                    alias = c.getString(3),
                    hidden = c.getInt(4) != 0,
                    iconPng = if (c.isNull(5)) null else c.getBlob(5),
                    priority = c.getInt(6),
                    lastLaunch = c.getLong(7),
                    shortcutId = c.getLong(0),
                    action = c.getString(8),
                    data = c.getString(9),
                    extras = c.getString(10),
                    component = c.getString(11),
                    type = c.getString(12),
                )
            }
        }
        return out
    }

    fun addShortcut(e: AppEntry): Long {
        val v = ContentValues().apply {
            put("package", e.pkg); put("label", e.label); put("alias", e.alias)
            put("hidden", if (e.hidden) 1 else 0)
            put("action", e.action); put("data", e.data)
            put("extras", e.extras); put("component", e.component); put("type", e.type)
            put("priority", e.priority.coerceIn(-127, 128))
        }
        return writableDatabase.insert("shortcuts", null, v)
    }

    fun updateShortcut(e: AppEntry) {
        val v = ContentValues().apply {
            put("label", e.label); put("alias", e.alias)
            put("hidden", if (e.hidden) 1 else 0)
            put("action", e.action); put("data", e.data)
            put("extras", e.extras); put("component", e.component); put("type", e.type)
            put("priority", e.priority.coerceIn(-127, 128))
        }
        writableDatabase.update("shortcuts", v, "id = ?", arrayOf(e.shortcutId.toString()))
    }

    fun deleteShortcut(id: Long) {
        writableDatabase.delete("shortcuts", "id = ?", arrayOf(id.toString()))
    }

    fun iconPng(pkg: String): ByteArray? =
        readableDatabase.rawQuery(
            "SELECT icon FROM apps WHERE package = ?", arrayOf(pkg)
        ).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getBlob(0) else null
        }

    // Enumerate launchable apps and merge into the DB. Existing alias /
    // hidden / history are preserved; vanished packages are removed.
    // Returns (added, removed, total).
    fun refreshFromSystem(context: Context): Triple<Int, Int, Int> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = LinkedHashMap<String, Pair<String, ByteArray?>>()
        for (ri in pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == context.packageName) continue
            if (found.containsKey(pkg)) continue
            val label = ri.loadLabel(pm).toString()
            val icon = try {
                drawableToPng(ri.loadIcon(pm))
            } catch (e: Exception) {
                null
            }
            found[pkg] = label to icon
        }

        val db = writableDatabase
        var added = 0
        var removed = 0
        db.beginTransaction()
        try {
            val existing = mutableSetOf<String>()
            db.rawQuery("SELECT package FROM apps", null).use { c ->
                while (c.moveToNext()) existing += c.getString(0)
            }
            for ((pkg, labelIcon) in found) {
                if (pkg in existing) {
                    val v = ContentValues().apply {
                        put("label", labelIcon.first)
                        if (labelIcon.second != null) put("icon", labelIcon.second)
                    }
                    db.update("apps", v, "package = ?", arrayOf(pkg))
                } else {
                    val v = ContentValues().apply {
                        put("package", pkg)
                        put("label", labelIcon.first)
                        put("icon", labelIcon.second)
                    }
                    db.insert("apps", null, v)
                    added++
                }
            }
            for (pkg in existing) {
                if (pkg !in found) {
                    db.delete("apps", "package = ?", arrayOf(pkg))
                    removed++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Triple(added, removed, found.size)
    }

    fun updateAlias(pkg: String, alias: String, hidden: Boolean) {
        val v = ContentValues().apply {
            put("alias", alias)
            put("hidden", if (hidden) 1 else 0)
        }
        writableDatabase.update("apps", v, "package = ?", arrayOf(pkg))
    }

    fun recordLaunch(entry: AppEntry) {
        if (entry.isShortcut) {
            writableDatabase.execSQL(
                "UPDATE shortcuts SET priority = MIN(priority + 1, 128), last_launch = ? WHERE id = ?",
                arrayOf<Any>(System.currentTimeMillis(), entry.shortcutId)
            )
        } else {
            writableDatabase.execSQL(
                "UPDATE apps SET priority = MIN(priority + 1, 128), last_launch = ? WHERE package = ?",
                arrayOf<Any>(System.currentTimeMillis(), entry.pkg)
            )
        }
    }


    // Manual priority adjustment, clamped to -127..128.
    fun setPriority(pkg: String, shortcutId: Long, value: Int) {
        val v = ContentValues().apply { put("priority", value.coerceIn(-127, 128)) }
        if (shortcutId != 0L) {
            writableDatabase.update("shortcuts", v, "id = ?", arrayOf(shortcutId.toString()))
        } else {
            writableDatabase.update("apps", v, "package = ?", arrayOf(pkg))
        }
    }

    // Export alias differences (alias set, hidden, or priority set) and
    // all mod entries as JSON. Icons and last-launch are not included;
    // empty fields omitted.
    fun exportJson(): String {
        val aliases = JSONArray()
        readableDatabase.rawQuery(
            "SELECT package, alias, hidden, priority FROM apps WHERE alias != '' OR hidden != 0 OR priority != 0 ORDER BY package",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val o = JSONObject()
                o.put("package", c.getString(0))
                if (c.getString(1).isNotEmpty()) o.put("alias", c.getString(1))
                if (c.getInt(2) != 0) o.put("hidden", true)
                if (c.getInt(3) != 0) o.put("priority", c.getInt(3))
                aliases.put(o)
            }
        }
        val mods = JSONArray()
        readableDatabase.rawQuery(
            "SELECT package, label, alias, hidden, action, data, extras, component, type, priority FROM shortcuts ORDER BY package, label",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val o = JSONObject()
                o.put("package", c.getString(0))
                o.put("label", c.getString(1))
                if (c.getString(2).isNotEmpty()) o.put("alias", c.getString(2))
                if (c.getInt(3) != 0) o.put("hidden", true)
                if (c.getString(4).isNotEmpty()) o.put("action", c.getString(4))
                if (c.getString(5).isNotEmpty()) o.put("data", c.getString(5))
                val extras = extrasToJson(c.getString(6))
                if (extras.length() > 0) o.put("extras", extras)
                if (c.getString(7).isNotEmpty()) o.put("component", c.getString(7))
                if (c.getString(8).isNotEmpty()) o.put("type", c.getString(8))
                if (c.getInt(9) != 0) o.put("priority", c.getInt(9))
                mods.put(o)
            }
        }
        val root = JSONObject()
        root.put("format", "fiendlauncher")
        root.put("version", 1)
        root.put("aliases", aliases)
        root.put("mods", mods)
        return root.toString(2)
    }

    // Full replace import: existing alias differences and mods are cleared
    // first. Entries whose base app is not in the catalog are ignored.
    // Returns (aliases applied, mods applied, ignored).
    // Throws on malformed input before anything is cleared.
    fun importJson(text: String): Triple<Int, Int, Int> {
        val root = JSONObject(text)
        require(root.optString("format") == "fiendlauncher") { "format" }
        require(root.optInt("version", 0) == 1) { "version" }
        val aliases = root.optJSONArray("aliases") ?: JSONArray()
        val mods = root.optJSONArray("mods") ?: JSONArray()

        val db = writableDatabase
        var appliedAliases = 0
        var appliedMods = 0
        var ignored = 0
        db.beginTransaction()
        try {
            val known = mutableSetOf<String>()
            db.rawQuery("SELECT package FROM apps", null).use { c ->
                while (c.moveToNext()) known += c.getString(0)
            }
            db.execSQL("UPDATE apps SET alias = '', hidden = 0, priority = 0")
            db.execSQL("DELETE FROM shortcuts")
            for (i in 0 until aliases.length()) {
                val o = aliases.getJSONObject(i)
                val pkg = o.optString("package")
                if (pkg !in known) { ignored++; continue }
                val v = ContentValues().apply {
                    put("alias", o.optString("alias"))
                    put("hidden", if (o.optBoolean("hidden")) 1 else 0)
                    put("priority", o.optInt("priority", 0).coerceIn(-127, 128))
                }
                db.update("apps", v, "package = ?", arrayOf(pkg))
                appliedAliases++
            }
            for (i in 0 until mods.length()) {
                val o = mods.getJSONObject(i)
                val pkg = o.optString("package")
                if (pkg !in known) { ignored++; continue }
                val v = ContentValues().apply {
                    put("package", pkg)
                    put("label", o.optString("label"))
                    put("alias", o.optString("alias"))
                    put("hidden", if (o.optBoolean("hidden")) 1 else 0)
                    put("action", o.optString("action"))
                    put("data", o.optString("data"))
                    put("extras", extrasFromJson(o.optJSONObject("extras")))
                    put("component", o.optString("component"))
                    put("type", o.optString("type"))
                    put("priority", o.optInt("priority", 0).coerceIn(-127, 128))
                }
                db.insert("shortcuts", null, v)
                appliedMods++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Triple(appliedAliases, appliedMods, ignored)
    }

    // extras are stored as key=value lines; in JSON they are an object
    // with typed values (boolean / integer / string).
    private fun extrasToJson(lines: String): JSONObject {
        val o = JSONObject()
        for (line in lines.lines()) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1)
            when {
                value == "true" -> o.put(key, true)
                value == "false" -> o.put(key, false)
                value.toLongOrNull() != null -> o.put(key, value.toLong())
                else -> o.put(key, value)
            }
        }
        return o
    }

    private fun extrasFromJson(o: JSONObject?): String {
        if (o == null) return ""
        val lines = mutableListOf<String>()
        for (key in o.keys()) {
            lines += "$key=${o.get(key)}"
        }
        return lines.joinToString("\n")
    }

    fun clearPriority() {
        writableDatabase.execSQL("UPDATE apps SET priority = 0")
        writableDatabase.execSQL("UPDATE shortcuts SET priority = 0")
    }

    private fun drawableToPng(d: Drawable): ByteArray {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }
}

// Search normalization, same rules as launcher_proto: lowercase,
// fullwidth to halfwidth, katakana to hiragana, drop - and _.
fun normalize(s: String): String {
    val sb = StringBuilder()
    for (ch in s.lowercase()) {
        var c = ch
        if (c in '！'..'～') c = (c.code - 0xFEE0).toChar()
        if (c == '　') c = ' '
        if (c in 'ァ'..'ヶ') c = (c.code - 0x60).toChar()
        if (c == '-' || c == '_') continue
        sb.append(c)
    }
    return sb.toString()
}

private fun isSubsequence(needle: String, hay: String): Boolean {
    var i = 0
    for (c in hay) {
        if (i < needle.length && c == needle[i]) i++
    }
    return i == needle.length
}

// Match quality for one query word against one target string.
// 0 prefix, 1 substring, 2 subsequence, -1 no match. * is a wildcard.
private fun wordQuality(word: String, target: String): Int {
    if (word.contains('*')) {
        val pattern = word.split('*').joinToString(".*") { Regex.escape(it) }
        return if (Regex(pattern).containsMatchIn(target)) 1 else -1
    }
    return when {
        target.startsWith(word) -> 0
        target.contains(word) -> 1
        isSubsequence(word, target) -> 2
        else -> -1
    }
}

// Leading package segments that carry no search value.
private val PACKAGE_PREFIXES = setOf(
    "com", "org", "net", "io", "co", "jp", "me", "app", "android"
)

// Filter and rank. Empty query: history order, then label.
fun search(apps: List<AppEntry>, query: String): List<AppEntry> {
    val q = normalize(query).trim()
    if (q.isEmpty()) {
        return apps.sortedWith(
            compareByDescending<AppEntry> { it.priority }
                .thenByDescending { it.lastLaunch }
                .thenBy { it.label.lowercase() }
        )
    }
    val words = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val scored = mutableListOf<Pair<Int, AppEntry>>()
    for (app in apps) {
        val targets = listOf(normalize(app.label), normalize(app.alias))
            .flatMap { it.split(Regex("[\\s,]+")) }
            .filter { it.isNotEmpty() } + normalize(app.label)
        // Package name segments also match, so many apps are findable
        // without an alias. The com/org/jp-style prefix is dropped, and
        // package matches rank one step below label/alias matches.
        val segments = app.pkg.lowercase().split('.')
            .dropWhile { it in PACKAGE_PREFIXES }
            .map { normalize(it) }
            .filter { it.isNotEmpty() }
        val packageTargets = segments + segments.joinToString("")
        var total = 0
        var ok = true
        for (w in words) {
            val bestLabel = targets.minOfOrNull { t ->
                val quality = wordQuality(w, t)
                if (quality < 0) Int.MAX_VALUE else quality
            } ?: Int.MAX_VALUE
            val bestPackage = packageTargets.minOfOrNull { t ->
                val quality = wordQuality(w, t)
                if (quality < 0) Int.MAX_VALUE else quality + 1
            } ?: Int.MAX_VALUE
            val best = minOf(bestLabel, bestPackage)
            if (best == Int.MAX_VALUE) {
                ok = false
                break
            }
            total += best
        }
        if (ok) scored += total to app
    }
    return scored.sortedWith(
        compareBy<Pair<Int, AppEntry>> { it.first }
            .thenByDescending { it.second.priority }
            .thenByDescending { it.second.lastLaunch }
            .thenBy { it.second.label.lowercase() }
    ).map { it.second }
}
