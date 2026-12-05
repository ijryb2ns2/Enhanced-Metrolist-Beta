package com.metrolist.shared.ui.utils

import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad
import platform.UIKit.UIUserInterfaceIdiomPhone

actual fun currentAppDeviceType(): AppDeviceType =
    when (UIDevice.currentDevice.userInterfaceIdiom) {
        UIUserInterfaceIdiomPad -> AppDeviceType.IPAD

        UIUserInterfaceIdiomPhone -> AppDeviceType.IPHONE

        else -> {
            if (UIDevice.currentDevice.model.contains("iPad", ignoreCase = true)) {
                AppDeviceType.IPAD
            } else {
                AppDeviceType.IPHONE
            }
        }
    }
