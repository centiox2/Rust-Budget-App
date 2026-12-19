package com.centiox.verdant

actual inline fun <T> locked(lock: Any, block: () -> T): T = synchronized(lock, block)
