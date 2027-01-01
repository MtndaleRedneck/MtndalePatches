package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.CrashReporter;
import app.mtndalepatches.extension.settings.Failures;
import android.inputmethodservice.InputMethodService;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Button;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.WeakHashMap;

/** Adds an ordinary-field gesture to SwiftKey's native action builder. */
public final class ClipboardShortcuts {
    private static volatile WeakReference<InputMethodService> service = new WeakReference<>(null);
    private static volatile WeakReference<InputMethodService> activeInput = new WeakReference<>(null);
    private static volatile WeakReference<Object> overlay = new WeakReference<>(null);

    private static final int CLIPBOARD_ICON = 0x7f080209;
    private static final int CLIPBOARD_LABEL = 0x7f1400d7;
    private static final String PATCH_SLOT = "mtndale_clipboard_slot";
    private static final WeakHashMap<View, Boolean> PANEL_WATCHED = new WeakHashMap<>();
    private static final int BUTTON_ID = View.generateViewId();
    private static final WeakHashMap<View, Boolean> CANDIDATE_CONTAINERS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> HIDDEN_SYNC_ROWS = new WeakHashMap<>();
    private static volatile Object keyFeedback;
    private static boolean swallowBackUp;

    private ClipboardShortcuts() {}

    public static void attach(InputMethodService keyboard, Object stockOverlay) {
        overlay = new WeakReference<>(stockOverlay);
        service = new WeakReference<>(keyboard);
        refreshCandidateContainers();
    }

    /**
     * Where the clipboard shortcuts work: every field, except that password fields and fields that ask the keyboard
     * not to learn follow their switches. Fields are not picked out by kind, since apps and sites report many.
     */
    static boolean inClipboardField(InputMethodService keyboard) {
        if (keyboard == null) return false;
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null) return false;
        if (inPasswordField(keyboard)) return Switches.toolbarInPasswordFields();
        // Private and incognito tabs ask the keyboard not to learn, as do some other private fields.
        return (editor.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0
            || Switches.clipboardInPrivateTabs();
    }

    /**
     * Whether holding the emoji key opens the clipboard here. Password fields have no suggestion bar to fall back on,
     * so there it works even with the "Emoji key" switch off, as long as the clipboard is allowed in them at all.
     */
    private static boolean emojiHoldOn(InputMethodService keyboard, Context context) {
        return PatchPreferences.enabled(context, PatchPreferences.EMOJI_HOLD)
            || inPasswordField(keyboard) && Switches.toolbarInPasswordFields();
    }

    /** A password box usually also asks the keyboard not to learn, so that flag is not looked at here. */
    private static boolean inPasswordField(InputMethodService keyboard) {
        if (keyboard == null) return false;
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null) return false;
        int kind = editor.inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
            || kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            || kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
            || kind == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }


    // The patch makes Calls, below, speak to SwiftKey's scrambled classes directly, so no name is looked up while
    // the app runs.

    /** What the shortcuts need from SwiftKey. */
    public interface SwiftKey {
        /** The stock toolbar's Clipboard command. */
        void mtndaleOpen(Object controller);

        /** Whether SwiftKey's own rule blocks the clipboard now. */
        boolean mtndaleRestricted(Object controller);

        Object mtndalePanel(Object controller);

        /** What the panel's own back button does. */
        void mtndaleBack(Object controller);

        /** Whether the panel on screen is the emoji panel. */
        boolean mtndaleRichPanel(Object panel);

        /** Whether the view holds the emoji panel's tab row. */
        boolean mtndaleHub(Object view);

        void mtndaleDismissTabRow(Object hub);

        /** The kind of the layout on screen. */
        Enum<?> mtndaleLayoutType(InputMethodService keyboard);

        /** Switches to the current language's letters. */
        void mtndaleToLetters(InputMethodService keyboard);

        /** The icon a key face shows, or -1 if it is not an icon. */
        int mtndaleIconId(Object content);

        /** The key face with a small clipboard above it. */
        Object mtndaleHinted(Object content);

        /** The key factory, if this is the step that sets up the emoji key; otherwise null. */
        Object mtndaleHoldFactory(Object delegate);

        Object mtndaleHoldState(Object delegate);

        Object mtndaleFactoryKeyboard(Object factory);

        Class<?> mtndaleConditionType();

        Class<?> mtndaleActorType();

        void mtndaleRegisterHold(Object factory, Object builder, Object condition, Object state, String label,
                Object callback);
    }

    public static final class Calls {}

    private static SwiftKey swiftKey() {
        return (SwiftKey) (Object) new Calls();
    }

    static boolean open(String key) {
        InputMethodService keyboard = service.get();
        Object controller = overlay.get();
        if (!clipboardAllowed(keyboard, controller) || !active(keyboard)
            || !(PatchPreferences.EMOJI_HOLD.equals(key) ? emojiHoldOn(keyboard, keyboard)
                : PatchPreferences.enabled(keyboard, key))) return false;
        try {
            // This is the stock toolbar's Clipboard command, including its own eligibility checks.
            swiftKey().mtndaleOpen(controller);
            if (PatchPreferences.EMOJI_HOLD.equals(key)) noteHold(keyboard, "clipboard asked to open");
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    private static boolean clipboardAllowed(InputMethodService keyboard, Object controller) {
        if (controller == null || !inClipboardField(keyboard)) return false;
        try {
            // Match the same deny predicate that protects the stock clipboard command.
            return !swiftKey().mtndaleRestricted(controller);
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    private static final int PREDICTIONS = 0x7f0a0502;
    private static final int END_VIEW = 0x7f0a01a8;
    private static final int LAYOUT_SWITCH = 0x7f0a0282;
    private static final int SYNC_STATUS = 0x7f0a04ec;
    private static final int SYNC_ON_TEXT = 0x7f1400e6;

    /** Set once the emoji panel's tab row could not be dismissed. */
    private static boolean tabRowStuck;

    /** Back, while a panel is open, returns to the main keyboard. On the keyboard itself it closes as usual. */
    public static boolean backKeyDown(int code, KeyEvent event) {
        if (code != KeyEvent.KEYCODE_BACK) return false;
        if (event.getRepeatCount() == 0) swallowBackUp = closePanel();
        return swallowBackUp;
    }

    public static boolean backKeyUp(int code) {
        if (code != KeyEvent.KEYCODE_BACK || !swallowBackUp) return false;
        swallowBackUp = false;
        return true;
    }

    private static boolean closePanel() {
        InputMethodService keyboard = service.get();
        Object controller = overlay.get();
        if (controller == null || !active(keyboard) || !keyboard.isInputViewShown()
            || !PatchPreferences.enabled(keyboard, PatchPreferences.BACK_CLOSES_CLIPBOARD)) return false;
        try {
            Object panel = currentPanel(controller);
            if (panel == null) return false;
            // The plain states are enum values. EMPTY is the keyboard with nothing over it.
            if (panel instanceof Enum) {
                String name = ((Enum<?>) panel).name();
                if (name.equals("EMPTY")) return backToLetters(keyboard);
                if (name.equals("LOCK_SCREEN")) return false;
            }
            SwiftKey swiftKey = swiftKey();
            // The emoji panel's tab row is dismissed separately from the panel. Without that, the row would stay on
            // top of the keyboard, so Back is left to SwiftKey.
            if (swiftKey.mtndaleRichPanel(panel)) {
                // If the row stays, Back will close the keyboard here, so the arrow must not say otherwise.
                tabRowStuck = !dismissTabRow(keyboard);
                if (tabRowStuck) return false;
            }
            swiftKey.mtndaleBack(controller);
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // Leave back to SwiftKey.
        }
        return false;
    }

    /**
     * While Back would return to the keyboard rather than close it, Android is asked to draw its plain Back arrow
     * in the navigation bar instead of the one that hides the keyboard.
     */
    private static void syncBackArrow() {
        InputMethodService keyboard = service.get();
        Object controller = overlay.get();
        if (keyboard == null || controller == null) return;
        boolean returns = false;
        try {
            if (active(keyboard) && keyboard.isInputViewShown()
                && PatchPreferences.enabled(keyboard, PatchPreferences.BACK_CLOSES_CLIPBOARD)) {
                Object panel = currentPanel(controller);
                if (panel instanceof Enum) {
                    String name = ((Enum<?>) panel).name();
                    returns = name.equals("EMPTY") ? onSymbolsPage(keyboard) : !name.equals("LOCK_SCREEN");
                } else {
                    returns = panel != null && !(tabRowStuck && swiftKey().mtndaleRichPanel(panel));
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            returns = false;
        }
        int wanted = returns ? InputMethodService.BACK_DISPOSITION_ADJUST_NOTHING
            : InputMethodService.BACK_DISPOSITION_DEFAULT;
        if (keyboard.getBackDisposition() != wanted) keyboard.setBackDisposition(wanted);
    }

    private static boolean onSymbolsPage(InputMethodService keyboard) {
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null || (editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        Enum<?> type = swiftKey().mtndaleLayoutType(keyboard);
        if (type == null) return false;
        String name = type.name();
        return name.startsWith("SYMBOLS") || name.equals("PIN") || name.equals("PHONE");
    }

    /**
     * The numbers and symbols pages are keyboard layouts, not panels. In a text field, Back returns from them to
     * letters. A number field keeps its own layout, so Back closes the keyboard there.
     */
    private static boolean backToLetters(InputMethodService keyboard) {
        try {
            if (!onSymbolsPage(keyboard)) return false;
            swiftKey().mtndaleToLetters(keyboard);
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    /** Dismisses the emoji panel's tab row the way SwiftKey's own Clipboard command does before it opens. */
    private static boolean dismissTabRow(InputMethodService keyboard) {
        Dialog dialog = keyboard.getWindow();
        if (dialog == null || dialog.getWindow() == null) return false;
        Object hub = findHub(dialog.getWindow().getDecorView());
        if (hub == null) return false;
        try {
            swiftKey().mtndaleDismissTabRow(hub);
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    private static Object findHub(View view) {
        if (swiftKey().mtndaleHub(view)) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            Object hub = findHub(group.getChildAt(i));
            if (hub != null) return hub;
        }
        return null;
    }

    // The patch makes SwiftKey's own class, and Maker below, implement these.

    /** SwiftKey's key feedback. */
    public interface Feedback {
        void mtndaleBuzz(View pressed);
    }

    public interface FeedbackMaker {
        Object mtndaleKeyFeedback(Application application);
    }

    /** Builds SwiftKey's key feedback the way SwiftKey does. */
    public static final class Maker {}

    /** SwiftKey's own key feedback object. Settings screens build one too, which is not kept. */
    public static void keyFeedbackCreated(Object feedback, Context context) {
        if (!(context instanceof Activity)) keyFeedback = feedback;
        CrashReporter.touched = ClipboardShortcuts::vibrateLikeAKey;
    }

    /**
     * SwiftKey builds its feedback along with the keyboard. A settings screen opened before that builds it here, the
     * same way, so SwiftKey's vibration settings still decide.
     */
    private static void buildFeedback(Context context) {
        try {
            Application application = (Application) context.getApplicationContext();
            // Its constructor hands it to keyFeedbackCreated.
            ((FeedbackMaker) (Object) new Maker()).mtndaleKeyFeedback(application);
        } catch (RuntimeException | LinkageError unavailable) {
            Failures.log(unavailable);
        }
    }

    /** The vibration a key press gives, under SwiftKey's own vibration settings. */
    static void vibrateLikeAKey(View pressed) {
        if (keyFeedback == null && pressed != null) buildFeedback(pressed.getContext());
        Object feedback = keyFeedback;
        if (feedback == null) return;
        try {
            ((Feedback) feedback).mtndaleBuzz(pressed);
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // The tap still opens the clipboard.
        }
    }

    /** Shows a row this patch hid before SwiftKey draws it again, so paused and error states appear. */
    public static void syncRowDrawing(View row) {
        if (HIDDEN_SYNC_ROWS.remove(row) != null) row.setVisibility(View.VISIBLE);
    }

    /** Hides the sync row while it only says that syncing is on. Paused and error rows stay. */
    public static void syncRowDrawn(View row) {
        try {
            TextView status = row.findViewById(SYNC_STATUS);
            if (status != null && PatchPreferences.enabled(row.getContext(), PatchPreferences.HIDE_SYNC_ROW)
                && row.getResources().getString(SYNC_ON_TEXT).contentEquals(status.getText())) {
                row.setVisibility(View.GONE);
                HIDDEN_SYNC_ROWS.put(row, Boolean.TRUE);
            }
        } catch (RuntimeException ignored) {
            Failures.log(ignored);
            // Leave the row as SwiftKey drew it.
        }
    }

    /** SwiftKey's prompt type, with the screenshot prompt turned into no prompt. */
    public static Enum<?> withoutScreenshotPrompt(Enum<?> prompt) {
        if (prompt.ordinal() != 1) return prompt;
        return (Enum<?>) prompt.getDeclaringClass().getEnumConstants()[0];
    }

    public static void mountCandidateShortcut(View root) {
        if (!(root.findViewWithTag(PATCH_SLOT) instanceof FrameLayout)) return;
        if (CANDIDATE_CONTAINERS.put(root, Boolean.TRUE) == null) {
            watchLayout(root);
        }
        syncEndSlot(root, true);
    }

    /**
     * Rechecks the right end after any layout or visibility change in the window. A button shown inside a
     * fixed-width stock holder changes no bounds that a layout listener on the row would report.
     */
    private static void watchLayout(View root) {
        ViewTreeObserver.OnGlobalLayoutListener relaid = () -> root.post(() -> syncEndSlot(root, true));
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                view.getViewTreeObserver().addOnGlobalLayoutListener(relaid);
            }
            @Override public void onViewDetachedFromWindow(View view) {
                view.getViewTreeObserver().removeOnGlobalLayoutListener(relaid);
            }
        });
        if (root.isAttachedToWindow()) root.getViewTreeObserver().addOnGlobalLayoutListener(relaid);
    }

    public static void inputViewStarted(InputMethodService keyboard) {
        activeInput = new WeakReference<>(keyboard);
        refreshCandidateContainers();
        watchPanels(keyboard);
    }

    public static void inputViewFinished(InputMethodService keyboard) {
        if (activeInput.get() == keyboard) activeInput = new WeakReference<>(null);
        hideCandidateContainers();
    }

    /** Panels are swapped in without a new input view, so the keyboard window is watched as it draws. */
    private static void watchPanels(InputMethodService keyboard) {
        Dialog dialog = keyboard.getWindow();
        if (dialog == null || dialog.getWindow() == null) return;
        View window = dialog.getWindow().getDecorView();
        if (PANEL_WATCHED.put(window, Boolean.TRUE) != null) return;
        // A layout switch settles after the frame that shows it, so the arrow is checked again shortly after.
        Runnable settled = ClipboardShortcuts::syncBackArrow;
        window.getViewTreeObserver().addOnPreDrawListener(() -> {
            syncBackArrow();
            window.removeCallbacks(settled);
            window.postDelayed(settled, 150);
            return true;
        });
    }

    private static Object currentPanel(Object controller) {
        try {
            return swiftKey().mtndalePanel(controller);
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return null;
        }
    }

    private static ImageButton clipboardButton(FrameLayout frame, String key) {
        ImageButton button = new ImageButton(frame.getContext());
        button.setId(BUTTON_ID);
        button.setContentDescription(frame.getResources().getString(CLIPBOARD_LABEL));
        button.setImageResource(CLIPBOARD_ICON);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = Math.round(4 * frame.getResources().getDisplayMetrics().density);
        button.setPadding(pad, pad, pad, pad);
        button.setOnClickListener(clicked -> {
            vibrateLikeAKey(clicked);
            open(key);
        });
        return button;
    }

    private static void tint(ImageButton button, int color) {
        ColorStateList tint = ColorStateList.valueOf(color);
        if (tint.equals(button.getImageTintList())) return;
        button.setImageTintList(tint);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x29000000 | (color & 0xffffff)), null,
            new android.graphics.drawable.ColorDrawable(0xffffffff)));
    }

    private static boolean active(InputMethodService keyboard) {
        return keyboard != null && keyboard == activeInput.get() && keyboard.isInputViewShown();
    }

    private static void refreshCandidateContainers() {
        for (View root : CANDIDATE_CONTAINERS.keySet().toArray(new View[0])) {
            syncEndSlot(root, true);
            root.post(() -> syncEndSlot(root, true));
        }
    }

    private static void hideCandidateContainers() {
        for (View root : CANDIDATE_CONTAINERS.keySet().toArray(new View[0])) syncEndSlot(root, false);
    }

    private static void syncEndSlot(View root, boolean allowShow) {
        View end = root.findViewWithTag(PATCH_SLOT);
        if (!(end instanceof FrameLayout)) return;
        FrameLayout frame = (FrameLayout) end;
        InputMethodService keyboard = service.get();
        ImageButton button = frame.findViewById(BUTTON_ID);
        boolean show = allowShow && clipboardAllowed(keyboard, overlay.get()) && active(keyboard)
            && PatchPreferences.enabled(keyboard, PatchPreferences.SUGGESTION_CLIPBOARD)
            && emptyRowEnd(root);
        if (!show) {
            if (button != null) frame.removeView(button);
            frame.setVisibility(View.GONE);
            return;
        }
        // The dedicated frame is separate from SwiftKey's stock end view.
        if (button == null && frame.getChildCount() != 0) return;
        try {
            int color = ThemeColor.read(root);
            if (button == null) {
                button = clipboardButton(frame, PatchPreferences.SUGGESTION_CLIPBOARD);
                frame.addView(button, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                frame.setVisibility(View.VISIBLE);
            }
            tint(button, color);
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            if (button != null && button.getParent() == frame) frame.removeView(button);
            frame.setVisibility(View.GONE);
        }
    }

    /**
     * Whether SwiftKey left empty space at the end of the row, which is the left in a right-to-left layout: the
     * predictions stop short of it, and none of its own holders there draws anything. The shortcut only ever fills
     * that space.
     */
    private static boolean emptyRowEnd(View root) {
        View predictions = root.findViewById(PREDICTIONS);
        if (!(root instanceof ViewGroup) || predictions == null || root.getWidth() == 0) return false;
        boolean mirrored = root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int slot = Math.round(30 * root.getResources().getDisplayMetrics().density);
        int left = mirrored ? 0 : root.getWidth() - slot;
        int right = mirrored ? slot : root.getWidth();
        if (mirrored ? predictions.getLeft() < right : predictions.getRight() > left) return false;
        for (int id : new int[]{END_VIEW, LAYOUT_SWITCH}) {
            View holder = root.findViewById(id);
            if (holder != null && holder.getRight() > left && holder.getLeft() < right && draws(holder)) return false;
        }
        return true;
    }

    private static boolean draws(View view) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return false;
        // Anything that takes taps is in use, with or without a label or an ImageView drawable.
        if (view instanceof Button || view instanceof ImageButton || view.hasOnClickListeners()) return true;
        if (view instanceof ImageView) return ((ImageView) view).getDrawable() != null;
        if (view instanceof TextView) return ((TextView) view).length() > 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (draws(group.getChildAt(i))) return true;
        }
        return false;
    }

    private static final int SMILEY_KEY_ICON = 19;
    private static final int CLIPBOARD_KEY_ICON = 22;

    /**
     * Draws a clipboard hint above the emoji key's face while holding the key opens the clipboard, the way SwiftKey
     * draws the microphone above the comma. Takes and returns SwiftKey's key content object.
     */
    public static Object emojiKeyIcon(Object content) {
        try {
            if (content == null || swiftKey().mtndaleIconId(content) != SMILEY_KEY_ICON) return content;
            Context context = (Context) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            InputMethodService keyboard = service.get();
            // No hint where holding does nothing, such as a password field with its switch off.
            if (context == null || !emojiHoldOn(keyboard, context)) return content;
            if (keyboard != null && !inClipboardField(keyboard)) return content;
            return swiftKey().mtndaleHinted(content);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return content;
        }
    }

    public static void registerFromDelegate(Object delegate, Object builder) {
        if (delegate == null) return;
        try {
            Object factory = swiftKey().mtndaleHoldFactory(delegate);
            // Skip any other key delegate.
            if (factory != null) registerEmojiHold(factory, swiftKey().mtndaleHoldState(delegate), builder);
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
        }
    }

    private static boolean emojiHoldAllowed(WeakReference<InputMethodService> owner) {
        InputMethodService keyboard = owner.get();
        try {
            String refusal = keyboard == null || keyboard != service.get() ? "another keyboard instance"
                : !active(keyboard) ? "keyboard not shown"
                : overlay.get() == null ? "no clipboard panel yet"
                : !inClipboardField(keyboard) ? "switched off for this field"
                : !clipboardAllowed(keyboard, overlay.get()) ? "SwiftKey blocks the clipboard now"
                : !emojiHoldOn(keyboard, keyboard) ? "Emoji key switch off"
                : null;
            noteHold(keyboard, refusal == null ? "allowed" : "refused, " + refusal);
            return refusal == null;
        } catch (RuntimeException | LinkageError unavailable) {
            Failures.log(unavailable);
            return false;
        }
    }

    /** For the report on the settings screen: what the last hold saw. Only field type numbers, never text. */
    private static void noteHold(InputMethodService keyboard, String outcome) {
        EditorInfo editor = keyboard == null ? null : keyboard.getCurrentInputEditorInfo();
        Failures.note("Emoji key hold", outcome + (editor == null ? "" : ", field type 0x"
            + Integer.toHexString(editor.inputType) + ", options 0x" + Integer.toHexString(editor.imeOptions)));
    }

    private static void registerEmojiHold(Object factory, Object keyState, Object actionBuilder) {
        try {
            SwiftKey swiftKey = swiftKey();
            Object keyboardInstance = swiftKey.mtndaleFactoryKeyboard(factory);
            if (!(keyboardInstance instanceof InputMethodService)) return;
            InputMethodService keyboard = (InputMethodService) keyboardInstance;
            WeakReference<InputMethodService> owner = new WeakReference<>(keyboard);
            Class<?> actor = swiftKey.mtndaleActorType();
            Class<?> condition = swiftKey.mtndaleConditionType();
            ClassLoader loader = actor.getClassLoader();
            InvocationHandler gate = (proxy, method, args) -> {
                switch (method.getName()) {
                    case "equals": return args != null && proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "MtndaleClipboardHoldEligibility";
                    case "invoke": return emojiHoldAllowed(owner);
                    default: return Boolean.FALSE;
                }
            };
            InvocationHandler callback = (proxy, method, args) -> {
                switch (method.getName()) {
                    case "equals": return args != null && proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "MtndaleClipboardHold";
                    default:
                        if (emojiHoldAllowed(owner)) open(PatchPreferences.EMOJI_HOLD);
                        return null;
                }
            };
            Object live = Proxy.newProxyInstance(loader, new Class<?>[]{condition}, gate);
            // The native action holds this condition and checks it at dispatch, even on a reused key builder.
            // The callback rechecks the current editor and stock clipboard block after the hold delay.
            swiftKey.mtndaleRegisterHold(factory, actionBuilder, live, keyState, keyboard.getString(CLIPBOARD_LABEL),
                    Proxy.newProxyInstance(loader, new Class<?>[]{actor}, callback));
        } catch (RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // If stock internals are unavailable, no replacement gesture is installed.
        }
    }
}
