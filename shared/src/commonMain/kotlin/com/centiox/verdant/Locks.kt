package com.centiox.verdant

/** Runs [block] while holding [lock]'s monitor. */
expect inline fun <T> locked(lock: Any, block: () -> T): T
