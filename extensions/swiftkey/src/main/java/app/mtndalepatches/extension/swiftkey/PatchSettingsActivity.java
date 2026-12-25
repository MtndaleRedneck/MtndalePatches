package app.mtndalepatches.extension.swiftkey;

import android.app.Activity;
import app.mtndalepatches.extension.settings.SystemBarInsets;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.SettingsChevron;

public final class PatchSettingsActivity extends Activity {
    private static final int RESTORE_SETTINGS = 4503;
    private boolean dark;
    private ReleaseCheck.Entry releaseEntry;
    private int surface, ink, secondary, accent, line;
    private LinearLayout content;
    private TextView updateStatus;
    private boolean updateAvailable;
    private void syncUpdateNotice() {
        String latest = releaseEntry.result();
        updateAvailable = ReleaseCheck.newer(latest, ReleaseCheck.VERSION);
        showUpdateNotice();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Object previous = getLastNonConfigurationInstance();
        releaseEntry = previous instanceof ReleaseCheck.Entry ? (ReleaseCheck.Entry) previous : ReleaseCheck.checkOnEntry();
        syncUpdateNotice();
        render();
    }

    @Override protected void onStart() {
        super.onStart();
        releaseEntry.observe(this::syncUpdateNotice);
    }

    @Override protected void onStop() {
        releaseEntry.observe(null);
        super.onStop();
    }

    @Override public Object onRetainNonConfigurationInstance() { return releaseEntry; }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == RESTORE_SETTINGS && result == RESULT_OK) render();
    }

    private void render() {
        dark = PatchPreferences.get(this).getBoolean(PatchPreferences.SETTINGS_DARK,
            (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        surface = Color.parseColor(dark ? "#121212" : "#FFFFFF");
        ink = Color.parseColor(dark ? "#F1F1F1" : "#171717");
        secondary = Color.parseColor(dark ? "#B9B9B9" : "#5B5B5B");
        accent = Color.parseColor(dark ? "#9CC9FF" : "#1265AA");
        line = Color.parseColor(dark ? "#303030" : "#E6E6E6");
        getWindow().setStatusBarColor(surface);
        getWindow().setNavigationBarColor(surface);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        SystemBarInsets.matchIconContrast(getWindow(), dark);
        LinearLayout root = column(); root.setBackgroundColor(surface);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = glyph("‹", "Back", v -> onBackPressed()); bar.addView(back, lp(52, 54));
        TextView title = label("Patch settings", 20, ink, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, dp(54), 1));
        TextView sun = glyph("☼", dark ? "Use light settings" : "Use dark settings", v -> {
            PatchPreferences.get(this).edit().putBoolean(PatchPreferences.SETTINGS_DARK, !dark).apply(); render();
        });
        bar.addView(sun, lp(52, 54)); root.addView(bar);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        content = column(); content.setPadding(dp(16), dp(8), dp(16), dp(20)); scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root);
        SystemBarInsets.apply(root);
        showSettings();
    }

    private void showSettings() {
        LinearLayout updates = settingsCard(true, 8);
        TextView versions = label("SwiftKey v" + installedAppVersion() + " - Patch v" + ReleaseCheck.VERSION, 14, ink, true);
        versions.setPadding(0, dp(3), 0, dp(6));
        updates.addView(versions);
        updateStatus = label("Patch update available", 14, ink, true);
        updateStatus.setPadding(0, dp(5), 0, 0);
        updates.addView(updateStatus);
        TextView manager = label("Open Morphe Manager", 14, dark ? 0xFFDAEDFF : 0xFF123E62, true);
        manager.setMinHeight(dp(48));
        manager.setPadding(dp(12), dp(6), dp(12), dp(6));
        action(manager, v -> openManager(), solid(dark ? 0xFF204B73 : 0xFFD9EBFC, 12));
        LinearLayout.LayoutParams managerLayout = new LinearLayout.LayoutParams(-2, -2);
        managerLayout.setMargins(0, dp(8), 0, dp(6));
        updates.addView(manager, managerLayout);
        View hairline = new View(this);
        hairline.setBackgroundColor(line);
        updates.addView(hairline, new LinearLayout.LayoutParams(-1, dp(1)));
        LinearLayout repo = externalRow("GitHub repository", null, dark ? accent : 0xFF2F506E);
        action(repo, v -> openLink(ReleaseCheck.REPOSITORY_URL, "GitHub"), null);
        updates.addView(repo);
        LinearLayout feedback = externalRow("Feature requests & bugs", "Open GitHub Issues", ink);
        feedback.setPadding(dp(16), dp(10), dp(16), dp(10));
        action(feedback, v -> openFeedback(), outlined(surface));
        LinearLayout.LayoutParams feedbackLayout = new LinearLayout.LayoutParams(-1, -2);
        feedbackLayout.bottomMargin = dp(12);
        content.addView(feedback, feedbackLayout);
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_CLIPBOARD)) {
            section("Clipboard shortcuts");
            toggle(content, "Suggestion bar", "Tap the icon beside the suggestions.", PatchPreferences.SUGGESTION_CLIPBOARD);
            toggle(content, "Emoji key", "Hold the emoji key to open the clipboard.", PatchPreferences.EMOJI_HOLD);
            divider();
        }
        section("AI and privacy");
        if (PatchFeatures.installed(this, PatchFeatures.SWIFTKEY_AI)) {
            toggle(content, "Hide AI extras", "Keep predictions and autocorrect.", PatchPreferences.HIDE_AI_EXTRAS);
        }
        content.addView(label("Usage telemetry", 16, ink, false));
        content.addView(label("Telemetry changes are not active in this preview.", 12, secondary, false));
        divider(); section("Settings backup");
        LinearLayout backup = externalRow("Import / export settings", "Save or restore patch settings", ink);
        backup.setPadding(dp(16), dp(10), dp(16), dp(10));
        action(backup, v -> startActivityForResult(new Intent(this, SwiftKeySettingsBackup.class), RESTORE_SETTINGS), outlined(surface));
        content.addView(backup);
        showUpdateNotice();
    }

    private void showUpdateNotice() {
        if (updateStatus != null) updateStatus.setVisibility(updateAvailable ? View.VISIBLE : View.GONE);
    }

    private void action(View view, View.OnClickListener listener, GradientDrawable fill) {
        if (fill == null) fill = solid(Color.TRANSPARENT, 8);
        int[][] states = {{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}};
        ColorStateList highlight = new ColorStateList(states, new int[]{0x402B83D2, 0x302B83D2, 0x202B83D2});
        view.setBackground(new RippleDrawable(highlight, fill, solid(Color.WHITE, 8)));
        view.setOnClickListener(listener);
        view.setFocusable(true);
    }

    private LinearLayout externalRow(String title, String subtitle, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(subtitle == null ? 48 : 66));
        LinearLayout text = column();
        text.addView(label(title, subtitle == null ? 14 : 16, color, subtitle != null));
        if (subtitle != null) text.addView(label(subtitle, 13, secondary, false));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams marker = lp(26, 26);
        marker.setMarginStart(dp(8));
        row.addView(new SettingsChevron(this), marker);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setContentDescription(subtitle == null ? title : title + ". " + subtitle);
        return row;
    }

    private String installedAppVersion() {
        try {
            PackageInfo installed = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (installed.versionName != null && !installed.versionName.isEmpty()) return installed.versionName;
            return android.os.Build.VERSION.SDK_INT >= 28
                ? Long.toString(installed.getLongVersionCode()) : Integer.toString(installed.versionCode);
        } catch (PackageManager.NameNotFoundException unavailable) {
            return "Unavailable";
        }
    }

    private void openManager() {
        Intent source = new Intent(Intent.ACTION_VIEW, Uri.parse(ReleaseCheck.MANAGER_SOURCE))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(ReleaseCheck.MANAGER_PACKAGE);
        try { startActivity(source); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            openLink(ReleaseCheck.MANAGER_SOURCE, "the Morphe Manager source link");
        }
    }

    private void openFeedback() {
        openLink(ReleaseCheck.ISSUES_URL, "GitHub");
    }

    private void openLink(String url, String name) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try { startActivity(intent); } catch (ActivityNotFoundException | SecurityException ignored) {
            Toast.makeText(this, "No app can open " + name + ".", Toast.LENGTH_SHORT).show();
        }
    }

    private void section(String text) { TextView heading = label(text, 12, accent, true); heading.setPadding(dp(8), dp(12), 0, dp(5)); content.addView(heading); }
    private void divider() { View divider = new View(this); divider.setBackgroundColor(line); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(1)); p.setMargins(dp(8), dp(12), dp(8), dp(8)); content.addView(divider, p); }
    private void toggle(LinearLayout parent, String title, String subtitle, String key) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(62));
        LinearLayout text = column(); text.addView(label(title, 16, ink, false)); text.addView(label(subtitle, 12, secondary, false));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setContentDescription(title); toggle.setChecked(PatchPreferences.enabled(this, key));
        int[][] checked = new int[][] {{android.R.attr.state_checked}, {}};
        toggle.setTrackTintList(new ColorStateList(checked, new int[]{Color.parseColor("#0078D4"), secondary}));
        toggle.setOnCheckedChangeListener((view, on) -> PatchPreferences.get(this).edit().putBoolean(key, on).apply());
        row.addView(toggle, lp(52, 48)); row.setOnClickListener(v -> toggle.toggle()); parent.addView(row);
    }
    private LinearLayout settingsCard(boolean tinted, int bottom) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(12), dp(16), 0);
        card.setBackground(outlined(tinted ? (dark ? 0xFF1C1E22 : 0xFFFAFAFC) : surface));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(bottom);
        content.addView(card, p);
        return card;
    }
    private GradientDrawable solid(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }
    private GradientDrawable outlined(int color) {
        GradientDrawable background = solid(color, 14);
        background.setStroke(dp(1), dark ? 0xFF393B42 : 0xFFE1E3E8);
        return background;
    }
    private TextView glyph(String text, String description, View.OnClickListener listener) {
        TextView view = label(text, 28, ink, false); view.setGravity(Gravity.CENTER); view.setContentDescription(description); view.setOnClickListener(listener); return view;
    }
    private TextView label(String text, float size, int color, boolean bold) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return v;
    }
    private LinearLayout column() { LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); return layout; }
    private LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(dp(w), dp(h)); }
    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
}
