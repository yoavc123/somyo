// KMK -->
package eu.kanade.tachiyomi.profile

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import androidx.core.content.edit
import eu.kanade.tachiyomi.ui.main.MainActivity

class ReaderProfiles(context: Context) {
    private val storage = context.getSharedPreferences("local_readers", Context.MODE_PRIVATE)
    val active = storage.getInt("active", 0)
    val count get() = storage.getInt("count", 1)

    var askOnLaunch: Boolean
        get() = storage.getBoolean("ask", false)
        set(value) = storage.edit { putBoolean("ask", value) }

    fun name(id: Int, fallback: String) = storage.getString("name_$id", null) ?: fallback

    fun fileName(original: String) = if (active == 0) original else "reader_${active}_$original"

    // Persist the choice before the old process exits. Never rename the original database.
    fun select(id: Int, name: String? = null): Boolean {
        require(id in 0..count && (id < count || !name.isNullOrBlank()))
        val editor = storage.edit().putInt("active", id)
        if (name != null) editor.putString("name_$id", name)
        if (id == count) editor.putInt("count", count + 1)
        return editor.commit()
    }
}

// Run outside the database-owning process so no cached repositories survive a switch.
class ProfileRestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra("pid", -1)
        if (savedInstanceState == null && pid > 0 && pid != Process.myPid()) {
            Process.killProcess(pid)
        }
        window.decorView.postDelayed({
            if (!isFinishing && !isDestroyed) {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                )
                finish()
            }
        }, 300)
    }
}
// KMK <--
