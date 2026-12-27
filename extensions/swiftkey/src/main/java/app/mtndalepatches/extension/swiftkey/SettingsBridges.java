package app.mtndalepatches.extension.swiftkey;

import android.graphics.drawable.Drawable;

/**
 * The parts of SwiftKey's renamed preference library the settings row needs. The patch makes SwiftKey's own classes
 * implement these, so nothing here depends on their scrambled names.
 */
public final class SettingsBridges {
    private SettingsBridges() {}

    /** SwiftKey's settings fragment. */
    public interface Host {
        /** The screen of preferences, or null before there is one. */
        Object mtndaleScreen();
    }

    /** A group of preferences, such as the screen. */
    public interface Group {
        Object mtndaleFind(CharSequence key);
        void mtndaleAdd(Object preference);
    }

    /** One preference row. */
    public interface Row {
        void mtndaleKey(String key);
        void mtndaleOrder(int order);
        void mtndaleTitle(CharSequence title);
        void mtndaleIcon(Drawable icon);
        /** @param listener a {@link Click}, which the patch makes SwiftKey's own kind of click listener. */
        void mtndaleOnClick(Object listener);
    }

    /** The row's click listener. */
    public static final class Click {
        private final Runnable tapped;

        Click(Runnable tapped) {
            this.tapped = tapped;
        }

        public void mtndaleClicked() {
            tapped.run();
        }
    }
}
