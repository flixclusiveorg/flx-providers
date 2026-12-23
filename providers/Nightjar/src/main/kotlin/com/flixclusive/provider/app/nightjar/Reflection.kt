package com.flixclusive.provider.app.nightjar

import kotlin.coroutines.intrinsics.intercepted
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

internal fun Any.get(getter: String): Any? = javaClass.getMethod(getter).apply { isAccessible = true }.invoke(this)

internal fun Any.read(field: String): Any? = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)

internal suspend fun Any.callSuspend(name: String, vararg args: Any?): Any? =
    suspendCoroutineUninterceptedOrReturn { caller ->
        javaClass.methods
            .first { it.name == name && it.parameterCount == args.size + 1 }
            .apply { isAccessible = true }
            .invoke(this, *args, caller.intercepted())
    }
