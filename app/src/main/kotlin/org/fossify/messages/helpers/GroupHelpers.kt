package org.fossify.messages.helpers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.ExifInterface
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.util.Base64
import org.fossify.commons.extensions.notificationManager
import java.io.File
import java.io.FileOutputStream

private const val GROUP_PHOTO_DIR = "group_photos"
private const val GROUP_PHOTO_MAX_SIZE = 512
private const val GROUP_CHANNEL_PREFIX = "group_"

fun groupNotificationChannelId(groupId: Long) = "$GROUP_CHANNEL_PREFIX$groupId"

fun Context.createGroupNotificationChannel(groupId: Long, groupName: String) {
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .setLegacyStreamType(AudioManager.STREAM_NOTIFICATION)
        .build()

    val channelName = groupName.ifBlank { getString(org.fossify.messages.R.string.group_name) }
    NotificationChannel(
        groupNotificationChannelId(groupId),
        channelName,
        NotificationManager.IMPORTANCE_HIGH
    ).apply {
        setBypassDnd(false)
        enableLights(true)
        setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), audioAttributes)
        enableVibration(true)
        notificationManager.createNotificationChannel(this)
    }
}

fun Context.deleteGroupNotificationChannel(groupId: Long) {
    try {
        notificationManager.deleteNotificationChannel(groupNotificationChannelId(groupId))
    } catch (_: Exception) {
    }
}

fun deleteGroupPhotoFile(photoUri: String) {
    if (photoUri.isBlank()) return
    try {
        val file = File(photoUri)
        if (file.exists()) {
            file.delete()
        }
    } catch (_: Exception) {
    }
}

fun Context.saveGroupPhoto(groupId: Long, source: Uri): String? {
    return try {
        val bitmap = loadScaledPhoto(source) ?: return null
        val file = createGroupPhotoFile(groupId)
        FileOutputStream(file).use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
        }
        file.absolutePath
    } catch (e: Exception) {
        null
    }
}

fun Context.saveGroupPhotoFromBase64(groupId: Long, base64: String): String? {
    return try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        if (bytes.isEmpty()) return null
        val file = createGroupPhotoFile(groupId)
        FileOutputStream(file).use { it.write(bytes) }
        file.absolutePath
    } catch (e: Exception) {
        null
    }
}

private fun Context.createGroupPhotoFile(groupId: Long): File {
    val dir = File(filesDir, GROUP_PHOTO_DIR)
    if (!dir.exists()) {
        dir.mkdirs()
    }
    return File(dir, "group_${groupId}_${System.currentTimeMillis()}.jpg")
}

private fun Context.loadScaledPhoto(source: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return null
    }

    var sampleSize = 1
    while (bounds.outWidth / (sampleSize * 2) >= GROUP_PHOTO_MAX_SIZE &&
        bounds.outHeight / (sampleSize * 2) >= GROUP_PHOTO_MAX_SIZE
    ) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = contentResolver.openInputStream(source)
        ?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val bitmap = applyExifRotation(source, decoded)
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide <= GROUP_PHOTO_MAX_SIZE) {
        return bitmap
    }
    val scale = GROUP_PHOTO_MAX_SIZE.toFloat() / maxSide
    val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
}

private fun Context.applyExifRotation(source: Uri, bitmap: Bitmap): Bitmap {
    return try {
        val orientation = contentResolver.openInputStream(source)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: return bitmap
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    } catch (e: Exception) {
        bitmap
    }
}
