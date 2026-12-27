package app.mtndalepatches.extension.swiftkey;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import app.mtndalepatches.extension.settings.Failures;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Sends SwiftKey's microphone to the Mtndale Voice helper and nowhere else: with the helper missing, a tap
 * opens the voice settings instead of falling back to Google.
 */
public final class VoiceRoute {
    private VoiceRoute() {}

    static final String HELPER = "app.mtndale.voice";

    /** SHA-256 of the certificate the helper's releases are signed with. */
    private static final String SIGNER = "21c7377b4623917d4af1d5b618537572be3804e661b406fda2e866e8b78dd70c";

    /**
     * The only recognizer SwiftKey is ever given. It is never null, which would mean Android's default
     * (Google): without the genuine helper it names a service that does not exist, so recording fails.
     */
    public static ComponentName component(PackageManager packages) {
        // Package names cannot contain a hyphen, so no installed app can ever answer to the second one.
        return genuine(packages) ? new ComponentName(HELPER, HELPER + ".VoiceService")
                : new ComponentName("no-voice-helper", "no-voice-helper.None");
    }

    /** Whether the installed helper is signed by its own release key. */
    static boolean genuine(PackageManager packages) {
        try {
            Signature[] signers;
            if (Build.VERSION.SDK_INT >= 28) {
                signers = packages.getPackageInfo(HELPER, PackageManager.GET_SIGNING_CERTIFICATES)
                        .signingInfo.getApkContentsSigners();
            } else {
                signers = packages.getPackageInfo(HELPER, PackageManager.GET_SIGNATURES).signatures;
            }
            if (signers == null || signers.length != 1) return false;
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray())) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return SIGNER.contentEquals(hex);
        } catch (PackageManager.NameNotFoundException | NoSuchAlgorithmException missing) {
            return false;
        }
    }

    public static boolean available(Context context) {
        return genuine(context.getPackageManager());
    }

    /**
     * Whether a tap can type right now: genuine helper, its model downloaded and the microphone allowed.
     * Anything that can't be confirmed counts as not ready.
     */
    public static boolean ready(Context context) {
        if (!available(context)) return false;
        try {
            Bundle state = context.getContentResolver()
                    .call(Uri.parse("content://" + HELPER + ".status"), "status", null, null);
            if (state == null || !state.getBoolean("allowed") || !state.getBoolean("mic")) return false;
            String model = state.getString("model");
            return ("cohere".equals(model) || "parakeet".equals(model)) && state.getBoolean(model);
        } catch (RuntimeException unknown) {
            Failures.log(unknown);
            return false;
        }
    }

    /** Text of SwiftKey's cards; the voice consent one would otherwise say the audio goes to Google. */
    public static String cardText(Context context, int id, Object[] args) {
        if (id == context.getResources().getIdentifier("google_multimodal_message", "string", context.getPackageName())) {
            return "Dictate and type at the same time. Your voice is turned into text on this phone. "
                    + "It is not sent to Google.";
        }
        return context.getString(id, args);
    }

    /** The mic was tapped and typing can't start: opens the voice settings instead. */
    public static void setup(Context context) {
        String message = available(context) ? "Finish setting up voice typing." : "Install Mtndale Voice to use voice typing.";
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        context.startActivity(new Intent(context, PatchSettingsActivity.class)
                .putExtra("folder", PatchSettingsActivity.VOICE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
