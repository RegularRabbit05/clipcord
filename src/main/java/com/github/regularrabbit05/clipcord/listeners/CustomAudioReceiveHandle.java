package com.github.regularrabbit05.clipcord.listeners;

import com.github.regularrabbit05.clipcord.BotInstance;
import com.github.regularrabbit05.clipcord.types.AudioAnalyzer;
import com.github.regularrabbit05.clipcord.types.AudioDetector;
import com.github.regularrabbit05.clipcord.types.AudioRingBuffer;
import com.github.regularrabbit05.clipcord.types.MP3Encoder;
import net.dv8tion.jda.api.audio.AudioReceiveHandler;
import net.dv8tion.jda.api.audio.CombinedAudio;
import net.dv8tion.jda.api.entities.ISnowflake;
import net.dv8tion.jda.api.utils.FileUpload;
import okhttp3.MediaType;
import org.jetbrains.annotations.NotNull;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;

public class CustomAudioReceiveHandle implements AudioReceiveHandler {
    static private final int AUDIO_SAMPLE_RATE = 48000;
    static private final int AUDIO_SAMPLE_BYTES = 2;
    static private final int AUDIO_SAMPLE_CHANNELS = 2;
    static private final int AUDIO_SAMPLE_CHECK = 1000;

    private final long vcId;
    private final BotInstance parent;
    private final int thrLen;
    private final int aftLen;
    private final AudioAnalyzer analyzer;
    private final AudioRingBuffer buffer;
    private final MP3Encoder encoder;
    private final AudioDetector detector;

    private boolean recording;
    private long nextCheck;

    public CustomAudioReceiveHandle(BotInstance botInstance, final long vcId, final int clipLen, final int thrLen, final int aftLen, final int maxVolume, final String modelDir) {
        this.vcId = vcId;
        this.parent = botInstance;
        this.thrLen = thrLen;
        this.aftLen = aftLen;
        this.analyzer = new AudioAnalyzer(maxVolume, AUDIO_SAMPLE_CHANNELS, AUDIO_SAMPLE_BYTES, AUDIO_SAMPLE_RATE);
        this.buffer = new AudioRingBuffer(clipLen * analyzer.getByteRate());
        this.encoder = new MP3Encoder(AUDIO_SAMPLE_CHANNELS, AUDIO_SAMPLE_BYTES, AUDIO_SAMPLE_RATE, true, 128);
        this.detector = modelDir == null ? null : (modelDir.isEmpty() ? new AudioDetector() : new AudioDetector(modelDir));

        this.recording = false;
        resetCheckTimer();

        LoggerFactory.getLogger(this.getClass()).info("Created listener for channel {}", vcId);
    }

    @Override
    public boolean canReceiveCombined() {
        return true;
    }

    @Override
    public void handleCombinedAudio(@NotNull CombinedAudio combinedAudio) {
        final byte[] frame = combinedAudio.getAudioData(1.0);
        synchronized (this) {
            final boolean overrun = buffer.push(frame);
            if (detector != null) {
                final String word = detector.processAudioChunk(frame);
                if (word != null && !recording) {
                    LoggerFactory.getLogger(this.getClass())
                            .info("Combined audio receiver {} requested activation word {} clients: {}",
                                    vcId, word, combinedAudio.getUsers().stream().map(ISnowflake::getIdLong).toList());
                    startRecording();
                }
            }

            if (recording) {
                if (overrun) {
                    final byte [] samples = analyzer.trimSilence(buffer.getBuffer());
                    buffer.flush();
                    recording = false;
                    LoggerFactory.getLogger(this.getClass()).info("Received combined audio receiver {} finished recording", vcId);
                    if (samples.length > 0) {
                        try {
                            final MediaType parser = MediaType.parse("audio/mpeg");
                            assert parser != null;
                            final byte[] file = encoder.encode(samples);
                            //noinspection resource
                            final FileUpload fileUpload = FileUpload.fromData(file, "clip.mp3");
                            final FileUpload upload = fileUpload.asVoiceMessage(
                                    parser,
                                    analyzer.generateWaveform(samples),
                                    Duration.ofSeconds(analyzer.seconds(samples))
                            );
                            parent.sendRecordedAudio(upload, vcId);
                        } catch (IOException e) {
                            LoggerFactory.getLogger(this.getClass()).error("Encoding error for channel {}", vcId, e);
                        }
                    } else {
                        parent.sendRecordedAudio(null, vcId);
                    }
                    resetCheckTimer();
                }
            } else {
                if (nextCheck < System.currentTimeMillis()) {
                    resetCheckTimer();
                    final byte [] samples = buffer.getBytes(thrLen * analyzer.getByteRate());
                    if (analyzer.measure(samples)) {
                        startRecording();
                        LoggerFactory.getLogger(this.getClass()).info("Combined audio receiver {} over the last {} seconds exceeded threshold", vcId, thrLen);
                    }
                }
            }
        }
    }

    @SuppressWarnings("removal")
    @Override
    protected void finalize() throws Throwable {
        LoggerFactory.getLogger(this.getClass()).info("Destroyed listener for channel {}", vcId);
        if (recording) LoggerFactory.getLogger(this.getClass()).info("The channel listener {} had a recording in progress that has been discarded", vcId);
        super.finalize();
    }

    public void startRecording() {
        boolean changed = false;
        synchronized (this) {
            if (!recording) {
                recording = true;
                buffer.align(aftLen * analyzer.getByteRate());
                changed = true;
            }
        }
        if (changed) parent.playActivationCue(vcId);
    }

    public long getVcId() {
        return vcId;
    }

    private void resetCheckTimer() {
        this.nextCheck = System.currentTimeMillis() + AUDIO_SAMPLE_CHECK;
    }
}
