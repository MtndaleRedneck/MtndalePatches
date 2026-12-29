package app.mtndalepatches.extension.settings;

import java.util.Set;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.List;
import java.util.ArrayList;
import android.widget.EditText;
import android.view.inputmethod.EditorInfo;
import android.view.WindowManager;
import android.text.TextWatcher;
import android.text.Editable;
import java.util.HashMap;
import java.util.Map;

/** The Mtndale Patches screen. Each app adds its own switches. */
public abstract class PatchSettingsBase extends Activity {
    public static final String TITLE = "Mtndale Patches";
    private static final int RESTORE_SETTINGS = 4503;
    protected boolean dark;
    private ReleaseCheck.Entry releaseEntry;
    private int surface, ink, secondary, accent, line;
    protected LinearLayout content;
    private ScrollView scroll;
    /** Set while the search collects every setting: rows are listed here, under the folder being read. */
    private List<String[]> found;
    private String foundFolder, foundPath;
    /** Where each open screen was scrolled to, so a screen that is built again comes back to the same spot. */
    private static final Map<String, Integer> SCROLLED = new HashMap<>();
    private TextView updateStatus;
    private boolean updateAvailable;

    protected abstract String appName();
    protected abstract boolean darkMode();
    protected abstract SharedPreferences preferences();
    /** The keys of the patches' own switches. A crash report lists no other setting. */
    protected abstract Set<String> switchKeys();
    /** Adds the app's own switches between the header cards and the backup card. */
    protected abstract void featureSections();
    /** Paths of the settings added since dev.4, as {@code "Folder/Title"}. Earlier entries are never removed. */
    protected String[] newSettings() { return new String[0]; }
    /** Null when the import and export patch is not installed. */
    protected abstract Intent backupIntent();
    /** Null when the screen has no light and dark button. */
    protected Runnable appearanceToggle() { return null; }

    private void syncUpdateNotice() {
        String latest = releaseEntry.result();
        updateAvailable = ReleaseCheck.newer(latest, ReleaseCheck.VERSION);
        showUpdateNotice();
    }

    @Override public void onCreate(Bundle state) {
        setTheme(darkMode() ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        Object previous = getLastNonConfigurationInstance();
        releaseEntry = previous instanceof ReleaseCheck.Entry ? (ReleaseCheck.Entry) previous : ReleaseCheck.checkOnEntry();
        syncUpdateNotice();
        NewDot.start(this, newSettings());
        render();
    }

    @Override protected void onStart() {
        super.onStart();
        releaseEntry.observe(this::syncUpdateNotice);
    }

    @Override protected void onPause() {
        rememberScroll();
        super.onPause();
    }

    /** Leaving a screen for good forgets its spot: opened again, it starts at the top. */
    @Override protected void onDestroy() {
        if (isFinishing()) SCROLLED.remove(title());
        super.onDestroy();
    }

    private void rememberScroll() {
        if (scroll != null && scroll.isLaidOut()) SCROLLED.put(title(), scroll.getScrollY());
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
        rememberScroll();
        dark = darkMode();
        surface = Color.parseColor(dark ? (blackBackground() ? "#000000" : "#121212") : "#FFFFFF");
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
        TextView title = label(title(), 20, ink, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, dp(54), 1));
        Runnable appearance = appearanceToggle();
        if (appearance != null) {
            TextView sun = glyph("☼", dark ? "Use light settings" : "Use dark settings", v -> { appearance.run(); render(); });
            bar.addView(sun, lp(52, 54));
        }
        root.addView(bar);
        scroll = new ScrollView(this); scroll.setFillViewport(true);
        content = column(); content.setPadding(dp(16), dp(8), dp(16), dp(20)); scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root);
        SystemBarInsets.apply(root);
        if (searching()) showSearch(); else if (header()) showSettings(); else featureSections();
        Integer spot = SCROLLED.get(title());
        if (spot != null) {
            ScrollView built = scroll;
            built.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    built.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    built.scrollTo(0, spot);
                }
            });
        }
    }

    protected String title() { return TITLE; }
    /** The vibration a touch on this screen gives. None unless the app's screen supplies one. */
    protected void buzz(View pressed) {}
    /** Null when the screen has no search. Opened, it shows the search screen. */
    protected Intent searchIntent() { return null; }
    protected boolean searching() { return false; }
    /** Opens the folder a search result lives in. */
    protected void openFolder(String folder) {}
    /** The folder whose rows {@link #featureSections} lists while the search reads them, else null. */
    protected final String reading() { return found == null ? null : foundFolder; }
    /** False for a screen that lists switches only. */
    protected boolean header() { return true; }
    protected boolean blackBackground() { return false; }
    protected void redraw() { render(); }

    private void showSettings() {
        if (searchIntent() != null) {
            TextView hint = label("Search settings", 15, secondary, false);
            searchPill(hint);
            action(hint, v -> startActivity(searchIntent()), pill());
        }
        LinearLayout updates = settingsCard(true, 12);
        TextView versions = label(appName() + " v" + installedAppVersion() + " - Patch v" + ReleaseCheck.VERSION, 14, ink, true);
        versions.setPadding(0, dp(3), 0, dp(6));
        updates.addView(versions);
        updateStatus = label("Patch update available", 14, ink, true);
        updateStatus.setPadding(0, dp(5), 0, 0);
        updates.addView(updateStatus);
        updates.addView(sourceButtons());
        cardRow(updates, "Feature requests & bugs", v -> openFeedback());
        Intent backupScreen = backupIntent();
        if (backupScreen != null) {
            cardRow(updates, "Import / export settings",
                    v -> startActivityForResult(backupScreen, RESTORE_SETTINGS));
        }
        if (CrashReporter.installed(this)) {
            cardRow(updates, "Crash reports", v -> CrashReporter.showReport(this, preferences(), switchKeys()));
        }
        featureSections();
        showUpdateNotice();
    }

    /** An arrow row inside the top card, under a line. */
    private void cardRow(LinearLayout card, String title, View.OnClickListener listener) {
        View hairline = new View(this);
        hairline.setBackgroundColor(line);
        card.addView(hairline, new LinearLayout.LayoutParams(-1, dp(1)));
        LinearLayout row = externalRow(title, "", ink);
        row.setMinimumHeight(dp(58));
        action(row, listener, null);
        card.addView(row);
    }

    /** Morphe Manager and the GitHub repository, side by side and the same size. */
    private LinearLayout sourceButtons() {
        int text = dark ? 0xFFDAEDFF : 0xFF123E62;
        LinearLayout manager = sourceButton("Morphe Manager", null, text, v -> openManager());
        LinearLayout repo = sourceButton("GitHub repo", new GitHubMark(dark ? Color.WHITE : Color.BLACK), text,
                v -> openLink(ReleaseCheck.REPOSITORY_URL, "GitHub"));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setBaselineAligned(false);
        buttons.addView(manager, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -1, 1);
        second.setMarginStart(dp(8));
        buttons.addView(repo, second);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(8), 0, dp(12));
        buttons.setLayoutParams(p);
        return buttons;
    }

    private LinearLayout sourceButton(String title, Drawable icon, int color, View.OnClickListener listener) {
        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(8), dp(6), dp(8), dp(6));
        if (icon != null) {
            View mark = new View(this);
            mark.setBackground(icon);
            LinearLayout.LayoutParams size = lp(19, 19);
            size.setMarginEnd(dp(8));
            button.addView(mark, size);
        }
        button.addView(label(title, 14, color, true));
        button.setContentDescription(title);
        action(button, listener, solid(dark ? 0xFF204B73 : 0xFFD9EBFC, 12));
        return button;
    }

    private GradientDrawable pill() {
        GradientDrawable fill = solid(dark ? 0xFF1E2025 : 0xFFF3F4F6, 22);
        fill.setStroke(dp(1), dark ? 0xFF393B42 : 0xFFE1E3E8);
        return fill;
    }

    private void searchPill(TextView field) {
        field.setCompoundDrawablesRelativeWithIntrinsicBounds(android.R.drawable.ic_menu_search, 0, 0, 0);
        field.setCompoundDrawableTintList(ColorStateList.valueOf(secondary));
        field.setCompoundDrawablePadding(dp(8));
        field.setPadding(dp(10), 0, dp(14), 0);
        field.setBackground(pill());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(44));
        p.bottomMargin = dp(12);
        content.addView(field, p);
    }

    private void showSearch() {
        List<String[]> all = readSettings();
        LinearLayout line = new LinearLayout(this);
        LinearLayout page = content;
        EditText input = new EditText(this);
        input.setHint("Search settings");
        input.setSingleLine(true);
        input.setTextSize(15);
        input.setTextColor(ink);
        input.setHintTextColor(secondary);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        // Kept when the screen is built again, such as on the way back from a result.
        input.setText(getIntent().getStringExtra("query"));
        input.setSelection(input.length());
        searchPill(input);
        LinearLayout results = column();
        page.addView(results);
        Runnable list = () -> {
            String query = input.getText().toString().trim().toLowerCase(Locale.ROOT);
            results.removeAllViews();
            if (query.isEmpty()) return;
            for (String[] item : all) {
                if (!(item[0] + " " + item[1]).toLowerCase(Locale.ROOT).contains(query)) continue;
                LinearLayout row = externalRow(item[0], item[3], ink);
                row.setMinimumHeight(dp(62));
                row.setPadding(dp(8), 0, 0, 0);
                action(row, v -> openFolder(item[2]), null);
                results.addView(row);
            }
            if (results.getChildCount() == 0) {
                TextView none = label("No results for \"" + input.getText().toString().trim() + "\"", 15, secondary, false);
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, dp(48), 0, 0);
                results.addView(none, new LinearLayout.LayoutParams(-1, -2));
            }
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                getIntent().putExtra("query", text.toString());
                list.run();
            }
        });
        list.run();
        input.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** Every setting as {title, note, folder, where it is}, read by building each folder's rows off screen. */
    private List<String[]> readSettings() {
        LinearLayout page = content;
        found = new ArrayList<>();
        foundFolder = null;
        foundPath = "";
        content = column();
        featureSections();
        List<String[]> all = found;
        found = null;
        content = page;
        return all;
    }

    private void list(String title, String note) {
        if (found != null && foundFolder != null) found.add(new String[]{title, note, foundFolder, foundPath});
    }

    private void showUpdateNotice() {
        if (updateStatus != null) updateStatus.setVisibility(updateAvailable ? View.VISIBLE : View.GONE);
    }

    private View.OnClickListener buzzing(View.OnClickListener listener) {
        return pressed -> { buzz(pressed); listener.onClick(pressed); };
    }

    private void action(View view, View.OnClickListener listener, GradientDrawable fill) {
        if (fill == null) fill = solid(Color.TRANSPARENT, 8);
        int[][] states = {{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}};
        ColorStateList highlight = new ColorStateList(states, new int[]{0x402B83D2, 0x302B83D2, 0x202B83D2});
        view.setBackground(new RippleDrawable(highlight, fill, solid(Color.WHITE, 8)));
        view.setOnClickListener(buzzing(listener));
        view.setFocusable(true);
    }

    private LinearLayout externalRow(String title, String subtitle, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(subtitle == null ? 48 : 66));
        LinearLayout text = column();
        text.addView(label(title, subtitle == null ? 14 : 16, color, subtitle != null));
        if (subtitle != null && !subtitle.isEmpty()) text.addView(label(subtitle, 13, secondary, false));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams marker = lp(26, 26);
        marker.setMarginStart(dp(8));
        row.addView(new SettingsChevron(this, ink), marker);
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
            Failures.log(unavailable);
            return "Unavailable";
        }
    }

    private void openManager() {
        Intent source = new Intent(Intent.ACTION_VIEW, Uri.parse(ReleaseCheck.MANAGER_SOURCE))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(ReleaseCheck.MANAGER_PACKAGE);
        try { startActivity(source); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            Failures.log(unavailable);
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

    protected void section(String text) { list(text, ""); TextView heading = label(text, 12, accent, true); heading.setPadding(dp(8), dp(12), 0, dp(5)); content.addView(heading); }
    protected void divider() { View divider = new View(this); divider.setBackgroundColor(line); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(1)); p.setMargins(dp(8), dp(12), dp(8), dp(8)); content.addView(divider, p); }
    protected void toggle(String title, String subtitle, String key, boolean fallback) {
        list(title, subtitle);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(62));
        LinearLayout text = column(); text.addView(settingLabel(title)); text.addView(label(subtitle, 12, secondary, false));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setContentDescription(title); toggle.setChecked(preferences().getBoolean(key, fallback));
        blue(toggle, dark);
        toggle.setOnCheckedChangeListener((view, on) -> { buzz(view); preferences().edit().putBoolean(key, on).apply(); });
        row.addView(toggle, lp(52, 48)); row.setOnClickListener(v -> toggle.toggle()); content.addView(row);
    }
    /** GitHub blue when on, gray when off, in place of the app theme's switch color. */
    public static void blue(Switch toggle, boolean dark) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{0xFF1F6FEB, dark ? 0xFFBBBBBB : 0xFFFAFAFA}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{0x801F6FEB, dark ? 0xFF3D3D3D : 0xFF9E9E9E}));
    }
    protected interface Change { void set(boolean on); }
    protected void toggle(String title, String subtitle, boolean checked, Change change) {
        list(title, subtitle);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(62));
        LinearLayout text = column(); text.addView(settingLabel(title));
        if (!subtitle.isEmpty()) text.addView(label(subtitle, 12, secondary, false));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setContentDescription(title); toggle.setChecked(checked);
        blue(toggle, dark);
        toggle.setOnCheckedChangeListener((view, on) -> { buzz(view); change.set(on); });
        row.addView(toggle, lp(52, 48)); row.setOnClickListener(v -> toggle.toggle()); content.addView(row);
    }
    protected void choiceRow(String title, String subtitle, Runnable open) {
        if (subtitle.isEmpty()) {
            // With no note this is a choice, not a folder to read.
            list(title, "");
            row(title, open);
            return;
        }
        list(title, "");
        LinearLayout row = externalRow(title, subtitle.isEmpty() ? null : subtitle, ink);
        row.setMinimumHeight(dp(62));
        action(row, v -> open.run(), null);
        content.addView(row);
    }
    /** A row that opens a screen of switches. */
    protected void folderRow(String title, Runnable open) {
        if (found != null) {
            String folder = foundFolder, path = foundPath;
            foundFolder = title;
            foundPath = path.isEmpty() ? title : path + " > " + title;
            featureSections();
            foundFolder = folder;
            foundPath = path;
            return;
        }
        row(title, open);
    }

    /** A folder with a note under its name. */
    protected void folderRow(String title, String note, Runnable open) {
        if (found != null) {
            folderRow(title, open);
            return;
        }
        LinearLayout row = externalRow(title, note, ink);
        NewDot.mark((TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0), title, true, newSettings());
        action(row, v -> open.run(), null);
        content.addView(row);
    }
    /** One choice of a group, with a radio button. */
    protected void radio(String title, boolean checked, Runnable pick) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(56));
        row.setPadding(dp(8), 0, 0, 0);
        row.addView(label(title, 16, ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        RadioButton button = new RadioButton(this);
        button.setChecked(checked);
        button.setClickable(false);
        button.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFF1F6FEB, 0xFF8B8F98}));
        row.addView(button);
        row.setContentDescription(title + (checked ? ", selected" : ""));
        action(row, v -> pick.run(), null);
        content.addView(row);
    }

    private void row(String title, Runnable open) {
        LinearLayout row = externalRow(title, null, ink);
        TextView name = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0);
        name.setTextSize(16);
        NewDot.mark(name, title, true, newSettings());
        row.setMinimumHeight(dp(56));
        action(row, v -> open.run(), null);
        content.addView(row);
    }
    private TextView settingLabel(String title) {
        TextView name = label(title, 16, ink, false);
        NewDot.mark(name, title, false, newSettings());
        return name;
    }
    /** A title with a note under it and nothing to switch. */
    protected void note(String title, String text) {
        content.addView(label(title, 16, ink, false));
        content.addView(label(text, 12, secondary, false));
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
        TextView view = label(text, 28, ink, false); view.setGravity(Gravity.CENTER); view.setContentDescription(description); view.setOnClickListener(buzzing(listener)); return view;
    }
    private TextView label(String text, float size, int color, boolean bold) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return v;
    }
    private LinearLayout column() { LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); return layout; }
    private LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(dp(w), dp(h)); }
    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
}
