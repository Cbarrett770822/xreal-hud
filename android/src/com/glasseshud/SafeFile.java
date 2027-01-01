package com.glasseshud;

import java.io.*;

/** One small text file in the app's private folder. A save either happens in full or not at all. */
final class SafeFile {
    private final File file, spare, next;

    SafeFile(File file) { this.file = file; spare = new File(file.getPath() + ".old"); next = new File(file.getPath() + ".new"); }

    synchronized String read() {
        File f = file.exists() ? file : spare;
        if (!f.exists()) return "";
        try {
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            byte[] b = new byte[(int) f.length()];
            try { in.readFully(b); } finally { in.close(); }
            return new String(b, "UTF-8");
        } catch (IOException e) { return ""; }
    }

    synchronized boolean write(String text) {
        try {
            FileOutputStream out = new FileOutputStream(next);
            try { out.write(text.getBytes("UTF-8")); out.getFD().sync(); } finally { out.close(); }
            spare.delete();
            if (file.exists() && !file.renameTo(spare)) return false;
            if (!next.renameTo(file)) { spare.renameTo(file); return false; }
            // Nothing that was deleted from the list should stay behind in the spare copy.
            spare.delete();
            return true;
        } catch (IOException e) { next.delete(); return false; }
    }
}
