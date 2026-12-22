package eu.kanade.tachiyomi.profile

// KMK -->
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.kmk.KMR

internal class ProfileSwitchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent.getStringExtra(ProfileRuntime.EXTRA_PROFILE)
        lifecycleScope.launch {
            val switched = if (target != null) {
                try {
                    withContext(Dispatchers.IO) {
                        withTimeoutOrNull(5_000) {
                            ProfileRuntime.openLease(this@ProfileSwitchActivity).use { handle ->
                                var lock = handle.channel.tryLock()
                                while (lock == null) {
                                    delay(50)
                                    lock = handle.channel.tryLock()
                                }
                                lock.use { ProfileRuntime.openRegistry(this@ProfileSwitchActivity).select(target) }
                                true
                            }
                        }
                    } ?: false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
            if (!switched) {
                Toast.makeText(
                    this@ProfileSwitchActivity,
                    stringResource(KMR.strings.profile_operation_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            startActivity(ProfileRuntime.mainIntent(this@ProfileSwitchActivity))
            finish()
        }
    }
}
// KMK <--
