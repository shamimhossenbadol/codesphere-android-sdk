@file:OptIn(InternalCodesphereApi::class)
@file:JvmName("CodespherePushSetup")

package com.codesphere.sdk.push

import android.util.Log
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.InternalCodesphereApi

private val disabled = CodespherePush(null)

public fun Codesphere.enablePush(config: PushConfig = PushConfig()) {
    val host = host
    if (host == null) {
        Log.w("Codesphere", "enablePush ignored: call Codesphere.init(context, config) first")
        return
    }
    synchronized(PushRuntime) {
        if (PushRuntime.current != null) return
        try {
            val runtime = PushRuntime(host, config)
            PushRuntime.current = runtime
            pushApi = CodespherePush(runtime)
            host.install(runtime)
            runtime.start()
        } catch (e: RuntimeException) {
            Log.e("Codesphere", "push could not be enabled", e)
        }
    }
}

@Volatile
private var pushApi: CodespherePush? = null

public val Codesphere.push: CodespherePush get() = pushApi ?: disabled
