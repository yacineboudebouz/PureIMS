package com.akatsa.pureims

import android.app.Application
import android.util.Log
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.KadbCertPolicy
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import okio.Path.Companion.toPath
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File

/**
 * Process-wide initialization that must run for *every* entry point — UI, ADB broker
 * instrumentation, and the headless boot worker alike.
 */
class PureImsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        initHiddenApiBypass()
        initKadbCert()
    }

    private fun initHiddenApiBypass() {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
            .onFailure { Log.e(TAG, "Failed to apply HiddenApiBypass exemptions", it) }
    }

    /**
     * Persists the ADB key pair in the app's private storage. This is what makes pairing
     * survive reboots/app restarts, so apply-on-boot can reconnect without re-pairing
     * (as long as the user doesn't reset Wireless Debugging).
     */
    private fun initKadbCert() {
        runCatching {
            val privateKeyFile = File(filesDir, "kadb_private_key.pem")
            KadbCert.configure(
                store = OkioFilePrivateKeyStore(privateKeyFile.absolutePath.toPath()),
                policy = KadbCertPolicy(),
                additionalPrivateKeysPem = emptyList(),
            )
            KadbCert.ensureReady()
        }.onFailure { Log.e(TAG, "Failed to configure KadbCert", it) }
    }

    private companion object {
        const val TAG = "PureIMS"
    }
}
