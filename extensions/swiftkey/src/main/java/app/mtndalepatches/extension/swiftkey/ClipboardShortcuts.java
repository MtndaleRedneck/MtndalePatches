package app.mtndalepatches.extension.swiftkey;

import android.inputmethodservice.InputMethodService;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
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
    private static final int BUTTON_ID = View.generateViewId();
    private static final WeakHashMap<View, Boolean> CANDIDATE_CONTAINERS = new WeakHashMap<>();

    private ClipboardShortcuts() {}

    public static void attach(InputMethodService keyboard, Object stockOverlay) {
        overlay = new WeakReference<>(stockOverlay);
        service = new WeakReference<>(keyboard);
        refreshCandidateContainers();
    }

    static boolean inOrdinaryField(InputMethodService keyboard) {
        if (keyboard == null) return false;
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null || (editor.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int type = editor.inputType;
        if ((type & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return variation == InputType.TYPE_TEXT_VARIATION_NORMAL
            || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            || variation == InputType.TYPE_TEXT_VARIATION_URI
            || variation == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
            || variation == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE
            || variation == InputType.TYPE_TEXT_VARIATION_FILTER
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            || variation == InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS
            || variation == InputType.TYPE_TEXT_VARIATION_PERSON_NAME;
    }

    static boolean open(String key) {
        InputMethodService keyboard = service.get();
        Object controller = overlay.get();
        if (!clipboardAllowed(keyboard, controller) || !active(keyboard)
            || !PatchPreferences.enabled(keyboard, key)) return false;
        try {
            // This is the stock toolbar's Clipboard command, including its own eligibility checks.
            controller.getClass().getMethod("h", String.class).invoke(controller, (Object) null);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean clipboardAllowed(InputMethodService keyboard, Object controller) {
        if (controller == null || !inOrdinaryField(keyboard)) return false;
        try {
            Object overlayState = field(controller, "a");
            Object stockRestriction = field(overlayState, "b");
            // Match the same deny predicate that protects the stock clipboard command.
            return Boolean.FALSE.equals(stockRestriction.getClass().getMethod("i").invoke(stockRestriction));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static final int PREDICTIONS = 0x7f0a0502;
    private static final int END_VIEW = 0x7f0a01a8;
    private static final int LAYOUT_SWITCH = 0x7f0a0282;
    private static final int SYNC_STATUS = 0x7f0a04ec;
    private static final int SYNC_ON_TEXT = 0x7f1400e6;

    /** Hides the sync row while it only says that syncing is on. Paused and error rows stay. */
    public static void syncRowDrawn(View row) {
        try {
            TextView status = row.findViewById(SYNC_STATUS);
            if (status != null && PatchPreferences.enabled(row.getContext(), PatchPreferences.HIDE_SYNC_ROW)
                && row.getResources().getString(SYNC_ON_TEXT).contentEquals(status.getText())) {
                row.setVisibility(View.GONE);
            }
        } catch (RuntimeException ignored) {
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
            View.OnLayoutChangeListener relaid = (view,l,t,r,b,ol,ot,or,ob) -> root.post(() -> syncEndSlot(root, true));
            root.addOnLayoutChangeListener(relaid);
            // Stock content coming or going at the right end resizes the predictions, not the row.
            View predictions = root.findViewById(PREDICTIONS);
            if (predictions != null) predictions.addOnLayoutChangeListener(relaid);
        }
        syncEndSlot(root, true);
    }

    public static void inputViewStarted(InputMethodService keyboard) {
        activeInput = new WeakReference<>(keyboard);
        refreshCandidateContainers();
    }

    public static void inputViewFinished(InputMethodService keyboard) {
        if (activeInput.get() == keyboard) activeInput = new WeakReference<>(null);
        hideCandidateContainers();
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
            && emptyRightEnd(root);
        if (!show) {
            if (button != null) frame.removeView(button);
            frame.setVisibility(View.GONE);
            return;
        }
        // The dedicated frame is separate from SwiftKey's stock end view.
        if (button == null && frame.getChildCount() != 0) return;
        try {
            Object provider = field(root, "e");
            Object theme = provider.getClass().getMethod("b").invoke(provider);
            Object selector = field(field(field(theme, "a"), "k"), "f");
            int color = ((Number) selector.getClass().getMethod("a").invoke(selector)).intValue();
            if (button == null) {
                button = new ImageButton(frame.getContext());
                button.setId(BUTTON_ID);
                button.setContentDescription(frame.getResources().getString(CLIPBOARD_LABEL));
                button.setImageResource(CLIPBOARD_ICON);
                button.setMinimumWidth(0);
                button.setMinimumHeight(0);
                button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                int pad = Math.round(4 * frame.getResources().getDisplayMetrics().density);
                button.setPadding(pad, pad, pad, pad);
                button.setOnClickListener(clicked -> open(PatchPreferences.SUGGESTION_CLIPBOARD));
                frame.addView(button, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                frame.setVisibility(View.VISIBLE);
            }
            ColorStateList tint = ColorStateList.valueOf(color);
            if (!tint.equals(button.getImageTintList())) {
                button.setImageTintList(tint);
                button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x29000000 | (color & 0xffffff)), null,
                    new android.graphics.drawable.ColorDrawable(0xffffffff)));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            if (button != null && button.getParent() == frame) frame.removeView(button);
            frame.setVisibility(View.GONE);
        }
    }

    /**
     * Whether SwiftKey left empty space at the right end: the predictions stop short of it, and none of its
     * own holders there draws anything. The shortcut only ever fills that space.
     */
    private static boolean emptyRightEnd(View root) {
        View predictions = root.findViewById(PREDICTIONS);
        if (!(root instanceof ViewGroup) || predictions == null || root.getWidth() == 0) return false;
        int left = root.getWidth() - Math.round(30 * root.getResources().getDisplayMetrics().density);
        if (predictions.getRight() > left) return false;
        for (int id : new int[]{END_VIEW, LAYOUT_SWITCH}) {
            View holder = root.findViewById(id);
            if (holder != null && holder.getRight() > left && draws(holder)) return false;
        }
        return true;
    }

    private static boolean draws(View view) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return false;
        if (view instanceof ImageView) return ((ImageView) view).getDrawable() != null;
        if (view instanceof TextView) return ((TextView) view).length() > 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (draws(group.getChildAt(i))) return true;
        }
        return false;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    public static void registerFromDelegate(Object delegate, Object builder) {
        if (delegate == null || !delegate.getClass().getName().equals("oc0.f")) return;
        try {
            if (delegate.getClass().getField("a").getInt(delegate) != 0) return;
            registerEmojiHold(delegate.getClass().getField("b").get(delegate), builder);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Skip any unknown key delegate.
        }
    }

    private static boolean emojiHoldAllowed(WeakReference<InputMethodService> owner) {
        InputMethodService keyboard = owner.get();
        try {
            return keyboard == service.get() && active(keyboard)
                && clipboardAllowed(keyboard, overlay.get()) && PatchPreferences.enabled(keyboard, PatchPreferences.EMOJI_HOLD);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static void registerEmojiHold(Object factory, Object actionBuilder) {
        try {
            Object keyboardInstance = field(factory, "a");
            if (!(keyboardInstance instanceof InputMethodService)) return;
            InputMethodService keyboard = (InputMethodService) keyboardInstance;
            WeakReference<InputMethodService> owner = new WeakReference<>(keyboard);
            ClassLoader loader = factory.getClass().getClassLoader();
            Class<?> actor = Class.forName("rc0.a", false, loader);
            Class<?> condition = Class.forName("nm0.d", false, loader);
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
            Object actors = Array.newInstance(actor, 1);
            Array.set(actors, 0, Proxy.newProxyInstance(loader, new Class<?>[]{actor}, callback));
            Method register = factory.getClass().getMethod("a", actionBuilder.getClass(), condition,
                String.class, actors.getClass());
            // The native action holds this condition and checks it at dispatch, even on a reused key builder.
            // The callback rechecks the current editor and stock clipboard block after the hold delay.
            register.invoke(factory, actionBuilder, live, keyboard.getString(CLIPBOARD_LABEL), actors);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // If stock internals are unavailable, no replacement gesture is installed.
        }
    }
}
