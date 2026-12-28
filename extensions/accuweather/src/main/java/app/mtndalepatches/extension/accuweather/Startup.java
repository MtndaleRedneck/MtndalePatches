package app.mtndalepatches.extension.accuweather;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

/** Gives the switches a context before the app's own code runs. It is a provider only so that Android starts it first. */
public final class Startup extends ContentProvider {
    @Override public boolean onCreate() {
        Options.start(getContext());
        return true;
    }
    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
