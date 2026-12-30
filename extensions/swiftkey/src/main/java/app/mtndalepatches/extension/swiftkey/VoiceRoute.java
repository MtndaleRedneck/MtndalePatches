package app.mtndalepatches.extension.swiftkey;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.TextView;
import android.widget.Toast;

import app.mtndalepatches.extension.swiftkey.voice.Store;
import app.mtndalepatches.extension.swiftkey.voice.VoiceService;

/**
 * While switched on, sends SwiftKey's microphone to the speech service inside SwiftKey itself and nowhere else:
 * with the model missing, a tap opens the voice settings instead of falling back to Google.
 */
public final class VoiceRoute {
    private VoiceRoute() {}

    /**
     * The only recognizer SwiftKey is ever given. It is never null, which would mean Android's default (Google).
     * A clone made by the Clone patch gets its own, under its own package name.
     */
    public static ComponentName component(Context context) {
        return new ComponentName(context.getPackageName(), VoiceService.class.getName());
    }

    /** The switch. Off leaves SwiftKey's own voice typing exactly as it came. */
    public static boolean on(Context context) { return Store.on(context); }

    /**
     * Gives the voice panel's language button and status line ("EN", "Speak now") no room while switched on; the
     * back and microphone buttons stay. The status line gets its room back while SwiftKey shows an error there.
     */
    public static void panel(View panel) {
        Context context = panel.getContext();
        if (!Store.on(context)) return;
        hide(find(panel, "locale_button"));
        View status = find(panel, "voice_status");
        // Once the panel is laid out, so the pill lies on top of everything in it.
        panel.post(() -> VoiceBar.add(panel, find(panel, "mic_button"), status));
        if (!(status instanceof TextView)) {
            hide(status);
            return;
        }
        ViewGroup.LayoutParams size = status.getLayoutParams();
        int width = size.width;
        int height = size.height;
        int[] margins = size instanceof ViewGroup.MarginLayoutParams ? margins((ViewGroup.MarginLayoutParams) size) : null;
        hide(status);
        ((TextView) status).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable text) {
                if (!isError(context, text.toString())) {
                    hide(status);
                    return;
                }
                ViewGroup.LayoutParams shown = status.getLayoutParams();
                shown.width = width;
                shown.height = height;
                if (margins != null) {
                    ((ViewGroup.MarginLayoutParams) shown).setMargins(margins[0], margins[1], margins[2], margins[3]);
                }
                status.setLayoutParams(shown);
            }
        });
    }

    /** Whether the text is one of the errors SwiftKey writes on its voice status line. */
    private static boolean isError(Context context, String text) {
        for (String name : new String[]{"generic_error", "language_not_supported", "voice_language_not_available"}) {
            int id = context.getResources().getIdentifier(name, "string", context.getPackageName());
            if (id != 0 && context.getString(id).equals(text)) return true;
        }
        return false;
    }

    private static View find(View panel, String name) {
        Context context = panel.getContext();
        return panel.findViewById(context.getResources().getIdentifier(name, "id", context.getPackageName()));
    }

    private static int[] margins(ViewGroup.MarginLayoutParams size) {
        return new int[]{size.leftMargin, size.topMargin, size.rightMargin, size.bottomMargin};
    }

    private static void hide(View part) {
        if (part == null) return;
        ViewGroup.LayoutParams size = part.getLayoutParams();
        size.width = 0;
        size.height = 0;
        if (size instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) size).setMargins(0, 0, 0, 0);
        part.setLayoutParams(size);
    }

    /**
     * Whether a mic tap goes on to SwiftKey's own steps, which include asking for the microphone. Switched on, that
     * needs the model; anything that can't be confirmed counts as not ready.
     */
    public static boolean ready(Context context) {
        try {
            return !Store.on(context) || Store.ready(context, Store.model(context));
        } catch (RuntimeException unknown) {
            app.mtndalepatches.extension.settings.Failures.log(unknown);
            return false;
        }
    }

    /** Text of SwiftKey's cards; the voice consent one would otherwise say the audio goes to Google. */
    public static String cardText(Context context, int id, Object[] args) {
        if (Store.on(context) && id == context.getResources().getIdentifier("google_multimodal_message", "string", context.getPackageName())) {
            return "Dictate and type at the same time. Your voice is turned into text on this phone. "
                    + "It is not sent to Google.";
        }
        return context.getString(id, args);
    }

    /** The mic was tapped and typing can't start: opens the voice settings instead. */
    public static void setup(Context context) {
        Toast.makeText(context, "Finish setting up voice typing.", Toast.LENGTH_LONG).show();
        context.startActivity(new Intent(context, PatchSettingsActivity.class)
                .putExtra("folder", PatchSettingsActivity.VOICE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
