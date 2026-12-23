package tn.family.healthpapers;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** Shows the screens (assets/index.html) and gives them the camera, the text reader, the database and the printer. */
public final class MainActivity extends Activity {
    private static final int CAMERA = 1, PICK = 2, EXPORT = 3, IMPORT = 4, LONG_SIDE = 2400;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** Downloads run beside the other work, so photos can be read meanwhile. */
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private volatile Updater.Offer offer;
    private volatile AtomicBoolean stop = new AtomicBoolean();
    /** Android opens the installer only from an app on screen: a finished download waits here until then. */
    private File toInstall;
    private boolean onScreen;
    private Store store;
    private WebView web;
    private FrameLayout root;
    private TextRecognizer reader;
    /** Android may close the app while the camera is open; answers then wait until the page is back. */
    private boolean ready;
    private final List<String> waiting = new ArrayList<>();

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBlockNetworkLoads(true);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                for (String js : waiting) v.evaluateJavascript(js, null);
                waiting.clear();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String text, JsResult r) { return ask(text, r, false); }
            @Override public boolean onJsConfirm(WebView v, String url, String text, JsResult r) { return ask(text, r, true); }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        bars(night());
        firstRecords(() -> web.loadUrl("file:///android_asset/index.html"));
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
    }

    /** A family build carries the records (assets/records.zip). They are opened once, and never over records already on the phone. */
    private void firstRecords(Runnable then) {
        if (getPreferences(MODE_PRIVATE).getBoolean("opened", false)) { then.run(); return; }
        work.execute(() -> {
            boolean ok = true;
            try (InputStream in = getAssets().open("records.zip")) {
                if (store.empty()) store.restore(in);
            } catch (java.io.FileNotFoundException none) {
                // the public build has no records inside
            } catch (Exception e) { ok = false; }
            if (ok) getPreferences(MODE_PRIVATE).edit().putBoolean("opened", true).apply();
            runOnUiThread(() -> { if (!isDestroyed()) then.run(); });
        });
    }

    @Override protected void onResume() {
        super.onResume();
        onScreen = true;
        if (toInstall != null) install(toInstall);
    }

    @Override protected void onPause() {
        onScreen = false;
        super.onPause();
    }

    private void install(File apk) {
        toInstall = onScreen || stop.get() ? null : apk;
        if (!onScreen || stop.get()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(FileProvider.getUriForFile(this, "tn.family.healthpapers.files", apk), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            call("App.update", "ready", 0, 0);
        } catch (ActivityNotFoundException e) { call("App.update", "wrong", 0, 0); }
    }

    private PackageInfo version() throws PackageManager.NameNotFoundException { return getPackageManager().getPackageInfo(getPackageName(), 0); }

    @Override protected void onDestroy() {
        stop.set(true);
        net.shutdown();
        work.shutdown();
        if (reader != null) reader.close();
        web.destroy();
        super.onDestroy();
    }

    @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { back(); }

    private void back() { web.evaluateJavascript("App.back()", r -> { if (!"true".equals(r)) moveTaskToBack(true); }); }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        call("App.system", night());
    }

    private boolean night() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void bars(boolean dark) {
        int c = dark ? Color.BLACK : Color.WHITE;
        root.setBackgroundColor(c);
        web.setBackgroundColor(c);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT < 35) {
            w.setStatusBarColor(Build.VERSION.SDK_INT >= 23 ? c : Color.BLACK);
            w.setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? c : Color.BLACK);
        }
        int f = 0;
        if (!dark) f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        w.getDecorView().setSystemUiVisibility(f);
    }

    /** Calls a function of the page. Arguments travel as JSON, never as code. */
    private void call(String fn, Object... args) {
        JSONArray a = new JSONArray();
        for (Object o : args) a.put(o == null ? JSONObject.NULL : o);
        String js = fn + ".apply(null," + a.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")";
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (ready) web.evaluateJavascript(js, null); else waiting.add(js);
        });
    }

    private boolean ask(String text, JsResult r, boolean choice) {
        AlertDialog.Builder b = new AlertDialog.Builder(this).setMessage(text)
                .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm()).setOnCancelListener(d -> r.cancel());
        if (choice) b.setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel());
        b.show();
        return true;
    }

    private File shot() {
        File d = new File(getCacheDir(), "camera");
        d.mkdirs();
        return new File(d, "shot.jpg");
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK) {
            if (code == CAMERA || code == PICK) call("App.photos", new JSONArray());
            return;
        }
        List<Uri> uris = new ArrayList<>();
        if (data != null && data.getClipData() != null) {
            ClipData c = data.getClipData();
            for (int i = 0; i < Math.min(c.getItemCount(), 12); i++) uris.add(c.getItemAt(i).getUri());
        } else if (data != null && data.getData() != null) uris.add(data.getData());
        work.execute(() -> {
            try {
                switch (code) {
                    case CAMERA: {
                        JSONArray names = new JSONArray().put(keep(Uri.fromFile(shot())));
                        shot().delete();
                        call("App.photos", names);
                        break;
                    }
                    case PICK: {
                        JSONArray names = new JSONArray();
                        for (Uri u : uris) names.put(keep(u));
                        call("App.photos", names);
                        break;
                    }
                    case EXPORT:
                        try (OutputStream o = getContentResolver().openOutputStream(uris.get(0), "w")) { store.export(o); }
                        call("App.exported", true);
                        break;
                    case IMPORT:
                        try (InputStream in = getContentResolver().openInputStream(uris.get(0))) { store.restore(in); }
                        call("App.restored", true);
                        break;
                    default:
                }
            } catch (Exception | OutOfMemoryError e) {
                call(code == EXPORT ? "App.exported" : code == IMPORT ? "App.restored" : "App.photos", code == EXPORT || code == IMPORT ? (Object) false : JSONObject.NULL);
            }
        });
    }

    /** Copies a picture into the private folder, upright and at a size that stays readable. */
    private String keep(Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
        int side = Math.max(o.outWidth, o.outHeight);
        if (side <= 0) throw new IOException("not a picture");
        o.inJustDecodeBounds = false;
        o.inSampleSize = Integer.highestOneBit(Math.max(1, side / LONG_SIDE));
        Bitmap b;
        try (InputStream in = getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
        if (b == null) throw new IOException("not a picture");
        int turn = 0;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            int e = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            turn = e == 6 ? 90 : e == 3 ? 180 : e == 8 ? 270 : 0;
        } catch (IOException ignored) { }
        String name = "P" + System.currentTimeMillis() + "_" + (int) (Math.random() * 1000) + ".jpg";
        save(turned(b, turn, Math.min(1f, (float) LONG_SIDE / Math.max(b.getWidth(), b.getHeight()))), store.photo(name));
        return name;
    }

    private static Bitmap turned(Bitmap b, int deg, float scale) {
        if (deg == 0 && scale == 1f) return b;
        Matrix m = new Matrix();
        m.postScale(scale, scale);
        m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static void save(Bitmap b, File f) throws IOException {
        File t = new File(f.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(t)) {
            if (!b.compress(Bitmap.CompressFormat.JPEG, 85, o)) throw new IOException("save");
        }
        if (!t.renameTo(f)) throw new IOException("save");
    }

    private void open(Intent i, int code) {
        try { startActivityForResult(i, code); }
        catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_camera, Toast.LENGTH_LONG).show();
            call("App.photos", new JSONArray());
        }
    }

    /** Only the page inside this app can call these: it loads no other page and nothing from the internet. */
    private final class Bridge {
        @JavascriptInterface public String info() {
            try { return new JSONObject().put("lang", Locale.getDefault().getLanguage()).put("dark", night()).put("version", version().versionName).toString(); }
            catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface public String query(String sql, String args) {
            try { return store.query(sql, args); } catch (Exception e) { return error(e); }
        }

        @JavascriptInterface public String batch(String json) {
            try { store.batch(json); return "{}"; } catch (Exception e) { return error(e); }
        }

        private String error(Exception e) {
            try { return new JSONObject().put("error", String.valueOf(e.getMessage())).toString(); }
            catch (Exception x) { return "{\"error\":\"\"}"; }
        }

        @JavascriptInterface public String photo(String name, int side) {
            try {
                File f = store.photo(name);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int big = Math.max(o.outWidth, o.outHeight);
                byte[] b;
                if (side <= 0 || big <= side) try (InputStream in = new java.io.FileInputStream(f)) { b = Store.readAll(in); }
                else {
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = Integer.highestOneBit(Math.max(1, big / side));
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    BitmapFactory.decodeFile(f.getPath(), o).compress(Bitmap.CompressFormat.JPEG, 80, out);
                    b = out.toByteArray();
                }
                return "data:image/jpeg;base64," + Base64.encodeToString(b, Base64.NO_WRAP);
            } catch (Exception | OutOfMemoryError e) { return ""; }
        }

        /** The list of box photos inside a family build, or an empty list in the public one. */
        @JavascriptInterface public String boxes() {
            try (InputStream in = getAssets().open("boxes/boxes.json")) { return new String(Store.readAll(in), StandardCharsets.UTF_8); }
            catch (IOException none) { return "{}"; }
        }

        /** Copies one box photo from the app into the photo folder. */
        @JavascriptInterface public boolean addBox(String name) {
            try {
                File f = store.photo(name), t = new File(f.getPath() + ".tmp");
                try (InputStream in = getAssets().open("boxes/" + name); OutputStream o = new FileOutputStream(t)) { Store.copy(in, o); }
                return t.renameTo(f);
            } catch (IOException | RuntimeException e) { return false; }
        }

        @JavascriptInterface public void deletePhoto(String name) { work.execute(() -> store.photo(name).delete()); }

        @JavascriptInterface public void camera() {
            runOnUiThread(() -> {
                Uri u = FileProvider.getUriForFile(MainActivity.this, "tn.family.healthpapers.files", shot());
                Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u)
                        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", u));
                open(i, CAMERA);
            });
        }

        @JavascriptInterface public void pick() {
            runOnUiThread(() -> open(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK));
        }

        /** Turns the photo for good. */
        @JavascriptInterface public void rotate(String name, int deg, int id) {
            work.execute(() -> {
                try {
                    File f = store.photo(name);
                    save(turned(BitmapFactory.decodeFile(f.getPath()), deg, 1f), f);
                    call("App.done", id, true);
                } catch (Exception | OutOfMemoryError e) { call("App.done", id, false); }
            });
        }

        /** Reads the text of a photo turned by deg, on this phone. Answers with [[word,x,y,width,height],...]. */
        @JavascriptInterface public void read(String name, int deg, int id) {
            work.execute(() -> {
                try {
                    Bitmap b = turned(BitmapFactory.decodeFile(store.photo(name).getPath()), deg, 1f);
                    if (reader == null) reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    int w = b.getWidth(), h = b.getHeight();
                    reader.process(InputImage.fromBitmap(b, 0)).addOnSuccessListener(t -> {
                        try {
                            JSONArray a = new JSONArray();
                            for (Text.TextBlock k : t.getTextBlocks()) for (Text.Line l : k.getLines()) for (Text.Element e : l.getElements()) {
                                Rect r = e.getBoundingBox();
                                if (r != null) a.put(new JSONArray().put(e.getText()).put(r.left).put(r.top).put(r.width()).put(r.height()));
                            }
                            call("App.done", id, new JSONObject().put("w", w).put("h", h).put("words", a));
                        } catch (Exception e) { call("App.done", id, null); }
                    }).addOnFailureListener(e -> call("App.done", id, null));
                } catch (Exception | OutOfMemoryError e) { call("App.done", id, null); }
            });
        }

        @JavascriptInterface public void print(String title) {
            runOnUiThread(() -> ((PrintManager) getSystemService(PRINT_SERVICE)).print(title, web.createPrintDocumentAdapter(title),
                    new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()));
        }

        /** Hands one PDF to the app the person chooses. */
        @JavascriptInterface public void share(String name, String base64) {
            work.execute(() -> {
                try {
                    if (!name.matches("[A-Za-z0-9_-]{1,60}\\.pdf")) return;
                    File d = new File(getCacheDir(), "share");
                    Store.wipe(d);
                    d.mkdirs();
                    File f = new File(d, name);
                    try (OutputStream o = new FileOutputStream(f)) { o.write(Base64.decode(base64, Base64.DEFAULT)); }
                    Uri u = FileProvider.getUriForFile(MainActivity.this, "tn.family.healthpapers.files", f);
                    Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    i.setClipData(ClipData.newRawUri("", u));
                    runOnUiThread(() -> { if (!isDestroyed()) startActivity(Intent.createChooser(i, null)); });
                } catch (IOException e) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show());
                }
            });
        }

        @JavascriptInterface public void export(String name) {
            runOnUiThread(() -> open(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, name), EXPORT));
        }

        @JavascriptInterface public void restore() {
            runOnUiThread(() -> open(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));
        }

        /** Looks for a new version. Answers with the offer, {} when there is none, or {error}. */
        @JavascriptInterface public void checkUpdate(int id) {
            net.execute(() -> {
                JSONObject r = new JSONObject();
                try {
                    Updater.Offer o = Updater.check(Updater.REPO, version().versionName, Build.SUPPORTED_ABIS);
                    offer = o;
                    if (o == null) Store.wipe(new File(getCacheDir(), "updates"));
                    else r.put("version", o.version).put("size", o.size).put("date", o.date).put("changes", o.changes);
                } catch (Exception e) {
                    try { r.put("error", e instanceof Updater.Problem ? ((Updater.Problem) e).code : 0); } catch (org.json.JSONException ignored) { }
                }
                call("App.done", id, r);
            });
        }

        /** Downloads the version that was offered, then opens Android's installer, which asks the person to confirm. */
        @JavascriptInterface public void getUpdate() {
            Updater.Offer o = offer;
            if (o == null) return;
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                call("App.update", "allow", 0, 0);
                runOnUiThread(() -> {
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                    catch (ActivityNotFoundException ignored) { }
                });
                return;
            }
            AtomicBoolean mine = new AtomicBoolean();
            stop.set(true);
            stop = mine;
            net.execute(() -> {
                try {
                    File d = new File(getCacheDir(), "updates"), f = new File(d, "health-papers-" + o.version + ".apk");
                    d.mkdirs();
                    File[] old = d.listFiles();
                    if (old != null) for (File x : old) if (!x.equals(f)) x.delete();
                    long[] told = {0};
                    Updater.download(o, f, mine, (done, total) -> {
                        long now = System.currentTimeMillis();
                        if (now - told[0] < 250 && done < total) return;
                        told[0] = now;
                        call("App.update", "down", done, total);
                    });
                    PackageInfo p = getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                    if (p == null || !p.packageName.equals(getPackageName()) || p.versionCode <= version().versionCode) {
                        f.delete();
                        throw new Updater.Problem("wrong", 0);
                    }
                    if (!mine.get()) runOnUiThread(() -> { if (!isDestroyed()) install(f); });
                } catch (Exception e) {
                    if (mine.get()) return;
                    call("App.update", e instanceof Updater.Problem ? e.getMessage() : "cut", e instanceof Updater.Problem ? ((Updater.Problem) e).code : 0, 0);
                }
            });
        }

        @JavascriptInterface public void stopUpdate() { stop.set(true); }

        @JavascriptInterface public void bars(boolean dark) { runOnUiThread(() -> MainActivity.this.bars(dark)); }
    }
}
