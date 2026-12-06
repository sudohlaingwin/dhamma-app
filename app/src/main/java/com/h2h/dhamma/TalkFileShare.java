package com.h2h.dhamma;

// Downloaded-file name gate + resolver: a name may only name one
// plain .mp3 file inside the download folder (canonical-path
// containment, so a crafted name or a symlink planted inside the
// folder can never escape Downloads/Dhamma). Used by the
// single-file delete paths to resolve a mapped name to the file
// on disk, or null when it must not be touched.
public class TalkFileShare {
    // A name is usable when it is one plain file name ending
    // in .mp3 (any case): no separator (a sub-path would leave the
    // folder), not "." / ".." (the folder itself / its parent).
    // Null or blank is never usable, never a crash.
    public static boolean isSafeName(String name) {
        if (name == null || name.length() == 0) return false;
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) return false;
        if (".".equals(name) || "..".equals(name)) return false;
        if (name.length() < 4) return false;
        String tail = name.substring(name.length() - 4);
        return ".mp3".equalsIgnoreCase(tail);
    }

    // The file a name resolves to inside the download folder,
    // or null when it must not be served: an unsafe name, a
    // folder that cannot be read, a name whose canonical path
    // escapes the folder (a ".." smuggled past the name gate, or
    // a symlink inside the folder pointing out of it), or a name
    // that is not an existing file (a directory, or nothing there).
    // The folder itself is never served. The inputs are never
    // mutated; a null folder or name reads as nothing to serve.
    public static java.io.File resolve(java.io.File dir, String name) {
        if (dir == null || !isSafeName(name)) return null;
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
