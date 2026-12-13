package com.akatsa.pureims.domain

import android.os.PersistableBundle

/** A typed carrier-config value that knows how to write itself into a [PersistableBundle]. */
sealed interface CfgValue {
    fun putInto(bundle: PersistableBundle, key: String)

    data class Bool(val v: Boolean) : CfgValue {
        override fun putInto(bundle: PersistableBundle, key: String) = bundle.putBoolean(key, v)
    }

    data class IntVal(val v: Int) : CfgValue {
        override fun putInto(bundle: PersistableBundle, key: String) = bundle.putInt(key, v)
    }
}
