package com.glasseshud;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.*;
import org.json.*;

/** Makes sense of the texts in a Google Maps navigation notification. Maps moves them around between versions, so every line is searched. */
final class Turn {
    private static final Pattern FAR = Pattern.compile("(?i)(?<![\\d.,])(\\d[\\d.,]*)\\s*(km|kilomet(?:er|re)s?|met(?:er|re)s?|m|mi|miles?|ft|feet|yd|yards?)\\b(?!\\s*/\\s*h)");
    private static final Pattern TRIP = Pattern.compile("(?i)\\d\\s*(min|mins|hr|hrs|h|jam|minit)\\b|\\bETA\\b|\\barriv(?:e|al)\\s+(?:at\\s+)?\\d|\\d{1,2}:\\d{2}");
    private static final Pattern MOVE = Pattern.compile("(?i)\\b(turn|head|continue|keep|slight|sharp|u-turn|merge|roundabout|exit onto|take the|walk|straight|cross|destination|arrived?|belok|terus|pusing|left|right)\\b");
    private static final Pattern STATE = Pattern.compile("(?i)searching|rerout|re-rout|finding|waiting for|no gps|signal");

    /** Null if this is not navigation. */
    static JSONObject read(String category, List<String> lines, String sub) throws JSONException {
        String distance = "", turn = "", state = "", other = "", trip = clean(sub);
        for (String raw : lines) {
            String line = clean(raw);
            if (line.length() == 0) continue;
            if (TRIP.matcher(line).find() && !MOVE.matcher(line).find()) { if (trip.length() == 0) trip = line; continue; }
            Matcher far = FAR.matcher(line);
            if (distance.length() == 0 && far.find()) distance = far.group(1) + " " + unit(far.group(2));
            String rest = without(line);
            if (rest.length() == 0) continue;
            if (state.length() == 0 && STATE.matcher(rest).find()) state = rest;
            else if (turn.length() == 0 && MOVE.matcher(rest).find()) turn = rest;
            else if (other.length() == 0 && !rest.equals(turn) && !rest.equalsIgnoreCase("Google Maps") && !rest.equalsIgnoreCase("Maps")) other = rest;
        }
        boolean sure = "navigation".equals(category) || turn.length() > 0 || state.length() > 0 || TRIP.matcher(trip).find();
        if (!sure || (distance + turn + state + other + trip).length() == 0) return null;
        String street = other;
        if (turn.length() == 0) { turn = other; street = ""; }
        if (street.length() > 0 && turn.contains(street)) street = "";
        return new JSONObject().put("distance", distance).put("meters", meters(distance)).put("turn", state.length() > 0 && turn.length() == 0 ? state : turn)
            .put("street", street).put("trip", trip.replaceFirst("(?i)^(google )?maps\\s*[\u2022\u00b7]\\s*", "")).put("kind", kind(turn)).put("unsure", state.length() > 0);
    }

    static String kind(String turn) {
        String t = " " + turn.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
        if (t.contains(" u turn ") || t.contains(" pusing balik ")) return "back";
        if (t.contains(" destination ") || t.contains(" arrive ") || t.contains(" arrived ")) return "arrive";
        // "Turn left onto Right Street": the first side that is named counts.
        int l = first(t, " left ", " kiri "), r = first(t, " right ", " kanan ");
        String side = l < r ? "left" : r < l ? "right" : "";
        if (side.length() > 0) return (t.contains(" slight ") || t.contains(" slightly ") || t.contains(" keep ") ? "slight-" : t.contains(" sharp ") ? "sharp-" : "") + side;
        // "Head north" says nothing about which way that is from here.
        if (t.matches(".* (north|south|east|west|northeast|northwest|southeast|southwest) .*")) return "";
        return t.contains(" straight ") || t.contains(" continue ") || t.contains(" head ") || t.contains(" walk ") || t.contains(" terus ") ? "straight" : "";
    }

    private static int first(String t, String a, String b) {
        int x = t.indexOf(a), y = t.indexOf(b);
        return Math.min(x < 0 ? 9999 : x, y < 0 ? 9999 : y);
    }

    /** -1 if there is no distance. */
    static int meters(String distance) {
        Matcher m = FAR.matcher(distance);
        if (!m.find()) return -1;
        String n = m.group(1).replaceAll("[.,]$", "");
        // "1,200 m" is a thousand and "1,2 km" is a decimal.
        n = n.matches("\\d{1,3}([.,]\\d{3})+") && !unit(m.group(2)).equals("km") ? n.replaceAll("[.,]", "") : n.replace(',', '.');
        double v;
        try { v = Double.parseDouble(n); } catch (NumberFormatException e) { return -1; }
        String u = unit(m.group(2));
        return (int) Math.round(v * (u.equals("km") ? 1000 : u.equals("mi") ? 1609 : u.equals("ft") ? 0.3048 : u.equals("yd") ? 0.9144 : 1));
    }

    private static String unit(String u) {
        u = u.toLowerCase(java.util.Locale.ROOT);
        return u.startsWith("k") ? "km" : u.startsWith("mi") ? "mi" : u.startsWith("f") ? "ft" : u.startsWith("y") ? "yd" : "m";
    }

    private static String without(String line) {
        String s = FAR.matcher(line).replaceFirst("\u0001");
        return s.replaceAll("(?i)\\s*\\b(in|after|for|dalam)\\s+\u0001", "").replaceAll("\\s*\u0001\\s*", " ").replaceAll("^[\\s\\-\u2013\u2014\u2022\u00b7:,]+|[\\s\\-\u2013\u2014\u2022\u00b7:,]+$", "").trim();
    }

    private static String clean(String s) { return s == null ? "" : s.replaceAll("[\\s\u00a0\u202f\u200e\u200f]+", " ").trim(); }

    static List<String> lines(CharSequence... all) {
        List<String> l = new ArrayList<>();
        for (CharSequence c : all) if (c != null) for (String s : c.toString().split("\n")) l.add(s);
        return l;
    }
}
