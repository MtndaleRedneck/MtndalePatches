package app.mtndalepatches.extension.swiftkey.voice;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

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
                .setModelType("nemo_transducer").setModelingUnit("bpe").setBpeVocab(vocabulary(context, name)).build();
        OfflineRecognizerConfig.Builder config = OfflineRecognizerConfig.builder().setOfflineModelConfig(model);
        // Listening out for names needs the beam search; the score is how strongly they are favoured.
        config.setDecodingMethod("modified_beam_search").setHotwordsScore(2f);
        recognizer = new OfflineRecognizer(config.build());
    }

    /**
     * The beam search needs the model's word pieces to favour names. Only the first model ships that list; it is
     * its token list numbered downwards, so for the others it is made from their verified token list.
     */
    private static String vocabulary(Context context, String name) {
        File dir = Store.dir(context, name);
        File shipped = new File(dir, "bpe.vocab");
        if (shipped.isFile()) return shipped.getPath();
        File made = new File(context.getCodeCacheDir(), "mtndale_" + name + ".vocab");
        try (BufferedReader tokens = new BufferedReader(new InputStreamReader(
                     new FileInputStream(new File(dir, "tokens.txt")), StandardCharsets.UTF_8));
             Writer out = new OutputStreamWriter(new FileOutputStream(made), StandardCharsets.UTF_8)) {
            int id = 0;
            for (String line; (line = tokens.readLine()) != null; id++) {
                String token = line.substring(0, line.lastIndexOf(' '));
                if (!"<blk>".equals(token)) out.write(token + '\t' + (id == 0 ? "0.0" : "-" + (id - 1) + ".0") + '\n');
            }
        } catch (IOException failed) {
            throw new IllegalStateException("word list", failed);
        }
        return made.getPath();
    }

    /** The longest stretch worth reading twice: the words wait for both readings. */
    private static final int REREAD = 16000 * 22;

    /** One reading of some audio: the model's tokens and the second at which each starts. */
    static final class Reading {
        final String[] tokens;
        final float[] times;
        /** The model's own text of all of it, as the earlier voice typing used it. */
        final String full;
        Reading(String[] tokens, float[] times, String full) {
            this.full = full;
            this.tokens = tokens;
            this.times = times;
        }
        /** The words of tokens from (inclusive) to (exclusive), without hesitation sounds. */
        String text(int from, int to) { return Clean.fillers(Split.text(tokens, from, to)); }
    }

    /** The names are words to favour, separated by "/". */
    synchronized Reading read(float[] samples, String names) {
        OfflineStream stream = names.isEmpty() ? recognizer.createStream() : recognizer.createStream(names);
        try {
            // Without this the beam search can skip the speech after a pause (sherpa-onnx PR 4084).
            stream.setOption("length_reward", "0.5");
            stream.acceptWaveform(samples, 16000);
            recognizer.decode(stream);
            return new Reading(recognizer.getResult(stream).getTokens(), recognizer.getResult(stream).getTimestamps(),
                    Clean.fillers(recognizer.getResult(stream).getText().trim()));
        } finally {
            stream.release();
        }
    }

    /**
     * Text about to become permanent. Favouring words can also make the model write ordinary ones with capitals
     * ("Stop Asking Me"), so where several turn up inside a sentence the same audio is read again without them for
     * its capitals. The first reading stands if the second one fails.
     */
    synchronized String settled(String text, float[] samples, String names) {
        return settled(text, samples, names, REREAD);
    }

    /** The earlier voice typing's finished sentence, unchanged. */
    synchronized String sentence(float[] samples, String names) {
        return settled(read(samples, names).full, samples, names, 16000 * 20);
    }

    private String settled(String text, float[] samples, String names, int longest) {
        if (names.isEmpty() || samples.length > longest || !Clean.capitalsInside(text)) return text;
        try {
            Reading plain = read(samples, "");
            return Clean.plainCapitals(text, plain.full);
        } catch (RuntimeException failure) {
            app.mtndalepatches.extension.settings.Failures.log(failure);
            return text;
        }
    }

    void release() { recognizer.release(); }
}
