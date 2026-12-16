/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import platform.Foundation.NSURL
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.presentLimitedLibraryPickerFromViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString

/** The platform actions of UIKit: the Settings app and the limited-library picker. */
object IosAppActions : AppActions {
    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any?>(), null)
    }

    @Suppress("DEPRECATION") // keyWindow is the simple way to find the window; the scene API is not needed here.
    override fun choosePhotos() {
        val controller = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        PHPhotoLibrary.sharedPhotoLibrary().presentLimitedLibraryPickerFromViewController(controller)
    }

    override fun sendPhotosNow(onPicked: (List<String>) -> Unit) = IosPhotoPicker.pick(onPicked)

    override fun canOpen(url: String): Boolean {
        val target = NSURL.URLWithString(url) ?: return false
        return UIApplication.sharedApplication.canOpenURL(target)
    }

    override fun openUrl(url: String) {
        val target = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(target, emptyMap<Any?, Any?>(), null)
    }
}
