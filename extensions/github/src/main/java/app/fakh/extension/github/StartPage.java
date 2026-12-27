/*
 * Copyright 2026 amfakh
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.extension.github;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;

import app.fakh.extension.shared.AppRuntime;
import app.fakh.extension.shared.Features;

/**
 * Opens a screen of My Work over Home when the app is started from the launcher, by handing the app the same link
 * that github.com/issues or github.com/pulls would open.
 */
@SuppressWarnings("unused")
public final class StartPage {
    static final String KEY = "fakh_start_page";
    static final String HOME = "home";
    static final String ISSUES = "issues";
    static final String PULLS = "pulls";
    /** The Inbox tab of the navigation bar, which has no link of its own: it is tapped once the bar is drawn. */
    static final String INBOX = "inbox";
    /** The resource name of the Inbox tab's label. */
    private static final String INBOX_LABEL = "menu_inbox";

    private StartPage() {
    }

    /** The chosen page: {@code "home"} (default), {@code "issues"}, {@code "pulls"} or {@code "inbox"}. */
    static String page() {
        String saved = Features.text(KEY, HOME);
        return ISSUES.equals(saved) || PULLS.equals(saved) || INBOX.equals(saved) ? saved : HOME;
    }

    /** The label of a choice in the sheet. */
    static String choice(String page) {
        if (INBOX.equals(page)) return inboxTitle();
        return app.fakh.extension.shared.I18n.tr(ISSUES.equals(page) ? "Issues" : PULLS.equals(page) ? "Pull requests" : "Home");
    }

    /**
     * Injected at the start of MainActivity.onCreate. A launcher start has no saved state, no link and the MAIN
     * action, which leaves out rotation, a restored task, and every link or notification that opens the app.
     *
     * @param activity the main activity
     * @param saved    the state the system gave back, null for a fresh start
     */
    public static void open(Activity activity, Bundle saved) {
        try {
            if (saved != null || !Features.has(KEY)) return;
            String page = page();
            if (HOME.equals(page)) return;
            Intent started = activity.getIntent();
            if (started == null || started.getData() != null || !Intent.ACTION_MAIN.equals(started.getAction())) return;
            if (INBOX.equals(page)) {
                openInbox(activity);
                return;
            }
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + page))
                    .setPackage(activity.getPackageName()));
        } catch (RuntimeException error) {
            Failures.log(error);
        }
    }

    /** The app's own name for the Inbox tab, in the phone's language. */
    private static String inboxTitle() {
        Context context = AppRuntime.application();
        int id = context == null ? 0
                : context.getResources().getIdentifier(INBOX_LABEL, "string", context.getPackageName());
        return id == 0 ? "Inbox" : context.getString(id);
    }

    /** Taps the Inbox tab as soon as the bar has drawn it. Signed out or with the tab hidden, Home stays. */
    private static void openInbox(Activity activity) {
        NavigationBar.forgetClicks();
        // This runs before the activity sets its theme. Touching the window here would build it with the wrong one,
        // which adds a title bar over every screen, so the wait goes through the main thread instead.
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            private int tries = 50;

            @Override public void run() {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (!NavigationBar.open(INBOX_LABEL) && --tries > 0) main.postDelayed(this, 100);
            }
        }, 100);
    }
}
