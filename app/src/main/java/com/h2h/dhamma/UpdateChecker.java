package com.h2h.dhamma;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// v12.95: in-app updater, copied from the 3D-number app's force-update
// system (his order 2026-11-06 ~23:35 +07 "3D appက update systemအတိုင်းပေါ့").
// On every Main launch the app asks GitHub for the latest PUBLISHED
// release of sudohlaingwin/dhamma-app; release tags are v<VERSIONCODE>
// (e.g. v1295) and the asset is the .apk. If the published tag is newer
// than the installed versionCode, a full-screen blocking dialog appears
// — no close button, back swallowed — with a real byte-based download
// (redirects followed, 20s with no bytes = stall, 3 attempts) and the
// system installer. Any failure fails OPEN: the app keeps working, no
// toast, no block. Draft releases are invisible to the checker, so a new
// build only reaches phones once its release is published (same draft
// rule as the 3D app: publish only on his "update လုပ်လိုက်").
// v13.10: the block is never a trap — after a failed download, a
// refused install permission, or a cancelled installer the dialog
// offers "ဒီဗားရှင်းနဲ့ပဲ ဆက်သုံးမယ်" (keep this version for this
// process; asked again on the next cold start).
public class UpdateChecker {
    public static final String REPO = "sudohlaingwin/dhamma-app";
    public static final String APK_NAME = "dhamma-update.apk";
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final int STALL_MS = 20000;
    private static final int MAX_ATTEMPTS = 3;

    private static boolean checkedThisProcess = false;
    private static boolean checkRunning = false;
    // v12.98: wall-clock of the last check start — onResume re-checks
    // at most once a minute (see onResume).
    private static long lastCheckAtMs = 0;
    // Pending-update state, kept across rotation (static, process-wide).
    private static String pendingUrl = null;
    private static String pendingName = null;
    // v13.10 (F3): the .apk asset's size from the release JSON, used
    // to verify a download is complete before it is ever installed.
    private static long pendingSize = -1;
    // v13.10 (F2): the tag the user skipped this process — the
    // once-a-minute onResume re-check must not re-block for it.
    // Cleared on the next cold start (statics reset), so the user
    // is asked again then.
    private static String skippedTag = null;
    private static boolean downloading = false;
    // v13.50 (F2): set by the skip handler so a stalled download ends promptly
    // instead of burning all 3 attempts after the user already bailed.
    private static volatile boolean downloadCancel = false;
    private static int lastProgress = -1;
    private static long lastPostAt = 0;
    // v15.40 (slice 1906): gate live-state motion — refreshBlockUi
    // tracks the gate's phase (0 idle, 1 downloading, 2 failed, 3
    // perm, 4 installed) and whether it has drawn once. The first
    // refresh adopts everything instantly (the window pour covers
    // the entrance); a PHASE change melts the status/button/sub
    // text, a percent tick inside the downloading phase writes at
    // once. Reset in dismissBlock, so a rotation re-show adopts
    // again instead of melting on top of the window pour.
    private static boolean blockUiKnown40 = false;
    private static int blockPhase40 = -1;
    private static File downloadedFile = null;
    private static boolean downloadFailed = false;
    // v13.89 (F5): true once fireInstaller actually launched the
    // system installer for the current pending update — the
    // onResume re-fire below must not re-open it after the user
    // cancelled it and came back. Reset per download cycle in
    // startDownload (a re-download in a second rotation gap
    // re-fires too); no reset in the skip handler — the skip clears
    // pendingUrl, so the re-fire branch is unreachable until the
    // next download cycle resets the flag anyway.
    private static boolean installerFired = false;
    private static boolean waitingForPermission = false;
    private static Dialog blockDialog = null;
    private static Activity blockActivity = null;
    private static TextView blockSub;
    private static TextView blockVersion;
    private static TextView blockStatus;
    private static Button blockBtn;
    private static Button blockSkip;
    private static ProgressBar blockBar;

    public static boolean isBlockVisible() {
        return blockDialog != null && blockDialog.isShowing();
    }

    // v13.10 (F5): dismiss the block and drop every view ref so a
    // rotation never leaks the old dialog's window (WindowLeaked) —
    // called from MainActivity.onDestroy; the next onCreate re-shows
    // the block from pendingUrl, so nothing is lost. Clears only the
    // dialog, never the pending-update state.
    public static void dismissBlock() {
        try {
            if (blockDialog != null) blockDialog.dismiss();
        } catch (Exception ignored) {}
        // v15.40 (slice 1906): cancel any in-flight gate text melt
        // before the refs are dropped, and reset the phase/known
        // state so the next gate session adopts on its first draw.
        Fx.cancelMeltText(blockStatus);
        Fx.cancelMeltText(blockBtn);
        Fx.cancelMeltText(blockSub);
        blockUiKnown40 = false;
        blockPhase40 = -1;
        blockDialog = null;
        blockActivity = null;
        blockSub = null;
        blockVersion = null;
        blockStatus = null;
        blockBtn = null;
        blockSkip = null;
        blockBar = null;
    }

    public static void check(final Activity activity) {
        if (pendingUrl != null) { showBlock(activity); return; }
        if (checkedThisProcess || checkRunning) return;
        checkedThisProcess = true;
        checkRunning = true;
        lastCheckAtMs = System.currentTimeMillis();
        final Context appCtx = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Latest found = fetchLatest();
                    if (found != null) {
                        int current = currentCode(appCtx);
                        int latest = parseCode(found.tag);
                        // v13.10 (F2): a version skipped this process
                        // never re-blocks until the next cold start
                        // (the statics reset) — the once-a-minute
                        // onResume re-check must not undo the skip.
                        if (current > 0 && latest > current
                                && !found.tag.equals(skippedTag)) {
                            pendingUrl = found.url;
                            pendingName = found.tag;
                            pendingSize = found.size;
                            final Activity a = activity;
                            a.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    // v13.50 (F4): isFinishing() is false for a config-change destroy —
                                    // a stale post used to run showBlock on the dead activity, whose
                                    // opening dismissBlock() killed the fresh dialog and left the offer
                                    // vanished until the next Main resume.
                                    if (!a.isFinishing() && !a.isDestroyed()) showBlock(a);
                                }
                            });
                        }
                    }
                } catch (Exception ignored) {
                    // fail open: offline / API down -> keep using the app
                } finally {
                    checkRunning = false;
                }
            }
        }).start();
    }

    // v13.79 (slice 1071): manual check for the Settings → About
    // "Check for updates" row. Unlike check() it is user-initiated,
    // so it bypasses the once-per-process gate and the 1-minute
    // onResume throttle, ignores a skip from this process (the user
    // explicitly asked to check), and ALWAYS answers: a newer
    // release opens the usual blocking dialog, up-to-date toasts
    // upd_latest, a failed fetch toasts upd_check_fail (fail-open
    // with feedback — the silent fail-open of check() would leave
    // a deliberate tap unanswered). A check already running just
    // toasts upd_checking instead of starting a second fetch.
    // Sets checkedThisProcess + lastCheckAtMs like check(), so the
    // auto path does not immediately re-run after a manual check.
    public static void checkManual(final Activity activity) {
        if (pendingUrl != null) { showBlock(activity); return; }
        if (checkRunning) {
            android.widget.Toast.makeText(activity, Lang.t(activity, "upd_checking"),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        checkedThisProcess = true;
        checkRunning = true;
        lastCheckAtMs = System.currentTimeMillis();
        android.widget.Toast.makeText(activity, Lang.t(activity, "upd_checking"),
                android.widget.Toast.LENGTH_SHORT).show();
        final Context appCtx = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Latest found = null;
                    try {
                        found = fetchLatest();
                    } catch (Exception ignored) {
                        found = null;
                    }
                    final Latest f = found;
                    if (f != null) {
                        int current = currentCode(appCtx);
                        int latest = parseCode(f.tag);
                        if (current > 0 && latest > current) {
                            pendingUrl = f.url;
                            pendingName = f.tag;
                            pendingSize = f.size;
                            final Activity a = activity;
                            a.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (!a.isFinishing() && !a.isDestroyed()) showBlock(a);
                                }
                            });
                            return;
                        }
                        final Activity a2 = activity;
                        a2.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (!a2.isFinishing() && !a2.isDestroyed())
                                    android.widget.Toast.makeText(a2, Lang.t(a2, "upd_latest"),
                                            android.widget.Toast.LENGTH_SHORT).show();
                            }
                        });
                    } else {
                        final Activity a3 = activity;
                        a3.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (!a3.isFinishing() && !a3.isDestroyed())
                                    android.widget.Toast.makeText(a3, Lang.t(a3, "upd_check_fail"),
                                            android.widget.Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                } finally {
                    checkRunning = false;
                }
            }
        }).start();
    }

    public static void onResume(Activity activity) {
        if (pendingUrl != null) {
            if (!isBlockVisible()) { showBlock(activity); return; }
            if (waitingForPermission && canInstall(activity)) {
                waitingForPermission = false;
                if (downloadedFile != null && downloadedFile.exists()) fireInstaller(activity);
                else refreshBlockUi(activity);
            } else {
                // v12.99: returning from a CANCELLED installer left the
                // update button dead — fireInstaller disables it with
                // the "upd_inst" text, and this branch did nothing when
                // waitingForPermission was false, so the button stayed
                // disabled until rotation or process death. Re-sync the
                // button: with the file downloaded it becomes tappable
                // again (tap re-fires the installer); mid-download it
                // shows progress; without permission it re-shows the
                // permission prompt. Same for a Settings return without
                // granting: refreshBlockUi re-shows that state too.
                // v13.89 (F5): a download that finished inside the
                // rotation gap never auto-opened the installer — its
                // completion post dropped (blockActivity was null
                // after the old onDestroy) and the re-shown dialog
                // reads "Opening installer…" for an installer that
                // is not opening. Re-fire once here: the file is
                // downloaded, the installer never fired (a
                // user-cancelled installer already set the flag, so
                // this never re-fires after a cancel), and we are
                // not mid-download, failed, or waiting on install
                // permission (that leg fires above). The v12.99
                // refresh still runs in the else for those cases.
                if (downloadedFile != null && downloadedFile.exists()
                        && !installerFired && !downloadFailed && !downloading) {
                    fireInstaller(activity);
                } else {
                    refreshBlockUi(activity);
                }
            }
            return;
        }
        // v12.98: the check used to run ONCE per process — if the app
        // was already open when a release was published, no Main resume
        // ever re-checked, so the update never appeared until the
        // process died (his v12.97 report 2026-11-07 ~11:40 +07: the
        // app was open since the v12.96 install, before v1297 was
        // published). Re-check on resume, at most once a minute.
        if (!checkRunning && System.currentTimeMillis() - lastCheckAtMs > 60000) {
            checkedThisProcess = false;
            check(activity);
        }
    }

    // v13.10 (F4): parse only the LEADING digits after one optional
    // 'v' — the old strip-all-digits turned "v1308-rc1" into 13081,
    // a false update prompt. A tag outside the v<code> convention
    // (e.g. "v13.07" -> 13) fails SAFE: never a false prompt.
    // v13.62 (F-940-1): also understand dotted tags — "v13.62"
    // is code 1362, not 13. A dotted release tag used to make the
    // update silently invisible forever (13 > 1357 is false, no
    // prompt, no log). Bare-code tags ("v1362") still parse the
    // same way; anything else falls back to the leading digits.
    private static int parseCode(String tag) {
        try {
            String t = tag == null ? "" : tag.trim();
            if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
            String[] dot = t.split("\\.");
            if (dot.length == 2) {
                int major = Integer.parseInt(dot[0]);
                int minor = Integer.parseInt(dot[1]);
                if (minor >= 0 && minor < 100) return major * 100 + minor;
            }
            int i = 0;
            while (i < t.length() && Character.isDigit(t.charAt(i))) i++;
            if (i == 0) return 0;
            return Integer.parseInt(t.substring(0, i));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int currentCode(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            if (Build.VERSION.SDK_INT >= 33) {
                return (int) pm.getPackageInfo(ctx.getPackageName(),
                        PackageManager.PackageInfoFlags.of(0)).getLongVersionCode();
            }
            return pm.getPackageInfo(ctx.getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
            return 0;
        }
    }

    // Returns the latest release's tag, .apk URL and asset size, or null.
    private static Latest fetchLatest() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API_URL).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "DhammaApp");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            InputStream in = c.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) sb.append(new String(buf, 0, n, "UTF-8"));
            in.close();
            JSONObject j = new JSONObject(sb.toString());
            String tag = j.optString("tag_name", "");
            String url = null;
            long size = -1;
            JSONArray assets = j.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String name = a.optString("name", "");
                    if (name.toLowerCase(java.util.Locale.US).endsWith(".apk")) {
                        url = a.optString("browser_download_url", null);
                        // v13.10 (F3): the asset's real size, for the
                        // download verification in startDownload.
                        size = a.optLong("size", -1);
                        break;
                    }
                }
            }
            if (tag.length() == 0 || url == null) return null;
            return new Latest(tag, url, size);
        } catch (Exception ignored) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static class Latest {
        final String tag;
        final String url;
        final long size;
        Latest(String tag, String url, long size) {
            this.tag = tag;
            this.url = url;
            this.size = size;
        }
    }

    private static void showBlock(final Activity activity) {
        // v13.10 (F5): dismissBlock() also nulls the view refs.
        dismissBlock();
        blockDialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        // v15.30 (slice 1818): the blocking update gate enters/
        // exits with the app's own dialog motion — every
        // AlertDialog got dlg_in/dlg_out through the
        // DhammaAlertDialog theme (slice 1811), but this gate is
        // a plain android.app.Dialog on the platform fullscreen
        // theme, so 1811's own note names it as untouched and it
        // still snaps in with no motion at all. The window takes
        // the SAME DhammaDialogAnimation style the AlertDialogs
        // use (250ms fade + 0.96->1 in, 200ms fade + 1->0.98
        // out): the whole black screen pours in instead of
        // appearing in one frame, and dismissBlock's dismiss()
        // plays the exit the same way — no new resource, no
        // theme change, no behaviour change. Set before show()
        // below; the Window exists from the constructor,
        // null-guarded per the v13.44 hygiene (a missing window
        // leaves the gate exactly as before instead of crashing
        // the update offer).
        android.view.Window blockWindow = blockDialog.getWindow();
        if (blockWindow != null) blockWindow.setWindowAnimations(R.style.DhammaDialogAnimation);
        blockDialog.setCancelable(false);
        blockDialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface d, int keyCode, KeyEvent e) {
                return keyCode == KeyEvent.KEYCODE_BACK; // swallow back: update first
            }
        });
        blockDialog.setContentView(R.layout.update_block);
        blockSub = (TextView) blockDialog.findViewById(R.id.updSub);
        blockVersion = (TextView) blockDialog.findViewById(R.id.updVersion);
        blockStatus = (TextView) blockDialog.findViewById(R.id.updStatus);
        blockBtn = (Button) blockDialog.findViewById(R.id.updBtn);
        blockBar = (ProgressBar) blockDialog.findViewById(R.id.updBar);
        // v13.10 (F2): the escape hatch — hidden until the update is
        // actually stuck (refreshBlockUi shows it), so the blocking
        // update still comes first.
        // v13.44: UpdateChecker blocking-dialog guards (M9/F5 class, same as
        // Main v13.32, Settings v13.34, Talks v13.36, Downloaded v13.37,
        // DlAdapter v13.38, Room onCreate v13.39, nowPlaying v13.40, clocks
        // v13.41, seekBar v13.42, TalkAdapter v13.43) — every bare deref in
        // showBlock is now null-guarded: a renamed or missing updSkip /
        // updTitle / updSub / updVersion / updBtn id leaves that piece
        // unwritten or unwired instead of exiting the app at the exact
        // moment a new version is offered. The dialog still shows with
        // whatever views exist (update button works if present, skip
        // works if present); refreshBlockUi's entry guard already
        // no-ops when any of its five views is missing. All ids exist
        // in update_block.xml today, so no live behaviour changes.
        blockSkip = (Button) blockDialog.findViewById(R.id.updSkip);
        if (blockSkip != null) {
            // v16.65 (slice 2963, D5): the skip escape
            // hatch answers the finger too -- Fx.press
            // squash like its update-button sibling
            // (v16.63 D5); press returns false so the
            // click is untouched.
            Fx.press(blockSkip);
            blockSkip.setText(Lang.t(activity, "upd_skip"));
            blockSkip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v13.10 (F2): the escape hatch. The user keeps
                    // this version for the rest of this process —
                    // skippedTag stops the once-a-minute onResume
                    // re-check from re-blocking, and the next cold
                    // start (statics reset) asks again. Never deletes
                    // the downloaded file. v13.50 (F2): stop the
                    // download thread as well as the dialog — the
                    // completion block leaves no stale failure behind.
                    downloadCancel = true;
                    Fx.tap(activity);
                    skippedTag = pendingName;
                    pendingUrl = null;
                    pendingName = null;
                    pendingSize = -1;
                    downloadedFile = null;
                    downloadFailed = false;
                    waitingForPermission = false;
                    dismissBlock();
                }
            });
        }
        TextView title = (TextView) blockDialog.findViewById(R.id.updTitle);
        if (title != null) title.setText(Lang.t(activity, "upd_title"));
        if (blockSub != null) blockSub.setText(Lang.t(activity, "upd_sub"));
        // v13.50 (F1): show the release asset's real size next to the tag
        // ("v1349 (≈ 6.0 MB)", the talk gate's exact "≈ %.1f MB" shape) —
        // the ~6 MB update used to start on mobile data with no size shown,
        // so the tap was never informed consent under the app's own
        // data-saver rule. Size unknown (-1) shows the bare tag, as before.
        if (blockVersion != null) {
            String v = pendingName == null ? "" : pendingName;
            if (pendingSize > 0)
                v += String.format(java.util.Locale.US, " (≈ %.1f MB)", pendingSize / 1048576.0);
            blockVersion.setText(v);
        }
        if (blockBtn != null) {
            // v16.63 (slice 2943, D5): the update gate's
            // button answers the finger -- Fx.press squash
            // like every app surface (its click already
            // tap-blips); press returns false so the click
            // is untouched, and a disabled button never
            // receives the touch, so no squash mid-download.
            Fx.press(blockBtn);
            blockBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Fx.tap(activity);
                    if (downloading) return;
                    if (downloadFailed) {
                        downloadFailed = false;
                        downloadedFile = null;
                        startDownload(activity);
                        return;
                    }
                    if (downloadedFile != null && downloadedFile.exists()) {
                        fireInstaller(activity);
                        return;
                    }
                    if (!canInstall(activity)) {
                        waitingForPermission = true;
                        try {
                            Intent it = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(it);
                        } catch (Exception ignored) {}
                        refreshBlockUi(activity);
                        return;
                    }
                    startDownload(activity);
                }
            });
        }
        blockActivity = activity;
        refreshBlockUi(activity);
        try {
            blockDialog.show();
        } catch (Exception ignored) {}
    }

    private static boolean canInstall(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Exception ignored) {
            return true;
        }
    }

    private static void startDownload(final Activity activity) {
        if (downloading) return;
        downloading = true;
        downloadCancel = false;
        downloadFailed = false;
        lastProgress = -1;
        downloadedFile = null;
        // v13.89 (F5): a re-download in a second rotation gap must
        // re-fire too — without this the flag stays true from the
        // previous cycle (the size-mismatch retry path) and the
        // second gap would lose its auto-fire all over again.
        installerFired = false;
        refreshBlockUi(activity);
        final Context appCtx = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                // v13.10 (F1): the whole body is guarded — a null
                // external dir used to throw before `downloading`
                // was cleared, leaving the button dead forever.
                // v13.10 (F3): each attempt also verifies the file
                // against the release asset's size, so a truncated
                // chunked body (no Content-Length) retries instead
                // of becoming a corrupt "downloaded" file.
                boolean ok = false;
                File out = null;
                try {
                    File dir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) dir = appCtx.getFilesDir(); // unmounted / shared storage
                    if (dir == null) throw new IllegalStateException("no storage dir");
                    out = new File(dir, APK_NAME);
                    for (int attempt = 1; attempt <= MAX_ATTEMPTS && !ok && !downloadCancel; attempt++) {
                        try {
                            // v19.11 cleanup: single-caller download helper inlined
                            // here (one attempt; read timeout = stall window,
                            // caller retries) — behaviour unchanged.
                            boolean dlOk11 = false;
                            dlOnce11: {
                            HttpURLConnection c = null;
                            InputStream in = null;
                            FileOutputStream fos = null;
                            try {
                                String cur = pendingUrl;
                                for (int hops = 0; hops < 5; hops++) {
                                    c = (HttpURLConnection) new URL(cur).openConnection();
                                    c.setConnectTimeout(10000);
                                    c.setReadTimeout(STALL_MS);
                                    c.setInstanceFollowRedirects(false);
                                    c.setRequestProperty("User-Agent", "DhammaApp");
                                    int code = c.getResponseCode();
                                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                                        String loc = c.getHeaderField("Location");
                                        c.disconnect();
                                        c = null;
                                        if (loc == null) { dlOk11 = false; break dlOnce11; }
                                        // v13.19 (F11): a relative Location ("/x.apk") is
                                        // not a URL — resolve it against the current URL
                                        // instead of dying on every attempt.
                                        try {
                                            cur = new URL(new URL(cur), loc).toString();
                                        } catch (Exception ignored) {
                                            dlOk11 = false; break dlOnce11;
                                        }
                                        continue;
                                    }
                                    if (code != 200) { dlOk11 = false; break dlOnce11; }
                                    break;
                                }
                                if (c == null) { dlOk11 = false; break dlOnce11; }
                                long total = c.getContentLengthLong();
                                in = c.getInputStream();
                                fos = new FileOutputStream(out);
                                byte[] buf = new byte[8192];
                                long done = 0;
                                int n;
                                while (!downloadCancel && (n = in.read(buf)) != -1) {
                                    fos.write(buf, 0, n);
                                    done += n;
                                    // v13.19 (F14): when the server hides Content-Length
                                    // (chunked body) the bar used to sit at 0% for the
                                    // whole download — post from the release asset's known
                                    // size (pendingSize, v13.10 F3) instead, capped at 99%
                                    // until the caller verifies the finished file.
                                    if (total > 0) postProgress((int) (done * 100 / total));
                                    else if (pendingSize > 0)
                                        postProgress(Math.min(99, (int) (done * 100 / pendingSize)));
                                }
                                fos.getFD().sync();
                                // v13.19 (F7): an empty chunked body (done == 0, no length)
                                // used to count as a success — it is not a download.
                                dlOk11 = total <= 0 ? done > 0 : done == total;
                            } finally {
                                try { if (fos != null) fos.close(); } catch (Exception ignored) {}
                                try { if (in != null) in.close(); } catch (Exception ignored) {}
                                if (c != null) c.disconnect();
                            }
                            }
                            ok = dlOk11
                                    && (pendingSize <= 0 || out.length() == pendingSize);
                        } catch (Exception ignored) {
                            ok = false;
                        }
                        if (!ok && !downloadCancel && attempt < MAX_ATTEMPTS) {
                            try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                        }
                    }
                    // v13.19 (F10): after the final failed attempt no
                    // half-written file stays in Downloads — the next
                    // attempt (or skip) starts from a clean slate.
                    if (!ok && out != null) out.delete();
                } catch (Throwable t) {
                    ok = false;
                } finally {
                    downloading = false;
                }
                // v13.50 (F2): a skip during the download leaves no stale state
                // behind — the thread just ends (the partial file is already
                // deleted above) instead of marking the next dialog's button
                // with a failure nobody saw.
                if (downloadCancel) {
                    // skipped mid-download: nothing to show, nothing failed
                } else if (ok) {
                    downloadedFile = out;
                    postToUi(new Runnable() {
                        @Override public void run() {
                            Activity a = blockActivity;
                            if (a != null && !a.isFinishing()) fireInstaller(a);
                        }
                    });
                } else {
                    downloadFailed = true;
                    postToUi(new Runnable() {
                        @Override public void run() {
                            Activity a = blockActivity;
                            if (a != null && !a.isFinishing()) refreshBlockUi(a);
                        }
                    });
                }
            }
        }).start();
    }

    private static void postProgress(final int p) {
        long now = System.currentTimeMillis();
        if (p == lastProgress) return;
        if (now - lastPostAt < 150 && p < 100) return; // ~4-6 posts/sec, like the 3D updater
        lastProgress = p;
        lastPostAt = now;
        postToUi(new Runnable() {
            @Override public void run() {
                Activity a = blockActivity;
                if (a != null && !a.isFinishing()) refreshBlockUi(a);
            }
        });
    }

    private static void postToUi(Runnable r) {
        Activity a = blockActivity;
        if (a != null) {
            try { a.runOnUiThread(r); } catch (Exception ignored) {}
        }
    }

    // v13.50 (F3): the file fireInstaller size-verified, for ApkProvider —
    // the installer must receive exactly this file, never a stale same-name
    // file from the external dir.
    static File installerFile() {
        return downloadedFile;
    }

    private static void fireInstaller(Activity activity) {
        try {
            File f = downloadedFile;
            if (f == null || !f.exists() || f.length() == 0) {
                downloadFailed = true;
                downloadedFile = null;
                refreshBlockUi(activity);
                return;
            }
            // v13.10 (F3): never fire the installer on a file whose
            // size no longer matches the release asset — a truncated
            // file used to loop the installer forever. Drop the bad
            // file and offer a re-download instead.
            if (pendingSize > 0 && f.length() != pendingSize) {
                downloadFailed = true;
                downloadedFile = null;
                try { f.delete(); } catch (Exception ignored) {}
                refreshBlockUi(activity);
                return;
            }
            Uri uri = Uri.parse("content://com.h2h.dhamma.apkprovider/" + APK_NAME);
            Intent it = new Intent(Intent.ACTION_VIEW);
            it.setDataAndType(uri, "application/vnd.android.package-archive");
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(it);
            // v13.89 (F5): the installer actually launched — the
            // onResume re-fire below must not re-open it after the
            // user cancels and comes back. Set only on a successful
            // start: a throw jumps to the catch, which marks the
            // download failed and drops the file.
            installerFired = true;
            if (blockStatus != null) blockStatus.setText(Lang.t(activity, "upd_inst"));
            if (blockBtn != null) {
                blockBtn.setEnabled(false);
                blockBtn.setText(Lang.t(activity, "upd_inst"));
            }
        } catch (Exception ignored) {
            downloadFailed = true;
            downloadedFile = null;
            refreshBlockUi(activity);
        }
    }

    // v15.40 (slice 1906): gate text writer — melt on a phase
    // change, adopt at once on a percent tick or the first draw.
    private static void setGateText40(android.widget.TextView v, String want, boolean phaseChanged40) {
        if (v == null) return;
        if (phaseChanged40) Fx.meltText(v, want);
        else v.setText(want);
    }

    // v15.40 (slice 1906): the progress bar's first appearance
    // fades in (250ms) once the gate has drawn; the first draw
    // adopts. A later refresh finds it already VISIBLE and does
    // nothing, so the 4-6 progress posts/sec never re-fade it.
    private static void showGateBar40() {
        if (blockBar == null) return;
        if (blockBar.getVisibility() != android.view.View.VISIBLE) {
            blockBar.setVisibility(android.view.View.VISIBLE);
            if (blockUiKnown40) Fx.fadeIn(blockBar, 250);
        }
    }

    // v15.40 (slice 1906): the skip escape's first appearance
    // fades in (250ms) once the gate has drawn; the first draw
    // adopts. Already VISIBLE on later refreshes, so no re-fade
    // on progress ticks. Vanish never happens inside one gate
    // session (the idle branch below is the only GONE writer).
    private static void showGateSkip40() {
        if (blockSkip == null) return;
        if (blockSkip.getVisibility() != android.view.View.VISIBLE) {
            blockSkip.setVisibility(android.view.View.VISIBLE);
            if (blockUiKnown40) Fx.fadeIn(blockSkip, 250);
        }
    }

    private static void refreshBlockUi(Activity activity) {
        if (blockSub == null || blockBtn == null || blockSkip == null
                || blockBar == null || blockStatus == null) return;
        // v15.40 (slice 1906): phase + known. The first refresh
        // (showBlock, before show()) adopts everything — the
        // window pour (v15.30) covers the entrance. A later phase
        // change melts the texts; percent ticks inside the
        // downloading phase write at once (v14.95: melting a
        // ticking value would flicker).
        int phase40 = downloading ? 1 : downloadFailed ? 2 : waitingForPermission ? 3
                : (downloadedFile != null && downloadedFile.exists()) ? 4 : 0;
        boolean phaseChanged40 = blockUiKnown40 && phase40 != blockPhase40;
        if (downloading) {
            setGateText40(blockSub, Lang.t(activity, "upd_sub"), phaseChanged40);
            int p = lastProgress < 0 ? 0 : lastProgress;
            showGateBar40();
            // v15.40 (slice 1906): animated progress — the bar
            // glides between the ~4-6 posts/sec instead of
            // stepping per chunk (setProgress(p, true), API 24+,
            // minSdk 24).
            blockBar.setProgress(p, true);
            String dl40 = Lang.t(activity, "upd_dl") + " " + p + "%";
            setGateText40(blockStatus, dl40, phaseChanged40);
            blockBtn.setEnabled(false);
            setGateText40(blockBtn, dl40, phaseChanged40);
            // v13.50 (F2): the escape stays available while downloading — a
            // stalled download IS stuck, so the v13.10 rationale ("the escape
            // appears only once the update is actually stuck") now covers it.
            // the skip handler cancels the download as well as dismissing.
            showGateSkip40();
        } else if (downloadFailed) {
            showGateBar40();
            blockBar.setProgress(0, true);
            setGateText40(blockStatus, Lang.t(activity, "upd_fail"), phaseChanged40);
            blockBtn.setEnabled(true);
            setGateText40(blockBtn, Lang.t(activity, "upd_fail"), phaseChanged40);
            showGateSkip40();
        } else if (waitingForPermission) {
            blockBar.setVisibility(View.INVISIBLE);
            setGateText40(blockSub, Lang.t(activity, "upd_perm_sub"), phaseChanged40);
            setGateText40(blockStatus, Lang.t(activity, "upd_perm"), phaseChanged40);
            blockBtn.setEnabled(true);
            setGateText40(blockBtn, Lang.t(activity, "upd_perm"), phaseChanged40);
            showGateSkip40();
        } else if (downloadedFile != null && downloadedFile.exists()) {
            showGateBar40();
            blockBar.setProgress(100, true);
            setGateText40(blockStatus, Lang.t(activity, "upd_inst"), phaseChanged40);
            blockBtn.setEnabled(true);
            setGateText40(blockBtn, Lang.t(activity, "upd_inst"), phaseChanged40);
            // v13.10 (F2): the installer already opened once and the
            // user came back — the escape is available here too.
            showGateSkip40();
        } else {
            blockBar.setVisibility(View.INVISIBLE);
            setGateText40(blockSub, Lang.t(activity, "upd_sub"), phaseChanged40);
            setGateText40(blockStatus, "", phaseChanged40);
            blockBtn.setEnabled(true);
            setGateText40(blockBtn, Lang.t(activity, "upd_btn"), phaseChanged40);
            // v13.10 (F2): the update must be tried once before the
            // escape appears — the blocking update still comes first.
            blockSkip.setVisibility(View.GONE);
        }
        blockUiKnown40 = true;
        blockPhase40 = phase40;
    }
}
