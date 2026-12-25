/*
 * Copyright 2026 amfakh
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.extension.github;

import android.app.Activity;
import android.app.Fragment;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

import app.fakh.extension.shared.Features;
import app.fakh.extension.shared.I18n;

/**
 * Swaps the fonts the app bundles for the system font or for a font file the user picks. Every font of the app, Compose
 * text and the conventional commit pills included, is loaded by one ResourcesCompat.getFont, which asks
 * {@link #override} first. The monospace font of code is left as it is.
 */
@SuppressWarnings("unused")
public final class FontStyle {
    static final String KEY = "fakh_font_style";
    static final String DEFAULT = "default";
    static final String SYSTEM = "system";
    static final String CUSTOM = "custom";
    static final String MONO = "mono";
    static final String CODE_KEY = "mtndale_code_font";
    private static final String CODE_FILE = "mtndale_code_font_file";
    private static final String CODE_URL_PATH = "mtndale-code-font";

    /** The label of the app font or the code font choice, as the Mtndale Patches screen shows it. */
    public static String chosen(boolean code) {
        String value = Features.text(code ? CODE_KEY : KEY, DEFAULT);
        if (CUSTOM.equals(value)) return "Font file";
        return MONO.equals(value) ? "System monospace" : "App default";
    }

    /** Offers the three font choices; {@code done} runs after one was saved. */
    public static void choose(Activity activity, boolean code, Runnable done) {
        String key = code ? CODE_KEY : KEY;
        String value = Features.text(key, DEFAULT);
        int now = MONO.equals(value) ? 1 : CUSTOM.equals(value) ? 2 : 0;
        int[] colors = ChoiceSheets.colors(activity);
        boolean[] changed = {false};
        app.fakh.extension.shared.TabSheet[] sheet = new app.fakh.extension.shared.TabSheet[1];
        android.view.View rows = app.fakh.extension.shared.TabSheet.radioRows(activity,
                new String[]{"App default", "System monospace", "Choose a font file..."}, now,
                colors[1], colors[3], colors[2], which -> {
                    if (which == 2) {
                        if (sheet[0] != null) sheet[0].close();
                        pickingCode = code;
                        pick(activity, done);
                        return;
                    }
                    if (which != now) {
                        Features.setText(key, which == 1 ? MONO : DEFAULT);
                        changed[0] = true;
                    }
                    if (sheet[0] != null) sheet[0].close();
                });
        sheet[0] = app.fakh.extension.shared.TabSheet.show(activity, activity.findViewById(android.R.id.content),
                code ? "Code font (monospace)" : "App font", null, colors[0], colors[1], colors[2], rows,
                // The screen redraws, so only once the sheet is gone.
                () -> {
                    if (changed[0]) done.run();
                });
    }

    private static boolean pickingCode;
    private static Typeface codeFace;

    private static Typeface codeFont(Context context) {
        if (!CUSTOM.equals(Features.text(CODE_KEY, DEFAULT))) return null;
        if (codeFace == null) {
            File file = new File(context.getFilesDir(), CODE_FILE);
            codeFace = file.exists() ? new Typeface.Builder(file).build() : null;
        }
        return codeFace;
    }
    private static final String FILE_NAME_KEY = "fakh_font_style_file";
    private static final String FILE = "fakh_font_style";
    private static final SparseArray<Typeface> CACHE = new SparseArray<>();
    private static Typeface custom;
    private static boolean customLoaded;
    /** What the screen does after a font was picked, kept apart from the picker, whose arguments must survive a restore. */
    private static Runnable picked;

    private FontStyle() {
    }

    /** The chosen style, {@value #DEFAULT} until the user picks one. */
    static String style() {
        String style = Features.text(KEY, DEFAULT);
        return SYSTEM.equals(style) || CUSTOM.equals(style) || MONO.equals(style) ? style : DEFAULT;
    }

    /** The label of a style in the sheet and under the row; the picked font shows its file name while it is chosen. */
    static String choice(String style) {
        if (SYSTEM.equals(style)) return I18n.tr("System font");
        if (!CUSTOM.equals(style)) return I18n.tr("Default");
        // The picked file's name shows only while it is the chosen style, so an old file is not listed after a switch.
        String name = Features.text(FILE_NAME_KEY, "");
        return CUSTOM.equals(style()) && !name.isEmpty() ? name : I18n.tr("Font file");
    }

    /**
     * Opens the file picker and, when the file is a font, keeps it and makes it the chosen style.
     *
     * @param activity the screen the picker opens over
     * @param done     runs after the font was kept, to show the new style and the restart bar
     */
    static void pick(Activity activity, Runnable done) {
        picked = done;
        activity.getFragmentManager().beginTransaction().add(new Picker(), "fakh_font_style").commitAllowingStateLoss();
    }

    private static Typeface customFont(Context context) {
        if (!customLoaded) {
            customLoaded = true;
            File file = new File(context.getFilesDir(), FILE);
            custom = file.exists() ? new Typeface.Builder(file).build() : null;
        }
        return custom;
    }

    /**
     * Injected at the start of the method that makes the typeface of a Compose font family. Compose text that names no
     * font, such as a repository description, never asks for a font resource, so it gets the picked font here.
     *
     * @param name   the name of the font family, null or empty for the default family
     * @param weight the weight of the text
     * @param style  the slant of the text, 1 for italic
     * @return the picked font in that weight and slant, or null to let Compose make the typeface
     */
    private static final ThreadLocal<ArrayList<TextView>> WAITING = ThreadLocal.withInitial(ArrayList::new);
    private static final SparseArray<Typeface> VARIANTS = new SparseArray<>();
    private static boolean watching;
    private static final java.util.Set<View> watched =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * Injected at the start of AppCompat's text setup, which reuses its own registers by the end, so the view is kept
     * here and {@link #end} gives it the font.
     *
     * @param view the text view that is being set up
     */
    public static void begin(TextView view) {
        ArrayList<TextView> views = WAITING.get();
        if (views.size() > 16) views.clear();
        views.add(view);
    }

    /** Injected at each return of AppCompat's text setup: gives the view that was kept by {@link #begin} the font. */
    public static void end() {
        ArrayList<TextView> views = WAITING.get();
        if (views.isEmpty()) return;
        TextView view = views.remove(views.size() - 1);
        watch(view.getContext());
        restyleView(view);
    }

    /**
     * Starts watching the screens once, because the app builds some text views in code and the text setup can be reset
     * after it ran.
     *
     * @param context any context of the app
     */
    private static void watch(Context context) {
        if (watching || !(context.getApplicationContext() instanceof android.app.Application)) return;
        watching = true;
        ((android.app.Application) context.getApplicationContext()).registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                View root = activity.getWindow().getDecorView();
                // One listener for each window, however often its screen resumes.
                if (!watched.add(root)) return;
                root.getViewTreeObserver().addOnGlobalLayoutListener(() -> walk(root));
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static void walk(View view) {
        if (view instanceof TextView) {
            String name = view.getClass().getName();
            if (name.equals("android.widget.TextView") || name.equals("androidx.appcompat.widget.AppCompatTextView")
                    || name.equals("com.google.android.material.textview.MaterialTextView")) {
                restyleView((TextView) view);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) walk(group.getChildAt(i));
        }
    }

    /**
     * Gives a text view the picked font in the weight and slant it already has. Code keeps its monospace font.
     *
     * @param view the text view
     */
    private static synchronized void restyleView(TextView view) {
        try {
            if (!Features.has(KEY)) return;
            Typeface current = view.getTypeface();
            android.graphics.Paint paint = view.getPaint();
            if (paint.measureText("i") == paint.measureText("W")) {
                Typeface code = codeFont(view.getContext());
                if (code != null && current != code) view.setTypeface(code);
                return;
            }
            Typeface face = MONO.equals(style()) ? Typeface.MONOSPACE
                    : CUSTOM.equals(style()) ? customFont(view.getContext()) : null;
            if (face == null || Build.VERSION.SDK_INT < 28 || VARIANTS.indexOfValue(current) >= 0) return;
            int weight = current == null ? 400 : current.getWeight();
            boolean italic = current != null && current.isItalic();
            int key = weight * 2 + (italic ? 1 : 0);
            Typeface variant = VARIANTS.get(key);
            if (variant == null) {
                variant = Typeface.create(face, weight, italic);
                VARIANTS.put(key, variant);
            }
            view.setTypeface(variant);
        } catch (RuntimeException error) {
            Log.w("FakhPatches", "Font style", error);
        }
    }

    private static final String PAGES = "https://appassets.androidplatform.net/";
    private static final String FONT_URL = PAGES + "fakh-font";

    /**
     * Injected at the start of onPageFinished of the app's web clients. The markdown of issues, pull requests and
     * READMEs is a page of the app's own, so it gets the picked font through one style rule, code excluded.
     *
     * @param view the web view that finished loading
     * @param url  the address of the page
     */
    public static void page(android.webkit.WebView view, String url) {
        try {
            if (url == null || !url.startsWith(PAGES) || !Features.has(KEY)) return;
            String css = "";
            if (MONO.equals(style())) {
                css += "body,body *:not(pre):not(code):not(kbd):not(samp):not(tt){font-family:monospace !important}";
            } else if (CUSTOM.equals(style()) && customFont(view.getContext()) != null) {
                css += "@font-face{font-family:\\\"FakhFont\\\";src:url(\\\"" + FONT_URL + "\\\")}"
                        + "body,body *:not(pre):not(code):not(kbd):not(samp):not(tt){font-family:\\\"FakhFont\\\",sans-serif !important}";
            }
            if (codeFont(view.getContext()) != null) {
                css += "@font-face{font-family:\\\"MtndaleCode\\\";src:url(\\\"" + PAGES + CODE_URL_PATH + "\\\")}"
                        + "pre,code,kbd,samp,tt,pre *,code *{font-family:\\\"MtndaleCode\\\",monospace !important}";
            }
            if (css.isEmpty()) return;
            view.evaluateJavascript("(function(){if(document.getElementById('fakh-font'))return;"
                    + "var s=document.createElement('style');s.id='fakh-font';"
                    + "s.textContent='" + css + "';document.head.appendChild(s);})()", null);
        } catch (RuntimeException error) {
            Log.w("FakhPatches", "Font style", error);
        }
    }

    /**
     * Injected at the start of shouldInterceptRequest of the app's web clients: serves the picked font file to the page.
     *
     * @param request the request of the page
     * @return the font file as a response, or null for any other request
     */
    public static android.webkit.WebResourceResponse font(android.webkit.WebView view, android.webkit.WebResourceRequest request) {
        try {
            String url = request.getUrl().toString();
            String name = FONT_URL.equals(url) ? FILE : (PAGES + CODE_URL_PATH).equals(url) ? CODE_FILE : null;
            if (name == null || !Features.has(KEY)) return null;
            File file = new File(view.getContext().getFilesDir(), name);
            if (!file.exists()) return null;
            android.webkit.WebResourceResponse response = new android.webkit.WebResourceResponse("font/ttf", null, new java.io.FileInputStream(file));
            response.setResponseHeaders(java.util.Collections.singletonMap("Access-Control-Allow-Origin", "*"));
            return response;
        } catch (Exception error) {
            Log.w("FakhPatches", "Font style", error);
            return null;
        }
    }

    /**
     * Injected at the start of the app's ResourcesCompat.getFont. Returns the typeface to use instead of the font
     * resource, or null to let the app load the font itself.
     *
     * @param context the context the font is loaded for
     * @param id      the id of the font resource
     * @return the system typeface that takes the place of the font, or null
     */
    public static Typeface override(Context context, int id) {
        try {
            if (!Features.has(KEY) || DEFAULT.equals(style())) return null;
            Typeface family = MONO.equals(style()) ? Typeface.MONOSPACE : Typeface.DEFAULT;
            if (CUSTOM.equals(style())) {
                family = customFont(context);
                if (family == null) return null;
            }
            Typeface cached = CACHE.get(id);
            if (cached != null) return cached;
            String name = context.getResources().getResourceEntryName(id);
            boolean italic = name.endsWith("_italic");
            int weight;
            if (name.startsWith("roboto_mono")) return null;
            else if (name.contains("light")) weight = 300;
            else if (name.contains("medium")) weight = 500;
            else if (name.contains("semibold")) weight = 600;
            else if (name.contains("bold")) weight = 700;
            else if (name.startsWith("inter") || name.startsWith("monasans")) weight = 400;
            else return null;
            Typeface typeface = Build.VERSION.SDK_INT >= 28
                    ? Typeface.create(family, weight, italic)
                    : Typeface.create(family, weight >= 600
                            ? (italic ? Typeface.BOLD_ITALIC : Typeface.BOLD)
                            : (italic ? Typeface.ITALIC : Typeface.NORMAL));
            CACHE.put(id, typeface);
            return typeface;
        } catch (RuntimeException error) {
            Log.w("FakhPatches", "Font style", error);
            return null;
        }
    }

    /**
     * Starts the system file picker and keeps the font it returns, then removes itself. Public with a public
     * constructor, so the system can restore it if the app is recreated while the picker is open.
     */
    @SuppressWarnings("deprecation")
    public static final class Picker extends Fragment {
        private static final int REQUEST = 7105;

        @Override
        public void onCreate(Bundle state) {
            super.onCreate(state);
            if (state != null) return;
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE), REQUEST);
        }

        @Override
        public void onActivityResult(int request, int result, Intent data) {
            Activity activity = getActivity();
            getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
            Uri uri = data == null ? null : data.getData();
            if (request != REQUEST || result != Activity.RESULT_OK || uri == null || activity == null) return;
            String file = pickingCode ? CODE_FILE : FILE;
            File target = new File(activity.getFilesDir(), file);
            File temp = new File(activity.getFilesDir(), file + ".tmp");
            try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                Files.copy(in, temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                if (new Typeface.Builder(temp).build() == null) throw new IllegalArgumentException("Not a font");
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception failure) {
                temp.delete();
                Toast.makeText(activity, I18n.tr("This file is not a font"), Toast.LENGTH_SHORT).show();
                return;
            }
            Features.setText(pickingCode ? CODE_KEY : KEY, CUSTOM);
            if (pickingCode) codeFace = null; else customLoaded = false;
            CACHE.clear();
            VARIANTS.clear();
            if (picked != null) picked.run();
        }

        /** The file name the picker shows for the font, or a fallback when the provider gives none. */
        private static String name(Context context, Uri uri) {
            try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) return cursor.getString(0);
            } catch (RuntimeException ignored) {
                // The font is kept under a generic name.
            }
            return I18n.tr("Font file");
        }
    }
}
