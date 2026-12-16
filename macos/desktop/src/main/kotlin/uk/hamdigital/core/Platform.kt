// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
// Desktop platform layer replacing Android's Context, SharedPreferences, DataStore and Log.
package uk.hamdigital.core

import java.io.File
import java.io.InputStream
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/** Filesystem locations and resources for the desktop app. */
object AppEnv {
    @Volatile private var root: File? = null

    /** [base] overrides the data directory (used by tests); otherwise ~/Library/Application Support/ARCH-ICOM. */
    fun init(base: File? = null) {
        if (base != null) {
            root = base.apply { mkdirs() }
            return
        }
        if (root == null) {
            root = File(System.getProperty("user.home"), "Library/Application Support/ARCH-ICOM").apply { mkdirs() }
        }
    }

    val filesDir: File get() { init(); return root!! }

    val cacheDir: File
        get() = File(System.getProperty("user.home"), "Library/Caches/ARCH-ICOM").apply { mkdirs() }

    fun file(name: String): File = File(filesDir, name)

    fun cache(name: String): File = File(cacheDir, name)

    /** Classpath resource lookup (assets are bundled under `assets/` in the jar). */
    fun asset(name: String): InputStream? {
        val clean = name.removePrefix("/").removePrefix("assets/")
        val loader = Thread.currentThread().contextClassLoader ?: AppEnv::class.java.classLoader
        return loader?.getResourceAsStream("assets/$clean")
            ?: AppEnv::class.java.classLoader?.getResourceAsStream("assets/$clean")
    }
}

/** A small SharedPreferences replacement backed by a .properties file. */
class DesktopPreferences(private val file: File) {
    private val lock = Any()
    private val values = LinkedHashMap<String, String>()

    init { load() }

    private fun load() {
        if (!file.isFile) return
        runCatching {
            val props = Properties()
            file.inputStream().use { props.load(it) }
            synchronized(lock) {
                for (key in props.stringPropertyNames()) values[key] = props.getProperty(key) ?: ""
            }
        }
    }

    fun getString(key: String, def: String? = null): String? = synchronized(lock) { values[key] ?: def }
    fun getBoolean(key: String, def: Boolean = false): Boolean = synchronized(lock) { values[key]?.toBooleanStrictOrNull() ?: def }
    fun getInt(key: String, def: Int = 0): Int = synchronized(lock) { values[key]?.toIntOrNull() ?: def }
    fun getLong(key: String, def: Long = 0L): Long = synchronized(lock) { values[key]?.toLongOrNull() ?: def }
    fun getStringSet(key: String, def: Set<String> = emptySet()): Set<String>? = synchronized(lock) {
        val raw = values[key] ?: return def
        if (raw.isEmpty()) emptySet() else raw.split('\n').toSet()
    }
    fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }
    fun keys(): Set<String> = synchronized(lock) { values.keys.toSet() }
    fun all(): Map<String, String> = synchronized(lock) { values.toMap() }

    inner class Editor {
        private val pending = LinkedHashMap<String, String?>()
        private var clearAll = false

        fun putString(key: String, value: String): Editor { pending[key] = value; return this }
        fun putBoolean(key: String, value: Boolean) = putString(key, value.toString())
        fun putInt(key: String, value: Int) = putString(key, value.toString())
        fun putLong(key: String, value: Long) = putString(key, value.toString())
        fun putStringSet(key: String, value: Set<String>): Editor = putString(key, value.joinToString("\n"))
        fun remove(key: String): Editor { pending[key] = null; return this }
        fun clear(): Editor { clearAll = true; pending.clear(); return this }

        fun commit(): Boolean = synchronized(lock) {
            if (clearAll) values.clear()
            for ((k, v) in pending) if (v == null) values.remove(k) else values[k] = v
            save()
            true
        }

        fun apply() { commit() }
    }

    fun edit(): Editor = Editor()

    private fun save() {
        val props = Properties()
        for ((k, v) in values) props.setProperty(k, v)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { props.store(it, "ARCH-ICOM macOS") }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}

/** Named preferences stores, persisted under <data>/prefs/<name>.properties. */
object PrefsStore {
    private val cache = ConcurrentHashMap<String, DesktopPreferences>()

    fun get(name: String): DesktopPreferences {
        val file = File(File(AppEnv.filesDir, "prefs"), "$name.properties")
        return cache.computeIfAbsent(file.absolutePath) { DesktopPreferences(File(it)) }
    }
}

/** Minimal logger (replaces android.util.Log). */
object Log {
    @Volatile var enabled: Boolean =
        System.getenv("ARCH_ICOM_DEBUG") != null || java.lang.Boolean.getBoolean("arch.icom.debug")

    @JvmStatic fun d(tag: String, msg: String) { if (enabled) println("D/$tag: $msg") }
    @JvmStatic fun i(tag: String, msg: String) { println("I/$tag: $msg") }
    @JvmStatic fun w(tag: String, msg: String) { System.err.println("W/$tag: $msg") }
    @JvmStatic fun w(tag: String, msg: String, err: Throwable?) {
        System.err.println("W/$tag: $msg" + (err?.let { " (${it.message})" } ?: ""))
    }
    @JvmStatic fun e(tag: String, msg: String) { System.err.println("E/$tag: $msg") }
    @JvmStatic fun e(tag: String, msg: String, err: Throwable?) {
        System.err.println("E/$tag: $msg" + (err?.let { " (${it.message})" } ?: ""))
    }
}
