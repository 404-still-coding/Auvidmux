package com.example.avworkshop

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavExtractor {

    data class ExtractResult(
        val wavFile: File,
        val sampleRate: Int,
        val channels: Int,
        val pcmBytes: Long,
        val mime: String
    )

    fun extractToWav(inputVideoFile: File, outputWavFile: File): ExtractResult {
        val extractor = MediaExtractor()
        extractor.setDataSource(inputVideoFile.absolutePath)

        var audioTrackIndex = -1
        var audioFormat: MediaFormat? = null
        var mime = ""

        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val m = fmt.getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("audio/")) {
                audioTrackIndex = i
                audioFormat = fmt
                mime = m
                break
            }
        }

        if (audioTrackIndex < 0 || audioFormat == null) {
            extractor.release()
            throw IllegalStateException("No audio track found in ${inputVideoFile.name}")
        }

        extractor.selectTrack(audioTrackIndex)

        var sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channelCount = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val decoder = MediaCodec.createDecoderByType(mime)
        decoder.configure(audioFormat, null, null, 0)
        decoder.start()

        outputWavFile.parentFile?.mkdirs()
        RandomAccessFile(outputWavFile, "rw").use { raf ->
            raf.setLength(0)
            // Reserve 44-byte RIFF/WAV header; backfill after decoding.
            raf.write(ByteArray(44))

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var totalPcmBytes = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val inBuf: ByteBuffer? = decoder.getInputBuffer(inIndex)
                        val sampleSize = if (inBuf != null) {
                            extractor.readSampleData(inBuf, 0)
                        } else {
                            -1
                        }
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inIndex, 0, 0, 0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val ptsUs = extractor.sampleTime
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIndex >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            raf.write(chunk)
                            totalPcmBytes += chunk.size
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = decoder.outputFormat
                        sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }

            raf.seek(0)
            raf.write(buildWavHeader(totalPcmBytes, sampleRate, channelCount, bitsPerSample = 16))
            decoder.stop()
            decoder.release()
            extractor.release()

            return ExtractResult(
                wavFile = outputWavFile,
                sampleRate = sampleRate,
                channels = channelCount,
                pcmBytes = totalPcmBytes,
                mime = mime
            )
        }
    }

    private fun buildWavHeader(
        pcmDataBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalDataLen = pcmDataBytes + 36

        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk1 size
            putShort(1) // AudioFormat = 1 (PCM)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }.array()
    }
}
