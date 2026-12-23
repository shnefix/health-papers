package tn.family.healthpapers;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Looks for a newer version on GitHub Releases and downloads it. This is the only code of the app that uses the internet.
 * It only asks for files: nothing about the person, the records or the phone is sent.
 */
final class Updater {
    static final String REPO = "shnefix/health-papers";

    interface Progress { void at(long done, long total); }

    /** Something the page can explain: "github" with the answer code, "cut", "wrong" or "stopped". */
    static final class Problem extends IOException {
        final int code;
        Problem(String what, int code) { super(what); this.code = code; }
    }

    static final class Offer {
        String version, url, sha256, date;
        long size;
        final JSONArray changes = new JSONArray();
    }

    private Updater() { }

    /** The newest release above the current version with what changed since, or null when there is none. */
    static Offer check(String repo, String current, String[] abis) throws IOException, JSONException {
        HttpURLConnection c = open("https://api.github.com/repos/" + repo + "/releases?per_page=30", 10_000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        String body;
        try {
            if (c.getResponseCode() != 200) throw new Problem("github", c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) { copy(in, out, null, null); }
            body = new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
        return newest(new JSONArray(body), repo, current, abis);
    }

    static Offer newest(JSONArray releases, String repo, String current, String[] abis) throws JSONException {
        Offer best = null;
        java.util.TreeMap<String, JSONObject> newer = new java.util.TreeMap<>((a, b) -> compare(b, a));
        for (int i = 0; i < releases.length(); i++) {
            JSONObject r = releases.getJSONObject(i);
            String v = r.optString("tag_name").replaceFirst("^v", "");
            if (r.optBoolean("draft") || r.optBoolean("prerelease") || !v.matches("\\d{1,6}(\\.\\d{1,6}){0,3}") || compare(v, current) <= 0) continue;
            newer.put(v, r);
        }
        java.util.LinkedHashSet<String> lines = new java.util.LinkedHashSet<>();
        for (java.util.Map.Entry<String, JSONObject> e : newer.entrySet()) {
            JSONObject r = e.getValue(), apk = best == null ? pick(r.optJSONArray("assets"), repo, abis) : null;
            if (best == null && apk == null) continue; // still being published
            if (best == null) {
                best = new Offer();
                best.version = e.getKey();
                best.url = apk.getString("browser_download_url");
                best.size = apk.getLong("size");
                String d = apk.optString("digest");
                best.sha256 = d.startsWith("sha256:") ? d.substring(7) : null;
                best.date = r.optString("published_at");
            }
            for (String l : r.optString("body").split("\\R")) if (l.matches("\\s*[-*•]\\s+\\S.*")) lines.add(l.replaceFirst("^\\s*[-*•]\\s+", "").trim());
        }
        for (String l : lines) best.changes.put(l);
        return best;
    }

    /** The file made for this type of phone, or else the one that fits them all. */
    private static JSONObject pick(JSONArray assets, String repo, String[] abis) throws JSONException {
        if (assets == null) return null;
        String from = "https://github.com/" + repo + "/releases/download/";
        for (int n = 0; n <= abis.length; n++) for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String name = a.optString("name");
            boolean fits = n < abis.length ? name.endsWith("-" + abis[n] + ".apk") : name.endsWith(".apk") && !name.matches(".*-(arm|x86).*");
            if (fits && a.optLong("size") > 0 && a.optString("browser_download_url").startsWith(from)) return a;
        }
        return null;
    }

    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0, i < y.length ? Integer.parseInt(y[i]) : 0);
            if (d != 0) return d;
        }
        return 0;
    }

    /** Downloads the update into f. A file that was cut off is continued, not started again. */
    static void download(Offer o, File f, AtomicBoolean stop, Progress p) throws IOException {
        if (f.length() > o.size) f.delete();
        long have = f.length();
        if (have < o.size) {
            HttpURLConnection c = open(o.url, 30_000);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            try {
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new Problem("github", code);
                long start = code == 206 ? have : 0; // 200: the whole file is coming again
                p.at(start, o.size);
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f, code == 206)) {
                    copy(in, out, stop, n -> p.at(start + n, o.size));
                }
            } finally { c.disconnect(); }
        }
        if (f.length() < o.size) throw new Problem("cut", 0);
        if (f.length() != o.size || (o.sha256 != null && !o.sha256.equalsIgnoreCase(sha256(f)))) {
            f.delete();
            throw new Problem("wrong", 0);
        }
    }

    private interface Count { void at(long n); }

    private static void copy(InputStream in, OutputStream out, AtomicBoolean stop, Count count) throws IOException {
        byte[] b = new byte[64 * 1024];
        long all = 0;
        for (int n; (n = in.read(b)) >= 0; ) {
            if (stop != null && stop.get()) throw new Problem("stopped", 0);
            out.write(b, 0, n);
            all += n;
            if (count != null) count.at(all);
        }
    }

    private static HttpURLConnection open(String url, int wait) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(wait);
        c.setUseCaches(false);
        // Android would otherwise send the model of the phone here
        c.setRequestProperty("User-Agent", "health-papers");
        return c;
    }

    private static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[64 * 1024];
            for (int n; (n = in.read(b)) >= 0; ) d.update(b, 0, n);
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(String.format("%02x", x));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
}
