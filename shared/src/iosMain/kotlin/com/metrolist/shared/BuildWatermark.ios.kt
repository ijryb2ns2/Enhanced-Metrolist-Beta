package com.metrolist.shared

import platform.Foundation.NSBundle

private const val BUILD_WATERMARK_INFO_KEY = "MetrolistBuildWatermark"

internal actual fun buildWatermark(): String =
    (NSBundle.mainBundle.objectForInfoDictionaryKey(BUILD_WATERMARK_INFO_KEY) as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "dev"
