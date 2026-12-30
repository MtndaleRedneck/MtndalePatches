package app.mtndalepatches.extension.swiftkey.tidy;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.SpeechRecognizer;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import app.mtndalepatches.extension.settings.Failures;
import app.mtndalepatches.extension.swiftkey.TidyLook;
import app.mtndalepatches.extension.swiftkey.VoiceBar;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * The Tidy up button. After dictating it sits in the keyboard's top row, beside the mic; one tap sends just the
 * dictated words to the user's Cloudflare account and swaps in the result, with what changed, Undo and Redo. Nothing
 * is sent without the tap.
 */
public final class TidyUp {
    private TidyUp() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<InputMethodService> keyboard = new WeakReference<>(null);
    private static WeakReference<View> bar = new WeakReference<>(null);
    private static PopupWindow strip, card;
    /** Where the last dictation started. */
    private static Swap.Span mark;
    /** The field it was dictated into. Nothing is read or written through any other. */
    private static InputConnection markField;
    /** What the recognizer has said in the current dictation. */
    private static WeakReference<Object> session = new WeakReference<>(null);
    private static final StringBuilder SEGMENTS = new StringBuilder();
    private static String latest = "";
    /** Words from before an edit, apart from the keyboard bar. */
    private static final Held HELD = new Held();
    /** SwiftKey's recognizer holder for the listener it last set up, and the one behind the current dictation. */
    private static WeakReference<Object> attachedOwner = new WeakReference<>(null);
    private static WeakReference<Object> attachedListener = new WeakReference<>(null);
    private static WeakReference<Object> sessionOwner = new WeakReference<>(null);
    /** The words the strip is about, as they stand in the field now. */
    private static Swap.Span shown;
    private static InputConnection shownField;
    private static Cloudflare.Request request;
    /** Goes up whenever the strip is dropped, so late answers and timers are ignored. */
    private static int turn;

    // Hooks added to SwiftKey. Nothing here may throw into the keyboard.
    public static void inputStarted(InputMethodService service) {
        guard(() -> {
            dismiss();
            mark = null;
            markField = null;
            keyboard = new WeakReference<>(service);
            // Words that could not be put back stay one tap away.
            MAIN.postDelayed(() -> guard(TidyUp::rescue), 600);
        });
    }

    public static void inputFinished() {
        guard(() -> {
            dismiss();
            mark = null;
            markField = null;
            shownField = null;
        });
    }

    public static void suggestionBar(View view) {
        bar = new WeakReference<>(view);
        // A bar that comes back brings any words still waiting to be rescued with it.
        if (strip == null && HELD.rescuePending(SystemClock.elapsedRealtime())) {
            MAIN.post(() -> guard(() -> {
                if (strip == null) rescue();
            }));
        }
    }

    /** A dictation starts. Only its own listener is heard from until the next one. */
    public static void listening(Object listener) {
        guard(() -> {
            // A replaced recognizer's late start takes nothing over. This runs ahead of the voice patch's own check.
            if (!Dictation.current(listener)) return;
            dismiss();
            mark = null;
            session = new WeakReference<>(listener);
            sessionOwner = new WeakReference<>(attachedListener.get() == listener ? attachedOwner.get() : null);
            SEGMENTS.setLength(0);
            latest = "";
            InputMethodService service = keyboard.get();
            markField = service == null ? null : service.getCurrentInputConnection();
            mark = wanted() ? Swap.mark(new Field(markField).read()) : null;
        });
    }

    /** The words still being composed. */
    public static void partial(Object listener, Bundle bundle) {
        guard(() -> {
            if (session.get() == listener) latest = best(bundle);
        });
    }

    /** A sentence that is now permanent. */
    public static void segment(Object listener, Bundle bundle) {
        guard(() -> {
            if (session.get() != listener) return;
            SEGMENTS.append(' ').append(best(bundle));
            latest = "";
        });
    }

    /** Everything, from a recognizer that does not send sentences one at a time. */
    public static void results(Object listener, Bundle bundle) {
        guard(() -> {
            if (session.get() != listener) return;
            SEGMENTS.setLength(0);
            latest = best(bundle);
        });
    }

    private static String best(Bundle bundle) {
        ArrayList<String> guesses = bundle == null ? null : bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return guesses == null || guesses.isEmpty() || guesses.get(0) == null ? "" : guesses.get(0);
    }

    /** SwiftKey is about to give a recognizer its listener. */
    public static void attached(Object owner, Object listener) {
        attachedOwner = new WeakReference<>(owner);
        attachedListener = new WeakReference<>(listener);
    }

    /** The listener says its dictation is over. */
    public static void heard(Object listener) {
        guard(() -> {
            if (session.get() == listener) finished();
        });
    }

    /** SwiftKey throws a recognizer away, which is how a tap on the mic ends a dictation. */
    public static void stopped(Object owner) {
        guard(() -> {
            if (owner != null && sessionOwner.get() == owner) finished();
        });
    }

    private static void finished() {
        final Swap.Span start = mark;
        if (start == null) return;
        // A dictation can end in more than one way at once; it is offered once.
        mark = null;
        final int mine = turn;
        final InputConnection field = markField;
        markField = null;
        // SwiftKey writes the last words into the field just after the session ends.
        MAIN.postDelayed(() -> guard(() -> {
            if (mine == turn) offer(start, field);
        }), 500);
    }

    private static void guard(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            Failures.log(failure);
        }
    }

    private static void tap(View button, Runnable work) {
        button.setOnClickListener(view -> guard(() -> {
            TidyLook.buzz(view);
            work.run();
        }));
    }

    /** Switched on, set up, and not a field whose text must stay on the phone. */
    private static boolean wanted() {
        InputMethodService service = keyboard.get();
        if (service == null || !TidyLook.on(service) || !Cloudflare.connected(service)) return false;
        EditorInfo info = service.getCurrentInputEditorInfo();
        if (info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        // Text fields only: numbers, phone numbers and dates are never offered, and neither is any password.
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        return (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
                && variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }

    /** The field being typed in, asked for again each time. */
    private static final class Field implements Swap.Editor {
        private final InputConnection bound;

        Field(InputConnection bound) {
            this.bound = bound;
        }

        /** Null once the keyboard has moved to another field. */
        private InputConnection field() {
            InputMethodService service = keyboard.get();
            return service == null || service.getCurrentInputConnection() != bound ? null : bound;
        }

        @Override public Swap.Snapshot read() {
            InputConnection field = field();
            if (field == null) return null;
            ExtractedText all = field.getExtractedText(new ExtractedTextRequest(), 0);
            // Part of a field is not enough to prove that nothing else changed.
            if (all == null || all.text == null || all.startOffset != 0 || all.partialStartOffset >= 0) return null;
            return new Swap.Snapshot(all.text.toString(), all.selectionStart, all.selectionEnd);
        }

        @Override public boolean finishComposing() {
            InputConnection field = field();
            return field != null && field.finishComposingText();
        }

        @Override public boolean select(int from, int to) {
            InputConnection field = field();
            return field != null && field.setSelection(from, to);
        }

        @Override public boolean commit(String text) {
            InputConnection field = field();
            return field != null && field.commitText(text, 1);
        }
    }

    private static void offer(Swap.Span start, InputConnection field) {
        InputMethodService service = keyboard.get();
        Swap.Span said = Swap.since(start, new Field(field).read());
        if (service == null || said == null || !wanted() || said.text.trim().split("\\s+").length < 4) return;
        // Only exactly what was recognized: anything typed or pasted since then means no offer.
        if (!Swap.unspaced(said.text).equals(Swap.unspaced(SEGMENTS + " " + latest))) return;
        // Words still waiting to be rescued come first.
        if (HELD.rescuePending(SystemClock.elapsedRealtime())) {
            rescue();
            return;
        }
        TidyLook look = look(service);
        TextView button = chip(service, "✦ Tidy up", look.accent, ink(look.accent));
        final int mine = turn;
        tap(button, () -> {
            if (mine != turn) return;
            // Checked again now: only the words still standing where they were dictated are ever sent.
            if (!wanted() || !said.holds(new Field(field).read())) {
                toast("The text changed, so nothing was sent.");
                dismiss();
                return;
            }
            button.setText("Tidying…");
            button.setOnClickListener(null);
            send(said, field, Cloudflare.version());
        });
        shownField = field;
        show(service, look, said, button);
    }

    private static void send(Swap.Span said, InputConnection field, int account) {
        InputMethodService service = keyboard.get();
        if (service == null) return;
        Context context = service.getApplicationContext();
        final int mine = turn;
        final Cloudflare.Request call = new Cloudflare.Request(account);
        request = call;
        final String dictated = said.text.trim();
        boolean queued = Work.run(() -> {
            String result = null;
            String problem = null;
            try {
                result = call.tidy(context, dictated);
            } catch (Cloudflare.Problem failure) {
                problem = failure.getMessage();
            }
            final String tidied = result;
            final String message = problem;
            MAIN.post(() -> guard(() -> {
                if (mine != turn) return;
                if (tidied == null || account != Cloudflare.version()) {
                    toast((message == null ? "Cancelled." : message) + " Your words are unchanged.");
                    dismiss();
                } else if (tidied.trim().equals(dictated)) {
                    unchanged(said, field);
                } else {
                    apply(said, field, dictated, tidied);
                }
            }));
        });
        if (!queued) {
            toast("Tidy up is busy. Your words are unchanged.");
            dismiss();
        }
    }

    /** Tidy up had nothing to fix: a short note where the button was, and nothing to undo. */
    private static void unchanged(Swap.Span said, InputConnection field) {
        InputMethodService service = keyboard.get();
        if (service == null || !canShow()) {
            toast("Nothing changed.");
            dismiss();
            return;
        }
        TidyLook look = look(service);
        shownField = field;
        show(service, look, said, chip(service, "✓ Nothing changed", 0, look.accent));
        final int mine = turn;
        MAIN.postDelayed(() -> guard(() -> {
            if (mine == turn) dismiss();
        }), 2000);
    }

    private static boolean canShow() {
        View view = bar.get();
        return view != null && view.isAttachedToWindow() && view.isShown() && view.getWidth() > 0;
    }

    private static void apply(Swap.Span said, InputConnection field, String dictated, String tidied) {
        InputMethodService service = keyboard.get();
        if (service == null) return;
        // Nothing is written unless Undo can be shown for it.
        if (!canShow()) {
            toast("Tidy up couldn't show Undo, so your words are unchanged.");
            dismiss();
            return;
        }
        // The spaces around the dictation stay as they were.
        int lead = said.text.indexOf(dictated);
        String replacement = said.text.substring(0, lead) + tidied + said.text.substring(lead + dictated.length());
        // Held before writing, so no failure after this point can lose the old words.
        if (!HELD.stage(said.text, SystemClock.elapsedRealtime())) {
            toast("Copy or close your earlier words first. Nothing was changed.");
            dismiss();
            rescue();
            return;
        }
        Swap.Result result = write(field, said, replacement);
        if (result == Swap.Result.UNCHANGED) {
            HELD.unchanged();
            toast("Tidy up couldn't change this text, so it left your words as they were.");
            dismiss();
            return;
        }
        if (result == Swap.Result.UNSURE) {
            keepOriginal(said.text);
            return;
        }
        tidied(field, said, said.with(replacement), dictated, tidied);
    }

    /** The tidied words stand in the field: Undo in the top row, and what changed above it. */
    private static void tidied(InputConnection field, Swap.Span before, Swap.Span now, String dictated, String tidied) {
        InputMethodService service = keyboard.get();
        if (service == null) return;
        TidyLook look = look(service);
        TextView undo = chip(service, "↶ Undo", 0, look.accent);
        tap(undo, () -> {
            if (write(field, now, before.text) == Swap.Result.DONE) {
                HELD.clear();
                dismiss();
                undone(field, before, now, dictated, tidied);
            } else keepOriginal(before.text);
        });
        shownField = field;
        show(service, look, now, undo);
        if (strip == null) keepOriginal(before.text);
        else changes(service, dictated, tidied);
    }

    /** After Undo: Redo beside it, which puts the tidied words back. */
    private static void undone(InputConnection field, Swap.Span before, Swap.Span now, String dictated, String tidied) {
        InputMethodService service = keyboard.get();
        if (service == null) return;
        TidyLook look = look(service);
        TextView undo = chip(service, "↶ Undo", 0, look.accent);
        undo.setAlpha(0.35f);
        undo.setEnabled(false);
        TextView redo = chip(service, "↷ Redo", 0, look.accent);
        tap(redo, () -> {
            // As for the first swap: nothing is written unless Undo can be shown and the old words are held.
            if (!canShow() || !HELD.stage(before.text, SystemClock.elapsedRealtime())) {
                dismiss();
                return;
            }
            Swap.Result result = write(field, before, now.text);
            if (result == Swap.Result.DONE) {
                dismiss();
                tidied(field, before, now, dictated, tidied);
            } else if (result == Swap.Result.UNCHANGED) {
                HELD.unchanged();
                dismiss();
            } else keepOriginal(before.text);
        });
        shownField = field;
        show(service, look, before, undo, redo);
    }

    private static Swap.Result write(InputConnection field, Swap.Span span, String text) {
        try {
            return Swap.replace(new Field(field), span, text);
        } catch (RuntimeException failure) {
            Failures.log(failure);
            return Swap.Result.UNSURE;
        }
    }

    /** For the settings screen: the words from before the last Tidy up are still held. */
    public static boolean hasOriginal() {
        return HELD.words(SystemClock.elapsedRealtime()) != null;
    }

    public static void copyOriginal(Context context) {
        String words = HELD.words(SystemClock.elapsedRealtime());
        if (words == null) return;
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Tidy up", words));
        HELD.clear();
    }

    /**
     * The field did not take an edit as asked, or Undo could not be shown. The words from before are held in memory,
     * behind a button on the keyboard. They reach the clipboard only if it is tapped.
     */
    private static void keepOriginal(String original) {
        HELD.lost(original, SystemClock.elapsedRealtime());
        toast("Check the text. Your words from before are still here.");
        dismiss();
        rescue();
    }

    private static void rescue() {
        InputMethodService service = keyboard.get();
        if (service == null || !HELD.rescuePending(SystemClock.elapsedRealtime())) return;
        TidyLook look = look(service);
        TextView copy = chip(service, "Copy original", look.surface, look.accent);
        tap(copy, () -> {
            copyOriginal(service);
            dismiss();
        });
        TextView close = chip(service, "✕", look.surface, look.accent);
        close.setContentDescription("Close Tidy up");
        // Closing the buttons that hold the old words lets them go.
        tap(close, () -> {
            HELD.clear();
            dismiss();
        });
        show(service, look, null, copy, close);
    }

    private static int ink(int background) {
        return TidyLook.ink(background);
    }

    private static TextView text(Context context, String value, float size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private static TextView chip(Context context, String label, int fill, int color) {
        TextView chip = text(context, label, 15, color);
        chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(context, 16), 0, dp(context, 16), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, 18));
        // A chip with no fill of its own is outlined, so it reads as a button on the bare row.
        if (fill == 0) shape.setStroke(dp(context, 1), color & 0x66ffffff);
        chip.setBackground(shape);
        return chip;
    }

    /**
     * The buttons, in the top row just left of the mic. The row above the suggestion bar is as tall as the bar, so
     * that is where they are placed; with no room there they go on the bar itself. Nothing else is covered. With a
     * span they go away as soon as the field no longer holds it.
     */
    private static void show(InputMethodService service, TidyLook look, Swap.Span span, TextView... buttons) {
        closePopups();
        shown = span;
        View view = bar.get();
        if (view == null || !view.isAttachedToWindow() || view.getWidth() == 0) return;
        LinearLayout row = new LinearLayout(service);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (TextView button : buttons) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, dp(service, 34));
            size.leftMargin = dp(service, 8);
            row.addView(button, size);
        }
        row.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(view.getHeight(), View.MeasureSpec.EXACTLY));
        // From past the row's first button to the mic, in the row's own color: whatever other buttons the user keeps
        // there make way while these show.
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int end = rowEnd(view);
        int width = Math.max(row.getMeasuredWidth(), end - at[0] - dp(service, MIC));
        if (VoiceBar.showing()) {
            // The voice pill is in the middle: the buttons are a little narrower and cover no more than themselves.
            // SwiftKey's mic is unseen on the right, so two buttons may use its place rather than reach the pill.
            for (TextView button : buttons) {
                int side = dp(service, buttons.length > 1 ? 8 : 12);
                button.setPadding(side, 0, side, 0);
            }
            row.setPadding(0, 0, dp(service, 8), 0);
            if (buttons.length > 1) end += dp(service, MIC);
            row.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(view.getHeight(), View.MeasureSpec.EXACTLY));
            width = row.getMeasuredWidth();
        }
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        row.setBackgroundColor(look.surface);
        PopupWindow made = new PopupWindow(row, width, view.getHeight());
        made.setClippingEnabled(false);
        try {
            made.showAtLocation(view, Gravity.NO_GRAVITY, Math.max(0, end - width), rowTop(view));
        } catch (RuntimeException refused) {
            // Left without a button, which the caller sees.
            Failures.log(refused);
            return;
        }
        strip = made;
        watch(turn, strip);
    }

    /**
     * Colors read from the top row itself, which the buttons cover, so their fill and their text can't come from two
     * different places.
     */
    private static TidyLook look(InputMethodService service) {
        View view = bar.get();
        if (view == null || !view.isAttachedToWindow() || view.getWidth() == 0) return TidyLook.of(service, view, null);
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int end = rowEnd(view);
        View mic = mic(view.getRootView(), rowTop(view), view.getHeight());
        View from = mic != null && mic.getParent() instanceof View ? (View) mic.getParent() : view;
        return TidyLook.of(service, from,
                TidyLook.behind(view, at[0], rowTop(view), end - at[0], view.getHeight()));
    }

    /** Room the mic takes at the end of the top row, when it can't be found there. */
    private static final int MIC = 56;

    /** Where the buttons end: just before the mic, wherever the user's top row has it. */
    private static int rowEnd(View bar) {
        View mic = mic(bar.getRootView(), rowTop(bar), bar.getHeight());
        int[] at = new int[2];
        if (mic != null) {
            mic.getLocationInWindow(at);
            return at[0] - dp(bar.getContext(), 4);
        }
        bar.getLocationInWindow(at);
        return at[0] + bar.getWidth() - dp(bar.getContext(), MIC);
    }

    /** SwiftKey's mic in the row that starts at this height; the keyboard is English only. */
    private static View mic(View view, int top, int height) {
        if (!view.isShown()) return null;
        CharSequence name = view.getContentDescription();
        if (name != null && "Voice typing".contentEquals(name)) {
            int[] at = new int[2];
            view.getLocationInWindow(at);
            if (Math.abs(at[1] - top) < height / 2) return view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = mic(group.getChildAt(i), top, height);
            if (found != null) return found;
        }
        return null;
    }

    private static int rowTop(View bar) {
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        return at[1] >= bar.getHeight() ? at[1] - bar.getHeight() : at[1];
    }

    /** Typing, moving the cursor or leaving the keyboard drops the strip. */
    private static void watch(int mine, PopupWindow watched) {
        MAIN.postDelayed(() -> guard(() -> {
            if (mine != turn || strip != watched) return;
            boolean barThere = false;
            boolean textThere = false;
            try {
                View view = bar.get();
                barThere = view != null && view.isShown();
                textThere = shown == null || shown.holds(new Field(shownField).read());
            } catch (RuntimeException failure) {
                Failures.log(failure);
            }
            if (barThere && textThere) {
                watch(mine, watched);
                return;
            }
            // Losing the bar is not the user's choice, so the old words come back with it.
            if (!barThere) HELD.stripLost();
            dismiss();
        }), 500);
    }

    /** The comparison is worked out off the keyboard's thread, then shown if the strip is still there. */
    private static void changes(InputMethodService service, String before, String after) {
        if (before.length() + after.length() > 6000) return;
        final int mine = turn;
        Work.run(() -> {
            final List<Diff.Sentence> compared = Diff.compare(before, after);
            MAIN.post(() -> guard(() -> {
                if (mine == turn && strip != null) card(service, compared);
            }));
        });
    }

    private static void card(InputMethodService service, List<Diff.Sentence> compared) {
        View view = bar.get();
        if (view == null || !view.isAttachedToWindow()) return;
        TidyLook look = look(service);
        LinearLayout panel = new LinearLayout(service);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(look.surface);
        panel.setPadding(dp(service, 14), dp(service, 8), dp(service, 14), dp(service, 8));
        View rule = new View(service);
        rule.setBackgroundColor(look.accent);
        panel.addView(rule, new LinearLayout.LayoutParams(-1, dp(service, 1)));
        TextView heading = text(service, "WHAT CHANGED", 12, look.accent);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(service, 6), 0, dp(service, 4));
        panel.addView(heading);
        SpannableStringBuilder lines = new SpannableStringBuilder();
        for (Diff.Sentence sentence : compared) {
            if (lines.length() > 0) lines.append('\n');
            for (Diff.Word word : sentence.words) {
                int from = lines.length();
                lines.append(word.text);
                if (word.kind == Diff.REMOVED) {
                    span(lines, new StrikethroughSpan(), from);
                    span(lines, new ForegroundColorSpan(Color.argb(0x88, Color.red(look.ink), Color.green(look.ink),
                            Color.blue(look.ink))), from);
                } else if (word.kind == Diff.ADDED) {
                    span(lines, new BackgroundColorSpan(look.accent & 0x44ffffff), from);
                }
                lines.append(' ');
            }
            if (sentence.movedToTop) {
                int from = lines.length();
                lines.append(" ↑ moved to top");
                span(lines, new ForegroundColorSpan(look.accent), from);
            }
        }
        ScrollView scroll = new ScrollView(service);
        TextView body = text(service, "", 14, look.ink);
        body.setText(lines);
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        int width = view.getWidth();
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(panel.getMeasuredHeight(), dp(service, 160));
        int[] at = new int[2];
        view.getLocationInWindow(at);
        // Above the top row, so Undo stays in reach.
        card = new PopupWindow(panel, width, height);
        card.setClippingEnabled(false);
        card.setBackgroundDrawable(new ColorDrawable(look.surface));
        card.showAtLocation(view, Gravity.NO_GRAVITY, at[0], rowTop(view) - height);
    }

    private static void span(SpannableStringBuilder text, Object span, int from) {
        text.setSpan(span, from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void closePopups() {
        try {
            if (strip != null) strip.dismiss();
            if (card != null) card.dismiss();
        } catch (IllegalArgumentException detached) {
            // The keyboard window is already gone.
        }
        strip = null;
        card = null;
    }

    private static void dismiss() {
        turn++;
        if (request != null) request.cancel();
        request = null;
        shown = null;
        shownField = null;
        closePopups();
    }

    private static void toast(String message) {
        InputMethodService service = keyboard.get();
        if (service != null) Toast.makeText(service, message, Toast.LENGTH_LONG).show();
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
