package app.mtndalepatches.extension.github;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import app.fakh.extension.github.FontStyle;
import app.fakh.extension.github.MaterialYou;
import app.fakh.extension.shared.Features;
import app.fakh.extension.shared.TabSheet;
import app.mtndalepatches.extension.settings.PatchFeatures;
import app.mtndalepatches.extension.settings.PatchIcon;
import app.mtndalepatches.extension.settings.PatchSettingsBase;
import java.util.Arrays;
import java.util.List;

/** The Mtndale Patches screen of GitHub and its folders. */
public final class GitHubPatchSettings extends PatchSettingsBase {
    private static final String FOLDER = "folder";
    private static final String HOME = "Home Tab";
    private static final String APPEARANCE = "Appearance";
    private static final String NAVIGATION = "Navigation";
    private static final String AI = "AI and privacy";
    private static final String REPOSITORIES = "Repositories";
    private static final String CODE = "Code";
    private static final String ISSUES = "Issues and pull requests";
    private static final String COMMENTS = "Comments";
    private static final String PROFILES = "Profiles";
    private static final String INBOX = "Inbox and notifications";
    private static final String FILES = "Files and downloads";
    private static final String FONTS = "Fonts";
    static final String AMOLED = "fakh_amoled";
    static final String APP_FONT = "fakh_font_style";
    static final String FULL_IMAGES = "fakh_open_images";
    static final String ANALYTICS = "fakh_analytics_off";
    static final String FORMS = "fakh_issue_forms";
    static final String FILE_DOWNLOADS = "fakh_download_files";
    static final String ASSET_DOWNLOADS = "fakh_download_assets";
    static final String SESSION_BUTTON = "fakh_hide_agent_session_button";
    static final String COPILOT_NOTE = "fakh_hide_copilot_note";
    static final String TABS = "fakh_nav_tabs";
    static final String HIDE_COPILOT_TAB = "fakh_hide_tab_menu_copilot";
    static final String HIDE_PROFILE_TAB = "fakh_hide_tab_menu_profile";
    private static final List<String> HOME_TAB_ITEMS = Arrays.asList("fakh_home_title", "fakh_start_page", "fakh_search_default");
    private static final List<String> MAIN = Arrays.asList(AMOLED, APP_FONT, FULL_IMAGES, ANALYTICS, FORMS,
            FILE_DOWNLOADS, ASSET_DOWNLOADS, SESSION_BUTTON, COPILOT_NOTE);

    private static final String[] NEW = {HOME + "/Home page layout", APPEARANCE + "/Haptic feedback"};
    @Override protected String[] newSettings() { return NEW; }

    public static Intent entry(Context context) { return new Intent(context, GitHubPatchSettings.class); }
    public static Drawable icon(Context context) { return new PatchIcon(context.getResources().getDisplayMetrics().density); }
    @Override protected String appName() { return "GitHub"; }
    @Override protected SharedPreferences preferences() { return LocalOptions.store(this); }
    @Override protected boolean darkMode() { return LocalOptions.darkMode(this); }
    @Override protected boolean blackBackground() { return Features.on(AMOLED); }
    private String folder() {
        return reading() != null || searching() ? reading() : getIntent().getStringExtra(FOLDER);
    }
    @Override protected boolean searching() { return getIntent().getBooleanExtra("search", false); }
    @Override protected Intent searchIntent() { return entry(this).putExtra("search", true); }
    @Override protected void openFolder(String folder) { open(folder); }
    @Override protected String title() { return searching() ? "Search" : folder() == null ? TITLE : folder(); }
    @Override protected boolean header() { return folder() == null; }
    private void open(String folder) { startActivity(entry(this).putExtra(FOLDER, folder)); }
    private void folder(String name) { folderRow(name, () -> open(name)); }
    @Override protected Intent backupIntent() {
        return PatchFeatures.installed(this, PatchFeatures.GITHUB_BACKUP) ? new Intent(this, GitHubSettingsBackup.class) : null;
    }

    @Override protected void featureSections() {
        boolean home = PatchFeatures.installed(this, PatchFeatures.GITHUB_HOME);
        boolean repoZoom = PatchFeatures.installed(this, PatchFeatures.GITHUB_ZOOM);
        boolean dim = PatchFeatures.installed(this, PatchFeatures.GITHUB_DIM);
        String folder = folder();
        if (folder == null) {
            if (home || holds(HOME)) folder(HOME);
            folder(APPEARANCE);
            if (Features.has(TABS)) folder(NAVIGATION);
            if (holds(REPOSITORIES)) folder(REPOSITORIES);
            if (holds(CODE)) folder(CODE);
            if (Features.has(FORMS) || holds(ISSUES)) folder(ISSUES);
            if (holds(COMMENTS)) folder(COMMENTS);
            if (holds(PROFILES)) folder(PROFILES);
            if (dim || holds(INBOX)) folder(INBOX);
            if (Features.has(FILE_DOWNLOADS) || Features.has(ASSET_DOWNLOADS) || holds(FILES)) folder(FILES);
            if (Features.has(SESSION_BUTTON) || Features.has(COPILOT_NOTE) || Features.has(TABS)
                    || Features.has(ANALYTICS)) folder(AI);
            return;
        }
        switch (folder) {
            case HOME:
                if (home) {
                    toggle("Home page layout", "Add an edit button to the Home top bar.", LocalOptions.homeLayout(), on -> {
                        preferences().edit().putBoolean(LocalOptions.HOME_LAYOUT, on).apply();
                        redraw();
                    });
                    if (LocalOptions.homeLayout()) choiceRow("Edit Home layout", "", () -> HomeLayout.editFromSettings(this));
                }
                break;
            case APPEARANCE:
                if (PatchFeatures.installed(this, PatchFeatures.GITHUB_HAPTICS)) toggle("Haptic feedback", "Vibrate lightly on taps.", LocalOptions.HAPTICS, false);
                if (Features.has(AMOLED)) feature(AMOLED, "AMOLED black", "Black backgrounds in dark mode.");
                if (Features.has(APP_FONT)) folderRow(FONTS, "App font and code font", () -> open(FONTS));
                if (Features.has(FULL_IMAGES)) feature(FULL_IMAGES, "Full-screen images", "Open images in READMEs, issues, and PRs in the app.");
                if (repoZoom) toggle("Zoom repository images", "Pinch or double tap image files.", LocalOptions.REPO_ZOOM, false);
                break;
            case FONTS:
                fontChoices("App font", false);
                fontChoices("Code font (monospace)", true);
                break;
            case NAVIGATION:
                toggle("Profile tab", "Add your profile to the bottom bar.", !Features.value(HIDE_PROFILE_TAB, true), on -> {
                    Features.set(HIDE_PROFILE_TAB, !on);
                    RestartPrompt.changed(this, HIDE_PROFILE_TAB, !on, on);
                });
                if (Features.has(TABS)) {
                    tab("Repositories tab", "fakh_hide_tab_repositories_header_title");
                    tab("Stars tab", "fakh_hide_tab_feed_filter_type_stars");
                }
                break;
            case AI:
                if (Features.has(SESSION_BUTTON)) feature(SESSION_BUTTON, "Hide Copilot button", "Remove the floating button on Home.");
                if (Features.has(COPILOT_NOTE)) feature(COPILOT_NOTE, "Hide Copilot disclaimer", "Remove the Copilot note.");
                if (Features.has(TABS)) {
                    toggle("Hide Copilot tab", "Remove Copilot from the bottom bar menu.", Features.value(HIDE_COPILOT_TAB, false), on -> {
                        Features.set(HIDE_COPILOT_TAB, on);
                        RestartPrompt.changed(this, HIDE_COPILOT_TAB, !on, on);
                    });
                }
                if (Features.has(ANALYTICS)) feature(ANALYTICS, "Turn off analytics", "Stop usage analytics and telemetry.");
                break;
            case ISSUES:
                if (Features.has(FORMS)) feature(FORMS, "Issue forms in the app", "Fill in issue forms without the browser.");
                break;
            case INBOX:
                if (dim) toggle("Dim read notifications", "Bold unread, gray read.", LocalOptions.DIM_READ, false);
                break;
            case FILES:
                if (Features.has(FILE_DOWNLOADS)) feature(FILE_DOWNLOADS, "Download files", "Save any file to Downloads.");
                if (Features.has(ASSET_DOWNLOADS)) feature(ASSET_DOWNLOADS, "Download release files", "Save them with Android's download manager.");
                break;
        }
        // The rest of the folder's settings, under the rows above.
        if (!folder.equals(FONTS)) features(folder);
    }

    /** The folder a setting without a row of its own above is listed in. */
    private static String folderOf(Features.Feature item) {
        if (HOME_TAB_ITEMS.contains(item.id)) return HOME;
        switch (item.section) {
            case "Navigation bar": return NAVIGATION;
            case "Repositories": return REPOSITORIES;
            case "Code": return CODE;
            case "Issues, pull requests, and commits": return ISSUES;
            case "Links and notifications": return item.id.equals("fakh_dim_read_notifications") ? INBOX : ISSUES;
            case "Comments and markdown": return COMMENTS;
            case "Profiles": return PROFILES;
            case "Files and downloads": return FILES;
            default: return APPEARANCE;
        }
    }

    private static boolean holds(String folder) {
        for (Features.Feature item : Features.all()) {
            if (!MAIN.contains(item.id) && folderOf(item).equals(folder)) return true;
        }
        return false;
    }

    private void features(String folder) {
        for (Features.Feature item : Features.all()) {
            if (MAIN.contains(item.id) || !folderOf(item).equals(folder)) continue;
            if (MaterialYou.chooses(item.id)) {
                choiceRow(item.title, "", () -> MaterialYou.toggled(this, item.id, null));
            } else {
                feature(item.id, item.title, item.description);
            }
        }
    }

    private void tab(String title, String key) {
        toggle(title, "", !Features.value(key, true), on -> { Features.set(key, !on); RestartPrompt.changed(this, key, !on, on); });
    }

    private void feature(String id, String title, String description) {
        toggle(title, description, Features.saved(id), on -> {
            Features.set(id, on);
            // Applies the change the way the patch expects it: AMOLED at once, others may need a restart.
            MaterialYou.toggled(this, id, null);
        });
    }

    private void fontChoices(String heading, boolean code) {
        section(heading);
        // The search lists each heading, not its three choices.
        if (reading() != null) return;
        int now = FontStyle.index(code);
        String[] labels = {"Default", "System monospace", "Choose a font file"};
        for (int i = 0; i < labels.length; i++) {
            int which = i;
            radio(labels[i], i == now, () -> FontStyle.select(this, code, which, () -> {
                redraw();
                // A new file under the same choice still needs the restart.
                RestartPrompt.changed(this, code ? "code_font" : "app_font", now, which == 2 ? new Object() : which);
            }));
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // A font file picked from the system picker is saved after this screen was drawn.
        // Redrawing would drop an open choice sheet without its close, leaving its Back callback registered.
        if (content != null && !searching() && findViewById(android.R.id.content).findViewWithTag(TabSheet.class.getName()) == null) redraw();
    }
}
