package com.example.data

import android.content.Context

internal object IntegrityGuard {
    fun isIntact(context: Context): Boolean = true
    fun verifyOrCrash(context: Context) {}
}
