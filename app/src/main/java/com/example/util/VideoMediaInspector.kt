package com.example.util

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.MovieOrientation
import com.example.model.VideoInspectionResult
import com.example.model.VideoQualityOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object VideoMediaInspector {

    fun isSupportedContainerMime(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase() ?: return false
        return m == "video/mp4" || m == "video/m4v"
    }

    fun isH264CodecMime(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase() ?: return false
        return m == MimeTypes.VIDEO_H264 || m.contains("avc")
    }

    fun isAacAudioMime(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase() ?: return false
        return m == MimeTypes.AUDIO_AAC || m.contains("mp4a")
    }

    fun readableVideoCodecName(mime: String?): String {
        val m = mime?.trim()?.lowercase() ?: return "UNKNOWN"
        return when {
            m == MimeTypes.VIDEO_H264 || m.contains("avc") -> "H.264"
            m == MimeTypes.VIDEO_H265 || m.contains("hevc") -> "H.265/HEVC"
            m.contains("vp9") -> "VP9"
            m.contains("vp8") -> "VP8"
            m.contains("av1") || m.contains("av01") -> "AV1"
            else -> m.substringAfter("/").uppercase()
        }
    }

    fun readableAudioCodecName(mime: String?): String {
        val m = mime?.trim()?.lowercase() ?: return "NONE"
        return when {
            m == MimeTypes.AUDIO_AAC || m.contains("mp4a") -> "AAC"
            m.contains("opus") -> "Opus"
            m.contains("vorbis") -> "Vorbis"
            m.contains("ac3") -> "AC3"
            m.contains("mpeg") || m.contains("mp3") -> "MP3"
            else -> m.substringAfter("/").uppercase()
        }
    }

    suspend fun inspectVideo(context: Context, uri: Uri): VideoInspectionResult = withContext(Dispatchers.IO) {
        val (fileName, reportedSize) = CloudStorageUploader.getFileNameAndSize(context, uri)
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        var mimeType = context.contentResolver.getType(uri) ?: inferMimeFromExtension(fileName)
        var width = 0
        var height = 0
        var rotation = 0
        var durationMs = 0L
        var videoTrackMime: String? = null
        var audioTrackMime: String? = null

        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.let {
                if (it.isNotBlank()) mimeType = it
            }
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("video/") && videoTrackMime == null) {
                    videoTrackMime = trackMime
                    if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                } else if (trackMime.startsWith("audio/") && audioTrackMime == null) {
                    audioTrackMime = trackMime
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { extractor.release() }
        }

        val effectiveWidth = if (rotation == 90 || rotation == 270) height else width
        val effectiveHeight = if (rotation == 90 || rotation == 270) width else height
        val orientation = if (effectiveHeight > effectiveWidth) {
            MovieOrientation.PORTRAIT
        } else {
            MovieOrientation.LANDSCAPE
        }

        val normalizedMime = mimeType.lowercase().ifBlank { inferMimeFromExtension(fileName) }
        val isMp4 = isSupportedContainerMime(normalizedMime)
        val hasAudio = !audioTrackMime.isNullOrBlank()

        VideoInspectionResult(
            fileName = fileName,
            mimeType = normalizedMime,
            videoCodec = readableVideoCodecName(videoTrackMime),
            audioCodec = if (hasAudio) readableAudioCodecName(audioTrackMime) else "NONE",
            width = effectiveWidth,
            height = effectiveHeight,
            durationMs = durationMs,
            fileSizeBytes = reportedSize,
            detectedOrientation = orientation,
            isMp4Container = isMp4,
            isH264Video = isH264CodecMime(videoTrackMime),
            isAacAudio = isAacAudioMime(audioTrackMime),
            hasAudioTrack = hasAudio
        )
    }

    private fun inferMimeFromExtension(fileName: String): String {
        return when (fileName.substringAfterLast(".", "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            else -> "video/*"
        }
    }

    /**
     * Prepares a guaranteed streaming-safe MP4 (H.264 video + AAC audio) file before uploading:
     * - If ORIGINAL is selected and the file is already MP4 + H.264 + AAC, copies raw bytes cleanly (no quality loss).
     * - If non-MP4/non-H.264/non-AAC or a smaller resolution preset (1080p/720p/480p) is chosen,
     *   runs Media3 Transformer to transcode directly into MP4 (H.264 + AAC).
     */
    @OptIn(UnstableApi::class)
    suspend fun prepareStreamingSafeVideo(
        context: Context,
        sourceUri: Uri,
        outputFile: File,
        qualityOption: VideoQualityOption,
        inspection: VideoInspectionResult,
        onTranscodeProgress: (Int) -> Unit
    ): Result<VideoInspectionResult> = withContext(Dispatchers.IO) {
        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val needsResize = qualityOption != VideoQualityOption.ORIGINAL &&
                    minOf(inspection.width, inspection.height).let { shortSide ->
                        shortSide > qualityOption.maxShortSide && shortSide > 0
                    }

            val mustTranscode = !inspection.isStreamingCompatible || needsResize

            if (!mustTranscode) {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(outputFile).use { output ->
                        val total = inspection.fileSizeBytes.coerceAtLeast(1L)
                        val buffer = ByteArray(65536)
                        var copied = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            copied += read
                            onTranscodeProgress(((copied * 100) / total).toInt().coerceIn(0, 99))
                        }
                        output.flush()
                    }
                } ?: return@withContext Result.failure(
                    IllegalStateException("File video sumber tidak dapat dibuka.")
                )
                onTranscodeProgress(100)
                val updated = inspection.copy(fileSizeBytes = outputFile.length())
                return@withContext Result.success(updated)
            }

            // Copy to local temp input first so Transformer reads swiftly without SAF pipe bottlenecks
            val ext = inspection.fileName.substringAfterLast(".", "mp4").lowercase().ifBlank { "mp4" }
            val tempInput = File(outputFile.parentFile, "src_${System.currentTimeMillis()}.$ext")
            try {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(tempInput).use { output ->
                        input.copyTo(output, bufferSize = 65536)
                        output.flush()
                    }
                } ?: return@withContext Result.failure(
                    IllegalStateException("Gagal membaca file sumber untuk konversi MP4 H.264.")
                )

                val targetHeight = when {
                    qualityOption == VideoQualityOption.ORIGINAL -> 0
                    inspection.height > inspection.width && inspection.width > 0 -> {
                        val computed = ((qualityOption.maxShortSide.toLong() * inspection.height) / inspection.width).toInt()
                        (computed / 2) * 2
                    }
                    else -> qualityOption.maxShortSide
                }

                runMedia3Transform(
                    context = context,
                    inputFile = tempInput,
                    outputFile = outputFile,
                    targetHeight = targetHeight,
                    applyScale = needsResize && targetHeight >= 360,
                    onProgress = onTranscodeProgress
                )
            } finally {
                runCatching { tempInput.delete() }
            }

            if (!outputFile.exists() || outputFile.length() <= 0L) {
                return@withContext Result.failure(
                    IllegalStateException("Konversi video gagal menghasilkan file MP4 yang valid.")
                )
            }

            val finalInfo = inspectVideo(context, Uri.fromFile(outputFile)).copy(
                fileSizeBytes = outputFile.length()
            )
            Result.success(finalInfo)
        } catch (e: CancellationException) {
            runCatching { outputFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { outputFile.delete() }
            Result.failure(
                IllegalStateException(
                    "Format video gagal diproses ke MP4 (H.264 + AAC): ${e.localizedMessage ?: "Codec tidak didukung perangkat"}",
                    e
                )
            )
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runMedia3Transform(
        context: Context,
        inputFile: File,
        outputFile: File,
        targetHeight: Int,
        applyScale: Boolean,
        onProgress: (Int) -> Unit
    ) {
        suspendCancellableCoroutine<Unit> { cont ->
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.post {
                val videoEffects = mutableListOf<Effect>()
                if (applyScale && targetHeight in 360..2160) {
                    videoEffects.add(Presentation.createForHeight(targetHeight))
                }
                val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(inputFile)))
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()

                val composition = Composition.Builder(
                    androidx.media3.transformer.EditedMediaItemSequence(editedMediaItem)
                ).build()

                val progressHolder = ProgressHolder()
                var finished = false
                lateinit var transformer: Transformer

                val progressRunnable = object : Runnable {
                    override fun run() {
                        if (finished) return
                        val state = transformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(progressHolder.progress.coerceIn(0, 99))
                        }
                        mainHandler.postDelayed(this, 350L)
                    }
                }

                transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            finished = true
                            mainHandler.removeCallbacks(progressRunnable)
                            onProgress(100)
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            finished = true
                            mainHandler.removeCallbacks(progressRunnable)
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()

                transformer.start(composition, outputFile.absolutePath)
                mainHandler.post(progressRunnable)

                cont.invokeOnCancellation {
                    finished = true
                    mainHandler.post {
                        mainHandler.removeCallbacks(progressRunnable)
                        runCatching { transformer.cancel() }
                    }
                }
            }
        }
    }
}
