package com.glasseshud;

import java.io.*;
import org.json.*;

/** Things the person asked to remember: a small index and one picture each, in this app's private folder and nowhere else. */
final class Memories {
    private final File dir, index, spare;
    private JSONArray all;

    Memories(File dir) {
        this.dir = dir; index = new File(dir, "index.json"); spare = new File(dir, "index.old");
        dir.mkdirs();
        all = load(index);
        if (all == null) all = load(spare);
        if (all == null) all = new JSONArray();
    }

    /** Returns the new memory's number, or 0 if it could not be saved. */
    synchronized int add(long at, String note, byte[] jpeg) {
        int id = 1;
        for (int i = 0; i < all.length(); i++) id = Math.max(id, all.optJSONObject(i).optInt("id") + 1);
        // A picture whose index entry was lost must not be taken over by a new memory.
        while (picture(id).exists()) id++;
        try {
            if (jpeg != null && jpeg.length > 0) write(picture(id), jpeg);
            all.put(new JSONObject().put("id", id).put("at", at).put("note", note == null ? "" : note).put("about", "").put("pic", jpeg != null && jpeg.length > 0));
            save();
            return id;
        } catch (Exception e) {
            picture(id).delete();
            int last = find(id);
            if (last >= 0) all = without(last);
            return 0;
        }
    }

    synchronized boolean describe(int id, String about) {
        int i = find(id);
        if (i < 0) return false;
        try { all.getJSONObject(i).put("about", about); save(); return true; } catch (Exception e) { return false; }
    }

    synchronized boolean remove(int id) {
        int i = find(id);
        if (i < 0) return false;
        JSONArray before = all;
        all = without(i);
        try { save(); } catch (Exception e) { all = before; return false; }
        // The spare index still names what was just deleted, so it goes too.
        spare.delete();
        picture(id).delete();
        return true;
    }

    synchronized void clear() {
        all = new JSONArray();
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
    }

    synchronized String list() { return all.toString(); }

    InputStream open(String name) throws IOException {
        if (!name.matches("[0-9]{1,9}\\.jpg")) throw new FileNotFoundException();
        return new FileInputStream(new File(dir, name));
    }

    private File picture(int id) { return new File(dir, id + ".jpg"); }

    private int find(int id) {
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i).optInt("id") == id) return i;
        return -1;
    }

    private JSONArray without(int gone) {
        JSONArray rest = new JSONArray();
        for (int i = 0; i < all.length(); i++) if (i != gone) rest.put(all.opt(i));
        return rest;
    }

    // The new index is written in full before it takes the old one's place, so a dead battery cannot lose the list.
    private void save() throws IOException {
        File next = new File(dir, "index.new");
        write(next, all.toString().getBytes("UTF-8"));
        spare.delete();
        if (index.exists() && !index.renameTo(spare)) throw new IOException("index");
        if (!next.renameTo(index)) { spare.renameTo(index); throw new IOException("index"); }
    }

    private static void write(File f, byte[] data) throws IOException {
        FileOutputStream out = new FileOutputStream(f);
        try { out.write(data); out.getFD().sync(); } finally { out.close(); }
    }

    private static JSONArray load(File f) {
        if (!f.exists()) return null;
        try {
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            byte[] b = new byte[(int) f.length()];
            try { in.readFully(b); } finally { in.close(); }
            JSONArray a = new JSONArray(new String(b, "UTF-8"));
            for (int i = 0; i < a.length(); i++) a.getJSONObject(i).getInt("id");
            return a;
        } catch (Exception e) { return null; }
    }
}
