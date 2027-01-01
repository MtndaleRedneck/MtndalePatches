package app.mtndalepatches.extension.swiftkey.voice;

import android.annotation.SuppressLint;
import android.media.MediaPlayer;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import app.mtndalepatches.extension.swiftkey.VoiceNames;
import app.mtndalepatches.extension.swiftkey.tidy.Dictation;
import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.ContextParams;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.speech.RecognitionSupport;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The recognizer SwiftKey's own microphone talks to, inside SwiftKey but in a process of its own, so a failure
 * in the speech engine never takes the keyboard down. Not exported. Audio never leaves the phone.
 */
public final class VoiceService extends RecognitionService {
    private static final String TAG = "MtndaleVoice";
    private static final long SESSION_LIMIT_MS = 30 * 60_000L;
    private static final long STUCK_MS = 60_000L;

    private static final class Session {
        final Callback cb;
        /** The microphone stays open, and what it hears is thrown away. */
        volatile boolean paused;
        /** How often pause was asked for. Only the main thread writes it. */
        volatile int pauses;
        final VoiceService owner;
        /** Android 12 and later: the context the microphone is opened with. */
        Context recordAs;
        /** Words the keyboard asked us to listen out for. Kept for this session only, never stored or logged. */
        String names = "";
        final Turn turn;
        /** The new punctuation and voice bar, as switched when this dictation started. */
        boolean fresh;
        /** The time limit on the last callback, once the session is meant to be finishing. */
        volatile Runnable deadline;

        Session(Callback cb, VoiceService owner) {
            this.cb = cb;
            this.owner = owner;
            this.turn = new Turn(() -> {
                Runnable limit = deadline;
                if (limit != null) owner.main.removeCallbacks(limit);
            });
        }
    }

    /*
     * Everything that touches native code belongs to the process, not to a service instance, so unbinding and
     * binding again shares it: one capture thread (so there is never a second microphone), one decoder thread,
     * one model. A native call that does not come back can neither be interrupted nor freed, so there is one
     * answer to all of them: this voice process ends, which closes the microphone, and no callback is claimed.
     */
    private static final ExecutorService CAPTURE = Executors.newSingleThreadExecutor();
    private static final ThreadPoolExecutor DECODER =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(64));
    /** Its own thread: the time limit does not depend on the main looper or on any lock. */
    private static final Handler HANG;
    static {
        HandlerThread thread = new HandlerThread("hang");
        thread.start();
        HANG = new Handler(thread.getLooper());
    }
    /** Only used on the decoder thread. */
    private static Engine engine;
    /** The newest session. Replaced only holding LOCK. */
    /** Sent by the voice bar, from the keyboard's process, to pause or resume the open session. */
    public static final String PAUSE = "app.mtndale.voice.PAUSE";
    public static final String PAUSED = "paused";
    private final BroadcastReceiver pause = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            Session s = current;
            if (s == null || !s.fresh) return;
            // Only a real boolean counts: a missing or mistyped value reads as whatever default is asked for.
            boolean paused = intent.getBooleanExtra(PAUSED, false);
            if (paused != intent.getBooleanExtra(PAUSED, true)) return;
            s.paused = paused;
            // Counted, so a pause and resume between two reads of the microphone still ends a sentence.
            if (paused) s.pauses++;
        }
    };
    private static volatile Session current;
    private static final Object LOCK = new Object();

    /** A time limit for one native call, or one step of a loop of them; moved() again before the next. */
    private static final class Limit {
        private final Runnable kill = () -> {
            Log.e(TAG, "native call stuck");
            Process.killProcess(Process.myPid());
        };
        void moved() {
            HANG.removeCallbacks(kill);
            HANG.postDelayed(kill, STUCK_MS);
        }
        void done() { HANG.removeCallbacks(kill); }
    }

    /** Callbacks that arrive on the main thread: keyboard switches and the last-callback time limit. */
    private final Handler main = new Handler(Looper.getMainLooper());

    /** Words are heard only while this SwiftKey is the keyboard in use and may still use the microphone. */
    private boolean currentKeyboard() {
        String keyboard = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return keyboard != null && keyboard.startsWith(getPackageName() + "/");
    }

    private boolean eligible() {
        return currentKeyboard() && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** A callback along the way, only while this session is open and the keyboard is still in use. */
    private void give(Session s, Runnable send) {
        s.turn.words(() -> {
            if (!eligible()) fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
            else send.run();
        });
    }

    private interface Call { void run() throws android.os.RemoteException; }

    private static void deliver(Call call) {
        try {
            call.run();
        } catch (android.os.RemoteException | RuntimeException failure) {
            Log.w(TAG, "callback not delivered", failure);
        }
    }

    /** No more words from this moment; the error itself is sent once the microphone is off. */
    private static void fail(Session s, int error) {
        s.turn.end(() -> report(s.cb, error));
    }

    private static void report(Callback cb, int error) { deliver(() -> cb.error(error)); }

    /** A switch of keyboard ends the live session at once, even if it is undone. */
    private final ContentObserver keyboardSwitched = new ContentObserver(main) {
        @Override public void onChange(boolean self) {
            synchronized (LOCK) {
                Session s = current;
                if (s != null) fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
            }
        }
    };

    /**
     * The screen going off ends the dictation as a stop does. The keyboard does not end it then by itself: it would
     * keep recording a locked phone, and SwiftKey crashes if its voice panel goes away while it is still listening.
     */
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            Session s = current;
            if (s != null && s.owner == VoiceService.this) {
                s.turn.stop();
                expectEnd(s);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        IntentFilter off = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOff, off, Context.RECEIVER_NOT_EXPORTED);
            // Only here can other apps be kept from sending it, so the Pause button is only offered from Android 13.
            registerReceiver(pause, new IntentFilter(PAUSE), Context.RECEIVER_NOT_EXPORTED);
        } else registerReceiver(screenOff, off);
        getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, keyboardSwitched);
    }

    /** From here the keyboard hears the end within the limit, whatever inference is doing. */
    private void expectEnd(Session s) {
        synchronized (s) {
            if (s.deadline == null) {
                s.deadline = () -> fail(s, SpeechRecognizer.ERROR_CLIENT);
                main.postDelayed(s.deadline, STUCK_MS);
            }
        }
    }

    /** Only called on the decoder thread. A new pick in settings reloads on the next use. */
    private Engine engine(String name) {
        if (engine != null) {
            if (engine.name.equals(name)) return engine;
            engine.release();
            engine = null;
        }
        engine = new Engine(getApplicationContext(), name);
        return engine;
    }

    // The only caller has just checked the microphone permission.
    @SuppressLint("MissingPermission")
    private AudioRecord recorder(Session s) {
        if (Build.VERSION.SDK_INT >= 31 && s.recordAs != null) {
            return new AudioRecord.Builder()
                    .setContext(s.recordAs)
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(16000)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(16000 * 2 * 4)
                    .build();
        }
        return new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, 16000 * 2 * 4);
    }

    /**
     * Returns only once the native object is released. If it cannot be, the process ends, which closes the
     * microphone, and no callback claims anything.
     */
    private static void orDie(String what, Runnable release) {
        try {
            release.run();
        } catch (Throwable failure) {
            Log.e(TAG, what + " not released: " + failure.getClass().getName());
            Process.killProcess(Process.myPid());
            while (true) SystemClock.sleep(1000);
        }
    }

    private static void close(AudioRecord recorder) {
        orDie("microphone", () -> {
            try {
                recorder.stop();
            } catch (IllegalStateException neverStarted) {
                // Released below either way.
            }
            recorder.release();
        });
    }

    private static Bundle bundle(String text) {
        Bundle bundle = new Bundle();
        bundle.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(text)));
        bundle.putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, new float[]{0.9f});
        return bundle;
    }

    /** Work for the decoder thread, each piece under its own time limit. */
    private static boolean queue(Runnable work) {
        try {
            DECODER.execute(() -> {
                Limit limit = new Limit();
                limit.moved();
                try {
                    work.run();
                } finally {
                    limit.done();
                }
            });
            return true;
        } catch (RejectedExecutionException full) {
            return false;
        }
    }

    @Override protected void onStartListening(Intent intent, Callback cb) {
        // Taken first, on this thread: once it exists Android leaves the permission verdict to this service, so a
        // refusal below is the only error the keyboard gets.
        Context recordAs = Build.VERSION.SDK_INT >= 31 ? createContext(new ContextParams.Builder()
                .setNextAttributionSource(cb.getCallingAttributionSource()).build()) : null;
        if (cb.getCallingUid() != Process.myUid() || !eligible()) {
            report(cb, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
            return;
        }
        // Switched off, nothing is recorded, even for a keyboard still holding on to this service.
        if (!Store.on(this)) {
            report(cb, SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        String model = Store.model(this);
        if (!Store.ready(this, model)) {
            report(cb, Build.VERSION.SDK_INT >= 31 ? SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE : SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        boolean segmented = Build.VERSION.SDK_INT >= 33 && intent.hasExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION);
        Session s = new Session(cb, this);
        s.recordAs = recordAs;
        s.fresh = Store.fresh(this);
        s.names = Clean.names(VoiceNames.read(this));
        synchronized (LOCK) {
            // Android runs one session at a time; if one is still open, it is ended before it is replaced.
            if (current != null) fail(current, SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            current = s;
        }
        // Waits behind the previous session's capture, whichever service instance it came from.
        CAPTURE.execute(() -> {
            // Speech detection and the microphone are native code too: the loop must keep moving.
            Limit limit = new Limit();
            try {
                limit.moved();
                listen(s, segmented, model, limit);
            } catch (Throwable failure) {
                Log.e(TAG, "listening failed: " + failure.getClass().getName());
                fail(s, SpeechRecognizer.ERROR_CLIENT);
            } finally {
                limit.done();
                // Whatever happened above, the recorder is released by now.
                s.turn.micOff();
            }
        });
    }

    /** Stock voice typing on SwiftKey is Google's speech service, which plays these two sounds itself. */
    private static final String SPEECH = "com.google.android.tts";

    /**
     * Plays Google's own sound out of the installed speech service, the way it plays it: raw 16 kHz mono
     * samples at notification volume. False when the service or the sound isn't there.
     */
    private boolean stockTone(String name) {
        AudioTrack track = null;
        try {
            android.content.res.Resources theirs = getPackageManager().getResourcesForApplication(SPEECH);
            int id = theirs.getIdentifier(name, "raw", SPEECH);
            if (id == 0) return false;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = theirs.openRawResource(id)) {
                byte[] part = new byte[4096];
                for (int n; (n = in.read(part)) > 0; ) bytes.write(part, 0, n);
            }
            byte[] sound = bytes.toByteArray();
            // A later version may ship a file with a header; that must not be played as samples.
            if (sound.length < 4 || sound[0] == 'O' && sound[1] == 'g' && sound[2] == 'g' && sound[3] == 'S'
                    || sound[0] == 'R' && sound[1] == 'I' && sound[2] == 'F' && sound[3] == 'F') return false;
            track = new AudioTrack(
                    new AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build(),
                    new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(16000).build(),
                    sound.length, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
            track.write(sound, 0, sound.length);
            track.setNotificationMarkerPosition(sound.length / 2);
            track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override public void onMarkerReached(AudioTrack done) { done.release(); }

                @Override public void onPeriodicNotification(AudioTrack playing) {}
            }, new Handler(Looper.getMainLooper()));
            track.play();
            return true;
        } catch (PackageManager.NameNotFoundException | IOException | RuntimeException absent) {
            Log.w(TAG, "stock tone not played: " + absent.getClass().getName());
            if (track != null) track.release();
            return false;
        }
    }

    /** Plays one of the voice typing tones at notification volume. A failure only loses the tone. */
    private void tone(String stock, String asset) {
        if (stockTone(stock)) return;
        MediaPlayer player = new MediaPlayer();
        try (InputStream in = getAssets().open(asset)) {
            // Read into memory: a patched app may store the file compressed, and then it cannot be opened in place.
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n; (n = in.read(part)) > 0; ) bytes.write(part, 0, n);
            byte[] sound = bytes.toByteArray();
            // As the phone's own speech service plays them, so they sound at the same volume.
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(new MediaDataSource() {
                @Override public int readAt(long position, byte[] target, int offset, int size) {
                    if (position >= sound.length) return -1;
                    int n = (int) Math.min(size, sound.length - position);
                    System.arraycopy(sound, (int) position, target, offset, n);
                    return n;
                }

                @Override public long getSize() { return sound.length; }

                @Override public void close() {}
            });
            player.prepare();
            player.setOnCompletionListener(MediaPlayer::release);
            player.start();
        } catch (IOException | RuntimeException silent) {
            Log.w(TAG, "tone not played: " + silent.getClass().getName());
            player.release();
        }
    }

    private void listen(Session s, boolean segmented, String model, Limit limit) throws IOException, InterruptedException {
        Callback cb = s.cb;
        if (!s.turn.open()) return;
        if (!s.turn.listening()) {
            fail(s, SpeechRecognizer.ERROR_NO_MATCH);
            return;
        }
        AudioRecord record = null;
        Vad vad = null;
        // From here this thread holds native capture objects: no last callback is made until micOff(), which only
        // follows their release. So success or an error never arrives ahead of a release that hangs or fails.
        if (!s.turn.micOn(null)) {
            fail(s, SpeechRecognizer.ERROR_NO_MATCH);
            return;
        }
        try {
            limit.moved();
            // The model loads while the microphone already records, so nothing said meanwhile is lost: sentences
            // queue behind the load on the decoder's one thread. A decoder that is stuck runs into its own limit.
            boolean asked = queue(() -> {
                try {
                    Engine.load();
                    if (s.turn.open()) engine(model);
                } catch (Throwable failure) {
                    Log.e(TAG, "model load failed: " + failure.getClass().getName(), failure);
                    fail(s, SpeechRecognizer.ERROR_CLIENT);
                }
            });
            if (!asked) {
                fail(s, SpeechRecognizer.ERROR_CLIENT);
                return;
            }
            // Before making the recorder too: without the permission, building one can throw.
            if (!eligible()) {
                fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                return;
            }
            AudioRecord recorder = recorder(s);
            record = recorder;
            if (!eligible()) {
                fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                return;
            }
            limit.moved();
            // False once a cancel or an end got there first. From true until micOff() the session cannot report its end.
            if (!s.turn.micOn(this::eligible)) {
                fail(s, eligible() ? SpeechRecognizer.ERROR_NO_MATCH : SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                return;
            }
            // Outside the lock: a cancel or withdrawal during the start call is not held up by it.
            if (s.turn.listening()) recorder.startRecording();
            if (s.turn.listening() && recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                fail(s, SpeechRecognizer.ERROR_AUDIO);
                return;
            }
            // The tone sounds while the microphone already records; nothing waits for it.
            if (s.turn.listening()) tone("open", "mtndale_mic_on.ogg");
            if (s.turn.listening()) give(s, () -> {
                Bundle ready = new Bundle();
                ready.putBoolean(Dictation.FRESH, s.fresh);
                deliver(() -> cb.readyForSpeech(ready));
            });
            // What is said while the detector is made waits in the recorder's four second buffer.
            Engine.load();
            Vad detector = new Vad(VadModelConfig.builder()
                    .setSileroVadModelConfig(SileroVadModelConfig.builder()
                            .setModel(Engine.detector(this)).setThreshold(0.5f).setMinSilenceDuration(0.6f)
                            .setMinSpeechDuration(0.25f).setWindowSize(512).setMaxSpeechDuration(30f).build())
                    .setSampleRate(16000).setDebug(false).build());
            vad = detector;
            // Belongs to the decoder thread, whose single queue keeps everything in order.
            Transcript words = new Transcript(segmented,
                    text -> give(s, () -> deliver(() -> cb.partialResults(bundle(text)))),
                    text -> {
                        if (Build.VERSION.SDK_INT >= 33) give(s, () -> deliver(() -> cb.segmentResults(bundle(text))));
                    },
                    // SwiftKey drops blank words; the patch makes it take these and empty what it is composing.
                    () -> give(s, () -> {
                        Bundle clear = bundle("");
                        clear.putBoolean("app.mtndale.clear", true);
                        deliver(() -> cb.partialResults(clear));
                    }));
            AtomicBoolean busy = new AtomicBoolean();
            AtomicBoolean began = new AtomicBoolean();
            // A pause closes the audio heard so far and starts a new capture, so nothing said after it can join.
            Capture capture = capture(s, model, words, busy, began);
            // Switched off: sentence by sentence, as before.
            Sentences sentences = s.fresh ? null : new Sentences(new Sentences.Sink() {
                private void later(Runnable work) {
                    boolean queued = queue(() -> {
                        if (!s.turn.open()) return;
                        try {
                            work.run();
                        } catch (Throwable failure) {
                            Log.e(TAG, "decoding failed: " + failure.getClass().getName());
                            fail(s, SpeechRecognizer.ERROR_CLIENT);
                        }
                    });
                    // A full queue means decoding has stopped keeping up.
                    if (!queued) fail(s, SpeechRecognizer.ERROR_CLIENT);
                }

                @Override public void started() {
                    if (began.compareAndSet(false, true)) give(s, () -> deliver(cb::beginningOfSpeech));
                }

                @Override public boolean live(Sentences.Audio samples) {
                    if (!busy.compareAndSet(false, true)) return false;
                    float[] heard = samples.copy();
                    boolean queued = queue(() -> {
                        try {
                            if (s.turn.listening()) {
                                Engine.Reading reading = engine(model).read(heard, s.names);
                                if (s.turn.listening()) words.speaking(reading.full);
                            }
                        } catch (Throwable failure) {
                            Log.e(TAG, "live decoding failed: " + failure.getClass().getName());
                            fail(s, SpeechRecognizer.ERROR_CLIENT);
                        } finally {
                            busy.set(false);
                        }
                    });
                    if (!queued) {
                        busy.set(false);
                        fail(s, SpeechRecognizer.ERROR_CLIENT);
                    }
                    return queued;
                }

                @Override public void sentence(float[] samples) {
                    later(() -> words.sentence(engine(model).sentence(samples, s.names)));
                }
            });
            short[] buffer = new short[512];
            int pauses = 0;
            long started = SystemClock.elapsedRealtime();
            int reads = 0;
            // The user ends the session. This only stops a forgotten one from keeping the microphone open.
            while (s.turn.listening() && SystemClock.elapsedRealtime() - started < SESSION_LIMIT_MS) {
                limit.moved();
                int got = recorder.read(buffer, 0, buffer.length);
                // After a cancel or withdrawal nothing more is used. A stop keeps what this read already heard.
                if (!s.turn.open()) break;
                if (got <= 0) {
                    fail(s, eligible() ? SpeechRecognizer.ERROR_AUDIO : SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                    break;
                }
                // Permission can be taken back while listening.
                if (++reads % 64 == 0 && !eligible()) {
                    fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                    break;
                }
                int pauseCount = s.pauses;
                if (pauseCount != pauses) {
                    pauses = pauseCount;
                    detector.reset();
                    // The audio is closed here, on the thread that fills it; it becomes final on the decoder's.
                    Capture before = capture;
                    before.end();
                    capture = capture(s, model, words, busy, began);
                    if (!queue(() -> settle(s, model, before, words))) fail(s, SpeechRecognizer.ERROR_CLIENT);
                }
                if (s.paused) continue;
                float[] chunk = new float[got];
                for (int i = 0; i < got; i++) chunk[i] = buffer[i] / 32768f;
                detector.acceptWaveform(chunk);
                boolean speech = detector.isSpeechDetected();
                // For the pill's picture of the voice: nothing while quiet.
                float energy = 0;
                for (float sample : chunk) energy += sample * sample;
                float level = speech ? (float) Math.min(10, 1 + Math.sqrt(energy / got) * 60) : 0;
                if (s.fresh) s.turn.words(() -> deliver(() -> cb.rmsChanged(level)));
                while (!detector.empty()) detector.pop();
                if (sentences == null) capture.feed(chunk, speech);
                else sentences.feed(chunk, speech);
            }
            // The microphone goes off first, on this thread. A cancel or an end then has nothing left to wait for.
            expectEnd(s);
            limit.moved();
            record = null;
            close(recorder);
            tone("success", "mtndale_mic_off.ogg");
            vad = null;
            orDie("speech detector", detector::release);
            s.turn.micOff();
            if (!s.turn.open()) return;
            if (sentences != null) sentences.end();
            Capture last = capture;
            boolean queued = queue(() -> {
                if (!s.turn.open()) return;
                try {
                    last.end();
                    float[] rest = last.snapshot();
                    if (rest.length > 0) words.sentence(whole(model, rest, s.names));
                } catch (Throwable failure) {
                    Log.e(TAG, "decoding failed: " + failure.getClass().getName());
                    fail(s, SpeechRecognizer.ERROR_CLIENT);
                    return;
                }
                if (!eligible()) fail(s, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                // Audio was decoded, but none of it was words; any live guess has already been taken back.
                // The new stop keeps SwiftKey listening, so saying nothing ends quietly, not as an error.
                else if (words.all().isEmpty() && !s.fresh) fail(s, SpeechRecognizer.ERROR_NO_MATCH);
                else s.turn.end(() -> {
                    // In a segmented session SwiftKey writes the last sentence a second time on hearing this after it.
                    if (!segmented || Build.VERSION.SDK_INT < 33) deliver(cb::endOfSpeech);
                    deliver(() -> {
                        if (segmented && Build.VERSION.SDK_INT >= 33) cb.endOfSegmentedSession();
                        else cb.results(bundle(words.all()));
                    });
                });
            });
            if (!queued) fail(s, SpeechRecognizer.ERROR_CLIENT);
        } finally {
            // Only reached with a recorder when the session ended early or something threw.
            if (record != null) close(record);
            if (vad != null) orDie("speech detector", vad::release);
        }
    }

    /** Only called on the decoder thread: audio that is finished with, as its final words. */
    private String whole(String model, float[] samples, String names) {
        Engine.Reading reading = engine(model).read(samples, names);
        return engine(model).settled(reading.text(0, reading.tokens.length), samples, names);
    }

    /** A capture whose live readings are bound to it, whenever the decoder gets to them. */
    private Capture capture(Session s, String model, Transcript words, AtomicBoolean busy, AtomicBoolean began) {
        Capture[] made = {null};
        made[0] = new Capture(new Capture.Sink() {
            @Override public void started() {
                if (began.compareAndSet(false, true)) give(s, () -> deliver(s.cb::beginningOfSpeech));
            }

            @Override public boolean changed() {
                if (!busy.compareAndSet(false, true)) return false;
                boolean queued = queue(() -> {
                    try {
                        if (s.turn.listening()) read(s, model, made[0], words);
                    } catch (Throwable failure) {
                        Log.e(TAG, "live decoding failed: " + failure.getClass().getName());
                        fail(s, SpeechRecognizer.ERROR_CLIENT);
                    } finally {
                        busy.set(false);
                    }
                });
                if (!queued) {
                    busy.set(false);
                    fail(s, SpeechRecognizer.ERROR_CLIENT);
                }
                return queued;
            }
        });
        return made[0];
    }

    /** Only called on the decoder thread: a closed capture, as final words. The session stays open. */
    private void settle(Session s, String model, Capture capture, Transcript words) {
        if (!s.turn.open()) return;
        try {
            float[] heard = capture.snapshot();
            if (heard.length > 0) words.sentence(whole(model, heard, s.names));
        } catch (Throwable failure) {
            Log.e(TAG, "decoding failed: " + failure.getClass().getName());
            fail(s, SpeechRecognizer.ERROR_CLIENT);
        }
    }

    /** Only called on the decoder thread: reads the open audio again and shows it, settling its oldest part. */
    private void read(Session s, String model, Capture capture, Transcript words) {
        float[] audio = capture.snapshot();
        if (audio.length == 0) return;
        Engine.Reading reading = engine(model).read(audio, s.names);
        if (!s.turn.listening()) return;
        int open = Split.at(reading.tokens, reading.times, audio.length / 16000f);
        if (open > 0) {
            int cut = Math.round(reading.times[open] * 16000);
            float[] done = java.util.Arrays.copyOf(audio, Math.min(cut, audio.length));
            words.sentence(engine(model).settled(reading.text(0, open), done, s.names));
            capture.drop(done.length);
        }
        words.speaking(reading.text(open, reading.tokens.length));
    }

    @Override protected void onStopListening(Callback cb) {
        // Android hands back the same callback object it started the session with.
        Session s = current;
        if (s != null && s.cb == cb) {
            s.turn.stop();
            expectEnd(s);
        }
    }

    @Override protected void onCancel(Callback cb) {
        Session s = current;
        if (s != null && s.cb == cb) s.turn.cancel();
    }

    @Override public void onCheckRecognitionSupport(Intent intent, SupportCallback cb) {
        if (Build.VERSION.SDK_INT < 33) return;
        RecognitionSupport.Builder support = new RecognitionSupport.Builder().addSupportedOnDeviceLanguage("en-US");
        if (Store.ready(this, Store.model(this))) support.addInstalledOnDeviceLanguage("en-US");
        cb.onSupportResult(support.build());
    }

    @Override public void onDestroy() {
        getContentResolver().unregisterContentObserver(keyboardSwitched);
        unregisterReceiver(screenOff);
        if (Build.VERSION.SDK_INT >= 33) unregisterReceiver(pause);
        // Its capture and decode threads carry on under their time limits until each call returns. The loaded
        // model stays with the process, so the next tap is quick.
        Session s = current;
        if (s != null && s.owner == this) s.turn.cancel();
        super.onDestroy();
    }
}
