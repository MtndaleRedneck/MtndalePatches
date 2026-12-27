package app.mtndalepatches.extension.swiftkey;

import app.mtndalepatches.extension.settings.CrashReporter;
import app.mtndalepatches.extension.settings.Failures;
import android.inputmethodservice.InputMethodService;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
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
    private static final String PANEL_SLOT = "mtndale_panel_clipboard_slot";
    private static final WeakHashMap<View, Boolean> PANEL_WATCHED = new WeakHashMap<>();
    private static int panelSlotId;
    private static WeakReference<View> panelSlot = new WeakReference<>(null);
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

    // SwiftKey's own names are scrambled and change with every update, so the patch finds each one and fills it in.
    private static String openName() { return ""; }
    private static String stateFieldName() { return ""; }
    private static String restrictionFieldName() { return ""; }
    private static String restrictionName() { return ""; }
    private static String panelFieldName() { return ""; }
    private static String triggerClassName() { return ""; }
    private static String backName() { return ""; }
    private static String richPanelClassName() { return ""; }
    private static String hubClassName() { return ""; }
    private static String hubTabFieldName() { return ""; }
    private static String tabIdFieldName() { return ""; }
    private static String routerFieldName() { return ""; }
    private static String rowFieldName() { return ""; }
    private static String rowStateFieldName() { return ""; }
    private static String dismissName() { return ""; }
    private static String buzzName() { return ""; }
    private static String feedbackName() { return ""; }
    private static String feedbackSettingsName() { return ""; }
    private static String iconClassName() { return ""; }
    private static String iconIdFieldName() { return ""; }
    private static String partClassName() { return ""; }
    private static String keyStateClassName() { return ""; }
    private static String alignmentClassName() { return ""; }
    private static String placementClassName() { return ""; }
    private static String smileyPlacementClassName() { return ""; }
    private static String smileyPlacementFieldName() { return ""; }
    private static String stackedClassName() { return ""; }
    private static String delegateClassName() { return ""; }
    private static String delegateCaseFieldName() { return ""; }
    private static String delegateFactoryFieldName() { return ""; }
    private static String delegateStateFieldName() { return ""; }
    private static String factoryKeyboardFieldName() { return ""; }
    private static String actorClassName() { return ""; }
    private static String conditionClassName() { return ""; }
    private static String releaseClassName() { return ""; }
    private static String pressStateClassName() { return ""; }
    private static String registerName() { return ""; }
    private static String delegateFieldName() { return ""; }
    private static String keyboardFieldName() { return ""; }
    private static String switcherFieldName() { return ""; }
    private static String switcherStateFieldName() { return ""; }
    private static String layoutsFieldName() { return ""; }
    private static String layoutFieldName() { return ""; }
    private static String layoutTypeFieldName() { return ""; }
    private static String pagesFieldName() { return ""; }
    private static String lettersName() { return ""; }
    private static String breadcrumbClassName() { return ""; }
    private static String layoutClassName() { return ""; }
    private static String switchName() { return ""; }
    private static String themeSourceFieldName() { return ""; }
    private static String currentThemeName() { return ""; }
    private static String themeStylesFieldName() { return ""; }
    private static String barStyleFieldName() { return ""; }
    private static String iconColorFieldName() { return ""; }
    private static String colorValueName() { return ""; }

    static boolean open(String key) {
        InputMethodService keyboard = service.get();
        Object controller = overlay.get();
        if (!clipboardAllowed(keyboard, controller) || !active(keyboard)
            || !PatchPreferences.enabled(keyboard, key)) return false;
        // From the GIF tab the tab row has to go first, or it stays on top of the clipboard.
        if (PatchPreferences.PANEL_CLIPBOARD.equals(key) && !dismissTabRow(keyboard)) return false;
        try {
            // This is the stock toolbar's Clipboard command, including its own eligibility checks.
            controller.getClass().getMethod(openName(), String.class).invoke(controller, (Object) null);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    private static boolean clipboardAllowed(InputMethodService keyboard, Object controller) {
        if (controller == null || !inOrdinaryField(keyboard)) return false;
        try {
            Object overlayState = field(controller, stateFieldName());
            Object stockRestriction = field(overlayState, restrictionFieldName());
            // Match the same deny predicate that protects the stock clipboard command.
            return Boolean.FALSE.equals(stockRestriction.getClass().getMethod(restrictionName()).invoke(stockRestriction));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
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
            Class<?> trigger = Class.forName(triggerClassName(), false, controller.getClass().getClassLoader());
            for (Object value : trigger.getEnumConstants()) {
                if (((Enum<?>) value).name().equals("TOOLBAR_PANEL_BACK_BUTTON")) {
                    // ob0.o3 is the emoji panel. Its tab row is dismissed separately from the panel.
                    // Without that, the row would stay on top of the keyboard, so Back is left to SwiftKey.
                    if (panel.getClass().getName().equals(richPanelClassName())) {
                        // If the row stays, Back will close the keyboard here, so the arrow must not say otherwise.
                        tabRowStuck = !dismissTabRow(keyboard);
                        if (tabRowStuck) return false;
                    }
                    controller.getClass().getMethod(backName(), trigger).invoke(controller, value);
                    return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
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
                    returns = panel != null && !(tabRowStuck && panel.getClass().getName().equals(richPanelClassName()));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            returns = false;
        }
        int wanted = returns ? InputMethodService.BACK_DISPOSITION_ADJUST_NOTHING
            : InputMethodService.BACK_DISPOSITION_DEFAULT;
        if (keyboard.getBackDisposition() != wanted) keyboard.setBackDisposition(wanted);
    }

    private static boolean onSymbolsPage(InputMethodService keyboard) throws ReflectiveOperationException {
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null || (editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        Object switcher = switcher(keyboard);
        Object type = field(field(layouts(switcher), layoutFieldName()), layoutTypeFieldName());
        if (type == null) return false;
        String name = ((Enum<?>) type).name();
        return name.startsWith("SYMBOLS") || name.equals("PIN") || name.equals("PHONE");
    }

    /** What switches the running keyboard between its layouts. */
    private static Object switcher(InputMethodService keyboard) throws ReflectiveOperationException {
        return field(field(field(keyboard, delegateFieldName()), keyboardFieldName()), switcherFieldName());
    }

    /** What holds the layout on screen and the pages of the current language. */
    private static Object layouts(Object switcher) throws ReflectiveOperationException {
        return field(field(switcher, switcherStateFieldName()), layoutsFieldName());
    }

    /**
     * The numbers and symbols pages are keyboard layouts, not panels. In a text field, Back returns from them to
     * letters. A number field keeps its own layout, so Back closes the keyboard there.
     */
    private static boolean backToLetters(InputMethodService keyboard) {
        EditorInfo editor = keyboard.getCurrentInputEditorInfo();
        if (editor == null || (editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        try {
            Object switcher = switcher(keyboard);
            Object layouts = layouts(switcher);
            Object type = field(field(layouts, layoutFieldName()), layoutTypeFieldName());
            if (type == null) return false;
            String name = ((Enum<?>) type).name();
            if (!name.startsWith("SYMBOLS") && !name.equals("PIN") && !name.equals("PHONE")) return false;
            // The letters layout of the current language.
            Object list = field(layouts, pagesFieldName());
            Object letters = list.getClass().getMethod(lettersName()).invoke(list);
            ClassLoader loader = switcher.getClass().getClassLoader();
            Class<?> breadcrumb = Class.forName(breadcrumbClassName(), false, loader);
            switcher.getClass().getMethod(switchName(), breadcrumb, Class.forName(layoutClassName(), false, loader))
                .invoke(switcher, breadcrumb.getConstructor().newInstance(), letters);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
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
            // vd0.g.b.a is the panel's router and its c the tab row's state holder; 3 is the command's own reason.
            Object rowState = field(field(field(hub, routerFieldName()), rowFieldName()), rowStateFieldName());
            rowState.getClass().getMethod(dismissName(), int.class).invoke(rowState, 3);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    private static Object findHub(View view) {
        if (view.getClass().getName().equals(hubClassName())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            Object hub = findHub(group.getChildAt(i));
            if (hub != null) return hub;
        }
        return null;
    }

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
            Constructor<?> settings = Class.forName(feedbackSettingsName()).getDeclaredConstructor(Application.class);
            settings.setAccessible(true);
            for (Constructor<?> constructor : Class.forName(feedbackName()).getDeclaredConstructors()) {
                Class<?>[] parameters = constructor.getParameterTypes();
                if (parameters.length != 2 || parameters[0] != Context.class) continue;
                constructor.setAccessible(true);
                // Its constructor hands it to keyFeedbackCreated.
                constructor.newInstance(application, settings.newInstance(application));
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            Failures.log(unavailable);
        }
    }

    /** The vibration a key press gives, under SwiftKey's own vibration settings. */
    static void vibrateLikeAKey(View pressed) {
        if (keyFeedback == null && pressed != null) buildFeedback(pressed.getContext());
        Object feedback = keyFeedback;
        if (feedback == null) return;
        try {
            feedback.getClass().getMethod(buzzName(), View.class).invoke(feedback, pressed);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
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
        watchEmojiPanel(keyboard);
        // Keeps the last theme color saved, after the bar has taken the theme.
        View window = keyboard.getWindow().getWindow().getDecorView();
        window.postDelayed(ClipboardShortcuts::themeColor, 500);
    }

    public static void inputViewFinished(InputMethodService keyboard) {
        if (activeInput.get() == keyboard) activeInput = new WeakReference<>(null);
        hideCandidateContainers();
    }

    /** The GIF tab is swapped in without a new input view, so the keyboard window is watched as it draws. */
    private static void watchEmojiPanel(InputMethodService keyboard) {
        Dialog dialog = keyboard.getWindow();
        if (dialog == null || dialog.getWindow() == null) return;
        View window = dialog.getWindow().getDecorView();
        if (PANEL_WATCHED.put(window, Boolean.TRUE) != null) return;
        panelSlotId = keyboard.getResources().getIdentifier(PANEL_SLOT, "id", keyboard.getPackageName());
        if (panelSlotId == 0) return;
        // A layout switch settles after the frame that shows it, so the arrow is checked again shortly after.
        Runnable settled = ClipboardShortcuts::syncBackArrow;
        window.getViewTreeObserver().addOnPreDrawListener(() -> {
            syncPanelSlot(window);
            syncBackArrow();
            window.removeCallbacks(settled);
            window.postDelayed(settled, 150);
            return true;
        });
    }

    private static void syncPanelSlot(View window) {
        InputMethodService keyboard = service.get();
        boolean show = emojiPanelOpen() && active(keyboard) && clipboardAllowed(keyboard, overlay.get())
            && PatchPreferences.get(keyboard).getBoolean(PatchPreferences.PANEL_CLIPBOARD, false);
        View slot = panelSlot.get();
        if (show && (slot == null || !slot.isAttachedToWindow())) {
            slot = window.findViewById(panelSlotId);
            panelSlot = new WeakReference<>(slot);
        }
        if (!(slot instanceof FrameLayout)) return;
        show = show && panelHasRoom(slot);
        FrameLayout frame = (FrameLayout) slot;
        if (!show) {
            if (frame.getVisibility() != View.GONE) frame.setVisibility(View.GONE);
            return;
        }
        // The suggestion bar supplies the theme's colour; a mid grey reads on light and dark if none was built.
        Integer themed = themeColor();
        int color = themed != null ? themed : 0xff8a8a8a;
        ImageButton button = frame.findViewById(BUTTON_ID);
        if (button == null) {
            button = clipboardButton(frame, PatchPreferences.PANEL_CLIPBOARD);
            frame.addView(button, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        }
        tint(button, color);
        if (frame.getVisibility() != View.VISIBLE) frame.setVisibility(View.VISIBLE);
    }

    /**
     * The icon shows on the GIF tab, not the Emoji screen, and only while SwiftKey has no button of its own at that
     * end of the tab row.
     */
    private static boolean panelHasRoom(View slot) {
        if (!(slot.getParent() instanceof View)) return false;
        View row = (View) slot.getParent();
        int stock = slot.getResources().getIdentifier("action_button", "id", slot.getContext().getPackageName());
        View button = stock == 0 ? null : row.findViewById(stock);
        if (button != null && button.getVisibility() == View.VISIBLE) return false;
        Object hub = hubAbove(row);
        if (hub == null) return false;
        try {
            // The id of the selected tab (3 emoji, 4 GIF).
            Object tab = field(field(hub, hubTabFieldName()), tabIdFieldName());
            return Integer.valueOf(4).equals(tab);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return false;
        }
    }

    /** The hub view a view of the tab row sits in: the panel that owns that row. */
    private static Object hubAbove(View view) {
        for (Object parent = view.getParent(); parent instanceof View; parent = ((View) parent).getParent()) {
            if (parent.getClass().getName().equals(hubClassName())) return parent;
        }
        return null;
    }

    private static boolean emojiPanelOpen() {
        Object controller = overlay.get();
        if (controller == null) return false;
        // The state of the emoji panel.
        Object panel = currentPanel(controller);
        return panel != null && panel.getClass().getName().equals(richPanelClassName());
    }

    private static Object currentPanel(Object controller) {
        try {
            Object panels = field(controller, stateFieldName());
            Field current = panels.getClass().getDeclaredField(panelFieldName());
            current.setAccessible(true);
            return current.get(panels);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return null;
        }
    }

    /** The colour SwiftKey's theme gives the suggestion bar, read from the last bar it built. */
    static Integer themeColor() {
        for (View root : CANDIDATE_CONTAINERS.keySet().toArray(new View[0])) {
            try {
                return themeColor(root);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                Failures.log(ignored);
                // Try another bar.
            }
        }
        return null;
    }

    /** The keyboard theme's color: from a live bar, or the last one seen. */
    static Integer savedThemeColor(Context context) {
        Integer live = themeColor();
        if (live != null) return live;
        SharedPreferences saved = PatchPreferences.get(context);
        return saved.contains(THEME_COLOR) ? saved.getInt(THEME_COLOR, 0) : null;
    }

    private static final String THEME_COLOR = "theme_color";

    private static int themeColor(View root) throws ReflectiveOperationException {
        Object provider = field(root, themeSourceFieldName());
        Object theme = provider.getClass().getMethod(currentThemeName()).invoke(provider);
        Object selector = field(field(field(theme, themeStylesFieldName()), barStyleFieldName()), iconColorFieldName());
        int color = ((Number) selector.getClass().getMethod(colorValueName()).invoke(selector)).intValue();
        SharedPreferences saved = PatchPreferences.get(root.getContext());
        if (saved.getInt(THEME_COLOR, 0) != color) saved.edit().putInt(THEME_COLOR, color).apply();
        return color;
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
            int color = themeColor(root);
            if (button == null) {
                button = clipboardButton(frame, PatchPreferences.SUGGESTION_CLIPBOARD);
                frame.addView(button, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
                frame.setVisibility(View.VISIBLE);
            }
            tint(button, color);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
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

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getField(name).get(owner);
    }

    private static final int SMILEY_KEY_ICON = 19;
    private static final int CLIPBOARD_KEY_ICON = 22;

    /**
     * Draws a clipboard hint above the emoji key's face while holding the key opens the clipboard, the way SwiftKey
     * draws the microphone above the comma. Takes and returns SwiftKey's key content object.
     */
    public static Object emojiKeyIcon(Object content) {
        try {
            if (content == null || !content.getClass().getName().equals(iconClassName())
                    || content.getClass().getField(iconIdFieldName()).getInt(content) != SMILEY_KEY_ICON) return content;
            Context context = (Context) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (context == null || !PatchPreferences.enabled(context, PatchPreferences.EMOJI_HOLD)) return content;
            // No hint where holding does nothing, such as a password field.
            InputMethodService keyboard = service.get();
            if (keyboard != null && !inOrdinaryField(keyboard)) return content;
            ClassLoader loader = content.getClass().getClassLoader();
            Class<?> part = Class.forName(partClassName(), false, loader);
            Class<?> state = Class.forName(keyStateClassName(), false, loader);
            Class<?> alignment = Class.forName(alignmentClassName(), false, loader);
            Object hint = content.getClass().getConstructor(int.class, state, float.class, boolean.class,
                    boolean.class, boolean.class, int[].class, alignment)
                .newInstance(CLIPBOARD_KEY_ICON, state.getEnumConstants()[1], 1.0f, true, false, false, new int[0], null);
            Class<?> placement = Class.forName(placementClassName(), false, loader);
            Object smileyPlacement = Class.forName(smileyPlacementClassName(), false, loader).getField(smileyPlacementFieldName()).get(null);
            return Class.forName(stackedClassName(), false, loader)
                .getConstructor(part, part, float.class, int.class, placement, boolean.class)
                .newInstance(hint, content, 0.65f, 1, smileyPlacement, false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            return content;
        }
    }

    public static void registerFromDelegate(Object delegate, Object builder) {
        if (delegate == null || !delegate.getClass().getName().equals(delegateClassName())) return;
        try {
            if (delegate.getClass().getField(delegateCaseFieldName()).getInt(delegate) != 0) return;
            registerEmojiHold(delegate.getClass().getField(delegateFactoryFieldName()).get(delegate),
                delegate.getClass().getField(delegateStateFieldName()).get(delegate), builder);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // Skip any unknown key delegate.
        }
    }

    private static boolean emojiHoldAllowed(WeakReference<InputMethodService> owner) {
        InputMethodService keyboard = owner.get();
        try {
            return keyboard == service.get() && active(keyboard)
                && clipboardAllowed(keyboard, overlay.get()) && PatchPreferences.enabled(keyboard, PatchPreferences.EMOJI_HOLD);
        } catch (RuntimeException | LinkageError unavailable) {
            Failures.log(unavailable);
            return false;
        }
    }

    private static void registerEmojiHold(Object factory, Object keyState, Object actionBuilder) {
        try {
            Object keyboardInstance = field(factory, factoryKeyboardFieldName());
            if (!(keyboardInstance instanceof InputMethodService)) return;
            InputMethodService keyboard = (InputMethodService) keyboardInstance;
            WeakReference<InputMethodService> owner = new WeakReference<>(keyboard);
            ClassLoader loader = factory.getClass().getClassLoader();
            Class<?> actor = Class.forName(actorClassName(), false, loader);
            Class<?> condition = Class.forName(conditionClassName(), false, loader);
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
            // Holding the mic first lets go of the key's pressed state, then acts. The emoji key does the same.
            Object release = Class.forName(releaseClassName(), false, loader)
                .getConstructor(int.class, Class.forName(pressStateClassName(), false, loader)).newInstance(0, keyState);
            Object actors = Array.newInstance(actor, 2);
            Array.set(actors, 0, release);
            Array.set(actors, 1, Proxy.newProxyInstance(loader, new Class<?>[]{actor}, callback));
            Method register = factory.getClass().getMethod(registerName(), actionBuilder.getClass(), condition,
                String.class, actors.getClass());
            // The native action holds this condition and checks it at dispatch, even on a reused key builder.
            // The callback rechecks the current editor and stock clipboard block after the hold delay.
            register.invoke(factory, actionBuilder, live, keyboard.getString(CLIPBOARD_LABEL), actors);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            Failures.log(ignored);
            // If stock internals are unavailable, no replacement gesture is installed.
        }
    }
}
