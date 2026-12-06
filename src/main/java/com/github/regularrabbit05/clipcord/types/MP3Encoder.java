package com.github.regularrabbit05.clipcord.types;

import de.sciss.jump3r.lowlevel.LameEncoder;

import javax.sound.sampled.AudioFormat;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class MP3Encoder {
    private final AudioFormat format;
    private final int channels, bitrate;

    public MP3Encoder(final int channels, final int depth, final int rate, final boolean isBigEndian, final int bitrate) {
        if (channels <= 0) throw new IllegalArgumentException("Must have at least 1 channel");
        if (depth <= 0) throw new IllegalArgumentException("Must have at least 1 byte of depth");
        if (rate <= 0) throw new IllegalArgumentException("Sample rate must be positive");

        this.channels = channels;
        this.bitrate = bitrate;
        this.format = new AudioFormat(rate, depth * 8, channels, true, isBigEndian);
    }

    public byte[] encode(final byte[] pcmBytes) throws IOException {
        if (pcmBytes == null || pcmBytes.length == 0) return new byte[0];
        final LameEncoder encoder = new LameEncoder(format, bitrate, channels, LameEncoder.QUALITY_MIDDLE, false);
        try (ByteArrayOutputStream mp3Stream = new ByteArrayOutputStream()) {
            final byte[] buffer = new byte[encoder.getPCMBufferSize()];
            int currentPos = 0;
            while (currentPos < pcmBytes.length) {
                int bytesToTransfer = Math.min(buffer.length, pcmBytes.length - currentPos);
                int bytesWritten = encoder.encodeBuffer(pcmBytes, currentPos, bytesToTransfer, buffer);
                if (bytesWritten > 0) mp3Stream.write(buffer, 0, bytesWritten);
                currentPos += bytesToTransfer;
            }
            return mp3Stream.toByteArray();
        } finally {
            encoder.close();
        }
    }
}
