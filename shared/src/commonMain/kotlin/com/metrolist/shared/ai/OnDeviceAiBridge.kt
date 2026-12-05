/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ai

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Native on-device language model provider (e.g., Apple Intelligence `FoundationModels` on iOS 26+).
 * Runs locally with zero quota, zero API key, and no external server dependency.
 */
interface OnDeviceAiProvider {
    val isAvailable: Boolean
    val engineName: String

    fun generate(
        instructions: String,
        prompt: String,
        onComplete: (String?) -> Unit,
    )
}

/**
 * Process-wide bridge to an optional on-device language model.
 * Any timeout, model unavailability, or guardrail error resolves cleanly to `null` so the caller
 * falls back silently to the built-in zero-quota music engine.
 */
object OnDeviceAiBridge {
    private val providerRef = atomic<OnDeviceAiProvider?>(null)

    fun register(provider: OnDeviceAiProvider) {
        providerRef.value = provider
    }

    val isAvailable: Boolean
        get() = runCatching { providerRef.value?.isAvailable == true }.getOrDefault(false)

    val engineName: String?
        get() =
            runCatching {
                providerRef.value?.takeIf { it.isAvailable }?.engineName
            }.getOrNull()

    suspend fun generateOrNull(
        instructions: String,
        prompt: String,
        timeoutMs: Long = 3_500L,
    ): String? {
        val activeProvider = providerRef.value ?: return null
        if (!runCatching { activeProvider.isAvailable }.getOrDefault(false)) return null
        return runCatching {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    val settled = atomic(false)
                    try {
                        activeProvider.generate(instructions, prompt) { output ->
                            if (settled.compareAndSet(expect = false, update = true) && continuation.isActive) {
                                continuation.resume(output?.trim()?.takeIf { it.isNotEmpty() })
                            }
                        }
                    } catch (_: Throwable) {
                        if (settled.compareAndSet(expect = false, update = true) && continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }
            }
        }.getOrNull()
    }
}
