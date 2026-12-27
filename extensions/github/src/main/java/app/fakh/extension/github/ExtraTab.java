/*
 * Copyright 2026 amfakh
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.extension.github;

import app.mtndalepatches.extension.settings.Failures;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.fakh.extension.shared.AppRuntime;

/**
 * Tabs the patch adds to the navigation bar: Repositories and Stars, which open the signed-in user's repository list
 * and starred repositories. The patch makes this class a subclass of the app's tab type and gives it a constructor
 * that takes the kind of tab, and the route method the type declares, so the app draws, selects and opens these tabs
 * like its own. There is one instance per kind.
 */
@SuppressWarnings("unused")
public final class ExtraTab {
    private static final String TAG = "FakhExtraTab";
    private static final int REPOSITORIES = 0;
    private static final int STARS = 1;
    private static final int PROFILE = 2;
    /** The resource names of the tabs' labels, by kind, which also name their switches in the tab sheet. */
    static final List<String> LABELS = java.util.Arrays.asList("repositories_header_title", "feed_filter_type_stars", "menu_profile");
    private static final String[] ICONS = {"ic_repo_24", "ic_star_24", "ic_person_24"};
    /** The filled icons the patch adds, as GitHub has none at this size. */
    private static final String[] SELECTED_ICONS = {"fakh_ic_repo_fill_24", "fakh_ic_star_fill_24", "ic_person_fill_24"};
    /** Empty icons the patch adds, for under the profile picture: outline and selected, told apart by their ids. */
    private static final String[] BLANK_ICONS = {"fakh_ic_blank_24", "fakh_ic_blank_fill_24"};
    /** The start of the routes of each kind's screen: its entry route and the route of the screen it opens. */
    private static final String[] SCREEN_ROUTES = {"com.github.android.repository.navigation.Repositories",
            "com.github.android.starredreposandlists.navigation.StarredReposAndLists",
            "com.github.android.profile.navigation.ProfileScreenRoute"};
    private static final String[] KEYS = {"RepositoriesFragment", "StarredReposAndListsFragment", "ProfileFragment"};
    private static final String REPOSITORIES_ROUTE = "com.github.android.repository.navigation.RepositoriesEntryPointRoute";
    private static final String STARS_ROUTE =
            "com.github.android.starredreposandlists.navigation.StarredReposAndListsEntryPointRoute";
    private static final String VIEW_TYPE = "com.github.android.repositories.RepositoriesViewType$Repositories";
    /** The tabs, by kind, made the first time the app lists its tabs. */
    private static List<Object> tabs;
    /** The activity in front, which holds the signed-in account. */
    private static WeakReference<Activity> front = new WeakReference<>(null);

    /** Which tab this is; set by the patched constructor. */
    private int kind;

    private static boolean pictureCovers() {
        Context context = front.get() != null ? front.get() : AppRuntime.application();
        return context != null && ProfileAvatar.covers(context);
    }

    /** Swaps the Profile tab between the person icons and the empty ones, after the picture or the turn changed. */
    static void refreshProfileIcon() {
        if (tabs == null) return;
        Object tab = tabs.get(PROFILE);
        String[] person = {ICONS[PROFILE], SELECTED_ICONS[PROFILE]};
        boolean covered = pictureCovers();
        for (Field field : tab.getClass().getSuperclass().getDeclaredFields()) {
            if (field.getType() != int.class || Modifier.isStatic(field.getModifiers())) continue;
            try {
                field.setAccessible(true);
                int id = field.getInt(tab);
                for (int i = 0; i < 2; i++) {
                    int from = resource((covered ? person : BLANK_ICONS)[i], "drawable");
                    int to = resource((covered ? BLANK_ICONS : person)[i], "drawable");
                    if (from != 0 && to != 0 && id == from) field.setInt(tab, to);
                }
            } catch (IllegalAccessException error) {
                Failures.log(error);
            }
        }
    }

    /** The tabs, made on first use. */
    static List<Object> all() {
        if (tabs == null) {
            watchActivities();
            tabs = java.util.Arrays.asList(new ExtraTab(REPOSITORIES), new ExtraTab(STARS), new ExtraTab(PROFILE));
        }
        return tabs;
    }

    /** Replaced by the patch with a constructor that passes the tab's values to the tab type's and keeps {@code kind}. */
    private ExtraTab(int kind) {
        this.kind = kind;
    }

    /**
     * Called by the patched constructor, before it calls the tab type's own: the label as a string resource id.
     *
     * @param kind the kind of tab
     * @return the id of its label
     */
    public static int label(int kind) {
        return resource(LABELS.get(kind), "string");
    }

    /**
     * Called by the patched constructor: the icon of the tab while another tab is selected.
     *
     * @param kind the kind of tab
     * @return the id of its outline icon
     */
    public static int icon(int kind) {
        if (kind == PROFILE && pictureCovers()) return resource(BLANK_ICONS[0], "drawable");
        return resource(ICONS[kind], "drawable");
    }

    /**
     * Called by the patched constructor: the icon of the selected tab.
     *
     * @param kind the kind of tab
     * @return the id of its filled icon, or the outline one when it is missing
     */
    public static int selectedIcon(int kind) {
        if (kind == PROFILE && pictureCovers()) return resource(BLANK_ICONS[1], "drawable");
        int id = resource(SELECTED_ICONS[kind], "drawable");
        return id == 0 ? icon(kind) : id;
    }

    /**
     * Called by the patched constructor: the routes the tab is selected for, by the app's own check. None, since
     * {@link #selected} decides for these tabs.
     *
     * @param kind the kind of tab
     * @return an empty list
     */
    public static List<Object> routes(int kind) {
        return Collections.emptyList();
    }

    /**
     * Called by the route method the patch gives this class, when the tab is tapped: the screen of the signed-in
     * account.
     *
     * @param agent whether the app would open its agent view, which only the Copilot tab has
     * @return the route to open
     */
    public Object route(boolean agent) {
        String login = login();
        if (login == null) Log.w(TAG, "No signed-in account found");
        if (login == null) login = "";
        try {
            if (kind == PROFILE) {
                // The route the top bar avatar opens. The profile entry route has no screen registered and crashes.
                return Class.forName("com.github.android.profile.navigation.ProfileScreenRoute").getField("INSTANCE").get(null);
            }
            if (kind == STARS) return Class.forName(STARS_ROUTE).getConstructor(String.class).newInstance(login);
            Class<?> route = Class.forName(REPOSITORIES_ROUTE);
            Object viewType = Class.forName(VIEW_TYPE).getField("INSTANCE").get(null);
            for (Constructor<?> constructor : route.getConstructors()) {
                if (constructor.getParameterTypes().length == 5) {
                    return constructor.newInstance(viewType, login, login, Boolean.FALSE, Boolean.FALSE);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Failures.log(error);
        }
        return null;
    }

    /**
     * Injected at the start of the method that names the screen of a tab: a name for these tabs, which the app does
     * not know and would throw for.
     *
     * @param tab the tab
     * @return the name for one of these tabs, or null for the app's own tabs
     */
    public static String key(Object tab) {
        return tab instanceof ExtraTab ? KEYS[((ExtraTab) tab).kind] : null;
    }

    /**
     * Injected at the start of the method that tells whether a tab is selected for the screen shown. These screens
     * open inside the graph of the tab they were opened from, which would stay selected too; while one shows, only
     * its tab is.
     *
     * @param tab         the tab
     * @param destination the screen shown, whose description names its route
     * @return 1 or 0 to select the tab or not, or -1 to let the app decide
     */
    public static int selected(Object tab, Object destination) {
        int shown = -1;
        String description = String.valueOf(destination);
        for (int kind = 0; kind < SCREEN_ROUTES.length; kind++) {
            if (description.contains(" route=" + SCREEN_ROUTES[kind])) shown = kind;
        }
        if (tab instanceof ExtraTab) return ((ExtraTab) tab).kind == shown ? 1 : 0;
        return shown < 0 ? -1 : 0;
    }

    /**
     * Called where a tap asks whether the tab is already open. The app answers from the screen that showed when the
     * bar was last built, and for these tabs that can be the one before theirs: a second tap would then navigate
     * again and land on Home. A tab the bar draws as selected is the open one.
     *
     * @param tab  the tapped tab
     * @param open what the app answered
     * @return true when the app said so, or one of these tabs is drawn as selected
     */
    public static boolean opened(Object tab, boolean open) {
        boolean opened = open || tab instanceof ExtraTab && NavigationBar.drawnSelected(tab);
        reselected = opened && tab instanceof ExtraTab;
        return opened;
    }

    /** Whether the last tap was a second one on one of these tabs. */
    private static boolean reselected;

    /**
     * Called where the app leaves a list that a second tap found already at its top: it goes back to Home, as these
     * screens are opened from there. A tab of its own stays on its screen.
     *
     * @return true when the tap was on one of these tabs
     */
    public static boolean stays() {
        return reselected;
    }

    @Override
    public String toString() {
        return kind == PROFILE ? "Profile" : kind == STARS ? "Stars" : "Repositories";
    }

    /** The login of the account of the activity in front, or null when there is none. */
    static String login() {
        Activity activity = front.get();
        if (activity == null) return null;
        for (Class<?> type = activity.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                Method getter = accountGetter(field.getType());
                if (getter == null) continue;
                try {
                    field.setAccessible(true);
                    Object holder = field.get(activity);
                    Object account = holder == null ? null : getter.invoke(holder);
                    String login = account == null ? null : loginOf(account);
                    if (login != null) return login;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Failures.log(error);
                }
            }
        }
        return null;
    }

    /**
     * The method of the account holder that returns the signed-in account: no parameters and an account class
     * returned, one that is built from its SharedPreferences and its key; null when {@code type} has none. R8 moves
     * the holder to the default package, so any type is looked at.
     */
    private static Method accountGetter(Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getParameterTypes().length != 0) continue;
            Class<?> account = method.getReturnType();
            if (!account.getName().startsWith("com.github.account.")) continue;
            try {
                account.getDeclaredConstructor(SharedPreferences.class, String.class);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    /**
     * The login of an account. The account keeps its key, "login" or "login:host" on GitHub Enterprise, and the parts
     * of the key in its string fields; the login is the field that the key equals or starts with, followed by ":".
     */
    private static String loginOf(Object account) throws IllegalAccessException {
        List<String> values = new ArrayList<>();
        for (Field field : account.getClass().getDeclaredFields()) {
            if (field.getType() != String.class || Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            values.add((String) field.get(account));
        }
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            if (value == null || value.isEmpty()) continue;
            for (int j = 0; j < values.size(); j++) {
                String other = values.get(j);
                if (j != i && other != null && (other.equals(value) || other.startsWith(value + ":"))) return value;
            }
        }
        return null;
    }

    /** Keeps {@link #front} at the activity in front. */
    private static void watchActivities() {
        Application application = AppRuntime.application();
        if (application == null) return;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity activity) {
                front = new WeakReference<>(activity);
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                front = new WeakReference<>(activity);
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    /** The id of the app's resource {@code name} of {@code type}, or 0. */
    private static int resource(String name, String type) {
        Context context = AppRuntime.application();
        return context == null ? 0 : context.getResources().getIdentifier(name, type, context.getPackageName());
    }
}
