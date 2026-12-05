/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.darwin.NSObject

/**
 * The system's Photos picker, for the photos and videos the user chooses to send now. The result is the local ids of
 * the chosen items, the same ids the app reads the library by. The picker runs out of process, so it needs no access
 * of its own; the library is read later, when the ids are queued.
 */
object IosPhotoPicker {
    /** Keeps the delegate alive while the picker is shown: UIKit does not retain its delegate. */
    private var active: PickerDelegate? = null

    /** Shows the picker; [onPicked] gets the local ids of what was chosen, empty when the user cancels. */
    @Suppress("DEPRECATION") // keyWindow is the simple way to find the window, as in IosAppActions.
    fun pick(onPicked: (List<String>) -> Unit) {
        val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        val configuration = PHPickerConfiguration(photoLibrary = PHPhotoLibrary.sharedPhotoLibrary()).apply {
            selectionLimit = 0L
            filter = PHPickerFilter.anyFilterMatchingSubfilters(
                listOf(PHPickerFilter.imagesFilter, PHPickerFilter.videosFilter),
            )
        }
        val delegate = PickerDelegate { ids ->
            active = null
            onPicked(ids)
        }
        active = delegate
        val controller = PHPickerViewController(configuration = configuration)
        controller.delegate = delegate
        root.presentViewController(controller, animated = true, completion = null)
    }

    /** Receives the picker's result: dismisses the picker and passes the local ids of the items chosen. */
    private class PickerDelegate(private val done: (List<String>) -> Unit) :
        NSObject(),
        PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val ids = didFinishPicking.filterIsInstance<PHPickerResult>().mapNotNull { it.assetIdentifier }
            done(ids)
        }
    }
}
