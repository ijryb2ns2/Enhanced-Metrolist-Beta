package com.metrolist.shared.ui.utils

enum class AppDeviceType {
    IPAD,
    IPHONE,
    ANDROID,
    DESKTOP,
}

internal val AppDeviceType.isAppleMobile: Boolean
    get() = this == AppDeviceType.IPAD || this == AppDeviceType.IPHONE

expect fun currentAppDeviceType(): AppDeviceType
