package net.wtworkshop.oneblock;

import net.wtworkshop.oneblock.data.Phase;
import net.wtworkshop.oneblock.data.PhaseData;

/** Exposes the legacy phase mapping for tests. */
public final class LegacyImportAccess {
    private LegacyImportAccess() {}
    public static int importFrom(java.nio.file.Path file, SiteData data, PhaseData.Snapshot snap) throws java.io.IOException { return LegacyImport.importFrom(file, data, snap); }
    public static Phase map(PhaseData.Snapshot snap, String oldName) { return LegacyImport.map(snap, oldName); }
}
