/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.util.Lock
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.IOException
import okio.Path
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSPredicate
import platform.Foundation.NSSortDescriptor
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.valueForKey
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAsset
import platform.Photos.PHAssetCollection
import platform.Photos.PHAssetCollectionSubtypeAlbumRegular
import platform.Photos.PHAssetCollectionTypeAlbum
import platform.Photos.PHAssetMediaTypeImage
import platform.Photos.PHAssetMediaTypeVideo
import platform.Photos.PHAssetResource
import platform.Photos.PHAssetResourceManager
import platform.Photos.PHAssetResourceRequestOptions
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAssetResourceTypeVideo
import platform.Photos.PHAssetSourceTypeUserLibrary
import platform.Photos.PHAuthorizationStatus
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusNotDetermined
import platform.Photos.PHChange
import platform.Photos.PHFetchOptions
import platform.Photos.PHFetchResult
import platform.Photos.PHPhotoLibrary
import platform.Photos.PHPhotoLibraryChangeObserverProtocol
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * The [PhotoGateway] over PhotoKit: the real photo library on the iPhone.
 *
 * Reads that stream or copy an original block the calling thread until PhotoKit's completion runs, as [PhotoGateway]
 * says. An original that is only in iCloud is not downloaded (no network): PhotoKit reports that as an error, which
 * reaches the caller as an [IOException] (M10 decision D2). Only the still photo of a Live Photo is listed (D3).
 * Limited access is read as the chosen subset (D8).
 */
class PhotoKitGateway : PhotoGateway {
    private val exclusion = Lock()
    private var exportsExcluded = false

    override fun access(): PhotoAccess =
        PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite).toPhotoAccess()

    /** Asks the user once and returns the access they give. The UI calls it before the first sync. */
    override suspend fun requestAccess(): PhotoAccess = suspendCancellableCoroutine { continuation ->
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { status ->
            continuation.resume(status.toPhotoAccess())
        }
    }

    override fun assets(): List<PhotoAsset> {
        when (access()) {
            PhotoAccess.DENIED, PhotoAccess.NOT_DETERMINED -> throw PhotoAccessDenied()
            PhotoAccess.LIMITED, PhotoAccess.FULL -> Unit
        }
        val albums = albumTitles()
        val options = PHFetchOptions().apply {
            predicate = NSPredicate.predicateWithFormat(
                "mediaType == %d OR mediaType == %d",
                PHAssetMediaTypeImage,
                PHAssetMediaTypeVideo,
            )
            sortDescriptors = listOf(NSSortDescriptor("creationDate", true))
            includeAssetSourceTypes = PHAssetSourceTypeUserLibrary
        }
        return PHAsset.fetchAssetsWithOptions(options).all<PHAsset>().mapNotNull { it.toPhotoAsset(albums) }
    }

    override fun stream(localId: String, sink: (ByteArray, Int) -> Unit) {
        val resource = resourceOf(localId)
        val transfer = Transfer()
        PHAssetResourceManager.defaultManager().requestDataForAssetResource(
            resource,
            options = offlineOptions(),
            dataReceivedHandler = { data: NSData? ->
                if (data != null && data.length > 0uL) {
                    transfer.deliver { sink(data.copyBytes(), data.length.toInt()) }
                }
            },
            completionHandler = { error: NSError? -> transfer.finish(error) },
        )
        transfer.awaitFinished()
    }

    override fun export(localId: String, path: Path) {
        val resource = resourceOf(localId)
        path.parent?.let { excludeFromBackup(it) }
        val transfer = Transfer()
        PHAssetResourceManager.defaultManager().writeDataForAssetResource(
            resource,
            toFile = NSURL.fileURLWithPath(path.toString()),
            options = offlineOptions(),
            completionHandler = { error: NSError? -> transfer.finish(error) },
        )
        transfer.awaitFinished()
    }

    override fun changes(): Flow<Unit> = callbackFlow {
        val observer = PhotoChangeObserver { trySend(Unit) }
        PHPhotoLibrary.sharedPhotoLibrary().registerChangeObserver(observer)
        // The closure holds the observer until the flow stops: K/N does not keep it alive for PhotoKit.
        awaitClose { PHPhotoLibrary.sharedPhotoLibrary().unregisterChangeObserver(observer) }
    }

    /** One fetch of every album's assets, so each asset gets its first album's title without a query per asset. */
    private fun albumTitles(): Map<String, String> {
        val titles = HashMap<String, String>()
        val albums = PHAssetCollection.fetchAssetCollectionsWithType(
            PHAssetCollectionTypeAlbum,
            PHAssetCollectionSubtypeAlbumRegular,
            null,
        ).all<PHAssetCollection>()
        for (album in albums) {
            val title = album.localizedTitle ?: continue
            PHAsset.fetchAssetsInAssetCollection(album, null).all<PHAsset>().forEach { asset ->
                titles.getOrPut(asset.localIdentifier) { title }
            }
        }
        return titles
    }

    private fun resourceOf(localId: String): PHAssetResource {
        val asset = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(localId), null).all<PHAsset>().firstOrNull()
            ?: throw IOException("The photo is no longer in the library")
        return originalResource(asset) ?: throw IOException("The photo has no original to read")
    }

    /** Excludes the exports folder from iCloud backup, once per gateway. */
    private fun excludeFromBackup(folder: Path) {
        val first = exclusion.withLock {
            if (exportsExcluded) {
                false
            } else {
                exportsExcluded = true
                true
            }
        }
        if (first) {
            NSURL.fileURLWithPath(folder.toString()).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
        }
    }

    private fun PHAsset.toPhotoAsset(albums: Map<String, String>): PhotoAsset? {
        val resource = originalResource(this) ?: return null
        val video = mediaType == PHAssetMediaTypeVideo
        val created = creationDate
        return PhotoAsset(
            localId = localIdentifier,
            fileName = resource.originalFilename,
            mimeType = mimeTypeOf(resource.uniformTypeIdentifier, resource.originalFilename, video),
            byteCount = (resource.valueForKey("fileSize") as? NSNumber)?.longLongValue,
            createdAtMillis = created?.toMillis(),
            utcOffsetMinutes = created?.let {
                NSTimeZone.localTimeZone.secondsFromGMTForDate(it).toInt() / SECONDS_PER_MINUTE
            },
            modifiedAtMillis = modificationDate?.toMillis(),
            favorite = favorite,
            album = albums[localIdentifier],
            video = video,
            availableLocally = (resource.valueForKey("locallyAvailable") as? NSNumber)?.boolValue ?: true,
        )
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60
    }
}

/** The still photo (or the video) of an asset: never an edited version and never a Live Photo's paired video. */
private fun originalResource(asset: PHAsset): PHAssetResource? {
    val wanted = if (asset.mediaType == PHAssetMediaTypeVideo) PHAssetResourceTypeVideo else PHAssetResourceTypePhoto
    return PHAssetResource.assetResourcesForAsset(asset).filterIsInstance<PHAssetResource>().firstOrNull {
        it.type ==
            wanted
    }
}

/** Never reaches for the network: an original that is only in iCloud must fail, not download. */
private fun offlineOptions(): PHAssetResourceRequestOptions = PHAssetResourceRequestOptions().apply {
    networkAccessAllowed = false
}

private fun PHAuthorizationStatus.toPhotoAccess(): PhotoAccess = when (this) {
    PHAuthorizationStatusAuthorized -> PhotoAccess.FULL
    PHAuthorizationStatusLimited -> PhotoAccess.LIMITED
    PHAuthorizationStatusNotDetermined -> PhotoAccess.NOT_DETERMINED
    else -> PhotoAccess.DENIED
}

private fun mimeTypeOf(uti: String, fileName: String, video: Boolean): String {
    UTType.typeWithIdentifier(uti)?.preferredMIMEType?.let { return it }
    return when (fileName.substringAfterLast('.', "").lowercase()) {
        "heic" -> "image/heic"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "mov" -> "video/quicktime"
        "mp4" -> "video/mp4"
        else -> if (video) "video/octet-stream" else "application/octet-stream"
    }
}

private fun NSDate.toMillis(): Long = (timeIntervalSince1970 * MILLIS_PER_SECOND).toLong()

private const val MILLIS_PER_SECOND = 1000.0

private inline fun <reified T : Any> PHFetchResult.all(): List<T> =
    (0uL until count()).mapNotNull { objectAtIndex(it) as? T }

private fun NSData.copyBytes(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length.convert()) }
    return out
}

private fun NSError.toIOException(): IOException = IOException("The photo could not be read: $localizedDescription")

/**
 * One blocking PhotoKit transfer. Chunks arrive on PhotoKit's queue and go to the caller's sink while the calling
 * thread waits in [awaitFinished]. A failure is kept, never thrown across a native callback, and raised to the caller.
 */
private class Transfer {
    private val lock = Lock()
    private var finished = false
    private var failure: Throwable? = null

    // A sink failure must not cross the native callback; it is raised to the caller.
    @Suppress("TooGenericExceptionCaught")
    fun deliver(chunk: () -> Unit) {
        if (lock.withLock { failure } != null) return
        try {
            chunk()
        } catch (error: Throwable) {
            lock.withLock { if (failure == null) failure = error }
        }
    }

    fun finish(error: NSError?) {
        lock.withLock {
            if (error != null && failure == null) failure = error.toIOException()
            finished = true
            lock.signalAll()
        }
    }

    fun awaitFinished() {
        lock.withLock {
            while (!finished) lock.await()
        }
        lock.withLock { failure }?.let { throw it }
    }
}

/** Forwards each library change to [onChange]. An NSObject, because PhotoKit calls it through Objective-C. */
private class PhotoChangeObserver(private val onChange: () -> Unit) :
    NSObject(),
    PHPhotoLibraryChangeObserverProtocol {
    override fun photoLibraryDidChange(changeInstance: PHChange) {
        onChange()
    }
}
