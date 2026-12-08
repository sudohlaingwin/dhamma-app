package com.h2h.dhamma;

// Downloaded-file name gate + resolver: a name may only name one
// plain .mp3 file inside the download folder (canonical-path
// containment, so a crafted name or a symlink planted inside the
// folder can never escape Downloads/Dhamma). Used by the
// single-file delete paths to resolve a mapped name to the file
// on disk, or null when it must not be touched.
public class TalkFileShare {
    // The file a name resolves to inside the download folder,
    // or null when it must not be served: an unsafe name, a
    // folder that cannot be read, a name whose canonical path
    // escapes the folder (a ".." smuggled past the name gate, or
    // a symlink inside the folder pointing out of it), or a name
    // that is not an existing file (a directory, or nothing there).
    // The folder itself is never served. The inputs are never
    // mutated; a null folder or name reads as nothing to serve.
    public static java.io.File resolve(java.io.File dir, String name) {
        // Name gate (inlined): one plain .mp3 file name only —
        // no separator, not "." / "..", null/blank never usable.
        if (dir == null || name == null || name.length() == 0) return null;
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) return null;
        if (".".equals(name) || "..".equals(name)) return null;
        if (name.length() < 4) return null;
        if (!".mp3".equalsIgnoreCase(name.substring(name.length() - 4))) return null;
        try {
            java.io.File f = new java.io.File(dir, name);
            String cDir = dir.getCanonicalPath();
            String cFile = f.getCanonicalPath();
            if (!cFile.startsWith(cDir + java.io.File.separator)) return null;
            if (!f.isFile()) return null;
            return f;
        } catch (Exception e) {
            return null;
        }
    }
}
