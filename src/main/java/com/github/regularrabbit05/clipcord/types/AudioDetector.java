package com.github.regularrabbit05.clipcord.types;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.KeywordSpotter;
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.Cleaner;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class AudioDetector {
    private static final Logger LOG = LoggerFactory.getLogger(AudioDetector.class);
    private static final int SAMPLE_RATE = 16000;
    private static final Cleaner CLEANER = Cleaner.create();
    private static final ConcurrentHashMap<Path, SharedEngine> ENGINES = new ConcurrentHashMap<>();

    private final SharedEngine engine;
    private final OnlineStream stream;

    private static final class SharedEngine {
        private final Path baseDir;
        private final KeywordSpotter kws;
        private final AtomicInteger refCount = new AtomicInteger(0);

        SharedEngine(Path baseDir) {
            this.baseDir = baseDir;
            final OnlineTransducerModelConfig transducer = OnlineTransducerModelConfig.builder()
                    .setEncoder(getFile(baseDir, "encoder.onnx"))
                    .setDecoder(getFile(baseDir, "decoder.onnx"))
                    .setJoiner(getFile(baseDir, "joiner.onnx"))
                    .build();

            final OnlineModelConfig modelConfig = OnlineModelConfig.builder()
                    .setTransducer(transducer)
                    .setTokens(getFile(baseDir, "tokens.txt"))
                    .setNumThreads(1)
                    .setProvider("cpu")
                    .setDebug(false)
                    .build();

            final FeatureConfig featConfig = FeatureConfig.builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setFeatureDim(80)
                    .build();

            final KeywordSpotterConfig config = KeywordSpotterConfig.builder()
                    .setFeatureConfig(featConfig)
                    .setOnlineModelConfig(modelConfig)
                    .setKeywordsFile(getFile(baseDir, "keywords.txt"))
                    .build();

            this.kws = new KeywordSpotter(config);
            LOG.info("Loaded shared KeywordSpotter for {}", baseDir);
        }

        boolean retain() {
            while (true) {
                int current = refCount.get();
                if (current < 0) return false;
                if (refCount.compareAndSet(current, current + 1)) return true;
            }
        }

        void release() {
            while (true) {
                int current = refCount.get();
                int next = (current == 1) ? -1 : current - 1;
                if (refCount.compareAndSet(current, next)) {
                    if (next == -1) {
                        ENGINES.remove(baseDir, this);
                        kws.release();
                        LOG.info("Released shared KeywordSpotter for {}", baseDir);
                    }
                    return;
                }
            }
        }
    }

    // Native garbage collector task
    private record NativeState(OnlineStream stream, SharedEngine engine) implements Runnable {
        @Override
        public void run() {
            if (stream != null) stream.release();
            if (engine != null) engine.release();
            LOG.info("Destroyed instance of AudioDetector");
        }
    }

    public AudioDetector() {
        this(Path.of(""));
    }

    public AudioDetector(String baseDir) {
        this(Paths.get(baseDir));
    }

    protected AudioDetector(Path baseDir) {
        final Path normalizedDir = baseDir.toAbsolutePath().normalize();

        SharedEngine acquired;
        while (true) {
            SharedEngine candidate = ENGINES.computeIfAbsent(normalizedDir, SharedEngine::new);
            if (candidate.retain()) {
                acquired = candidate;
                break;
            }
            ENGINES.remove(normalizedDir, candidate);
        }

        this.engine = acquired;
        try {
            this.stream = this.engine.kws.createStream();
        } catch (Throwable t) {
            this.engine.release();
            throw t;
        }

        LOG.info("Created instance of AudioDetector");
        CLEANER.register(this, new NativeState(this.stream, this.engine));
    }

    private static String getFile(final Path dir, final String fileName) {
        final Path file = dir.resolve(fileName);
        if (!Files.exists(file)) throw new IllegalStateException("Missing required model file in run directory: " + file.toAbsolutePath());
        return file.toAbsolutePath().toString();
    }

    // JDA 48kHz stereo to 16kHz mono
    private float[] jdaToDetector(final byte[] pcmBytes) {
        final int numOutputSamples = pcmBytes.length / 12;
        final float[] floats = new float[numOutputSamples];
        final ByteBuffer buffer = ByteBuffer.wrap(pcmBytes).order(ByteOrder.BIG_ENDIAN);
        for (int i = 0; i < numOutputSamples; i++) {
            float sum = 0.0f;
            for (int j = 0; j < 3; j++) {
                final short left = buffer.getShort();
                final short right = buffer.getShort();
                sum += (left + right) * 0.5f;
            }
            floats[i] = (sum / 3.0f) / 32768.0f;
        }
        return floats;
    }

    // Process new input chunk (thread-safe per individual AudioDetector instance)
    public synchronized String processAudioChunk(final byte[] jdaPCM) {
        if (jdaPCM.length < 12) return null;
        final float[] samples = jdaToDetector(jdaPCM);
        stream.acceptWaveform(samples, SAMPLE_RATE);
        while (engine.kws.isReady(stream)) engine.kws.decode(stream);
        final String keyword = engine.kws.getResult(stream).getKeyword();
        if (keyword != null && !keyword.isEmpty()) {
            engine.kws.reset(stream);
            return keyword;
        }
        return null;
    }
}
