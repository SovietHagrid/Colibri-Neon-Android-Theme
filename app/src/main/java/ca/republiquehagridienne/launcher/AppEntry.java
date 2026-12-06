package ca.republiquehagridienne.launcher;

import android.content.ComponentName;

/** Une application lançable. */
final class AppEntry {
    final String label;
    final String pkg;
    final String cls;
    final String sortKey;

    AppEntry(String label, String pkg, String cls) {
        this.label = label;
        this.pkg = pkg;
        this.cls = cls;
        this.sortKey = IconIndex.strip(label);
    }

    String id() { return pkg + "/" + cls; }

    ComponentName component() { return new ComponentName(pkg, cls); }
}
