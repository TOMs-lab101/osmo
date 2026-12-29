package ai.osmo.provider

import android.content.SharedPreferences
import android.content.SharedPreferences.Editor

/**
 * In-memory [SharedPreferences] double for JVM unit tests.
 * [apply] is synchronous here (real Android defers it), which keeps tests
 * deterministic. Nothing here is wired into production.
 */
class FakeSharedPreferences : SharedPreferences {

    private val store = mutableMapOf<String, Any?>()

    override fun getAll(): Map<String, *> = store.toMap()

    override fun getString(key: String, defValue: String?): String? = store[key] as? String ?: defValue

    override fun getStringSet(key: String, defValue: Set<String>?): Set<String>? = null

    override fun getInt(key: String, defValue: Int): Int = 0

    override fun getLong(key: String, defValue: Long): Long = 0L

    override fun getFloat(key: String, defValue: Float): Float = 0f

    override fun getBoolean(key: String, defValue: Boolean): Boolean = false

    override fun contains(key: String): Boolean = store.containsKey(key)

    override fun edit(): Editor = FakeEditor(store)

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}

    private class FakeEditor(private val target: MutableMap<String, Any?>) : Editor {
        private val removals = mutableSetOf<String>()
        private val puts = mutableMapOf<String, Any?>()

        override fun putString(key: String, value: String?): Editor { puts[key] = value; return this }
        override fun putStringSet(key: String, values: Set<String>?): Editor = this
        override fun putInt(key: String, value: Int): Editor = this
        override fun putLong(key: String, value: Long): Editor = this
        override fun putFloat(key: String, value: Float): Editor = this
        override fun putBoolean(key: String, value: Boolean): Editor = this
        override fun remove(key: String): Editor { removals.add(key); return this }
        override fun clear(): Editor { puts.clear(); removals.addAll(target.keys); return this }

        override fun commit(): Boolean { apply(); return true }

        override fun apply() {
            removals.forEach { target.remove(it) }
            removals.clear()
            target.putAll(puts)
            puts.clear()
        }
    }
}
