package app.mtndalepatches.extension.swiftkey.voice;

import android.content.Context;
import com.k2fsa.sherpa.onnx.LibraryLoader;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The speech-to-text model, run by sherpa-onnx. */
final class Engine {
    final String name;
    private final OfflineRecognizer recognizer;

    /** The patch adds these libraries. ONNX Runtime is renamed: SwiftKey ships an older one of the same name. */
    static synchronized void load() {
        LibraryLoader.setAutoLoadEnabled(false);
        System.loadLibrary("onnxruntime_mtndale");
        System.loadLibrary("sherpa-onnx-jni");
    }

    /** The speech detector the patch adds as an asset, copied out because the library reads it from a file. */
    static String detector(Context context) throws IOException {
        File file = new File(context.getCodeCacheDir(), "mtndale_silero_vad.onnx");
        File part = new File(file.getPath() + "~");
        try (InputStream in = context.getAssets().open("mtndale_silero_vad.onnx");
                OutputStream out = new FileOutputStream(part)) {
            byte[] buffer = new byte[1 << 16];
            int got;
            while ((got = in.read(buffer)) >= 0) out.write(buffer, 0, got);
        }
        if (!part.renameTo(file)) throw new IOException("detector");
        return file.getPath();
    }

    Engine(Context context, String name) {
        this.name = name;
        Store.verify(context, name);
        String d = Store.dir(context, name).getPath();
        OfflineModelConfig model = OfflineModelConfig.builder()
                .setTransducer(OfflineTransducerModelConfig.builder()
                        .setEncoder(d + "/encoder.int8.onnx")
                        .setDecoder(d + "/decoder.int8.onnx")
                        .setJoiner(d + "/joiner.int8.onnx").build())
                .setTokens(d + "/tokens.txt").setNumThreads(2).setDebug(false)
                .setModelType("nemo_transducer").setModelingUnit("bpe").setBpeVocab(d + "/bpe.vocab").build();
        OfflineRecognizerConfig.Builder config = OfflineRecognizerConfig.builder().setOfflineModelConfig(model);
        // Listening out for names needs the beam search; the score is how strongly they are favoured.
        config.setDecodingMethod("modified_beam_search").setHotwordsScore(2f);
        recognizer = new OfflineRecognizer(config.build());
    }

    /** The longest sentence worth reading twice: the words wait for both readings. */
    private static final int REREAD = 16000 * 20;

    /**
     * A finished sentence. Favouring words can also make the model write ordinary ones with capitals ("Stop Asking
     * Me"), so where several turn up inside a sentence the same audio is read again without them for its capitals.
     * The first reading stands if the second one fails.
     */
    synchronized String sentence(float[] samples, String names) {
        String text = decode(samples, names);
        if (names.isEmpty() || samples.length > REREAD || !Clean.capitalsInside(text)) return text;
        try {
            return Clean.plainCapitals(text, decode(samples, ""));
        } catch (RuntimeException failure) {
            app.mtndalepatches.extension.settings.Failures.log(failure);
            return text;
        }
    }

    /** The names are words to favour, separated by "/". */
    synchronized String decode(float[] samples, String names) {
        OfflineStream stream = names.isEmpty() ? recognizer.createStream() : recognizer.createStream(names);
        try {
            // Without this the beam search can skip the speech after a pause (sherpa-onnx PR 4084).
            stream.setOption("length_reward", "0.5");
            stream.acceptWaveform(samples, 16000);
            recognizer.decode(stream);
            return Clean.fillers(recognizer.getResult(stream).getText().trim());
        } finally {
            stream.release();
        }
    }

    void release() { recognizer.release(); }
}
