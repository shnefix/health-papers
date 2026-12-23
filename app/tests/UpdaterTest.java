package tn.family.healthpapers;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** Checks Updater on this computer, with a small server that cuts downloads.
 *  javac -cp json.jar -d out app/src/main/java/tn/family/healthpapers/Updater.java app/tests/UpdaterTest.java
 *  java -cp "json.jar;out" tn.family.healthpapers.UpdaterTest shnefix/mnemo */
public final class UpdaterTest {
    static final String REPO = "a/b";
    static final String[] NEW_PHONE = {"arm64-v8a", "armeabi-v7a"}, OLD_PHONE = {"armeabi-v7a"};

    static void ok(boolean b, String what) { if (!b) throw new AssertionError(what); System.out.println("ok  " + what); }

    static JSONObject asset(String tag, String name) {
        return new JSONObject().put("name", name).put("size", 9).put("digest", "sha256:ab").put("browser_download_url", "https://github.com/" + REPO + "/releases/download/" + tag + "/" + name);
    }

    static JSONObject release(String tag, String body, String... files) {
        JSONArray a = new JSONArray();
        for (String f : files) a.put(asset(tag, f));
        return new JSONObject().put("tag_name", tag).put("body", body).put("published_at", "2026-12-22T10:00:00Z").put("assets", a);
    }

    static String fails(Updater.Offer o, File f, AtomicBoolean stop) {
        try { Updater.download(o, f, stop, (d, t) -> { }); return "none"; } catch (Exception e) { return e.getMessage(); }
    }

    public static void main(String[] args) throws Exception {
        ok(Updater.compare("1.10", "1.9") > 0 && Updater.compare("1.4", "1.4.0") == 0 && Updater.compare("2", "1.9") > 0, "versions are compared as numbers");
        String[] all = {"health-papers-arm64-v8a.apk", "health-papers-armeabi-v7a.apk", "health-papers.apk"};
        JSONArray r = new JSONArray().put(release("v1.4", "- Four\n* Same", all)).put(release("v1.10", "**Title**\r\n- Ten | Dix\r\n- Same\r\n\r\nNot a change", all))
                .put(release("v1.3", "- Old", all)).put(release("v9.0", "- Draft", all).put("draft", true)).put(release("v8.0", "- Test", all).put("prerelease", true)).put(release("test", "- Odd", all));
        Updater.Offer o = Updater.newest(r, REPO, "1.3", NEW_PHONE);
        ok(o.version.equals("1.10") && o.changes.toString().equals("[\"Ten | Dix\",\"Same\",\"Four\"]"), "newest version, with every change since");
        ok(o.url.endsWith("v1.10/health-papers-arm64-v8a.apk"), "small file for a new phone");
        ok(Updater.newest(r, REPO, "1.3", OLD_PHONE).url.endsWith("armeabi-v7a.apk"), "small file for an old phone");
        ok(Updater.newest(new JSONArray().put(release("v2", "", "health-papers.apk")), REPO, "1.3", NEW_PHONE).url.endsWith("/health-papers.apk"), "whole file when there is no small one");
        ok(Updater.newest(r, REPO, "1.10", NEW_PHONE) == null, "nothing when up to date");
        ok(Updater.newest(new JSONArray().put(release("v2", "")), REPO, "1.3", NEW_PHONE) == null, "nothing while files are missing");
        JSONObject bad = release("v2", "", "health-papers.apk");
        bad.getJSONArray("assets").getJSONObject(0).put("browser_download_url", "https://example.com/x.apk");
        ok(Updater.newest(new JSONArray().put(bad), REPO, "1.3", NEW_PHONE) == null, "never a file from another site");

        byte[] file = new byte[3_000_000];
        new java.util.Random(1).nextBytes(file);
        int[] cut = {1_000_000};
        String[] range = {null};
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            range[0] = x.getRequestHeaders().getFirst("Range");
            int from = range[0] == null ? 0 : Integer.parseInt(range[0].replaceAll("\\D", "")), to = cut[0] > 0 ? Math.min(file.length, from + cut[0]) : file.length;
            if (x.getRequestURI().getPath().equals("/gone")) { x.sendResponseHeaders(404, -1); return; }
            x.sendResponseHeaders(from > 0 ? 206 : 200, file.length - from);
            x.getResponseBody().write(file, from, to - from);
            x.close();
        });
        s.start();
        try {
            File f = File.createTempFile("update", ".apk");
            f.delete();
            Updater.Offer d = new Updater.Offer();
            d.url = "http://127.0.0.1:" + s.getAddress().getPort() + "/f";
            d.size = file.length;
            StringBuilder h = new StringBuilder();
            for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(file)) h.append(String.format("%02x", b));
            d.sha256 = h.toString();
            String first = fails(d, f, new AtomicBoolean());
            long got = f.length();
            ok(!first.equals("none") && got > 0 && got < file.length, "a cut download fails and keeps its part (" + got + ")");
            cut[0] = 0;
            ok(fails(d, f, new AtomicBoolean()).equals("none") && ("bytes=" + got + "-").equals(range[0]) && Arrays.equals(Files.readAllBytes(f.toPath()), file), "it continues where it stopped");
            range[0] = "untouched";
            ok(fails(d, f, new AtomicBoolean()).equals("none") && range[0].equals("untouched"), "a finished file is not downloaded again");
            f.delete();
            ok(fails(d, f, new AtomicBoolean(true)).equals("stopped"), "cancel stops it");
            f.delete();
            d.sha256 = "00";
            ok(fails(d, f, new AtomicBoolean()).equals("wrong") && !f.exists(), "a changed file is thrown away");
            d.url = d.url.replace("/f", "/gone");
            ok(fails(d, f, new AtomicBoolean()).equals("github"), "a missing file is reported");
        } finally { s.stop(0); }

        if (args.length > 0) { // a public repository, to try the real site
            Updater.Offer live = Updater.check(args[0], "0", NEW_PHONE);
            File f = File.createTempFile("live", ".apk");
            f.delete();
            Updater.download(live, f, new AtomicBoolean(), (a, b) -> { });
            ok(f.length() == live.size && live.sha256 != null, "real download from " + args[0] + ": " + live.version + ", " + live.size + " bytes");
            f.delete();
        }
    }
}
