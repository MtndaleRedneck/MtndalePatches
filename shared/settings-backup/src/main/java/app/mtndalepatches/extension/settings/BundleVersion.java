package app.mtndalepatches.extension.settings;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The stable and dev.N version forms published by this repository's Morphe release workflow. */
final class BundleVersion implements Comparable<BundleVersion> {
    private static final Pattern VERSION = Pattern.compile(
        "v?(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})(?:-dev\\.([1-9][0-9]{0,5}))?");
    final int major, minor, patch, dev;

    private BundleVersion(int major, int minor, int patch, int dev) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.dev = dev;
    }

    static BundleVersion parse(String value) {
        if (value == null) return null;
        Matcher match = VERSION.matcher(value);
        if (!match.matches()) return null;
        String dev = match.group(4);
        return new BundleVersion(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
            Integer.parseInt(match.group(3)), dev == null ? 0 : Integer.parseInt(dev));
    }

    boolean isDev() { return dev != 0; }

    @Override public int compareTo(BundleVersion other) {
        if (major != other.major) return Integer.compare(major, other.major);
        if (minor != other.minor) return Integer.compare(minor, other.minor);
        if (patch != other.patch) return Integer.compare(patch, other.patch);
        if (isDev() != other.isDev()) return isDev() ? -1 : 1;
        return Integer.compare(dev, other.dev);
    }

    @Override public String toString() {
        String core = major + "." + minor + "." + patch;
        return isDev() ? core + "-dev." + dev : core;
    }
}
