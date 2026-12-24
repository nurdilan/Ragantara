// Tiruan minimal kelas Android supaya logika bisa diuji di JVM biasa.
package android.content
open class Context(val filesDir: java.io.File) {
    private val prefs = mutableMapOf<String, SharedPreferences>()
    fun getSharedPreferences(n: String, mode: Int) = prefs.getOrPut(n) { SharedPreferences() }
    companion object { const val MODE_PRIVATE = 0 }
}
class SharedPreferences {
    private val map = mutableMapOf<String, String?>()
    fun getString(k: String, d: String?) = map[k] ?: d
    fun edit() = Editor()
    inner class Editor {
        fun putString(k: String, v: String?): Editor { map[k] = v; return this }
        fun clear(): Editor { map.clear(); return this }
        fun apply() {}
    }
}
