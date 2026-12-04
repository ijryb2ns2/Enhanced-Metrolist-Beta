package com.metrolist.shared.ui.utils

enum class AppDeviceType {
    IPAD,
    IPHONE,
    ANDROID,
    DESKTOP,
}

expect fun currentAppDeviceType(): AppDeviceType
