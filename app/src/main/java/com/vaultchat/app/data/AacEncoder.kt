package com.vaultchat.app.data

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** يرمّز PCM أحادي 16-bit إلى AAC-LC داخل MP4 (m4a) — نفس صيغة التسجيل القديم (audio/mp4، 48kbps). */
object AacEncoder {
    fun encode(pcm: ShortArray, sampleRate: Int, out: File, bitrate: Int = 48_000): Boolean {
        out.delete()
        val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(pcm) }.array()
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxStarted = false
        return try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val info = MediaCodec.BufferInfo()
            var track = -1
            var pos = 0
            var pts = 0L
            var inDone = false
            var outDone = false
            val deadline = SystemClock.elapsedRealtime() + 90_000
            while (!outDone) {
                if (SystemClock.elapsedRealtime() > deadline) throw IOException("aac timeout")
                if (!inDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        buf.clear()
                        val n = (minOf(buf.remaining(), bytes.size - pos)).let { it - (it % 2) }
                        if (n <= 0) {
                            codec.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            buf.put(bytes, pos, n)
                            codec.queueInputBuffer(ii, 0, n, pts, 0)
                            pos += n
                            pts = pos / 2L * 1_000_000L / sampleRate
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat); muxer.start(); muxStarted = true
                    }
                    oi >= 0 -> {
                        val ob = codec.getOutputBuffer(oi)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxStarted) {
                            ob.position(info.offset); ob.limit(info.offset + info.size)
                            muxer.writeSampleData(track, ob, info)
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                    }
                }
            }
            true
        } catch (_: Throwable) {
            out.delete(); false
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }
            if (muxStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }
}
