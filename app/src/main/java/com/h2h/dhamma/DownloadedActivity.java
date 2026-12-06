package com.h2h.dhamma;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * v1.15: offline library — lists the .mp3 files the app downloaded into
 * Downloads/Dhamma and plays them through the existing AudioService, so
 * downloaded talks work with no internet and keep background playback.
 */
public class DownloadedActivity extends Activity {

    private static class Entry {
        File file;
        String title;
        // v11.89: size + date captured at scan time — getView used to stat() every
        // row on every bind and the 1s tick re-statted the playing row every second,
        // for values already known here (the footer sums them, the sort uses them).
        long len;
        long mod;
        Entry(File f) {
            file = f;
            len = f.length();
            mod = f.lastModified();
            String n = f.getName();
            if (n.toLowerCase().endsWith(".mp3")) n = n.substring(0, n.length() - 4);
            // v1.48: downloaded filenames are URL basenames, so a talk
            // used to show as "Mogok%20Sayadaw..." — decode %XX (a
            // literal '+' is kept as '+' instead of becoming a space).
            try { n = java.net.URLDecoder.decode(n.replace("+", "%2B"), "UTF-8"); }
            catch (Exception ignored) {}
            title = n.replace('_', ' ').replace('-', ' ').trim();
            // v1.90: a collision-suffixed download (see RoomActivity's
            // downloadFileNameFor, "01_9f3c2a1b.mp3") reads as its
            // plain talk name here — the hash is a storage detail,
            // and the date/size beside the row already tells two
            // same-named files apart. Only an exact trailing
            // _8-hex-hex suffix is stripped, so a real title ending
            // that way is the one rare casualty.
            title = title.replaceAll(" [0-9a-f]{8}$", "");
            if (title.length() == 0) title = f.getName();
        }
    }

    private List<Entry> entries = new ArrayList<Entry>();
    private List<Entry> shownDl = new ArrayList<Entry>();
    private String dlQuery = "";
    // v2.03: row-bind cache — getView used to read SharedPreferences
    // (isNight + fontSize) for every row on every scroll bind.
    // applyTheme() already runs on create and on return and rebinds,
    // so cache here; defaults are the normal-font day values.
    private boolean cachedDlNight = false;
    private int cachedDlFont = 1;
    // v11.45: cached UI language for the return dip, mirroring Main
    // v3.84 / Room v3.86 — null until applyTheme first runs, so a
    // first onResume never dips; see the onResume block below.
    private String cachedDlLang = null;
    // v2.02: the empty view's original "no downloads yet" text,
    // captured on first use — the filtered-empty word below
    // overwrites it, and it must come back when the filter clears.
    private String origEmptyText = null;
    private ListView dlListView;
    // v15.57 (slice 2002): jump-to-playing-file button state — the cached shelf + display indices of the live file (the 1994 Talks shape, restated for the library's two views: shelf order vs shown order differ under sort, and the queue-only view has no shelf row at all) and the change gate that keeps steady scrolls from re-touching the button.
    private android.view.View dlPlayingBtn = null;
    private int dlPlayingShelfIdx = -1;
    private int dlPlayingDisplayIdx = -1;
    private boolean dlPlayingShown = false;
    // v15.58 (slice 2007): "Jump to the first unheard file"
    // — the floating gold ↓ stacked above the ▶; dlUnheardShown
    // is the last-painted state for the painter's change gate,
    // and dlUnheardTargetIdx is the cached DISPLAY position of
    // the first unheard file (recomputed on rebuild / mark /
    // sounding change, never on scroll — the 2002 pattern
    // with a display cache, so a fling never pays a mark-
    // cache scan per scroll event).
    private android.view.View dlUnheardBtn = null;
    private boolean dlUnheardShown = false;
    private int dlUnheardTargetIdx = -1;
    // v15.57 (slice 2003): back-to-top button state — the button + the change gate that keeps steady scrolls from re-touching it (the 1940 Talks shape; the gate is the only state — the show rule is ScrollTop.visible, no cached target).
    private android.view.View dlTopBtn = null;
    private boolean dlTopShown = false;
    // v15.47 (slice 1950): Downloaded row swipe — the live drag
    // state. The card is what translates (cardInner); the row is
    // what getView must not reset mid-drag; the entry/path are the
    // DOWN-time row (a rebind can move rows under a held finger,
    // the commit acts on the DOWN row, never a re-resolved one).
    private android.view.View dlSwipeCard50 = null;
    private android.view.View dlSwipeRow50 = null;
    private float dlSwipeDownX50 = 0f;
    private float dlSwipeDownY50 = 0f;
    private boolean dlSwipeArmed50 = false;
    private int dlSwipeDir50 = 0;
    private Entry dlSwipeEntry50 = null;
    private String dlSwipePath50 = null;
    private boolean dlSwipeLeftOk50 = false;
    private boolean dlSwipeRightOk50 = false;
    private int dlSwipeSlop50 = -1;
    private android.animation.ValueAnimator dlSwipeSettle50 = null;
    // v16.51 (slice 2826, D5): pull-to-refresh state -- the Talks
    // v15.34 header twin for the library, the last list without
    // the gesture (Main v16.13, Talks v15.34). The header views,
    // the finger tracking, the armed/refreshing flags and the one
    // height animator (settle + collapse share it, identity-
    // guarded like the Talks pullHeightAnim).
    private View dlPullHeader2826;
    private android.widget.ProgressBar dlPullSpinner2826;
    private TextView dlPullLabel2826;
    private float dlPullStartY2826 = -1f;
    private float dlPullLastY2826 = -1f;
    private boolean dlPullTracking2826 = false;
    private boolean dlPullArmed2826 = false;
    private boolean dlPullRefreshing2826 = false;
    private android.animation.ValueAnimator dlPullHeightAnim2826;
    // v1.55: scroll position to restore once after a rotation (the
    // search text survived since v1.51, the scroll did not).
    private int savedDlScroll = -1;
    private DlAdapter adapter;
    // v4.28: favourites-only shelf filter — the mirror of Main's
    // v4.19 grid filter. The library gained ★ row marks in v4.24
    // but no way to view only ★ talks, so a listener with many
    // downloads scrolled the whole shelf to find them. v13.75:
    // the chips below (dlFilterRow) now show the same three modes
    // directly; the search long-press cycle stays as the gesture.
    // v4.95: library filter views — the chooser gained filter
    // views in v4.94 (★ only / unlistened only) but the library
    // still had only its ★ toggle (v4.28), so a listener working
    // through downloads had no way to view just the talks not
    // heard yet. dlFilterMode 0 = all, 1 = ★ only, 2 =
    // unlistened only (a file whose name is not in the v4.24
    // libListenedFiles cache, i.e. its URL is not in
    // playedTalks — the same rule the chooser's mode 2 uses).
    // v16.19 (slice 2470) adds 3 = listened only — the exact
    // complement of mode 2 over the same libListenedFiles cache,
    // so the chip count can never disagree with the New chip.
    // The long-press gesture cycles 0 -> 1 -> 2 -> 3 -> 0; every other
    // consumer (search, sort, Play All, Random, Next/Prev) reads
    // shownDl, so they follow the filter with no further change.
    private int dlFilterMode = 0;

    // v13.75 (slice 1066): visible library filter chips — the four
    // TextViews of dlFilterRow, painted by refreshDlFilterChips.
    // v16.19 (slice 2470): the fourth chip is the Listened filter
    // (mode 3) — same shape as its siblings, wired below.
    // Null until onCreate wires them (applyTheme and the first
    // loadList both run before that point, so every painter
    // null-guards).
    // v16.70 (slice 3013, D4): first-paint gate for the
    // chip count melts -- false until paintDlFilterChips
    // has run once, so the layout's bare labels snap to
    // their counted form on create instead of dipping.

    // v15.45 (slice 1938): empty-library Browse button — null
    // until onCreate wires it; refreshDlEmptyCta re-finds it
    // if null, like the chip painters null-guard. dlBrowseShown
    // is the change gate: only a real show/hide flip touches
    // the view, so steady reloads stay free.
    private android.widget.Button dlBrowseBtn = null;
    private boolean dlBrowseShown = false;

    // v4.95: true when every shelf file is fully listened — the
    // loadList guard and the cycle toast share it, so a mode-2
    // view with nothing to show falls back / says so instead of
    // sitting on a blank shelf. Files with no dlMap entry are in
    // neither mark set and count as unlistened, like a chooser
    // URL absent from playedTalks.
    private boolean allDlListened() {
        if (entries.isEmpty()) return false;
        for (Entry e : entries)
            if (!libListenedFiles.contains(e.file.getName())) return false;
        return true;
    }
    // v4.24: per-load mark cache for the library rows — the filenames
    // whose talk is a favourite (★) or fully listened (✓), plus the
    // one file carrying a saved resume position. Built once per
    // loadList from the Room's dlMap reverse lookup + favTalks /
    // playedTalks sets, so getView never parses JSON per row (the
    // v1.57 per-bind cost class) and the playing-row in-place clock
    // keeps overwriting only the subtitle, never the title marks.
    // v14.80 (slice 1738): the Downloaded twin of the Room v14.78 /
    // Talks v14.79 fix — READ and BANK the fav set in canonical
    // form. Every dlMap planter banks canonical https now (v13.67/
    // v13.71), but a file downloaded by the delivered v13.57 build
    // from an http-spelled talk keeps its legacy http dlMap key
    // forever (the v13.66 migration does NOT migrate dlMap keys),
    // and favTalks itself holds canonical https (toggle v13.65 +
    // migration v13.66). So a raw read of a dlMap key misses — the
    // lib resume strip lost its ★, the "favourite shown" menu
    // offered a star for an already-starred file, un-star said
    // "not in favourites" while the ★ stayed, and a star banked
    // raw from the menu evaporated on the next loadList (the row
    // cache above reads canonical). The lib strip's stream leg
    // (rSavedUrl) and both lastUrl reads stay raw BY DESIGN:
    // lastPosUrl/lastUrl are banked canonical at every write site
    // (+ the v13.66 migration), and the path leg is handled by
    // the single-claimant branch below. The tick snapshots
    // (dlMarkFav45/dlMarkPlayed45) stay raw copies: the 1s tick
    // .equals-compares stored-vs-stored, never a membership read.
    // v14.85 (slice 1743): the played twin of the v14.80 fav fix —
    // READ and BANK the played set in canonical form too. The
    // end block and the five mark/un-mark verbs below banked the
    // raw dlMap key, so a file downloaded by the delivered v13.57
    // build from an http-spelled talk planted a legacy http row
    // in playedTalks (the v13.66 migration heals playedTalks rows
    // in place, but only rows already stored — a raw bank after
    // the migration stays http). The row cache above reads
    // canonical, so the ✓ evaporated on the next loadList; the
    // Talks chooser (v14.84) and Room drawer (v14.83) read
    // canonical too, so the ✓ never showed there either; and the
    // un-mark verbs could not clear a canonical mark at all
    // (their raw remove missed it) while the mark verbs re-offered
    // an already-marked file. The AudioService library-file leg
    // (markPlayedForCurrent, key = hit) still banks raw — its
    // slice follows, one activity per slice. The tick snapshots
    // above stay raw copies for the same stored-vs-stored reason.
    private java.util.Set<String> libFavFiles = new java.util.HashSet<String>();
    private java.util.Set<String> libListenedFiles = new java.util.HashSet<String>();
    // v15.42 (slice 1923): newly-downloaded talks — the
    // absolute paths in this scan that were not in the saved
    // seen-set (TalkListCache.diffDlNew), i.e. files that
    // landed since the last Downloaded visit. Recomputed in
    // refreshLibMarkCache below, so every loadList (open,
    // live arrival, delete, filter change) refreshes it with
    // the other mark caches, and the 1s tick rebinds only, so
    // the set is stable across ticks. Empty on a first visit
    // (no saved seen-set yet) and on a failed load (the old
    // set survives — refreshLibMarkCache never clears it
    // except by recomputing from a fresh scan).
    private java.util.Set<String> dlNewFiles = new java.util.HashSet<String>();
    // v7.45: tick snapshots of the fav/played URL sets behind the
    // mark cache above (null = not yet adopted). The cache is
    // rebuilt only on loadList, while the 1s tick rebinds only
    // playing state, so a favourite toggled on this screen's own
    // strip (v4.75 syncs the strip only, never the cache) or on
    // the notification card while the library sat foreground
    // (the shade never pauses it, so no return-refresh fires)
    // left shelf rows showing the old star until the next load.
    // The tick compares cheap set copies each second and
    // rebuilds + rebinds only on a real change, so steady
    // ticks still never touch the adapter.
    private java.util.Set<String> dlMarkFav45 = null;
    private java.util.Set<String> dlMarkPlayed45 = null;
    private String libResumePath = null;
    private int libResumeMs = 0;
    // v10.09: download-complete listener fields (Main v10.08 /
    // Talks v10.07 / Room v4.05 pattern) — the library is the last
    // playback screen without one. Card-only hook: the in-app
    // surfaces are already live while foreground (v4.00 dir
    // signature reloads the list on a landed file, v4.27 progress
    // scan refreshes the footer, strip ticks every second), and
    // onResume already reloads + refreshes the card — so this
    // receiver sends NOTHING in-app and never calls loadList.
    private android.content.BroadcastReceiver libDlCompleteReceiver = null;
    private boolean libDlCompleteRegistered = false;
    // v5.35: per-talk resume spots for every shelf file (path -> ms),
    // built once per load in refreshLibMarkCache below, so getView
    // never parses prefs/JSON per row (the v2.03 cost class).
    private java.util.Map<String, Integer> libResumeMap =
            new java.util.HashMap<String, Integer>();
    // v16.00 (slice 2266): identityUrl -> shelf path for the
    // Continue row — built once per load in refreshLibMarkCache
    // below, beside libResumeMap, from the same dlMap reverse
    // lookup (fileToUrl), so the pick never parses prefs/JSON
    // per tick. Single-claim files only (the v8.43 rule — a
    // dual-claimed file earns no reverse lookup, like no
    // stream-form resume); a talk downloaded twice under two
    // names maps to the last entry in entries order.
    private java.util.Map<String, String> libUrlToPath =
            new java.util.HashMap<String, String>();
    // v13.97 (slice 1092): per-file total durations (path -> ms),
    // built once per load in refreshLibMarkCache below, same shape
    // as libResumeMap — path form first, stream form via the dlMap
    // reverse lookup — so getView paints the hairline from two map
    // lookups, never prefs per row.
    private java.util.Map<String, Integer> libDurMap =
            new java.util.HashMap<String, Integer>();
    // v5.47: per-load sayadaw-name cache for the library rows —
    // filename -> recorded sayadaw from the v5.45 dlSayadaw map
    // (via the dlMap reverse lookup already built here), so
    // getView and the playing-row tick never parse JSON per row
    // (the v1.57/v2.03 cost class). A file with no record
    // simply has no entry, and its row keeps today's subtitle
    // exactly — never a guessed name.
    private java.util.Map<String, String> libSayadawMap =
            new java.util.HashMap<String, String>();
    // v17.12 (slice 3237, D2): bookmark counts by shelf
    // filename for the library rows -- built once per load
    // in refreshLibMarkCache beside libSayadawMap, from
    // Prefs.bookmarkCountsByIdentity (the Settings-total
    // dedup): the stream identity via the dlMap reverse
    // (single-claim only, the v8.43 rule) plus any
    // unresolved path-form count under the file's own
    // path. getView reads this map only, never prefs.
    private java.util.Map<String, Integer> libBmCount3237 =
            new java.util.HashMap<String, Integer>();
    // v17.13 (slice 3242, D2): playlist list-counts by shelf
    // filename for the library rows -- built once per load
    // in refreshLibMarkCache beside libBmCount3237, from
    // Prefs.playlistCountsByIdentity: the stream identity
    // via the dlMap reverse (single-claim only, the v8.43
    // rule) plus any unresolved path-form count under the
    // file's own path. getView reads this map only, never
    // prefs.
    private java.util.Map<String, Integer> libPlCount3242 =
            new java.util.HashMap<String, Integer>();

    // v4.28: search-hint star prefix while the favourites-only
    // v9.91: the filter-prefix hint used to replay a base text
    // captured ONCE on first use (stripping a stale prefix if a
    // previous call already set one) — so a language picked in
    // Settings while this screen sat in the back stack left the
    // hint in the OLD language on every later loadList, while
    // applyTheme refreshed the subtitle/buttons/empty text from
    // Lang on return. The base is now read fresh from Lang on
    // every call, like Main's refreshFavHint: the Burmese base
    // is the same Lang string onCreate already set, so Burmese
    // display is byte-identical, and the capture (plus its dead
    // Burmese "အသစ် " legacy branch) is gone. A null field
    // (before onCreate assigns it) simply no-ops — the flag's
    // own guard in loadList runs after the field exists.
    private void refreshDlFavHint() {
        if (dlSearchField == null) return;
        String base = Lang.t(DownloadedActivity.this, "dl_search_hint");
        // v17.16 (slice 3257, FIX): modes 3/4/5 name
        // themselves in the hint too, glyph-only like
        // mode 1's star -- listened, bookmarked, playlist.
        dlSearchField.setHint(dlFilterMode == 1 ? "★ " + base
                : dlFilterMode == 2 ? Lang.t(DownloadedActivity.this, "dl_hint_new_prefix") + base
                : dlFilterMode == 3 ? "✓ " + base
                : dlFilterMode == 4 ? "🔖 " + base
                : dlFilterMode == 5 ? "📋 " + base : base);
    }

    private void refreshLibMarkCache() {
        libFavFiles = new java.util.HashSet<String>();
        libListenedFiles = new java.util.HashSet<String>();
        libResumePath = null;
        libResumeMs = 0;
        libResumeMap = new java.util.HashMap<String, Integer>();
        libUrlToPath = new java.util.HashMap<String, String>();
        libDurMap = new java.util.HashMap<String, Integer>();
        libSayadawMap = new java.util.HashMap<String, String>();
        libBmCount3237 = new java.util.HashMap<String, Integer>(); // v17.12 (slice 3237, D2)
        libPlCount3242 = new java.util.HashMap<String, Integer>(); // v17.13 (slice 3242, D2)
        // v15.31 (slice 1825): the state-glyph map re-adopts with the
        // other per-load caches — a rescan's rows set their glyphs
        // instantly (first sighting) on top of the list pour.
        dlStateGlyphByPath = new java.util.HashMap<String, String>();
        try {
            android.content.SharedPreferences pp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            java.util.Set<String> favs = pp.getStringSet("favTalks", null);
            java.util.Set<String> played = pp.getStringSet("playedTalks", null);
            java.util.Map<String, String> fileToUrl = new java.util.HashMap<String, String>();
            // v8.43: count dlMap claimants per filename — a dual-claimed
            // file (two talks mapped to one name, creatable by the
            // delivered v8.39, v8.40 stops new ones) has no trustworthy
            // reverse lookup: last-wins here used to award the
            // winning claimant's ★/✓/sayadaw/resume to audio that may
            // be the other talk's, the display twin of the v8.42
            // natural-end marking fix. Ambiguous files earn none of
            // those below instead of a wrong one; single-claim files
            // behave exactly as before.
            java.util.Map<String, Integer> fileClaimCount = new java.util.HashMap<String, Integer>();
            org.json.JSONObject map =
                    new org.json.JSONObject(pp.getString("dlMap", "{}"));
            java.util.Iterator<String> keys = map.keys();
            while (keys.hasNext()) {
                String u = keys.next();
                String fn = map.optString(u, "");
                if (fn.length() > 0) {
                    fileToUrl.put(fn, u);
                    Integer c = fileClaimCount.get(fn);
                    fileClaimCount.put(fn, c == null ? 1 : c + 1);
                }
            }
            org.json.JSONObject sdMap =
                    new org.json.JSONObject(pp.getString("dlSayadaw", "{}"));
            for (Entry e : entries) {
                String u = fileToUrl.get(e.file.getName());
                if (u == null) continue;
                // v8.43: ambiguous file — no ★/✓/sayadaw from a
                // last-wins claimant (see above).
                if (fileClaimCount.get(e.file.getName()) != null
                        && fileClaimCount.get(e.file.getName()) > 1) continue;
                if (favs != null && favs.contains(SiteHttp.identityUrl(u))) libFavFiles.add(e.file.getName());
                if (played != null && played.contains(SiteHttp.identityUrl(u))) libListenedFiles.add(e.file.getName());
                String sd = sdMap.optString(u, "");
                if (sd.length() > 0) libSayadawMap.put(e.file.getName(), sd);
                String id66 = SiteHttp.identityUrl(u);
                if (id66 != null) libUrlToPath.put(id66, e.file.getAbsolutePath());
            }
            // v17.12 (slice 3237, D2): fold the identity
            // bookmark counts onto shelf filenames -- one
            // parse for the whole shelf, the libResumeMap
            // shape. A resolved path-form mark already
            // folded into the identity count inside Prefs,
            // so the path leg below only adds marks whose
            // file dlMap never claimed; the two legs can
            // never double-name one mark.
            java.util.Map<String, Integer> bmById3237 =
                    Prefs.bookmarkCountsByIdentity(DownloadedActivity.this);
            if (!bmById3237.isEmpty()) {
                for (Entry e : entries) {
                    int n3237 = 0;
                    Integer pathN3237 = bmById3237.get(e.file.getAbsolutePath());
                    if (pathN3237 != null) n3237 += pathN3237.intValue();
                    if (fileClaimCount.get(e.file.getName()) == null
                            || fileClaimCount.get(e.file.getName()) <= 1) {
                        String u3237 = fileToUrl.get(e.file.getName());
                        if (u3237 != null) {
                            Integer idN3237 = bmById3237.get(SiteHttp.identityUrl(u3237));
                            if (idN3237 != null) n3237 += idN3237.intValue();
                        }
                    }
                    if (n3237 > 0) libBmCount3237.put(e.file.getName(), Integer.valueOf(n3237));
                }
            }
            // v17.13 (slice 3242, D2): fold the identity
            // playlist counts onto shelf filenames -- one
            // parse for the whole shelf, the libBmCount3237
            // shape. A resolved path-form item already
            // folded into the identity count inside Prefs,
            // so the path leg below only adds items whose
            // file dlMap never claimed; the two legs can
            // never double-name one list membership.
            java.util.Map<String, Integer> plById3242 =
                    Prefs.playlistCountsByIdentity(DownloadedActivity.this);
            if (!plById3242.isEmpty()) {
                for (Entry e : entries) {
                    int n3242 = 0;
                    Integer pathN3242 = plById3242.get(e.file.getAbsolutePath());
                    if (pathN3242 != null) n3242 += pathN3242.intValue();
                    if (fileClaimCount.get(e.file.getName()) == null
                            || fileClaimCount.get(e.file.getName()) <= 1) {
                        String u3242 = fileToUrl.get(e.file.getName());
                        if (u3242 != null) {
                            Integer idN3242 = plById3242.get(SiteHttp.identityUrl(u3242));
                            if (idN3242 != null) n3242 += idN3242.intValue();
                        }
                    }
                    if (n3242 > 0) libPlCount3242.put(e.file.getName(), Integer.valueOf(n3242));
                }
            }
            String savedUrl = pp.getString("lastPosUrl", "");
            int savedPos = pp.getInt("lastPos", 0);
            if (savedUrl.length() > 0 && savedPos > 5000) {
                for (Entry e : entries) {
                    // v8.43: the reverse-lookup branch only — a direct
                    // path-form match is the file itself and stays,
                    // but a dual-claimed file's last-wins URL must not
                    // re-point the global resume spot at wrong audio.
                    if (e.file.getAbsolutePath().equals(savedUrl)
                            || (fileClaimCount.get(e.file.getName()) == null
                                || fileClaimCount.get(e.file.getName()) <= 1)
                               && SiteHttp.sameTalk(savedUrl, fileToUrl.get(e.file.getName()))) {
                        libResumePath = e.file.getAbsolutePath();
                        libResumeMs = savedPos;
                        break;
                    }
                }
            }
            // v5.35: per-talk resume for the whole shelf, not just
            // the most recent talk — v5.34's map holds a spot per
            // talk (written by the service under both forms), but
            // the library only ever read the ONE global spot above,
            // so a half-heard file stopped being the latest talk
            // restarted from 0 on tap and showed no resume hint.
            // Parse the map once here (key "talkPosMap", Prefs'
            // TALK_POS_KEY), match each shelf file by its path
            // form, else by its stream form through the dlMap
            // reverse lookup already built above (a spot saved
            // while streaming, before this file was downloaded,
            // exists only under the stream URL). Same >5s rule
            // as every other resume read. The global spot wins
            // on overlay, so this map always agrees with what
            // savedPosForFile below actually plays.
            String raw = pp.getString("talkPosMap", "");
            if (raw.length() > 0) {
                java.util.Map<String, Integer> byKey =
                        new java.util.HashMap<String, Integer>();
                for (String line : raw.split("\n")) {
                    int t = line.indexOf('\t');
                    if (t <= 0) continue;
                    try {
                        int p = Integer.parseInt(line.substring(t + 1));
                        if (p > 5000) byKey.put(line.substring(0, t), p);
                    } catch (Exception ignored) {}
                }
                for (Entry e : entries) {
                    String p = e.file.getAbsolutePath();
                    Integer v = byKey.get(p);
                    if (v == null) {
                        // v8.43: path-form spots are the file itself
                        // and stay; stream-form spots via the reverse
                        // lookup are skipped for dual-claimed files.
                        if (fileClaimCount.get(e.file.getName()) == null
                                || fileClaimCount.get(e.file.getName()) <= 1) {
                            String u = fileToUrl.get(e.file.getName());
                            if (u != null) v = byKey.get(u);
                        }
                    }
                    if (v != null) libResumeMap.put(p, v);
                }
            }
            if (libResumePath != null)
                libResumeMap.put(libResumePath, libResumeMs);
            // v13.97 (slice 1092): durations for the hairline — one
            // parse for the whole shelf (Prefs.talkDurMap, the
            // talkPosKeysOver shape), then per file the path form,
            // else the stream form through the reverse lookup
            // already built above. A file downloaded after the
            // stream listen has no path-form duration (the file did
            // not exist at prepare time), so the stream form is the
            // fallback — the savedPosForFile two-leg shape. The
            // v8.43 rule applies: dual-claimed files earn no
            // stream-form duration, like no stream-form resume.
            java.util.Map<String, Integer> durByKey = Prefs.talkDurMap(DownloadedActivity.this);
            if (!durByKey.isEmpty()) {
                for (Entry e : entries) {
                    String p = e.file.getAbsolutePath();
                    Integer d = durByKey.get(p);
                    if (d == null) {
                        if (fileClaimCount.get(e.file.getName()) == null
                                || fileClaimCount.get(e.file.getName()) <= 1) {
                            String u = fileToUrl.get(e.file.getName());
                            if (u != null) d = durByKey.get(u);
                        }
                    }
                    if (d != null) libDurMap.put(p, d);
                }
            }
            // v15.42 (slice 1923): newly-downloaded dot — the
            // files in this scan that were not in the saved
            // seen-set (prefs "dlSeenFiles", written in
            // onPause below). A null seen set is a first visit,
            // so diffDlNew returns empty and nothing dots;
            // a live arrival lands here on the next loadList
            // (it is not in the saved set) and stays dotted
            // until the leave saves it. Paths, not names:
            // two same-named files from different sayadaws
            // are distinct rows.
            java.util.Set<String> seenDl42 = pp.getStringSet("dlSeenFiles", null);
            java.util.Set<String> curDl42 = new java.util.HashSet<String>();
            for (Entry e : entries) curDl42.add(e.file.getAbsolutePath());
            dlNewFiles = TalkListCache.diffDlNew(seenDl42, curDl42);
        } catch (Exception ignored) {}
    }

    // v4.57: downloaded-library hand queue — the last playback
    // surface without queue building. The Room drawer (v4.32)
    // and the Talks chooser (v4.47) both build a hand queue, but
    // a listener lining up downloaded talks for offline play had
    // only list order + shuffle: no play-next, no chosen order.
    // One shared queue of file paths (Prefs queue_library, see
    // Prefs.saveQueueLib), cached here like the ★/✓ mark sets so
    // getView never reads prefs per row (the v2.03 cost class).
    // The cache is the truth every queue site reads: menu, row
    // marks, Next, auto-advance and row-tap trim. Refresh prunes
    // against entries (the full shelf, not the filtered shown
    // list, so a search filter can never wipe the queue) and
    // writes back only when pruning actually changed something.
    private java.util.ArrayList<String> libQueueCache = new java.util.ArrayList<String>();
    // v12.08: last-synced snapshot of the shared library queue -- the
    // Room v12.03 / Talks v12.04 idiom, for the library funnel below.
    // Updated wherever libQueueCache is rebuilt from disk
    // (refreshLibQueueCache) and after every funnel write (the written
    // list IS the last persisted state). The removed set is the snapshot
    // minus the caller's list: entries THIS window removed since the
    // last save, whose removal has not persisted yet, so the fresh saved
    // read still holds them.
    private java.util.ArrayList<String> lastSyncedLibQueue08 = new java.util.ArrayList<String>();
    // v10.19: paused-card download-mark sync, Downloaded prune-drop leg
    // of v10.06/v10.14/v10.15/v10.16/v10.17/v10.18 — the library had NO
    // dlQueued prune at all (Room v10.16 / Talks v10.17 each prune on
    // their rescans), and its v10.09 receiver covers only a job that
    // LANDS, so a FAILED or system-cancelled job left its entry (and
    // the paused card's hourglass) behind until some Room/Talks
    // rescan happened to prune it. Mirrors the Talks v7.77/v10.17
    // rule exactly: drop once a non-empty file for the URL has landed
    // (shared DlLanded definition), or once no live DownloadManager job
    // owns the URL (PENDING/RUNNING/PAUSED, or unknown status, app-scoped by
    // source URL or a Downloads/Dhamma destination). A failed query
    // keeps everything, like the Room/Talks rule, so a transient read
    // failure never drops a live queue. Returns the dropped URLs
    // (empty when nothing dropped or on any failure); writes back
    // only when something actually dropped. v12.14: the three ports
    // that made the mirror exact — null-cursor fail-closed (Talks
    // v11.76), %XX decode (Room v11.81 / Talks v11.86), map-less drop
    // (Room v11.85 / Talks v11.86).
    private java.util.Set<String> pruneLibQueuedDownloads1019() {
        // v13.68 (audit-1369 F11): dlMap/dlSayadaw/dlQueued read-modify-write - serialize on DlLock.LOCK (see DlLock).
        synchronized (DlLock.LOCK) {
        java.util.Set<String> dropped1019 = new java.util.HashSet<String>();
        try {
            android.content.SharedPreferences sp1019 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONArray arr1019 = new org.json.JSONArray(
                    sp1019.getString("dlQueued", "[]"));
            if (arr1019.length() == 0) return dropped1019;
            java.util.Set<String> queued1019 = new java.util.HashSet<String>();
            for (int i1019 = 0; i1019 < arr1019.length(); i1019++)
                queued1019.add(arr1019.optString(i1019));
            org.json.JSONObject map1019 = new org.json.JSONObject(
                    sp1019.getString("dlMap", "{}"));
            java.util.Set<String> activeSources1019 = new java.util.HashSet<String>();
            java.util.Set<String> activeNames1019 = null;
            try {
                android.app.DownloadManager dm1019 = (android.app.DownloadManager)
                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                // v13.27 (F9): filter in the provider — the status check
                // below stays as a guard.
                android.database.Cursor c1019 = dm1019.query(
                        new android.app.DownloadManager.Query()
                                .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                                        | android.app.DownloadManager.STATUS_PAUSED
                                        | android.app.DownloadManager.STATUS_PENDING));
                // v12.14: the set is created only after a non-null cursor is
                // confirmed (Talks v11.76 / Main v11.78 port) — a null cursor
                // used to leave an empty non-null set, so the drop loop below
                // wiped every live queued entry as "not active", although the
                // comment above promises a failed query keeps everything.
                if (c1019 != null) {
                    activeNames1019 = new java.util.HashSet<String>();
                    try {
                        int uriCol1019 = c1019.getColumnIndex(
                                android.app.DownloadManager.COLUMN_LOCAL_URI);
                        int srcCol1019 = c1019.getColumnIndex(
                                android.app.DownloadManager.COLUMN_URI);
                        int statusCol1019 = c1019.getColumnIndex(
                                android.app.DownloadManager.COLUMN_STATUS);
                        while (c1019.moveToNext()) {
                            int st1019 = statusCol1019 >= 0 ? c1019.getInt(statusCol1019) : -1;
                            if (st1019 >= 0
                                    && st1019 != android.app.DownloadManager.STATUS_RUNNING
                                    && st1019 != android.app.DownloadManager.STATUS_PAUSED
                                    && st1019 != android.app.DownloadManager.STATUS_PENDING) continue;
                            String src1019 = srcCol1019 >= 0 ? c1019.getString(srcCol1019) : null;
                            String uri1019 = uriCol1019 >= 0 ? c1019.getString(uriCol1019) : null;
                            // v13.59 (887 #5/F945-3): the DM source
                            // may be the http form of a queued https URL.
                            if (src1019 != null && !queued1019.contains(src1019)
                                    && !queued1019.contains(SiteHttp.identityUrl(src1019))
                                    && (uri1019 == null || !uri1019.contains("Dhamma/"))) continue;
                            if (src1019 == null && uri1019 != null && !uri1019.contains("Dhamma/")) continue;
                            if (src1019 != null) activeSources1019.add(SiteHttp.identityUrl(src1019));
                            if (uri1019 != null) {
                                // v12.14: decode before the basename (Room v11.81 /
                                // Talks v11.86 port) — COLUMN_LOCAL_URI is a file://
                                // URI, so a filename carrying a %XX escape arrives
                                // here as %25XX and never matched the dlMap name:
                                // the prune dropped the live job (M2) and a re-tap
                                // could double-enqueue.
                                String dec1019 = android.net.Uri.decode(uri1019);
                                if (dec1019 == null) dec1019 = uri1019;
                                int slash1019 = dec1019.lastIndexOf('/');
                                activeNames1019.add(slash1019 >= 0 ? dec1019.substring(slash1019 + 1) : dec1019);
                            }
                        }
                    } finally { c1019.close(); }
                }
            } catch (Exception ignored) { activeNames1019 = null; }
            java.util.Iterator<String> it1019 = queued1019.iterator();
            while (it1019.hasNext()) {
                String url1019 = it1019.next();
                // v14.91 (slice 1749): the prune no-live-job leg
                // reads the mapped name through the shared
                // DlLanded.mappedName (raw, then canonical https, then
                // downgraded http) — the last raw dlMap lookup in the
                // downloaded class. A talk downloaded under one scheme
                // and queued under the other missed its mapped name and
                // fell into the map-less branch, which drops the entry
                // when none of its filename candidates names a live
                // job: a live job landing under a hash-suffixed mapped
                // name (no candidate spells it) had its hourglass
                // pruned while still downloading. The empty-entry
                // passthrough is unchanged (mappedName returns "" as-is,
                // and the line below still folds "" to null, exactly as
                // the old raw read did).
                String mapped1019 = DlLanded.mappedName(map1019, url1019);
                if (mapped1019 != null && mapped1019.length() == 0) mapped1019 = null;
                // v13.69 (audit-1369 F13): the landed leg is the shared
                // DlLanded definition now - a non-empty file (length > 0)
                // under Downloads/Dhamma for this URL, mapped name or
                // filename candidate, claim-guarded, never a live job's
                // destination (activeNames1019 + activeSources1019; a
                // null activeNames on a failed query is the old leg's
                // no-exclusion path). The old leg counted a bare
                // isFile() on the mapped name only, so a 0-byte file
                // counted as landed and a legacy file under a candidate
                // name never did. dir1019 dies with it (only used there).
                boolean landed1019 = DlLanded.isDownloaded(this, url1019,
                        activeNames1019, activeSources1019);
                if (landed1019) { it1019.remove(); dropped1019.add(url1019); continue; }
                // v14.91 (slice 1749): the prune's live-source leg
                // reads the canonical form — activeSources1019 holds
                // identityUrl(src) (v13.59), but the lookup read the raw
                // queued url, so an http-spelled queued talk missed its
                // live job entirely: a Wi-Fi-waiting job (no destination
                // name yet) then had its hourglass pruned while still
                // live, and a re-tap could double-enqueue. Same
                // provenance as the mapped twins (legacy http dlMap keys,
                // v13.57 fallback, never migrated by v13.66; canonical
                // https keys, v13.59; absolute-http hrefs kept as-is,
                // 1737): one talk, two spellings.
                if (activeSources1019.contains(SiteHttp.identityUrl(url1019))) continue;
                if (activeNames1019 != null) {
                    if (mapped1019 != null) {
                        if (!activeNames1019.contains(mapped1019)) {
                            it1019.remove(); dropped1019.add(url1019);
                        }
                    } else {
                        // v12.14: map-less branch (Room v11.85 / Talks v11.86
                        // port) — a queued URL with no dlMap entry could never
                        // be pruned above, so its entry leaked forever. Both
                        // enqueue sites record the map first, so a map-less
                        // entry is a legacy remnant (or a torn write) whose job
                        // is dead; drop it when none of its filename candidates
                        // names a live job. A live job's candidates always match,
                        // and a failed query keeps everything (activeNames null
                        // skips this whole block).
                        boolean anyActive14 = false;
                        for (String cand14 : fileNameCandidates14(url1019)) {
                            if (cand14 != null && activeNames1019.contains(cand14)) { anyActive14 = true; break; }
                        }
                        if (!anyActive14) { it1019.remove(); dropped1019.add(url1019); }
                    }
                }
            }
            if (!dropped1019.isEmpty()) {
                org.json.JSONArray out1019 = new org.json.JSONArray();
                for (String u1019 : queued1019) out1019.put(u1019);
                sp1019.edit().putString("dlQueued", out1019.toString()).apply();
            }
        } catch (Exception ignored) { return new java.util.HashSet<String>(); }
        return dropped1019;
        }
    }

    // v12.14: filename candidates for a queued URL (Room fileNameCandidates,
    // v11.85) — the raw basename, the query/fragment-stripped basename, and
    // the percent-decoded basename — used by the map-less prune branch above.
    // v12.16: the enqueue destination form appended last (stripped +
    // ".mp3" when it lacks .mp3) — a wrapper-URL live job lands under
    // that name; see Room fileNameCandidates.
    private static String[] fileNameCandidates14(String url) {
        String base = url.substring(url.lastIndexOf('/') + 1);
        String stripped = base;
        int q = stripped.indexOf('?');
        if (q >= 0) stripped = stripped.substring(0, q);
        int h = stripped.indexOf('#');
        if (h >= 0) stripped = stripped.substring(0, h);
        String decoded = stripped;
        try {
            decoded = java.net.URLDecoder.decode(stripped.replace("+", "%2B"), "UTF-8");
        } catch (Exception ignored) {}
        String dest16 = null;
        if (stripped.length() > 0 && !stripped.toLowerCase().endsWith(".mp3"))
            dest16 = stripped + ".mp3";
        if (decoded.equals(stripped) && stripped.equals(base))
            return dest16 == null ? new String[]{base} : new String[]{base, dest16};
        if (decoded.equals(stripped))
            return dest16 == null ? new String[]{base, stripped} : new String[]{base, stripped, dest16};
        return dest16 == null ? new String[]{base, stripped, decoded} : new String[]{base, stripped, decoded, dest16};
    }

    private void refreshLibQueueCache() {
        java.util.ArrayList<String> q = new java.util.ArrayList<String>();
        String saved = Prefs.savedQueueLib(DownloadedActivity.this);
        java.util.Set<String> live = new java.util.HashSet<String>();
        for (Entry e : entries) live.add(e.file.getAbsolutePath());
        if (saved != null && saved.length() > 0) {
            for (String u : saved.split("\n")) {
                if (u.length() == 0 || q.contains(u)) continue;
                if (live.contains(u)) q.add(u);
            }
        }
        boolean changed = q.size() != libQueueCache.size();
        if (!changed) {
            for (int i = 0; i < q.size(); i++)
                if (!q.get(i).equals(libQueueCache.get(i))) { changed = true; break; }
        }
        // v5.75: the write-back above used to compare the pruned
        // queue only against the MEMORY cache, never against the
        // disk key — so a queue that pruned to EMPTY on a fresh
        // start (every queued file deleted outside the app, or
        // the whole shelf gone) compared equal (empty vs empty)
        // and never wrote, leaving the ghosts on disk forever.
        // The library's own strip filters by isFile and read
        // true, but the raw-key readers did not: the plain
        // notification card's v5.43 ◈ waiting count counts
        // every non-empty line of queue_library without a file
        // check, and every strip's v4.77 ◈ button shows on a
        // non-empty key — the same ghost class the Room queue
        // (v5.73) and the Talks chooser (v5.74) already closed.
        // The write now also fires when the pruned join differs
        // from the disk string (all-stale, dedup, stray empty
        // lines all self-heal on the first library load, menu
        // or delete). Steady state writes nothing: cache equals
        // q and disk equals the pruned join, so no call site
        // gains a per-tick write — and none of them is the 1s
        // tick anyway (load tail, queue-menu, single delete,
        // queue-view open).
        StringBuilder prunedSb = new StringBuilder();
        for (String u : q) {
            if (prunedSb.length() > 0) prunedSb.append("\n");
            prunedSb.append(u);
        }
        String disk = saved == null ? "" : saved;
        boolean diskDiffers = !prunedSb.toString().equals(disk);
        libQueueCache = q;
        lastSyncedLibQueue08 = new java.util.ArrayList<String>(q); // v12.08 snapshot
        if (changed || diskDiffers) Prefs.saveQueueLib(DownloadedActivity.this, q);
    }
    // v12.08: LCS moved set, the Room v12.05 / Talks v12.05 helper on
    // bare paths -- entries whose relative order changed between the
    // last-synced snapshot and the caller's list count as moved by this
    // call (plus entries new to this call, absent from the snapshot).
    // A single verb moves at most one entry, so the LCS is unique
    // except for a pure adjacent swap, where either member may count
    // as moved -- that tie is harmless (sim1208 L1/L5): when the saved
    // order is unchanged both branches reproduce the caller order
    // exactly, and when it changed it is a genuine two-window
    // conflict. Runs on the main thread per save, O(n*m) on
    // queue-sized lists.
    private java.util.Set<String> movedLibUrls08(java.util.ArrayList<String> snapshotUrls08,
                                                 java.util.ArrayList<String> callerUrls08) {
        java.util.Set<String> snapSet08 = new java.util.HashSet<String>(snapshotUrls08);
        java.util.Set<String> callerSet08 = new java.util.HashSet<String>(callerUrls08);
        java.util.ArrayList<String> a08 = new java.util.ArrayList<String>();
        java.util.HashSet<String> seenA08 = new java.util.HashSet<String>();
        for (String u08 : snapshotUrls08)
            if (callerSet08.contains(u08) && seenA08.add(u08)) a08.add(u08);
        java.util.ArrayList<String> b08 = new java.util.ArrayList<String>();
        java.util.HashSet<String> seenB08 = new java.util.HashSet<String>();
        for (String u08 : callerUrls08)
            if (snapSet08.contains(u08) && seenB08.add(u08)) b08.add(u08);
        int n08 = a08.size(), m08 = b08.size();
        int[][] dp08 = new int[n08 + 1][m08 + 1];
        for (int i08 = n08 - 1; i08 >= 0; i08--)
            for (int j08 = m08 - 1; j08 >= 0; j08--)
                dp08[i08][j08] = a08.get(i08).equals(b08.get(j08))
                        ? dp08[i08 + 1][j08 + 1] + 1
                        : Math.max(dp08[i08 + 1][j08], dp08[i08][j08 + 1]);
        java.util.Set<String> lcs08 = new java.util.HashSet<String>();
        int i08 = 0, j08 = 0;
        while (i08 < n08 && j08 < m08) {
            if (a08.get(i08).equals(b08.get(j08))) { lcs08.add(a08.get(i08)); i08++; j08++; }
            else if (dp08[i08 + 1][j08] >= dp08[i08][j08 + 1]) i08++;
            else j08++;
        }
        java.util.Set<String> moved08 = new java.util.HashSet<String>();
        for (String u08 : callerUrls08) if (!snapSet08.contains(u08)) moved08.add(u08);
        for (String u08 : b08) if (!lcs08.contains(u08)) moved08.add(u08);
        return moved08;
    }

    // v12.08: library funnel parity with Room saveQueue(keep02, adopt03)
    // (v12.02/03/05) and Talks saveTalkQueueKeepingForeign (v12.04/05).
    // keep08 is the set of paths this call just added, not in the saved
    // read yet (the dialog tail computes it as the post-verb minus
    // pre-verb diff); every other caller passes null (take / trim /
    // move add nothing new, so nothing of theirs is kept). adopt08 is
    // always true here -- there is no handover/replace-the-key path on
    // the library key; the parameter stays for symmetry with the Room
    // funnel and to make a future replace caller choose explicitly.
    // The signature itself changed (no no-arg overload) so a future
    // edit that adds a queue entry must choose a keep explicitly
    // instead of silently losing the addition to the drop.
    private void saveLibQueue(java.util.ArrayList<String> q,
                              java.util.Set<String> keep08, boolean adopt08) {
        // v12.08: capture the caller's pre-mutation order + moved set
        // BEFORE the drop/adopt below mutates q -- the LCS compares the
        // last synced snapshot against what THIS call is about to save.
        java.util.Set<String> moved08 = null;
        java.util.Set<String> callerSet08 = new java.util.HashSet<String>(q);
        if (adopt08) moved08 = movedLibUrls08(lastSyncedLibQueue08,
                new java.util.ArrayList<String>(q));
        // v12.08: (1) re-read prefs and drop entries the other window
        // already popped -- the v12.00 audit's slice-B NOTE-2, now in
        // the library funnel: two DownloadedActivity instances can be
        // alive at once (standard launchMode, no singleTop) and in
        // split-screen both are resumed, so the service's advance (or
        // the other window's remove/clear) leaves this window's
        // libQueueCache stale, and any verb here used to write the
        // stale list straight back, resurrecting the popped head (the
        // v11.98 Talks-funnel / v12.00 library-dialog class). The drop
        // mirrors the v11.98 rule: an entry absent from the fresh saved
        // read is gone -- popped, cleared or pruned elsewhere -- unless
        // this call just added it (keep08). Runs even when the saved
        // read is empty (a cleared queue must not resurrect wholesale);
        // library entries are bare file paths (no v2 lines), so the
        // fresh set is a plain newline split, exactly like the v12.00
        // dialog prune and the v12.01 D1 take prune. A read failure
        // keeps today's behaviour.
        // (2) ADOPT entries added elsewhere -- the v12.02 note's
        // rotation corner, now in the library: a window whose cache
        // went stale (split-screen with no sync since the other
        // window's add -- the 1s tick never refreshes libQueueCache)
        // used to persist its stale list and wipe the addition. The
        // adoption below merges saved entries absent from memory back
        // in, EXCEPT the removed set -- paths in the
        // lastSyncedLibQueue08 snapshot but no longer in memory, i.e.
        // entries THIS window removed since the last save, whose
        // removal has not persisted yet so the fresh saved read still
        // holds them (adopting them would undo the caller's own
        // removal). A removal older than the last save already landed
        // in the store, so it cannot be adopted back, and a re-add
        // elsewhere AFTER the removal persisted is a deliberate new add
        // that IS adopted (last writer wins per entry). A clear-all
        // wipes only what this window knew: a concurrent add elsewhere
        // survives, the same rule as any other entry this window had
        // not seen (sim1208 L2). EXCEPT ghosts: a saved path whose
        // file is gone is never adopted back -- the library has no
        // talks list to filter through, so the isFile check is the
        // filter, the same ghost rule refreshLibQueueCache already
        // applies at load (sim1208 L11). An adopted entry slots into
        // its saved-order position (before the first in-memory entry
        // that follows it in the saved order), never at the tail -- a
        // play-next insert elsewhere keeps its "next" meaning.
        // (3) ORDER ADOPTION -- the v12.05 rule, now in the library:
        // a reorder made in the other window used to be reverted by
        // this window's stale order written back. Entries this call did
        // NOT move (not in moved08, and present in the caller's list at
        // entry -- adopted entries are pinned at the position the adopt
        // step just gave them, which already is their saved position)
        // are re-sorted to the fresh saved order; entries this call
        // moved, just added (keeps), or with no saved rank stay pinned
        // at their current slots. A no-edit save (e.g. a no-touch
        // dialog verb's shared tail) now adopts the other window's
        // reorder instead of reverting it (sim1208 L5). Steady states
        // are unchanged -- when the saved order equals this window's,
        // the sort is a no-op (sim1208 L10).
        try {
            String saved08 = Prefs.savedQueueLib(DownloadedActivity.this);
            java.util.Set<String> savedPaths08 = new java.util.HashSet<String>();
            java.util.ArrayList<String> savedList08 = new java.util.ArrayList<String>();
            if (saved08 != null && saved08.length() > 0) {
                for (String p08 : saved08.split("\n")) {
                    if (p08.length() > 0) { savedPaths08.add(p08); savedList08.add(p08); }
                }
            }
            java.util.Set<String> removed08 = new java.util.HashSet<String>();
            for (String p08 : lastSyncedLibQueue08) {
                if (p08.length() > 0 && !callerSet08.contains(p08)) removed08.add(p08);
            }
            for (int i08 = q.size() - 1; i08 >= 0; i08--) {
                String p08 = q.get(i08);
                if (p08.length() == 0) continue;
                if (keep08 != null && keep08.contains(p08)) continue;
                if (!savedPaths08.contains(p08)) q.remove(i08);
            }
            if (adopt08) {
                java.util.Map<String, Integer> order08 = new java.util.HashMap<String, Integer>();
                for (int i08 = 0; i08 < savedList08.size(); i08++) {
                    String p08 = savedList08.get(i08);
                    if (p08.length() > 0 && !order08.containsKey(p08)) order08.put(p08, Integer.valueOf(i08));
                }
                for (String p08 : savedList08) {
                    if (p08.length() == 0) continue;
                    if (q.contains(p08)) continue;
                    if (removed08.contains(p08)) continue;
                    if (!new java.io.File(p08).isFile()) continue;
                    int at08 = q.size();
                    Integer pos08 = order08.get(p08);
                    if (pos08 != null) {
                        for (int j08 = 0; j08 < q.size(); j08++) {
                            Integer pj08 = order08.get(q.get(j08));
                            if (pj08 != null && pj08.intValue() > pos08.intValue()) { at08 = j08; break; }
                        }
                    }
                    q.add(at08, p08);
                }
                if (moved08 != null) {
                    java.util.Map<String, Integer> rank08 = new java.util.HashMap<String, Integer>();
                    for (int i08 = 0; i08 < savedList08.size(); i08++) {
                        String p08 = savedList08.get(i08);
                        if (p08.length() > 0 && !rank08.containsKey(p08)) rank08.put(p08, Integer.valueOf(i08));
                    }
                    java.util.ArrayList<String> merged08 = new java.util.ArrayList<String>();
                    for (int i08 = 0; i08 < q.size(); i08++) merged08.add(null);
                    java.util.ArrayList<String> rest08 = new java.util.ArrayList<String>();
                    for (int i08 = 0; i08 < q.size(); i08++) {
                        String p08 = q.get(i08);
                        if (p08.length() == 0 || !callerSet08.contains(p08) || moved08.contains(p08) || !rank08.containsKey(p08)) merged08.set(i08, p08);
                        else rest08.add(p08);
                    }
                    java.util.Collections.sort(rest08, new java.util.Comparator<String>() {
                        @Override public int compare(String a, String b) {
                            Integer ra = rank08.get(a);
                            Integer rb = rank08.get(b);
                            int ia = ra == null ? Integer.MAX_VALUE : ra.intValue();
                            int ib = rb == null ? Integer.MAX_VALUE : rb.intValue();
                            return ia < ib ? -1 : (ia > ib ? 1 : 0);
                        }
                    });
                    int r08 = 0;
                    for (int i08 = 0; i08 < merged08.size(); i08++)
                        if (merged08.get(i08) == null) merged08.set(i08, rest08.get(r08++));
                    q.clear();
                    q.addAll(merged08);
                }
            }
        } catch (Exception ignored) {}
        Prefs.saveQueueLib(DownloadedActivity.this, q);
        libQueueCache = new java.util.ArrayList<String>(q);
        lastSyncedLibQueue08 = new java.util.ArrayList<String>(q); // v12.08 snapshot
        if (adapter != null) adapter.notifyDataSetChanged();
        // v10.05: same paused-card ◈ sync as Room.saveQueue — the card reads this shared
        // library key at rebuild time, so every library queue edit (row menu, queue-all,
        // clear, reorder, pick-up/drop) rebuilds the card at once; no-op with no track.
        if (service != null) service.refreshNotification();
        else if (AudioService.liveSession) {
            // v10.28: unbound leg of the v10.05 library queue-count sync — same two
            // windows as the Room leg above (before onServiceConnected fires,
            // after service death), so a library queue add/remove in a fast-opened
            // library left a PAUSED card showing the old ◈ count until the next
            // tap. Same non-global rule, mirrored: the card reads the shared
            // library key only for a library session, so the no-bind
            // ACTION_REFRESH_NOTIFICATION intent (v10.03 shape, liveSession-guarded,
            // never starts a dead service) fires only when the sounding session
            // IS a library session — the isLibSession prefs shape read fresh
            // (lastKind lib and a non-empty lastLibPath). A library queue edit
            // while a Room session sounds changes no card number and must not
            // re-post the card. The handler stopSelfs when trackless and a
            // rebuild with no count change paints the identical card. Bound path
            // byte-identical.
            try {
                android.content.SharedPreferences rsp =
                        getSharedPreferences("dhamma", MODE_PRIVATE);
                if ("lib".equals(rsp.getString("lastKind", ""))
                        && rsp.getString("lastLibPath", "").length() > 0) {
                    android.content.Intent rsv = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                    rsv.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                    startService(rsv);
                }
            } catch (Exception ignored) {}
        }
    }

    // v10.23: paused-card star sync, Downloaded bulk star/un-star menu leg of v10.02/v10.22 —
    // the four shown-set fav verbs (v6.42/v6.43/v7.05) write favTalks for every shown file,
    // including the sounding one (no sounding-file skip, like v7.04), but never rebuilt the
    // card, so a PAUSED sounding talk starred/unstarred in bulk kept its old star on the card
    // (title mark for a library session, v5.98/v8.49; title mark + fav action for a Room
    // session) until the next tap — rebuilds run every 15s only while playing, never paused.
    // One shared guard, v10.02 shape: the caller collects exactly the URLs/paths it really
    // flipped (a dual-claimed or already-starred file flips nothing and is never collected),
    // and this rebuilds at once only when a flipped talk IS the sounding one — bound path
    // compares the service track in both its forms (file path for a library/offline Room
    // session, stream URL for a Room session); unbound path sends the no-bind
    // ACTION_REFRESH_NOTIFICATION intent (v10.09/v10.18 shape: liveSession guard, never starts
    // a dead service) gated on prefs fresh at tap time (flipped == lastUrl, or dlMap[flipped]
    // file == lastLibPath file). refreshNotification is a no-op with no track, and a rebuild
    // with no star change paints the identical card. No new UI, no toast.
    private void refreshCardIfFlipped1023(java.util.Set<String> flippedUrls, java.util.Set<String> flippedPaths) {
        if ((flippedUrls == null || flippedUrls.isEmpty()) && (flippedPaths == null || flippedPaths.isEmpty())) return;
        try {
            if (service != null) {
                String svc = service.getCurrentUrl();
                // v13.59 (887 F-NEW-1, M948-4): flippedUrls holds
                // https keys — check the canonical form too, so an
                // http sounding URL still triggers the card refresh.
                if (svc != null && (flippedPaths.contains(svc) || flippedUrls.contains(svc) || flippedUrls.contains(SiteHttp.identityUrl(svc)))) service.refreshNotification();
                return;
            }
            if (!AudioService.liveSession) return;
            android.content.SharedPreferences rsp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String lastUrl = rsp.getString("lastUrl", "");
            String libPath = rsp.getString("lastLibPath", "");
            org.json.JSONObject map =
                    new org.json.JSONObject(rsp.getString("dlMap", "{}"));
            boolean cardTalk = false;
            for (String u : flippedUrls) {
                if (SiteHttp.sameTalk(u, lastUrl)) { cardTalk = true; break; }
                if (libPath.length() > 0) {
                    String fn = map.optString(u, "");
                    if (fn.length() > 0 && fn.equals(new java.io.File(libPath).getName())) { cardTalk = true; break; }
                }
            }
            if (cardTalk) {
                android.content.Intent rsv = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                rsv.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                startService(rsv);
            }
        } catch (Exception ignored) {}
    }
    // v5.78: pick-up/drop queue move, ported from the Talks
    // chooser's v5.77 verb (itself from the Room drawer's
    // v4.92) — the last of the three queue surfaces to gain
    // it, completing the set. The file path the listener
    // picked up with the ⋮ menu's "နေရာရွှေ့မယ်", waiting
    // for the drop tap on another queued row. v5.79: the arm
    // now survives rotation via onSaveInstanceState; every
    // use still re-validates against libQueueCache, and the row-
    // tap interception below runs before trimLibQueueAhead
    // and play, so a drop never also plays the tapped file
    // or trims the queue. Unlike the Room, there is no
    // drawer close to cancel on — the arm survives a strip
    // or preview tap and is validated on every use instead,
    // so a stale arm can never drop a ghost; a preview tap
    // while armed still plays (deliberately untouched — it
    // is a play surface, not a row), and any trim it does
    // only makes the next drop tap clear the stale arm.
    private String moveHeldPath = null;
    // v4.58: queue-only view on the downloaded library — the
    // mirror of the Room drawer's v4.55 view and the Talks
    // chooser's v4.56 view, completing the set: the library
    // gained queue building (v4.57) but a hand-built queue still
    // read only as ◈ marks scattered through the shelf, never as
    // the queue itself in play order. libQueueOnly lists just the
    // queued files, in queue order, with the ◈ mark agreeing with
    // the row position like the other two views. libEntryAtDisplay
    // maps a display position back to a shelf Entry for every
    // consumer (adapter, tap, long-press, ⋮ menu), so all verbs act
    // on the right file; a stale slot (queue path gone from the
    // shelf) maps to null, which every consumer guards. heal
    // drops the view the moment the queue empties, mirroring the
    // chooser's getCount self-heal (saveLibQueue already notifies,
    // so the heal runs on the next layout).
    private boolean libQueueOnly = false;
    private Entry libEntryAtDisplay(int displayPos) {
        if (!libQueueOnly) {
            if (displayPos < 0 || displayPos >= shownDl.size()) return null;
            return shownDl.get(displayPos);
        }
        if (displayPos < 0 || displayPos >= libQueueCache.size()) return null;
        String p = libQueueCache.get(displayPos);
        for (int i = 0; i < entries.size(); i++)
            if (entries.get(i).file.getAbsolutePath().equals(p)) return entries.get(i);
        return null;
    }
    private int libDisplayCount() {
        return libQueueOnly ? libQueueCache.size() : shownDl.size();
    }
    private void healLibQueueOnly() {
        if (libQueueOnly && libQueueCache.isEmpty()) libQueueOnly = false;
    }
    // v10.85: the header play buttons (Random, Play All, shuffled
    // Play All) resolved their start file from shownDl even in
    // queue-only view, where the screen shows libQueueCache order
    // through libEntryAtDisplay — so Play All in the queue view
    // played the first shelf file (possibly not queued at all)
    // instead of the queue head, and Random picked from the shelf
    // instead of the queue. These resolve through the display
    // mapping instead: shelf order normally, queue order (first
    // non-stale slot) in queue-only view. Null = nothing to play.
    private Entry firstDisplayEntry() {
        if (!libQueueOnly) return shownDl.isEmpty() ? null : shownDl.get(0);
        for (int i = 0; i < libQueueCache.size(); i++) {
            Entry e = libEntryAtDisplay(i);
            if (e != null) return e;
        }
        return null;
    }
    // v11.51: Play All / Random / shuffled Play All used to
    // re-prepare the file that was already sounding -- play()
    // resets the player unconditionally, so the talk cut out
    // with a re-buffer gap while tapping the same row only
    // toggled it. A pick that IS the current track stays on it:
    // sounding (playing, or buffering and about to sound) = keep
    // playing, no re-prepare; paused / held / failed = resume(),
    // whose own branches cover the retry and the v11.46 gate.
    // Called before any queue trim / trail clear (a pick that
    // changes no track must touch neither, like the row-tap
    // toggle branch). Returns true when handled.
    private boolean replayCurrentLibFile(Entry e) {
        if (service == null) return false;
        String path = e.file.getAbsolutePath();
        if (!path.equals(service.getCurrentUrl())) return false;
        saveLastLibrary(path, e.title);
        if (!service.isPlaying() && !service.isBuffering()) service.resume();
        if (adapter != null) adapter.notifyDataSetChanged();
        glideToDlPath(path);
        return true;
    }
    // v4.77: open the library queue-only view for a strip queue
    // tap (ACTION_QUEUE, fresh library or onNewIntent). The queue
    // is the hand queue pruned against this shelf
    // (refreshLibQueueCache, same load point as loadList's own
    // prune), so opening needs the shelf: a caller arriving
    // before the first load keeps pendingDlQueue for the
    // loadList tail instead of calling here, and the tail flush
    // calls here with the shelf ready. An empty queue toasts
    // instead of opening an empty list (queue-only getCount
    // self-heals to the full shelf, which would read as the
    // wrong screen); the row menu still opens the full shelf
    // for queueing. Setting libQueueOnly before notify + jump
    // to the head keeps the queue view from the first frame,
    // mirroring the menu's own enter path (same toast, same
    // head jump, same footer rebind).
    private void openLibQueueView() {
        if (!dlListLoaded) { pendingDlQueue = true; return; }
        pendingDlQueue = false;
        refreshLibQueueCache();
        if (libQueueCache.isEmpty()) {
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        // v5.88: an all-playing queue toasts like an empty one —
        // the Room drawer's v5.87 gate, mirrored here. The
        // strips (v5.80), this screen's footer (v5.81) and the
        // card (v5.43) already count waiting files only, but
        // this entry gate counted the raw pruned queue, so a
        // service-restart play still saved in the queue (it
        // never passed the row-tap trim) opened a queue-only
        // view whose only row was the file already playing —
        // the ◈ button promised a queue and delivered the
        // current file. Playing identity is the v5.81 footer
        // rule itself (lastKind "lib" + lastLibPath from prefs,
        // which works before the service binds), so the gate
        // agrees with the footer count on this same screen by
        // construction; a Room session (lastKind "room") or a
        // normal play (already trimmed) changes nothing, and
        // a queue with any waiting file still opens exactly
        // as today. Rows, marks and the queue itself are
        // untouched; only the entry gate is waiting-only now.
        // (This also makes the v5.80 strip comment true: it
        // claimed an all-playing queue "toasts empty on open",
        // which the raw gate never did until now.)
        String playLib88 = "";
        try {
            android.content.SharedPreferences lsp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if ("lib".equals(lsp.getString("lastKind", "")))
                playLib88 = lsp.getString("lastLibPath", "");
        } catch (Exception ignored) {}
        boolean anyWaiting88 = false;
        for (String p : libQueueCache)
            if (!p.equals(playLib88)) { anyWaiting88 = true; break; }
        if (!anyWaiting88) {
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        libQueueOnly = true;
        lastDlAnimPos = -1;
        if (dlListView != null) dlListView.setSelection(0);
        if (adapter != null) adapter.notifyDataSetChanged();
        updateTotal();
        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_only_view"), Toast.LENGTH_SHORT).show();
    }
    // v4.57: consume the queue head for Next / auto-advance —
    // returns the queued Entry to play, or null when the queue
    // is empty or holds only deleted files (stale heads drop
    // silently, like the v4.37 restore filter). The consumed
    // head is already removed + persisted on return, so Next
    // and auto-advance share exactly one consumption path.
    // v7.80: the sounding file is skipped, never popped — the
    // Room's v5.85 rule and the v7.79 background library
    // advance, restated on the foreground consumer, which never
    // got it. A service-restart play can leave the sounding
    // file saved in the queue (the v5.82 row-mark comment says
    // so outright), and the old loop popped head-first: with a
    // queue of [sounding, next], a manual Next replayed the
    // sounding file instead of moving on, and a natural end
    // replayed the just-ended file announced as "နောက်: "
    // instead of advancing. Skipping keeps the sounding entry
    // queued (never popped, like the v7.79 background path),
    // so a sounding-only queue falls through to the plain
    // list/shuffle advance at both call sites, and a later
    // waiting head is popped in order. A null/unbound service
    // has no sounding identity, so the old behaviour holds
    // exactly there; stale (shelf-gone) heads still drop.
    private Entry takeLibQueueHead() {
        String sounding80 = (service != null) ? service.getCurrentUrl() : null;
        // v12.01 D1: drop cache entries the advance already popped — the v12.00
        // audit's slice-C C1, confirmed: the library sits back-stacked with a
        // frozen libQueueCache ([A,B,C], A sounding); a natural end or headset
        // Next pops A from a fresh prefs read and plays B, but a notification /
        // strip Next sends ACTION_NEXT directly to this activity, bypassing the
        // topLib routing guard, and onNewIntent calls handleLibNext BEFORE
        // onResume's loadList refresh — the take then skipped only the sounding
        // B, matched stale head A, saved [B,C] and played A again. Prune here,
        // at take time, before the scan: an entry absent from the fresh saved
        // read is gone (popped, cleared or pruned elsewhere). No keep-exemption
        // is needed — the take adds nothing. Runs even when the fresh read is
        // empty. Library entries are bare file paths (no v2 lines), so the
        // fresh set is a plain newline split, exactly like the v12.00 dialog
        // prune. The take's own saveLibQueue tail below persists the pruned
        // cache. Covers both callers (handleLibNext and the 1s tick loop);
        // main-thread callbacks cannot interleave between a cache add and its
        // save, so a just-added entry can never be dropped here.
        try {
            String savedLib01 = Prefs.savedQueueLib(DownloadedActivity.this);
            java.util.Set<String> savedLibPaths01 = new java.util.HashSet<String>();
            if (savedLib01 != null && savedLib01.length() > 0) {
                for (String p01 : savedLib01.split("\n")) {
                    if (p01.length() > 0) savedLibPaths01.add(p01);
                }
            }
            for (int i01 = libQueueCache.size() - 1; i01 >= 0; i01--) {
                if (!savedLibPaths01.contains(libQueueCache.get(i01))) libQueueCache.remove(i01);
            }
        } catch (Exception ignored) {}
        Entry found80 = null;
        for (int i = 0; i < libQueueCache.size(); ) {
            String head = libQueueCache.get(i);
            if (sounding80 != null && sounding80.length() > 0 && head.equals(sounding80)) { i++; continue; }
            Entry match80 = null;
            for (Entry e : entries)
                if (e.file.getAbsolutePath().equals(head)) { match80 = e; break; }
            if (match80 != null) { found80 = match80; libQueueCache.remove(i); break; }
            libQueueCache.remove(i);
        }
        saveLibQueue(libQueueCache, null, true);
        return found80;
    }
    // v4.57: jumping to a queued file drops the queue ahead of
    // it — the v4.43 Room-drawer rule, mirrored here. Tapping a
    // queued file used to leave the earlier queued files in
    // place, so they came back on the next Next / auto-advance
    // even though the listener had already skipped past them.
    private void trimLibQueueAhead(String path) {
        int idx = libQueueCache.indexOf(path);
        if (idx < 0) return;
        for (int i = idx; i >= 0; i--) libQueueCache.remove(i);
        saveLibQueue(libQueueCache, null, true);
    }
    private android.widget.EditText dlSearchField;
    private android.view.View dlClearBtn; // v15.33 (slice 1837): the library search clear ✕
    private AudioService service;
    private boolean bound;
    // v1.62: a library row tapped before the service finished binding
    // used to toast "service not ready" and drop the tap (the Room got
    // the same queue fix in v1.48, the library never did). Queue it
    // and play it the moment the service connects.
    private String pendingDlPath = null;
    private String pendingDlTitle = null;
    // v4.17: a row long-pressed before the bind restarts from 0
    // (see the row long-press below), not from the saved spot —
    // the flag rides the same queue + rotation round-trip as the
    // path itself, and delete-all clears it with the path.
    private boolean pendingDlRestart = false;
    // v2.03: notification / headset Next for a library session.
    public static final String ACTION_NEXT = "com.h2h.dhamma.LIB_NEXT";
    private boolean pendingDlNext = false;
    // v4.23: Previous parity — same route, same queueing, for
    // the library session (see handleLibPrev below).
    public static final String ACTION_PREV = "com.h2h.dhamma.LIB_PREV";
    private boolean pendingDlPrev = false;
    // v4.77: strip queue action for a library session — the mirror
    // of Room's ACTION_QUEUE (v4.76), which the strips could never
    // use for lib because they hid the queue button for lib
    // sessions. A strip queue tap now sends this to the library
    // instead of the Room; openLibQueueView below opens the
    // library's own queue-only view (v4.58).
    public static final String ACTION_QUEUE = "com.h2h.dhamma.LIB_QUEUE";
    private boolean pendingDlQueue = false;
    // v7.79: foreground flag for the service's background library
    // auto-advance (the mirror of RoomActivity.topRoomSayadaw,
    // v7.74) — while the library sits foreground its 1s poll owns
    // the end (advance toast, glide, row fade), so the service
    // must not pre-empt it; cleared on pause, so a backgrounded
    // library lets the service advance instead of stopping until
    // the listener returns to the shelf.
    public static volatile boolean topLib = false;
    // v1.94: jump target from Main's Mp3 Player nav (lib session) or
    // the notification card tap — the library used to open at the
    // top of the list even though the listener came to resume one
    // specific file. Applied once, on a fresh open only: rotation
    // keeps its own saved scroll position (v1.55) instead.
    private String jumpPath = null;
    // v4.16: shuffle-continuous mode for the offline library
    // (Spotify shuffle, session-only — it never persists, so a
    // fresh open always starts in shown order again). Flipped by
    // a Random long-press, armed by a Play All long-press; only
    // the auto-advance pick changes, never the shown order.
    private boolean dlShuffle = false;
    private boolean jumpDone = false;
    // v4.63: auto-play target from a dead-library continue strip
    // (Main / Talks / this screen's own strip) — the Room strip
    // resumes with autoUrl, but a library strip tap used to only
    // glide to the file and wait for a second tap on its row.
    // Applied once, against the loaded shelf, like jumpPath:
    // the bound path plays it from its saved spot (the row
    // tap's own savedPosForFile rule), the unbound path queues
    // it through the existing pendingDlPath bind flush, and a
    // file that is gone simply ends the attempt instead of
    // re-firing on every return reload.
    private String autoPlayPath = null;
    private boolean autoPlayDone = false;
    // v3.95: fresh-open glide to the playing file — armed only on a
    // fresh creation (see onCreate), consumed on the first attempt
    // once the service is bound, so rotations and back-stack
    // returns never re-glide (their scroll rules win instead).
    private boolean dlFreshGlidePending = false;
    // v3.96: library return-glide to a changed playing file — armed
    // only by onResume after a real pause (see there), anchored by
    // onPause on the track playing when the library was left, so a
    // plain return with the same file still playing never yanks a
    // browsed position (the v1.72 keep-scroll rule still owns it).
    private boolean dlReturnGlidePending = false;
    private String lastSeenDlPlayingPath = null;
    // v2.12: cascade only the very first load of a fresh open —
    // loadList() also runs on every onResume, and a rotation
    // recreates the screen, so the flag is armed only when there
    // is no saved state and consumed by the first loadList() call
    // (a permission-pending open keeps it until the granted load).
    private boolean dlFirstLoad = false;
    // v11.73: first-load-only flag for the filter-restore guard in loadList below —
    // dlFirstLoad cannot scope it (it is false on rotation restores, armed only with
    // no saved state), so this per-instance flag is consumed by the first loadList.
    private boolean dlFilterGuardDone73 = false;
    // v2.49: library filter-change entrance guard — starts at MAX so
    // the first load's own cascade (v2.12 staggerChildren) is never
    // doubled by the per-bind animation below; only a real search
    // keystroke that changes the shown set resets it to -1.
    private int lastDlAnimPos = Integer.MAX_VALUE;
    private String lastDlShownKey = null;
    private boolean dlSearchKeystroke = false;
    private boolean dlSearchJumpTop = false; // v4.21: set below, consumed after notify
    // v14.24 (slice 1678): filter-change entrance flag — armed by
    // setDlFilterMode (chip tap + search long-press cycle) and by
    // the clear-button long-press reset below; consumed by the
    // v14.24 block in applyDlFilter. A tap on the already-active
    // chip returns in setDlFilterMode before arming, so it never
    // pours; rotations restore dlFilterMode by direct field
    // assignment and never call setDlFilterMode, so they never
    // pour either.
    private boolean dlFilterChange = false;
    // v14.25 (slice 1679): filter-change empty-state fade flag —
    // armed only by setDlFilterMode (chip tap + search long-press
    // cycle), consumed by applyDlFilter's empty-view block below.
    // A chip tap to an empty ★ / New set used to snap the empty
    // word in instantly: the two show branches gate the fade on
    // (dlSearchKeystroke || fadeEmpty), and neither is set on a
    // mode change (the watcher sets the first, delete handlers
    // arm the second). The flag rides the same arm point as
    // dlFilterChange (v14.24), so a tap on the already-active chip
    // returns before arming and never fades; rotations restore
    // dlFilterMode by direct field assignment and never call
    // setDlFilterMode, so they never fade either. The clear-button
    // long-press reset needs no arm: it returns to mode 0 (all),
    // so the shown set only grows and the empty word can never
    // newly appear there.
    private boolean dlFilterEmptyFade = false;
    // v14.40 (slice 1695): filter-chip colour melt flag — armed
    // only by setDlFilterMode (chip tap + search long-press
    // cycle), consumed by applyDlFilter's tail below. The tail
    // repaints the chips on every pass, so a melt called in
    // setDlFilterMode would be cancelled at once by the tail's
    // instant repaint (setTextColorNow cancels in-flight melts);
    // the flag rides the same arm point as dlFilterChange
    // (v14.24) / dlFilterEmptyFade (v14.25), so a tap on the
    // already-active chip returns before arming and never melts,
    // and rotations restore dlFilterMode by direct field
    // assignment and never call setDlFilterMode, so they never
    // melt either. The long-press cycle melts too: it is a
    // deliberate user gesture, and the rows pour with it
    // (v14.24) — the same rhythm as a chip tap. A reload landing
    // inside the 250ms melt just stamps the final colour early
    // via the tail's instant path; the end state is always
    // right, the melt is only shortened.
    private boolean dlFilterMelt = false;
    // v2.55: delete-change entrance flag — set only by a confirmed
    // single-row delete below (delete-all never sets it: an emptied
    // list has no rows to pour; its empty view fades via dlEmptyFade
    // since v2.59, instead of staying instant as noted here before).
    // v2.94: exception — a PARTIAL delete-all (some files deleted,
    // some remaining) now arms it too, so the surviving rows pour.
    private boolean dlDeleteChange = false;
    // v15.16 (slice 1779): the single-row delete's rank-close glide — the old display positions of the visible rows at the moment a confirmed delete rebinds the list (see doDelete below). getView's pour branch skips the pour for a row whose old position sits above its new one, and the posted glide below parks that row at its old top and glides it home. Identity-keyed by file path, never by view: the ListView recycles views by position, so the view showing a path after the rebind is not necessarily the one that showed it before. Armed by doDelete and doDeleteAll, cleared by the posted glide runnable; a row above the deleted one keeps oldPos == pos and pours as today.
    private java.util.HashMap<String, Integer> dlDelGlidePos = null;
    // v15.19 (slice 1782): old display positions for the live-arrival rank-close glide (see the tick's v4.00 branch) — file path -> old display position, armed by a live directory-signature change, cleared by the posted glide runnable; a newer arrival re-arms it first.
    private java.util.HashMap<String, Integer> dlArrGlidePos = null;
    // v15.21 (slice 1784): old display positions for the search/sort/filter/return set-change rank-close glide (see captureDlSetGlide below) — file path -> old display position, armed by applyDlFilter's own start-capture, cleared by the posted glide runnable; a newer set change re-arms it first. dlSetGlideFirst84 holds the first visible position at arm time, so the post can tell whether the window moved.
    private java.util.HashMap<String, Integer> dlSetGlidePos = null;
    private int dlSetGlideFirst84 = -1;
    // v2.57: return-change entrance flag — armed only by onResume
    // after a real pause (see onPause/onResume below), never by a
    // fresh open or a rotation (both are new instances, so the
    // pause marker is false there).
    private boolean dlReturnChange = false;
    // v14.59 (slice 1716): library-footer melt arm — set ONLY by
    // the 1s tick's track-change branch below (the v4.66 footer
    // rebind), consumed at the top of updateTotal. A track change
    // while the library sits open (auto-advance, or a Next tap on
    // the strip / notification / Room) rewrites the footer's Up
    // Next line with neither dlDeleteChange nor dlReturnChange
    // armed, so the line used to snap to the next talk's title in
    // one frame while the sounding row melted beside it (v14.49).
    // Scoped to this call site on purpose: a search keystroke
    // (v12.37, updateTotal per keystroke), a chip tap, a sort
    // change, a queue-menu move or a mark change never arms it,
    // so typing or tapping can never re-fire the melt — a missed
    // melt, never a shimmer. Consume-once: a track change landing
    // while the shelf is empty (the fade-out branch) consumes the
    // arm harmlessly.
    private boolean dlFooterTrackChange59 = false;
    // v15.40 (slice 1911): the playing row's live-suffix key —
    // see the tick below. dlRowSufKey40 is the structural class
    // of the sleep / ended suffixes ("-"/"C"/"S"/"F" +
    // "-"/"E"); dlRowSufCur40 is the track it belongs to, so a
    // track change adopts instead of fading.
    private String dlRowSufKey40 = null;
    private String dlRowSufCur40 = null;
    private boolean dlWasPaused = false;
    // v8.55: share-chooser suppress, mirroring Room suppressBgPause /
    // Talks suppressSharePause — the library's four share choosers
    // (shown set, shown favourites, shown unplayed, single talk)
    // used to open with no suppress at all, so with background
    // playback off the library's onPause instant-pause stopped the
    // playing file the moment the chooser opened, and the 600ms
    // delayed check would have paused it anyway. Set before every
    // createChooser below, cleared on resume, read in onPause.
    private boolean suppressDlSharePause = false;
    // v11.92: same class as the share chooser above — the runtime
    // permission dialog is a transient system activity too
    // (GrantPermissionsActivity takes focus, so onPause runs while
    // the listener is only answering the prompt). With background
    // playback off, that pause used to stop the talk for no visible
    // reason. Set inside requestReadPermission() (its only callers
    // are onCreate and the empty-text retry), cleared on resume
    // like the share flag, so a real leave after the dialog
    // still pauses.
    private boolean suppressPermPause92 = false;
    // v4.00: live library refresh — the foreground twin of the v2.57
    // return pour. A download that finished while this screen sat
    // in the back stack appeared on the onResume reload, but one
    // that finished while the library sat OPEN never appeared
    // until the screen was left and re-entered: the 1s tick only
    // re-bound playing state, never re-scanned Downloads/Dhamma.
    // The tick now watches a directory signature (sorted .mp3
    // names + lengths); a signature that differs from the last
    // loadList and then holds steady for two consecutive ticks
    // reloads the list, so a still-growing partial download can
    // never trigger a reload storm, and the new rows pour in
    // with the library cascade's own fade + rise (dlLiveArrival
    // branch in applyDlFilter, same guard as search/sort/delete/
    // return). A removal (another app deleting a file) reloads
    // the same way once its signature holds steady. The search
    // text, sort and scroll position survive, because loadList
    // keeps them; the fresh-open glide and jump flags are already
    // consumed by then, so a live reload can never re-glide or
    // re-jump. Visual + list only; playback, download and
    // delete paths untouched.
    private String dlDirSig = null;
    // v4.27: in-progress download scan (DownloadManager) — this
    // app's jobs only, so other apps' downloads never count.
    // Cached fields; updateTotal reads them, never the manager.
    private int dlProgCount = 0;
    private String dlProgFirstTitle = "";
    private int dlProgFirstPct = -1;
    private String dlProgSig = "";
    // v16.13 (slice 2398, D2): the live-download jobs behind the
    // "Downloading" section — one DlProgJob98 (title + pct + bytes + paused) per
    // job, built in the SAME scanDlProgress pass that feeds the
    // footer, so the section's row count can never disagree with
    // the footer "⏳ N" (one scan, one job set). dlProgJobsSig98
    // is the painted signature the section refresh gates on
    // (count + every title + every pct); dlProgJobsPainted98 is
    // the last signature painted (null = never painted, so a
    // theme flip repaints by clearing it).
    private static class DlProgJob98 {
        final String title;
        final int pct;
        // v16.47 (slice 2788, D3): the bytes/status scanDlProgress already read -- kept now so the row can name MB landed and a paused job cannot masquerade as running.
        final long done;
        final long total;
        final boolean paused;
        DlProgJob98(String t, int p, long d, long tot, boolean paused2788) {
            title = t; pct = p; done = d; total = tot; paused = paused2788;
        }
    }
    private java.util.List<DlProgJob98> dlProgJobs98 =
            new java.util.ArrayList<DlProgJob98>();
    private String dlProgJobsSig98 = "";
    private String dlProgJobsPainted98 = null;
    // v16.53 (slice 2841, D1): last painted fill fraction per
    // downloading job title, so a rebuilt row glides its bar
    // from where the last paint left it instead of snapping;
    // cleared when the section empties.
    private java.util.Map<String, Float> dlProgFrac2841 =
            new java.util.HashMap<String, Float>();
    private String dlDirPendingSig = null;
    private int dlDirPendingTicks = 0;
    private boolean dlLiveArrival = false;
    // v2.59: delete-to-empty empty-state fade flag — set only by a
    // confirmed delete (single row, or delete-all) that empties the
    // whole library; consumed by applyDlFilter's empty-view block.
    private boolean dlEmptyFade = false;
    // v2.83: permission-grant empty-view fade flag — set only by
    // the granted branch of onRequestPermissionsResult below, and
    // consumed by the loadList() it triggers (see there).
    private boolean dlPermGrantFade = false;
    // v2.25: playing-row pulse — at most one row is ever playing,
    // so a single animator + its view is enough; getView cancels
    // it whenever that view is rebound non-active or recycled.
    private android.animation.ObjectAnimator dlPulse = null;
    private android.view.View dlPulseView = null;
    // v3.18: pulse-start settle flag — mirrors the Room drawer's
    // v3.17 settle. An icon caught mid-stop-fade (alpha < 1) must
    // glide to 1 first, not jump to the pulse loop's first keyframe
    // (exactly 1f) in one frame. While settling, dlPulseView
    // already points at the icon, so a rebind of the still-playing
    // row (dlPulseView == state) leaves it alone and the settle's
    // end action starts the loop; a pause or a leave clears the
    // flag with the view.
    private boolean dlPulseSettling = false;
    // v15.31 (slice 1825): per-path last-shown state glyph — the
    // flip's "last" record, keyed by file path (not by view tag: a
    // recycled view's tag would lie about its file's glyph, so a
    // scroll-in could flip a row that never changed while a real
    // flip could be missed). Cleared in refreshLibMarkCache below
    // with the other per-load maps, so a load, rotation restore or
    // filter/sort rescan re-adopts every glyph instantly on top of
    // the list pour (the v14.49 priming rule) instead of flipping
    // rows the user never saw change.
    private java.util.HashMap<String, String> dlStateGlyphByPath =
            new java.util.HashMap<String, String>();
    // v2.05: has loadList() actually populated the list at least once?
    // A jump delivered before that (notification tap racing the first
    // load, or a tap while the list is still empty) must stay pending
    // for the next loadList instead of being consumed by applyJumpOnce
    // while entries are still empty — see below.
    private boolean dlListLoaded = false;

    private void applyJumpOnce() {
        if (jumpDone || jumpPath == null || dlListView == null) return;
        // v11.43: queue-only survives a no-scroll jump — the Talks
        // v11.42 defect class on the library surface. The old code
        // exited queue-only FIRST, so a jump to a deleted/absent
        // file, or a jump delivered before the list loaded (target
        // not yet known to be absent, just not loaded), silently
        // dropped the queue-only view even though nothing
        // scrolled. Exit only once a real row is found: the
        // exit is still required before setSelection, because a
        // shelf index is not a queue index — it just moves to
        // after the target lookup, beside the scroll itself.
        for (int i = 0; i < shownDl.size(); i++)
            if (shownDl.get(i).file.getAbsolutePath().equals(jumpPath)) {
                if (libQueueOnly) {
                    libQueueOnly = false;
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
                jumpDone = true;
                dlListView.setSelection(i);
                return;
            }
        // v2.03: jump surviving a filter — the target exists in the
        // library but the typed search hides it from the shown list,
        // so the old code scrolled nowhere. Clearing the search
        // rebuilds the full list through the watcher (synchronous),
        // then the scroll lands.
        boolean inLib = false;
        for (Entry e : entries)
            if (e.file.getAbsolutePath().equals(jumpPath)) { inLib = true; break; }
        if (inLib && dlSearchField != null) {
            dlSearchField.setText("");
            for (int i = 0; i < shownDl.size(); i++)
                if (shownDl.get(i).file.getAbsolutePath().equals(jumpPath)) {
                    if (libQueueOnly) {
                        libQueueOnly = false;
                        if (adapter != null) adapter.notifyDataSetChanged();
                    }
                    jumpDone = true;
                    dlListView.setSelection(i);
                    return;
                }
        }
        // v2.05: only give up once the list has actually loaded. The
        // old code marked the jump done up front, so a jump delivered
        // while entries were still empty (target not yet known to be
        // absent — just not loaded) was consumed and never landed,
        // even though the next loadList would have found it. A jump
        // to a file that is provably absent after a load still ends
        // here, so a deleted file never re-jumps on every return.
        if (dlListLoaded) jumpDone = true;
    }

    // v4.63: play the dead-library continue target once, against
    // the loaded shelf. The bound path is the row tap's own play
    // (saveLastLibrary anchor + saved-spot resume + glide); the
    // unbound path queues through pendingDlPath, which the bind
    // callback already plays from the saved spot and glides to.
    // A target already playing just glides (a live session never
    // reaches here, but a double flush must not restart it), and
    // a target absent from the shelf ends the attempt — this tail
    // runs on every return reload, so an unconsumed target would
    // otherwise replay the file on every return.
    private void applyAutoPlayOnce() {
        if (autoPlayDone || autoPlayPath == null) return;
        Entry target = null;
        for (Entry e : entries)
            if (e.file.getAbsolutePath().equals(autoPlayPath)) { target = e; break; }
        if (target == null) {
            if (dlListLoaded) autoPlayDone = true;
            return;
        }
        autoPlayDone = true;
        if (service != null) {
            if (autoPlayPath.equals(service.getCurrentUrl())) {
                glideToDlPath(autoPlayPath);
                return;
            }
            saveLastLibrary(autoPlayPath, target.title);
            service.play(autoPlayPath, target.title, savedPosForFile(autoPlayPath));
            if (adapter != null) adapter.notifyDataSetChanged();
            glideToDlPath(autoPlayPath);
        } else {
            pendingDlPath = autoPlayPath;
            pendingDlTitle = target.title;
            pendingDlRestart = false;
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        // v2.05: keep the new intent as this activity's intent, like
        // the Room's onNewIntent has since v1.70 — without it, a Next
        // queued here (service not bound yet, or list not loaded)
        // vanished on rotation: the recreated activity re-read the
        // OLD intent, which carries no ACTION_NEXT, and the pending
        // flag lived only in memory. The bundle save/restore below
        // covers the same case; setIntent keeps the two in step.
        if (intent != null) setIntent(intent);
        // v1.94: SINGLE_TOP reuse (notification tap) delivers the new
        // jump target here, not through onCreate — apply it against
        // the already-loaded list instead of ignoring it.
        if (intent != null && intent.getStringExtra("jumpPath") != null) {
            jumpPath = intent.getStringExtra("jumpPath");
            jumpDone = false;
            applyJumpOnce();
        }
        // v4.63: same SINGLE_TOP delivery as jumpPath, for a
        // continue tap that lands on an already-open library.
        if (intent != null && intent.getStringExtra("autoPlayPath") != null) {
            autoPlayPath = intent.getStringExtra("autoPlayPath");
            autoPlayDone = false;
            applyAutoPlayOnce();
        }
        if (intent != null && ACTION_NEXT.equals(intent.getAction())) handleLibNext();
        if (intent != null && ACTION_PREV.equals(intent.getAction())) handleLibPrev(); // v4.23
        if (intent != null && ACTION_QUEUE.equals(intent.getAction())) openLibQueueView(); // v4.77
    }

    // v1.93: the library session anchor Main's Mp3 Player nav
    // returns to (v1.92 fixed only the notification tap — Main
    // still refused a library session, lastPage being empty).
    // Written on every file play below; Room's saveLastTalk
    // writes lastKind="room", so the newest session always wins.
    private void saveLastLibrary(String path, String title) {
        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                .putString("lastKind", "lib")
                .putString("lastLibPath", path)
                .putString("lastLibTitle", title).apply();
    }

    // v2.03: notification / headset Next for a library session —
    // advance past the service's current file in the shown list
    // (falling back to the full list when a search hides it),
    // wrapping like auto-advance, honouring the saved spot like a
    // row tap. Not bound / list not loaded yet = remember it; the
    // bind callback and loadList both flush it, so no tap is lost.
    // v2.95: premium play-start glide — auto-advance (v2.63) and
    // notification Next (v2.63) already glide to the new file, but
    // play-all and random-play started playback with no scroll at
    // all, so a random pick off-screen left nothing visibly
    // following the music (its pulse row sat unseen). Glide to the
    // started file's row in the shown list; a filtered-out file
    // has no visible row, so nothing scrolls. Visual only.
    private void glideToDlPath(String path) {
        if (dlListView == null || path == null) return;
        // v4.58: in queue-only view the scroll target is the queue
        // index, not the shelf index; a file outside the queue
        // (the playing file is never queued) has no row to glide
        // to, so nothing scrolls.
        if (libQueueOnly) {
            int qi = libQueueCache.indexOf(path);
            if (qi >= 0) dlListView.smoothScrollToPosition(qi);
            return;
        }
        for (int i = 0; i < shownDl.size(); i++)
            if (shownDl.get(i).file.getAbsolutePath().equals(path)) {
                dlListView.smoothScrollToPosition(i);
                return;
            }
    }

    // v15.57 (slice 2002): "Jump to the playing file" — the Downloaded list's floating gold ▶ button that glides to the sounding file when it has scrolled off-screen. The jump already existed two ways, both hidden or conditional — the header long-press (v4.15) and the fresh-open landing (v3.95) — but while browsing with a live session, a listener who scrolled away from the playing row had no visible way back: the header is off-screen exactly when the jump is needed, the same visible, reachable-form class as the Talks back-to-top (1940) and jump-to-playing (1994) buttons. The button sits at the list's bottom-end corner (88dp above the ↑, the Talks stacking — slice 2003). Pure index logic lives in DlJumpPlaying; the Activity owns the button, the scroll listener, the glide and the fade.
    private void wireDlPlayingBtn() {
        // v16.65 (slice 2960, D2): the floating jump
        // button morphs on click but never squashed
        // under the finger -- the gold circle read dead
        // on DOWN beside the back-to-top twin that
        // already squashes (v16.62 D3). Fx.press wires
        // the shared DOWN squash / UP spring-back; the
        // click morph is untouched (it returns false)
        // and the fade owns alpha only.
        dlPlayingBtn = findViewById(R.id.dlPlayingBtn);
        if (dlPlayingBtn != null) Fx.press(dlPlayingBtn);
        if (dlPlayingBtn != null) dlPlayingBtn.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                // v10.43: bound-trackless stop — liveSession stays true but the mirror is false, so toast instead of gliding to a stopped file (the v4.15 guard verbatim: no_file_playing, the library's own word).
                if (dlListView == null || libDisplayCount() == 0 || !AudioService.liveSession || !AudioService.liveHasTrack) {
                    android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "no_file_playing"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    String livePath = libRowPlayingPath;
                    if (livePath == null || livePath.length() == 0) {
                        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "no_file_playing"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Tap-time re-resolution over the fresh shelf (the v13.13 rule): the button can sit visible across a rebuild, so the cached shelf index may have moved; the display index is re-read from the live view below (the v4.58 mapping, so queue-only view reads queue order).
                    java.util.ArrayList<String> shelfPaths02 = new java.util.ArrayList<String>();
                    for (Entry e02 : entries) shelfPaths02.add(e02 == null ? null : e02.file.getAbsolutePath());
                    int shelf02 = DlJumpPlaying.findIndex(shelfPaths02, livePath);
                    if (shelf02 < 0) {
                        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "no_file_playing"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    java.util.ArrayList<String> dispPaths02 = new java.util.ArrayList<String>();
                    for (int i02 = 0; i02 < libDisplayCount(); i02++) {
                        Entry de02 = libEntryAtDisplay(i02);
                        dispPaths02.add(de02 == null ? null : de02.file.getAbsolutePath());
                    }
                    int disp02 = DlJumpPlaying.findIndex(dispPaths02, livePath);
                    // v12.54: a shown target glides to its display position with the view untouched; only a target filtered OUT of the shown list (or hidden by the queue-only view — the playing file is never queued, v4.58) clears search/filter first, so the shelf index means something again. The clear mirrors the ✕ long-press reset (v4.19/v4.95): filter mode back to All with its hint, query cleared, queue view exited — no sort reset (sort never hides a row, the 1994 rule).
                    if (DlJumpPlaying.needsClear(disp02, shelf02)) {
                        if (libQueueOnly) libQueueOnly = false;
                        boolean filterWas02 = dlFilterMode != 0;
                        if (dlFilterMode != 0) { dlFilterMode = 0; refreshDlFavHint(); }
                        if (dlSearchField != null && dlSearchField.getText().length() > 0) dlSearchField.setText("");
                        if (filterWas02) { dlFilterChange = true; applyDlFilter(); updateTotal(); }
                        else applyDlFilter();
                    }
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    // v4.28: same keyboard rule as the header tap — a successful glide moves the list, so the keyboard hides with it; a refusal above keeps it, like the v4.22 empty-list refusals.
                    hideKeyboard(v);
                    glideToDlPath(livePath);
                } catch (Exception ignored) {}
            }
        });
        if (dlListView != null) dlListView.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) {}
            @Override public void onScroll(android.widget.AbsListView v, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                // v15.57 (slice 2003): the top button paints on the same scroll (the 1940 Talks shape — its only show rule is the first visible row, so no laid-out-window guard; the threshold keeps it hidden until row 8 anyway).
                paintDlTopBtn(firstVisibleItem);
                // v15.57 (slice 2002): the jump button paints on the same scroll — off-screen is its only show rule, so a laid-out window is required (count 0 means no layout yet; the 1994 Talks shape).
                if (visibleItemCount > 0) paintDlPlayingBtn(firstVisibleItem, firstVisibleItem + visibleItemCount - 1);
                // v15.58 (slice 2007): the ↓ button paints on the same scroll — off-screen is its only show rule, so the same laid-out-window guard.
                if (visibleItemCount > 0) paintDlUnheardBtn(firstVisibleItem, firstVisibleItem + visibleItemCount - 1);
            }
        });
    }

    // v15.57 (slice 2002): refresh the jump button's cached target — the shelf index and the display index of the live file, from the tick-fresh libRowPlayingPath (a live lib session for a shelf file, or the v13.17 Room-session mirror — a streamed talk has no shelf row, so both stay -1). Runs on rebuild / sounding change only, never on scroll; -1 while nothing live plays a shelf file.
    private void refreshDlPlayingTarget() {
        dlPlayingShelfIdx = -1;
        dlPlayingDisplayIdx = -1;
        if (libRowPlayingPath == null || libRowPlayingPath.length() == 0) return;
        java.util.ArrayList<String> shelfPaths = new java.util.ArrayList<String>();
        for (Entry e : entries) shelfPaths.add(e == null ? null : e.file.getAbsolutePath());
        dlPlayingShelfIdx = DlJumpPlaying.findIndex(shelfPaths, libRowPlayingPath);
        if (dlPlayingShelfIdx < 0) return;
        java.util.ArrayList<String> dispPaths = new java.util.ArrayList<String>();
        for (int i = 0; i < libDisplayCount(); i++) {
            Entry de = libEntryAtDisplay(i);
            dispPaths.add(de == null ? null : de.file.getAbsolutePath());
        }
        dlPlayingDisplayIdx = DlJumpPlaying.findIndex(dispPaths, libRowPlayingPath);
    }

    // v15.57 (slice 2002): the jump-to-playing-file state — shown only while a live shelf file has a cached target AND that row is off-screen (above or below the visible window), or hidden from the shown list by a filter or the queue-only view (then the tap clears first — the 1994 shape). The change gate keeps steady scrolls and the rebuild/restore repaints from re-touching the button; the show/hide melts (Fx.fadeIn/fadeOut, 180ms) instead of snapping, and a cancelled fade never strands it half-transparent (the v2.62 gen guard, the 1940 shape). A stop clears libRowPlayingPath on the next tick, so the button hides within a tick of the session ending.
    private void paintDlPlayingBtn(int firstVisible, int lastVisible) {
        if (dlPlayingBtn == null) return;
        boolean want = DlJumpPlaying.showFor(dlPlayingDisplayIdx, dlPlayingShelfIdx, firstVisible, lastVisible);
        if (want == dlPlayingShown) return;
        dlPlayingShown = want;
        if (want) {
            dlPlayingBtn.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(dlPlayingBtn, 180);
        } else {
            Fx.fadeOut(dlPlayingBtn, 180);
        }
    }

    // v15.57 (slice 2002): repaint from the list's own position after a scroll-less change — a rebuild (load / search / filter / sort), a rotation restore, or a sounding change can move the playing row off-screen with no scroll event, so read the position after layout and paint from it. Posted, because the first / last visible rows are only valid once the list has laid out (the 1940 shape).
    private void paintDlPlayingBtnFromList() {
        if (dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null) return;
                paintDlPlayingBtn(dlListView.getFirstVisiblePosition(), dlListView.getLastVisiblePosition());
            }
        });
    }

    // v15.58 (slice 2007): wire the ↓ button — one tap glides
    // to the first unheard file (not finished, not started past
    // 5s, not sounding — the 1920 dot gate minus the new-set,
    // restated for the library's own machinery: finished is a
    // filename in libListenedFiles, started is a spot in
    // libResumeMap, sounding is libRowPlayingPath). The tap
    // re-resolves everything fresh — the display paths, the
    // first index — so a finish or a mark while the button sat
    // visible can never glide to a stale row; the target is by
    // construction in the shown list, so no search/filter clear
    // is ever needed (unlike 2002). Any guard failure toasts
    // all_listened (the 1926 word), never scrolls nowhere. A
    // missing button simply never wires.
    private void wireDlUnheardBtn() {
        // v16.65 (slice 2960, D2): the floating jump
        // button morphs on click but never squashed
        // under the finger -- the gold circle read dead
        // on DOWN beside the back-to-top twin that
        // already squashes (v16.62 D3). Fx.press wires
        // the shared DOWN squash / UP spring-back; the
        // click morph is untouched (it returns false)
        // and the fade owns alpha only.
        dlUnheardBtn = findViewById(R.id.dlUnheardBtn);
        if (dlUnheardBtn != null) Fx.press(dlUnheardBtn);
        if (dlUnheardBtn != null) dlUnheardBtn.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                if (dlListView == null || libDisplayCount() == 0) {
                    android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "all_listened"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    refreshDlUnheardTarget();
                    if (dlUnheardTargetIdx < 0) {
                        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "all_listened"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Entry target07 = libEntryAtDisplay(dlUnheardTargetIdx);
                    if (target07 == null || target07.file == null) {
                        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "all_listened"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    // v4.28: same keyboard rule as the header tap — a successful glide moves the list, so the keyboard hides with it (the 1940 Talks tap has no keyboard to hide; this screen's search field does).
                    hideKeyboard(v);
                    glideToDlPath(target07.file.getAbsolutePath());
                } catch (Exception ignored) {}
            }
        });
    }

    // v15.58 (slice 2007): refresh the ↓ button's cached target
    // — the display position of the first unheard file, from the
    // per-load mark caches (libListenedFiles + libResumeMap,
    // refreshLibMarkCache) + the sounding exclusion
    // (libRowPlayingPath, exact-path equality — the DlJumpPlaying
    // world, no URL twins: the library queue holds paths, never
    // URLs). Runs on rebuild / mark / sounding change only, never
    // on scroll; -1 while every shown file is finished, started,
    // or sounding. The scan is over DISPLAY positions
    // (libDisplayCount / libEntryAtDisplay order), so the cached
    // index is the glide position directly — no shelf/display
    // split and no needsClear, unlike 2002: the target is by
    // construction in the shown list.
    private void refreshDlUnheardTarget() {
        dlUnheardTargetIdx = -1;
        if (libDisplayCount() == 0) return;
        java.util.ArrayList<String> dispPaths07 = new java.util.ArrayList<String>();
        for (int i07 = 0; i07 < libDisplayCount(); i07++) {
            Entry de07 = libEntryAtDisplay(i07);
            dispPaths07.add(de07 == null ? null : de07.file.getAbsolutePath());
        }
        dlUnheardTargetIdx = DlJumpUnheard.firstIndex(dispPaths07, libListenedFiles, libResumeMap, libRowPlayingPath);
    }

    // v15.58 (slice 2007): the ↓ state — shown only while a
    // first unheard file exists AND its row is off-screen (above
    // or below the visible window, the REUSED DlJumpPlaying.
    // wantShown gate). The change gate keeps steady scrolls and
    // the rebuild/restore repaints from re-touching the button;
    // the show/hide melts (Fx.fadeIn/fadeOut, 180ms), the 1940
    // shape. A finish moves the target on the next change tick,
    // so the button hides within a tick of the last fresh file
    // being heard.
    private void paintDlUnheardBtn(int firstVisible, int lastVisible) {
        if (dlUnheardBtn == null) return;
        boolean want = dlUnheardTargetIdx >= 0
                && DlJumpPlaying.wantShown(dlUnheardTargetIdx, firstVisible, lastVisible);
        if (want == dlUnheardShown) return;
        dlUnheardShown = want;
        if (want) {
            dlUnheardBtn.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(dlUnheardBtn, 180);
        } else {
            Fx.fadeOut(dlUnheardBtn, 180);
        }
    }

    // v15.58 (slice 2007): repaint from the list's own position
    // after a scroll-less change — a rebuild (load / search /
    // filter / sort), a rotation restore, or a sounding change
    // can move the first unheard row off-screen with no scroll
    // event. Posted, because the first / last visible rows are
    // only valid once the list has laid out (the 1940 shape).
    private void paintDlUnheardBtnFromList() {
        if (dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null) return;
                paintDlUnheardBtn(dlListView.getFirstVisiblePosition(), dlListView.getLastVisiblePosition());
            }
        });
    }

    // v16.00 (slice 2266): "Continue listening" row — the one-tap
    // return to this library's most recently listened half-heard
    // file (saved spot over 5s, not finished, not the sounding
    // file), the Downloaded mirror of the Talks chooser's
    // talkContinueRow (v15.43, slice 1932). Rides the 1s tick
    // beside refreshLibQueuePreview (load / return / tick), after
    // it — libRowPlayingPath is fresh for the tick by then — and
    // after refreshLibMarkCache, so libResumeMap + libListenedFiles
    // + libUrlToPath are fresh. Hidden while a search or filter
    // narrows the list (dlQuery / dlFilterMode — the picked file
    // may be hidden) or the queue-only view shows (libQueueOnly);
    // sort never hides it (sort only reorders, like the chooser).
    // Change-gated on path + pos, so steady ticks touch no view.
    // Shows with the chooser row's fade idiom (fadeIn 250 /
    // fadeOut 200). Tap plays the file in place from its saved
    // spot — the row tap's own funnel (hideKeyboard + Fx.tap +
    // Fx.morph + the v11.65/v13.71 exists/length gate + trim +
    // pending when unbound + toggle when sounding + service.play
    // with savedPosForFile), never a Room open: the library rows
    // play in place (v4.22).
    private android.view.View dlContinueRow = null;
    private android.widget.TextView dlContinueTitle = null;
    private android.view.View dlContinueHair = null;
    private android.view.View dlContinueHairFill = null;
    private android.view.View dlContinueHairSpace = null;
    private float dlContinueHairFrac2844 = 0f;
    private String dlContinueHairPick2844 = "";
    private android.animation.ValueAnimator dlContinueHairAnim2844 = null;
    private String dlContinuePickKey = "";
    private String dlContinuePickPath = null;
// v16.07 (slice 2312): the Continue row gains its remaining time — the row already names its sayadaw (2272), its star (2287) and its resume position ("sayadaw · title ★ · mm:ss"); this appends the time still to go (" · 1h 20m left", remaining = total length − position) over the SAME pick (path66 — the DlContinuePick pick), resolved with the 2301 single-get idiom (libDurMap.get(path66), null/<=0 skipped — the two-leg resolve is already folded into libDurMap at build time, ~lines 448–461) and formatted by the EXISTING qTotalFmtDur2301 (the 2295 idiom — "2h 15m" with hs_hour/hs_min/hs_sec, Myanmar digits in Burmese), so no new formatter and no new Lang key; hidden-when-0, an unknown length or a remaining <= 0 keeps exactly today's text, never a guessed time, never "· 0:00", never "left" with no number; one paint site (refreshDlContinueRow(), beside the position) — the remaining rides the change key (key66), so a duration arriving after the first paint repaints the row on the next tick instead of waiting for a new pick; the 2301 footer total (the whole shown list) and the 2308 Play-new total stay untouched.
    private String qTotalRemainSuf2312(long remMs66) {
        if (remMs66 > 0) return " · " + qTotalFmtDur2301(remMs66 / 1000) + " left";
        return "";
    }

    // v16.53 (slice 2844, D4): Continue-row progress hairline --
    // the chooser row's gold line (v13.97) under the Continue
    // title: fraction heard = resume spot / total length,
    // clamped 0.03-1 like the chooser, on the same 3dp
    // translucent-gold track. Unknown duration (frac 0) hides
    // it -- never a guessed fraction, and no % number (the
    // reserved Continue-row % text stays reserved). The fill
    // weight glides 350ms Decelerate from the last painted
    // fraction (the D1 downloading-bar idiom), growing in from
    // 0 on appear / pick change; the change key gates repaints,
    // so a steady tick never restarts the glide.
    private void paintDlContinueHair2844(float frac2844, String pick2844) {
        if (!pick2844.equals(dlContinueHairPick2844)) {
            dlContinueHairPick2844 = pick2844;
            dlContinueHairFrac2844 = 0f;
        }
        if (dlContinueHair == null || dlContinueHairFill == null || dlContinueHairSpace == null) return;
        // v16.67 (slice 2983, D5): the hairline melts in/out
        // instead of snapping VISIBLE/GONE while the row
        // melts and the fill glides -- Fx.crossfadeHairline
        // (250ms, recorded shown state, instant seed on the
        // first paint; the layout ships the track gone and
        // the row fade covers the entrance) owns the track
        // from here, the chooser/Library row idiom (v15.25).
        // This paint fn is the sole visibility writer on
        // the track, so nothing fights the recorded state.
        if (frac2844 <= 0f) {
            if (dlContinueHairAnim2844 != null) dlContinueHairAnim2844.cancel();
            dlContinueHairFrac2844 = 0f;
            Fx.crossfadeHairline(dlContinueHair, false);
            return;
        }
        Fx.crossfadeHairline(dlContinueHair, true);
        final float from2844 = dlContinueHairFrac2844;
        dlContinueHairFrac2844 = frac2844;
        final android.widget.LinearLayout.LayoutParams fillLp2844 =
                new android.widget.LinearLayout.LayoutParams(0,
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, from2844);
        final android.widget.LinearLayout.LayoutParams spaceLp2844 =
                new android.widget.LinearLayout.LayoutParams(0,
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f - from2844);
        dlContinueHairFill.setLayoutParams(fillLp2844);
        dlContinueHairSpace.setLayoutParams(spaceLp2844);
        if (dlContinueHairAnim2844 != null) dlContinueHairAnim2844.cancel();
        if (from2844 == frac2844) return;
        final android.view.View track2844 = dlContinueHair;
        dlContinueHairAnim2844 = android.animation.ValueAnimator.ofFloat(from2844, frac2844);
        dlContinueHairAnim2844.setDuration(350);
        dlContinueHairAnim2844.setInterpolator(new android.view.animation.DecelerateInterpolator());
        dlContinueHairAnim2844.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float f2844 = ((Float) a.getAnimatedValue()).floatValue();
                fillLp2844.weight = f2844;
                spaceLp2844.weight = 1f - f2844;
                track2844.requestLayout();
            }
        });
        dlContinueHairAnim2844.start();
    }

    private void refreshDlContinueRow() {
        String path66 = null;
        int posMs66 = 0;
        if (dlListLoaded && entries != null && !entries.isEmpty()
                && !libQueueOnly && dlFilterMode == 0
                && (dlQuery == null || dlQuery.length() == 0)) {
            path66 = DlContinuePick.pick(Prefs.statsRecent(DownloadedActivity.this),
                    libUrlToPath, libResumeMap, libListenedFiles, libRowPlayingPath);
            if (path66 != null) {
                Integer ms66 = libResumeMap == null ? null : libResumeMap.get(path66);
                posMs66 = ms66 == null ? 0 : ms66.intValue();
            }
        }
        // v16.01 (slice 2272): Continue row names its sayadaw —
        // every shelf row names its sayadaw (v5.47 per-load cache
        // from the dlSayadaw map) but the Continue row (2266)
        // showed title + " · mm:ss" only, on a multi-sayadaw
        // screen. The name comes from the same cache, keyed by
        // DlContinuePick.fileName(path66) — the v5.45 rule: a file
        // with no record keeps today's text exactly, never a
        // guessed name. The name rides the change key, so a name
        // appearing after a fresh loadList rebuilds the row on
        // the next tick instead of waiting for a new pick.
        String sd66 = "";
        if (path66 != null && libSayadawMap != null) {
            String sd = libSayadawMap.get(DlContinuePick.fileName(path66));
            if (sd != null) sd66 = sd;
        }
        // v16.03 (slice 2287): the Continue row names a favourited
        // talk with a star, after the title (the strips' star order,
        // 2280/2285 — never a prefix). libFavFiles is the shelf
        // rows' own source, built by refreshLibMarkCache with the
        // v8.43 exactly-one-claimant rule, so a dual-claimed file
        // never earns a star. The bit rides the change key, so a
        // favourite toggle re-renders the row on the next tick
        // instead of waiting for a new pick.
        boolean fav66 = path66 != null && libFavFiles.contains(DlContinuePick.fileName(path66));
        // v17.16 (slice 3257, D6): the Continue card names
        // the resume file's bookmark/playlist counts after
        // its star -- lib caches by filename, the same
        // DlContinuePick.fileName key the star reads. Both
        // counts ride key66 below, so a mark filed
        // elsewhere repaints the card.
        int bm66 = 0, pl66 = 0;
        if (path66 != null) {
            Integer bmN66 = libBmCount3237.get(DlContinuePick.fileName(path66));
            if (bmN66 != null && bmN66.intValue() > 0) bm66 = bmN66.intValue();
            Integer plN66 = libPlCount3242.get(DlContinuePick.fileName(path66));
            if (plN66 != null && plN66.intValue() > 0) pl66 = plN66.intValue();
        }
        // v16.07 (slice 2312): the remaining time — total length minus the resume position, via the 2301 single-get idiom; null/<=0/overrun all read 0, so the row keeps today's text.
        long remMs66 = 0;
        float hairFrac2844 = 0f;
        if (path66 != null) {
            Integer durMs66 = libDurMap == null ? null : libDurMap.get(path66);
            if (durMs66 != null && durMs66.intValue() > 0) remMs66 = (long) durMs66.intValue() - posMs66;
            if (remMs66 < 0) remMs66 = 0;
            // v16.53 (slice 2844, D4): fraction heard for the hairline -- the chooser gate (spot > 5s, known total, clamp 0.03-1); unknown total stays 0 and the line hides.
            if (durMs66 != null && durMs66.intValue() > 0 && posMs66 > 5000) {
                hairFrac2844 = Math.min(1f, (float) posMs66 / (float) durMs66.intValue());
                if (hairFrac2844 < 0.03f) hairFrac2844 = 0.03f;
            }
        }
        String key66 = path66 == null ? "" : path66 + "|" + posMs66 + "|" + sd66 + "|" + (fav66 ? "1" : "0") + "|" + remMs66 + "|" + Math.round(hairFrac2844 * 1000) + "|" + bm66 + "|" + pl66; // v17.16 (slice 3257, D6)
        if (key66.equals(dlContinuePickKey)) return;
        dlContinuePickKey = key66;
        dlContinuePickPath = path66;
        if (dlContinueRow == null) return;
        if (path66 == null) {
            paintDlContinueHair2844(0f, "");
            if (dlContinueRow.getVisibility() == android.view.View.VISIBLE) Fx.fadeOut(dlContinueRow, 200);
            return;
        }
        Entry e66 = null;
        for (Entry e : entries) if (e != null && e.file != null && e.file.getAbsolutePath().equals(path66)) { e66 = e; break; }
        // v16.01 (slice 2272): the sayadaw prefixes the title in
        // the same single ellipsized line — "sayadaw · title ·
        // mm:ss", the v5.48 preview-row order. sd66 is "" when
        // unknown, so the row keeps today's text exactly.
        // v16.55 (slice 2860, D1): the Continue row names its
        // percent heard -- the Downloaded twin of the Talks
        // row above: spot + time left + the 2844 hairline,
        // but never the number the library rows name
        // (qTotalPctSuf2337, v16.10). Same helper over the
        // hairline's own hairFrac2844, so text and bar can
        // never disagree; unknown total keeps hairFrac2844
        // = 0 and the helper returns "", so the row keeps
        // today's text exactly. The per-mille bucket
        // already rides key66.
        String pctSuf2860 = qTotalPctSuf2337(hairFrac2844);
        if (dlContinueTitle != null && e66 != null)
            dlContinueTitle.setText((sd66.length() > 0 ? sd66 + " · " : "") + e66.title + " · " + Fx.fmtTime(posMs66) + qTotalRemainSuf2312(remMs66) + pctSuf2860); // v17.16 (slice 3257, D6)
        paintDlContinueHair2844(hairFrac2844, path66);
        if (dlContinueRow.getVisibility() != android.view.View.VISIBLE) {
            dlContinueRow.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(dlContinueRow, 250);
        } else if (dlContinueRow.getAlpha() < 0.999f) {
            Fx.fadeIn(dlContinueRow, 250);
        }
    }

    // v15.57 (slice 2003): "Back to top" — the Downloaded list's floating gold ↑ button, the 1940 Talks mirror: the header tap (v4.13) already jumps to the top, but the header is off-screen exactly when the jump is needed, so deep in a long library the listener had to drag all the way back by hand. The button sits at the list's bottom-end corner (16dp, the Talks 1940 slot) and the ▶ jump button moves up to 88dp above it (the Talks stacking). Pure threshold logic lives in ScrollTop; the Activity owns the button, the scroll listener, the glide and the fade.
    private void wireDlTopBtn() {
        // v16.62 (slice 2932, D3): the back-to-top button
        // morphs on click but never squashed under the
        // finger -- the gold circle read dead on DOWN.
        // Fx.press wires the shared DOWN squash / UP
        // spring-back; the click morph is untouched (it
        // returns false) and the fade owns alpha only.
        dlTopBtn = findViewById(R.id.dlTopBtn);
        if (dlTopBtn != null) Fx.press(dlTopBtn);
        if (dlTopBtn != null) dlTopBtn.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                // v4.28: same keyboard rule as the header tap — a successful glide moves the list, so the keyboard hides with it (the 1940 Talks tap has no keyboard to hide; this screen's search field does).
                hideKeyboard(v);
                if (dlListView != null) dlListView.smoothScrollToPosition(0);
            }
        });
    }

    // v15.57 (slice 2003): the back-to-top state — shown once the first visible row passes ScrollTop's threshold, hidden at the top (the 1940 Talks shape verbatim: ScrollTop.visible, THRESHOLD 8 — about one screen of rows). The change gate keeps steady scrolls and the rebuild/restore repaints from re-touching the button; the show/hide melts (Fx.fadeIn/fadeOut, 180ms) instead of snapping, and a cancelled fade never strands it half-transparent (the v2.62 gen guard).
    private void paintDlTopBtn(int firstVisible) {
        if (dlTopBtn == null) return;
        boolean want = ScrollTop.visible(firstVisible);
        if (want == dlTopShown) return;
        dlTopShown = want;
        if (want) {
            dlTopBtn.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(dlTopBtn, 180);
        } else {
            Fx.fadeOut(dlTopBtn, 180);
        }
    }

    // v15.57 (slice 2003): repaint from the list's own position after a scroll-less change — a rebuild (load / search / filter / sort) or a rotation restore can land the list deep without a scroll event, so read the position after layout and paint from it. Posted, because the first visible row is only valid once the list has laid out (the 1940 shape). The rotation restore needs no separate hook: it setSelections inside loadList right after applyDlFilter(), whose tail already posts this repaint — the posted read sees the post-restore position.
    private void paintDlTopBtnFromList() {
        if (dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null) return;
                paintDlTopBtn(dlListView.getFirstVisiblePosition());
            }
        });
    }

    // v3.95: fresh-open glide to the playing file — the mirror of
    // the Talks fresh-open auto-scroll (v3.91) on the library
    // surface. A fresh library open from Settings carries no
    // jumpPath (unlike Main's Player nav and the notification
    // tap, both v1.94), so it used to land at the top while the
    // pulsing playing row + its v3.93 live position sat screens
    // away in a long library. Called from loadList's tail and
    // from the bind callback, whichever lands last: the first
    // call runs before the bind and waits (service null, flag
    // kept), the bind call glides once the track is known.
    // Guards: a jump target always wins (its own landing already
    // ran in loadList, so the glide is cancelled, never stacked);
    // a stopped session has no track (hasTrack, same guard as
    // v3.93) and consumes the flag; a streamed Room talk is no
    // downloaded file, so no row exists and the flag is consumed;
    // an already-visible row never scrolls (visible range checked
    // inside the post, after layout, like v3.94's return scroll);
    // the glide is posted, so it runs after this load's layout
    // pass and after the v2.12 first-load cascade's own post.
    // Rotation and back-stack returns never reach this: the flag
    // is armed only on a fresh creation and consumed on the
    // first attempt, while the v1.72 keep-scroll rule still owns
    // every return. Visual only.
    private void tryDlFreshGlide() {
        if (!dlFreshGlidePending || dlListView == null || !dlListLoaded) return;
        // A typed search narrows the shown list, so a glide now
        // could land on a filtered row or consume the flag on a
        // hidden track — wait (flag kept) for the next loadList,
        // which the search watcher already triggers on clear.
        if (dlSearchField != null && dlSearchField.getText().length() > 0) return;
        if (jumpPath != null) { dlFreshGlidePending = false; return; }
        if (service == null) return;
        if (!service.hasTrack()) { dlFreshGlidePending = false; return; }
        final String cur = service.getCurrentUrl();
        if (cur == null || cur.length() == 0) { dlFreshGlidePending = false; return; }
        for (int i = 0; i < shownDl.size(); i++) {
            if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                final int idx = i;
                dlFreshGlidePending = false;
                dlListView.post(new Runnable() {
                    @Override public void run() {
                        if (dlListView == null) return;
                        int first = dlListView.getFirstVisiblePosition();
                        int last = dlListView.getLastVisiblePosition();
                        if (idx >= first && idx <= last) return;
                        glideToDlPath(cur);
                    }
                });
                return;
            }
        }
        dlFreshGlidePending = false;
    }

    // v3.96: library return-glide to the playing file — the mirror
    // of the Talks return-scroll (v3.94) on the library surface.
    // The v1.72 keep-scroll rule owns every library return, so
    // after changing tracks in the Room (Next, drawer pick, or a
    // background auto-advance while this screen sat in the back
    // stack) and pressing back, the library still sat at its
    // pre-leave position with the sounding file — pulsing row +
    // v3.93 live position — possibly screens away, while the
    // v3.95 fresh-open glide only ever ran on a fresh creation.
    // On a back-stack return only (flag armed in onResume after a
    // real pause, never on creation or rotation), when the service
    // track differs from the track onPause anchored on leaving,
    // the list now glides to it instead of sitting at the old
    // position. Guards, mirroring v3.94/v3.95: a jump target always
    // wins; a stopped session has no track; a streamed Room talk
    // is no downloaded file, so no row exists and the anchor is
    // left alone (a later library play still glides on its return);
    // an already-visible row never scrolls (visible range checked
    // inside the post, after layout and after any theme-dip
    // rebind); an unchanged return leaves the browsed position
    // exactly alone, so keep-scroll is untouched for the common
    // case. The glide is ListView's own smooth scroll, posted so
    // it runs after this return's layout pass. Visual only; the
    // keep-scroll restore, sort, search, delete and download
    // reload paths are untouched, and no view is added.
    private void tryDlReturnGlide() {
        if (!dlReturnGlidePending || dlListView == null || !dlListLoaded) return;
        dlReturnGlidePending = false;
        if (jumpPath != null) return;
        if (service == null || !service.hasTrack()) return;
        final String cur = service.getCurrentUrl();
        if (cur == null || cur.length() == 0) return;
        if (cur.equals(lastSeenDlPlayingPath)) return;
        // v11.43: same queue-only guard as applyJumpOnce above —
        // the old code exited queue-only here, before the shelf
        // lookup, so a return whose playing file was deleted
        // mid-absence, or hidden by a search/filter, dropped the
        // queue-only view with no glide at all (the anchor is
        // deliberately left alone on a miss, so the next return
        // retries — only the view loss was wrong). Find the row
        // first; exit only when a real shelf row will scroll.
        // The playing file is never queued, so a queue-only row
        // for it cannot exist (v4.58) — the exit is still needed,
        // it just moves inside the found branch.
        for (int i = 0; i < shownDl.size(); i++) {
            if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                if (libQueueOnly) {
                    libQueueOnly = false;
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
                lastSeenDlPlayingPath = cur;
                dlListView.post(new Runnable() {
                    @Override public void run() {
                        if (dlListView == null) return;
                        int first = dlListView.getFirstVisiblePosition();
                        int last = dlListView.getLastVisiblePosition();
                        int idx = -1;
                        for (int j = 0; j < shownDl.size(); j++)
                            if (shownDl.get(j).file.getAbsolutePath().equals(cur)) { idx = j; break; }
                        if (idx < 0 || (idx >= first && idx <= last)) return;
                        glideToDlPath(cur);
                    }
                });
                return;
            }
        }
    }

    private void handleLibNext() {
        // v2.05: only a missing service queues the tap. The old
        // condition also queued it when both lists were empty — a
        // genuinely empty library then kept a stale pending Next
        // that fired on the next loadList, e.g. after an unrelated
        // download, advancing to a file the listener never asked
        // for. With nothing to advance to, drop it instead.
        if (service == null) {
            pendingDlNext = true;
            return;
        }
        if (shownDl.isEmpty() && entries.isEmpty()) {
            // ...except while the list has never loaded (permission
            // still pending, first load not run): then the empty
            // lists prove nothing, and the bind/loadList flush must
            // still get its chance — keep the tap queued for it.
            if (!dlListLoaded) {
                pendingDlNext = true;
                return;
            }
            pendingDlNext = false;
            return;
        }
        pendingDlNext = false;
        // v4.57: the hand queue outranks list order — a manual /
        // headset / notification / mini-player Next plays the
        // queued head first (consumed by takeLibQueueHead), like
        // the Room's queued-head-first Next (v4.32). A queue of
        // only deleted files falls through to list order below.
        // v11.73: skip-dead-files — takeLibQueueHead matches against entries (the last
        // scan), so a queued file deleted after it used to be played dead here; the
        // poll's v11.66 loop already keeps taking until a live head. Same shape: dead
        // heads are dropped by the take itself, never anchored, never played.
        Entry qe = null;
        boolean droppedDeadQe73 = false;
        while (true) {
            Entry cand73 = takeLibQueueHead();
            if (cand73 == null) break;
            // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
            if (cand73.file.exists() && cand73.file.length() > 0) { qe = cand73; break; }
            droppedDeadQe73 = true;
        }
        if (droppedDeadQe73)
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
        if (qe != null) {
            // v8.12: a manual queue-head Next is a heard-history
            // step too — v8.11 recorded only auto-advances, so a
            // hand-queue jump (heard A, Next to queued D) left
            // Previous falling back to D's shelf-neighbour, a file
            // never heard, instead of A; and when a trail already
            // existed (auto-advance to A), the jump's missing step
            // made the consume side clear the whole trail on the
            // cur != libTrailNext mismatch, losing the chain
            // behind A as well. Record the jump like the poll's
            // queue-head auto-advance does, but only when the file
            // being left is a live shelf file — a Room URL sounding
            // here must never enter the library trail (the poll's
            // foreignEnd75 guard gives it that guarantee; this
            // branch needs the explicit check). takeLibQueueHead
            // already skips the sounding file, and the helper's
            // same-file skip covers the no-track case. (v8.14:
            // the list-order branch below now records too — the
            // v8.12 "needs no record" claim held for one Previous
            // press only; see the v8.14 block below.) Deliberately
            // untouched: row taps (a tap is a fresh pick, not a
            // Next step), the consume side, and the service
            // background advance.
            String curBeforeQueueNext = service.getCurrentUrl();
            saveLastLibrary(qe.file.getAbsolutePath(), qe.title);
            service.play(qe.file.getAbsolutePath(), qe.title,
                    savedPosForFile(qe.file.getAbsolutePath()));
            if (curBeforeQueueNext != null && curBeforeQueueNext.length() > 0) {
                boolean liveShelf = false;
                for (Entry e : entries)
                    if (e.file.getAbsolutePath().equals(curBeforeQueueNext)) { liveShelf = true; break; }
                if (liveShelf) noteLibTrail11(curBeforeQueueNext, qe.file.getAbsolutePath());
            }
            // v11.17: a queued play is a branch, not the redo target
            // — it invalidates the redo stack (Room's forward
            // pop-or-clear), even though the queue outranked it.
            clearLibRedo17();
            if (adapter != null) adapter.notifyDataSetChanged();
            // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
            // queue-only view (or no-ops when the played file has no queue row), instead
            // of a shelf index into a queue-ordered list.
            glideToDlPath(qe.file.getAbsolutePath());
            return;
        }
        // v11.17: redo — after a trail-Previous, Next returns to the
        // file just left (Room v8.26 parity), outranked only by the
        // hand queue above and outranking shuffle/list-next below.
        // Popping consumes only the top, so repeated Next walks
        // the whole back-step chain; the play records its own
        // trail step, so a later Previous walks back again. A
        // stack whose trailNext no longer names the sounding file
        // is not trusted — it falls through to list order, which
        // clears it as a branching play below.
        String redoCur17 = service.getCurrentUrl();
        Entry redo17 = popLibRedo17(redoCur17);
        // v11.73: skip-dead-files — the poll's playLibRedoAdvance17 already refuses a redo
        // target deleted after the last scan (v11.66); this manual branch never did. The
        // pop already consumed the stack entry, so fall through to list order below.
        // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
        if (redo17 != null && (!redo17.file.exists() || redo17.file.length() <= 0)) {
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
            redo17 = null;
        }
        if (redo17 != null) {
            saveLastLibrary(redo17.file.getAbsolutePath(), redo17.title);
            service.play(redo17.file.getAbsolutePath(), redo17.title,
                    savedPosForFile(redo17.file.getAbsolutePath()));
            if (redoCur17 != null && redoCur17.length() > 0)
                noteLibTrail11(redoCur17, redo17.file.getAbsolutePath());
            if (adapter != null) adapter.notifyDataSetChanged();
            // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
            // queue-only view (or no-ops when the played file has no queue row), instead
            // of a shelf index into a queue-ordered list.
            glideToDlPath(redo17.file.getAbsolutePath());
            return;
        }
        String cur = service.getCurrentUrl();
        java.util.List<Entry> list = shownDl;
        int idx = -1;
        for (int i = 0; i < list.size(); i++)
            if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
        if (idx < 0) {
            list = entries;
            for (int i = 0; i < list.size(); i++)
                if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
        }
        if (list.isEmpty()) return;
        // v2.05: a manual Next used to die silently when the current
        // file was gone (deleted externally while playing) — the
        // tap cleared its pending flag and advanced nothing. Start
        // the list over instead, like the wrap rule for a found
        // track; a found track still advances to the next file.
        // v10.90: a found track with shuffle on advances to a
        // random shown file instead of list-next — the Room's
        // manual Next has played its shuffle pick since v4.36
        // and this screen's own auto-advance poll honours
        // effective shuffle (either flag, v7.33), but this manual
        // branch never checked either flag, so strip/headset/
        // notification Next in the library ignored a shuffle the
        // listener had just turned on. Queue-head above still
        // outranks it, the deleted-current restart and the
        // one-file replay are untouched, and the trail record +
        // glide below are generic over the picked entry.
        Entry e;
        if (idx < 0) e = list.get(0);
        else if (list.size() > 1
                && (dlShuffle || Prefs.shuffleOn(DownloadedActivity.this))) {
            int pick;
            do { pick = (int) (Math.random() * list.size()); } while (pick == idx);
            e = list.get(pick);
        } else e = list.get((idx + 1) % list.size());
        // v11.73: skip-dead-files — the pick above comes from the last scan, so a file
        // deleted after it used to be anchored and played dead (generic "check internet"
        // toast, no advance). Walk the same order the single pick implies — forward with
        // wrap, or a shuffled other file — for the first file still on disk; if every
        // candidate is gone, say so once and rescan instead of playing dead.
        // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
        if (!e.file.exists() || e.file.length() <= 0) {
            java.util.ArrayList<Integer> cand73 = new java.util.ArrayList<Integer>();
            boolean effShuffle73 = list.size() > 1
                    && (dlShuffle || Prefs.shuffleOn(DownloadedActivity.this));
            if (effShuffle73) {
                for (int ci = 0; ci < list.size(); ci++) if (ci != idx) cand73.add(ci);
                java.util.Collections.shuffle(cand73);
            } else if (idx < 0) {
                for (int ci = 0; ci < list.size(); ci++) cand73.add(ci);
            } else {
                for (int ci = idx + 1; ci < list.size(); ci++) cand73.add(ci);
                for (int ci = 0; ci < idx; ci++) cand73.add(ci);
            }
            Entry live73 = null;
            for (int ci : cand73) {
                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                if (list.get(ci).file.exists() && list.get(ci).file.length() > 0) { live73 = list.get(ci); break; }
            }
            if (live73 == null) {
                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                loadList();
                return;
            }
            e = live73;
        }
        saveLastLibrary(e.file.getAbsolutePath(), e.title);
        service.play(e.file.getAbsolutePath(), e.title,
                savedPosForFile(e.file.getAbsolutePath()));
        // v8.14: a manual list-order Next is a heard-history step
        // too — the v8.12 claim that it needs no record held for
        // ONE Previous press only. Chain: heard A, queue-jump to
        // D (trail [A], next D, v8.12), then list Next to E (D's
        // shelf successor). Without a record, Previous from E
        // mismatches (E != D), clears the whole trail, and falls
        // back to D by shelf luck — then the second Previous
        // walks to D's shelf predecessor, a file never heard,
        // instead of A. Recording the list step (trail [A, D],
        // next E) makes both presses walk true heard order, and
        // the same holds under a filtered/reordered shown list,
        // where the shelf-neighbour fallback is not the heard
        // file at all. Guarded exactly like the queue branch:
        // only a live shelf file is recorded, so a Room URL
        // sounding here, a deleted cur (idx < 0), or no track
        // never enters the trail; the helper's same-file skip
        // covers the one-file wrap. Row taps stay fresh picks
        // (v8.13 clear), auto-advances still record their own
        // way, Previous/consume untouched.
        if (cur != null && cur.length() > 0) {
            boolean liveShelf = false;
            for (Entry en : entries)
                if (en.file.getAbsolutePath().equals(cur)) { liveShelf = true; break; }
            if (liveShelf) noteLibTrail11(cur, e.file.getAbsolutePath());
        }
        // v11.17: a list/shuffle play is a branch — it invalidates
        // the redo stack (a redo that survived to here was either
        // untrusted by the gate or pruned, never the target).
        clearLibRedo17();
        if (adapter != null) adapter.notifyDataSetChanged();
        // v2.63: same follow as the auto-advance above — a headset /
        // notification Next used to switch the playing file while the
        // list stayed wherever it was, so the new file's pulse row
        // could sit off-screen unseen. Glide to it when it is in the
        // shown list (a fallback-to-full-list Next whose file is
        // filtered out has no visible row to glide to). Visual only.
        // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
        // queue-only view (or no-ops when the played file has no queue row), instead
        // of a shelf index into a queue-ordered list.
        glideToDlPath(e.file.getAbsolutePath());
    }

    // v8.11: record one auto-advance step for Previous — the
    // activity-side copy of AudioService.noteLibTrail11 (same keys,
    // same cap, same same-file skip). Only auto-advances record:
    // manual plays leave the trail alone, and the consume side
    // below invalidates it on any manual move.
    private void noteLibTrail11(String ended, String next) {
        try {
            if (ended == null || ended.length() == 0
                    || next == null || next.length() == 0
                    || ended.equals(next)) return;
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String raw = sp.getString("libPrevTrail", "");
            java.util.ArrayList<String> trail = new java.util.ArrayList<String>();
            if (raw != null && raw.length() > 0) {
                String[] parts = raw.split("\\n");
                for (int i = 0; i < parts.length; i++)
                    if (parts[i] != null && parts[i].length() > 0) trail.add(parts[i]);
            }
            trail.add(ended);
            while (trail.size() > 50) trail.remove(0);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < trail.size(); i++) {
                if (i > 0) sb.append("\n");
                sb.append(trail.get(i));
            }
            sp.edit().putString("libPrevTrail", sb.toString())
                    .putString("libTrailNext", next).apply();
        } catch (Exception ignored) {}
    }

    // v8.13: clear the library heard-history trail on a genuine manual
    // pick (row tap / long-press restart / random / play-all /
    // shuffled play-all / queue-dialog plays, and their pre-bind
    // queued form at the bind flush). v8.11 recorded only advances
    // and left manual picks to the consume side's mismatch clear —
    // but a pick that re-plays exactly libTrailNext (favourite
    // re-picked after another file, or a session resumed onto it)
    // passed the cur == libTrailNext guard, so the next Previous
    // walked a stale chain (and a later auto-advance record then
    // stacked fresh entries on top of the stale prefix, so the
    // stale entry resurfaced on the second Previous). Clearing
    // eagerly makes every manual pick a chain break, exactly as
    // the v8.11 design intended; toggle taps (same file) and
    // repeat-one replays never reach here, auto-advances still
    // record instead, Next/Prev keep their own rules, and the
    // strip continue tap (applyAutoPlayOnce) is deliberately
    // excluded — it resumes the session the trail belongs to.
    private void clearLibTrail13() {
        try {
            getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                    .remove("libPrevTrail").remove("libTrailNext").remove("libRedoTrail").apply();
        } catch (Exception ignored) {}
    }

    // v11.17: library redo stack — the Room got forward/redo in
    // v8.26, but the library's trail-Previous never had one: after
    // stepping back, Next played list-next/shuffle instead of the
    // file just left, and the step after that cleared the trail, so
    // the chain was lost. libRedoTrail is the redo stack (newline-
    // joined paths, oldest first, cap 50, same shape as
    // libPrevTrail): every trail-Previous pushes the file being
    // left, every redo-Next pops the top and plays it, and any
    // other fresh play clears the stack (a branch invalidates the
    // redo, exactly like the Room's forward pop-or-clear). A redo
    // play records its own trail step (noteLibTrail11), so a later
    // Previous walks back to the back-stepped-to file again. The
    // stack is only consulted while libTrailNext still names the
    // sounding file — the same trust guard consumeLibTrailPrev
    // uses — so a stale stack from an old session can never hijack
    // a fresh session's Next; manual picks clear it eagerly via
    // clearLibTrail13 above, and the strip-continue resume
    // (excluded from that clear, v8.13) keeps its session's redo
    // intact. Peek helpers never write prefs (the 1s tick must
    // never write); only a real pop persists a prune.
    private java.util.ArrayList<String> loadLibRedo17() {
        java.util.ArrayList<String> stack = new java.util.ArrayList<String>();
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String raw = sp.getString("libRedoTrail", "");
            if (raw != null && raw.length() > 0) {
                String[] parts = raw.split("\\n");
                for (int i = 0; i < parts.length; i++)
                    if (parts[i] != null && parts[i].length() > 0) stack.add(parts[i]);
            }
        } catch (Exception ignored) {}
        return stack;
    }
    private void saveLibRedo17(java.util.ArrayList<String> stack) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < stack.size(); i++) {
                if (i > 0) sb.append("\n");
                sb.append(stack.get(i));
            }
            getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                    .putString("libRedoTrail", sb.toString()).apply();
        } catch (Exception ignored) {}
    }
    private void clearLibRedo17() {
        try {
            getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                    .remove("libRedoTrail").apply();
        } catch (Exception ignored) {}
    }
    private void pushLibRedo17(String path) {
        try {
            if (path == null || path.length() == 0) return;
            java.util.ArrayList<String> stack = loadLibRedo17();
            if (!stack.isEmpty() && stack.get(stack.size() - 1).equals(path)) return;
            stack.add(path);
            while (stack.size() > 50) stack.remove(0);
            saveLibRedo17(stack);
        } catch (Exception ignored) {}
    }
    private Entry libRedoTopEntry17(String cur) {
        try {
            if (cur == null || cur.length() == 0) return null;
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String next = sp.getString("libTrailNext", "");
            if (next == null || !next.equals(cur)) return null;
            java.util.ArrayList<String> stack = loadLibRedo17();
            for (int i = stack.size() - 1; i >= 0; i--) {
                String p = stack.get(i);
                for (Entry e : entries)
                    if (e.file.getAbsolutePath().equals(p)) {
                        if (p.equals(cur)) return null;
                        return e;
                    }
            }
            return null;
        } catch (Exception ignored) { return null; }
    }
    private Entry popLibRedo17(String cur) {
        try {
            if (cur == null || cur.length() == 0) return null;
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String next = sp.getString("libTrailNext", "");
            if (next == null || !next.equals(cur)) return null;
            java.util.ArrayList<String> stack = loadLibRedo17();
            boolean changed = false;
            while (!stack.isEmpty()) {
                String p = stack.get(stack.size() - 1);
                Entry found = null;
                for (Entry e : entries)
                    if (e.file.getAbsolutePath().equals(p)) { found = e; break; }
                if (found == null) { stack.remove(stack.size() - 1); changed = true; continue; }
                if (p.equals(cur)) { if (changed) saveLibRedo17(stack); return null; }
                stack.remove(stack.size() - 1);
                saveLibRedo17(stack);
                return found;
            }
            if (changed) saveLibRedo17(stack);
            return null;
        } catch (Exception ignored) { return null; }
    }
    private java.util.ArrayList<Entry> libRedoPreviewEntries17(String cur) {
        java.util.ArrayList<Entry> out = new java.util.ArrayList<Entry>();
        try {
            if (cur == null || cur.length() == 0) return out;
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String next = sp.getString("libTrailNext", "");
            if (next == null || !next.equals(cur)) return out;
            java.util.ArrayList<String> stack = loadLibRedo17();
            boolean firstLive = true;
            for (int i = stack.size() - 1; i >= 0; i--) {
                String p = stack.get(i);
                Entry found = null;
                for (Entry e : entries)
                    if (e.file.getAbsolutePath().equals(p)) { found = e; break; }
                if (found == null) continue;
                if (firstLive) {
                    if (p.equals(cur)) return new java.util.ArrayList<Entry>();
                    firstLive = false;
                }
                out.add(found);
            }
        } catch (Exception ignored) {}
        return out;
    }
    // v11.17: poll auto-advance redo play — the same redo target
    // handleLibNext plays, for a file that ends naturally after a
    // back-step (Room parity: its background advance consults
    // forward via peekNextIndex). Same neighbours as the list
    // advance below it (2-arg play, announcement, glide, trail
    // record); only the top is consumed, so a chained advance
    // keeps walking the redo stack. False = no valid redo, and
    // the caller falls through to list/shuffle order.
    private boolean playLibRedoAdvance17(String cur) {
        try {
            Entry redo = popLibRedo17(cur);
            if (redo == null || service == null) return false;
            // v11.66: skip-dead-files — pop matches against entries (the last scan), so a
            // redo target deleted after it must not be played dead. The pop already
            // consumed the stack entry, so returning false lets the poll's list loop
            // pick the next live file instead of dying on the generic failure toast.
            // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
            if (!redo.file.exists() || redo.file.length() <= 0) {
                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                return false;
            }
            saveLastLibrary(redo.file.getAbsolutePath(), redo.title);
            // v12.20: resume the pick's saved spot (Room-advance
            // parity) — the 2-arg play restarted a half-heard file at 0.
            service.play(redo.file.getAbsolutePath(), redo.title,
                    savedPosForFile(redo.file.getAbsolutePath()));
            if (cur != null && cur.length() > 0)
                noteLibTrail11(cur, redo.file.getAbsolutePath());
            String sd = libSayadawMap.get(redo.file.getName());
            String sdSuffix = (sd != null && sd.length() > 0) ? " · " + sd : "";
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "next_prefix") + (libFavFiles.contains(redo.file.getName()) ? "★ " : "") + redo.title + sdSuffix, Toast.LENGTH_SHORT).show();
            // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
            // queue-only view (or no-ops when the played file has no queue row), instead
            // of a shelf index into a queue-ordered list.
            glideToDlPath(redo.file.getAbsolutePath());
            return true;
        } catch (Exception ignored) { return false; }
    }

    // v8.11: consume one heard-history step for Previous, or null
    // to fall back to list order. The trail is only trusted while
    // the sounding file is still the file the last recorded
    // advance started — a manual play since then clears it, so a
    // stale chain can never redirect a fresh session's Previous.
    // Stale tail entries (file deleted since the advance) are
    // dropped until a live shelf file remains; the consumed entry
    // becomes the new trailNext so repeated presses walk the
    // chain in heard order.
    private String consumeLibTrailPrev(String cur) {
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String next = sp.getString("libTrailNext", "");
            String raw = sp.getString("libPrevTrail", "");
            if (cur == null || cur.length() == 0
                    || next == null || !cur.equals(next)
                    || raw == null || raw.length() == 0) {
                if ((raw != null && raw.length() > 0)
                        || (next != null && next.length() > 0))
                    sp.edit().remove("libPrevTrail").remove("libTrailNext").apply();
                return null;
            }
            String[] parts = raw.split("\\n");
            java.util.ArrayList<String> trail = new java.util.ArrayList<String>();
            for (int i = 0; i < parts.length; i++)
                if (parts[i] != null && parts[i].length() > 0) trail.add(parts[i]);
            String hit = null;
            while (!trail.isEmpty()) {
                String cand = trail.remove(trail.size() - 1);
                // v11.73: skip-dead-files — entries is the last scan, so a trail file deleted
                // after it still matched here and Previous played it dead. A live step must
                // still be on disk; dead candidates keep dropping like stale ones.
                boolean live = false;
                for (Entry e : entries)
                    // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                    if (e.file.getAbsolutePath().equals(cand) && e.file.exists() && e.file.length() > 0) { live = true; break; }
                if (live) { hit = cand; break; }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < trail.size(); i++) {
                if (i > 0) sb.append("\n");
                sb.append(trail.get(i));
            }
            android.content.SharedPreferences.Editor ed = sp.edit();
            if (hit != null) {
                ed.putString("libPrevTrail", sb.toString());
                ed.putString("libTrailNext", hit);
            } else {
                ed.remove("libPrevTrail");
                ed.remove("libTrailNext");
            }
            ed.apply();
            return hit;
        } catch (Exception ignored) { return null; }
    }

    // v4.23: Previous parity — the mirror of handleLibNext
    // above, stepping BACK with the same wrap (first file wraps
    // to the last), the same saved-spot resume, the same
    // follow-glide, and the same queueing when unbound or
    // unloaded. Same streaming convention as the Room's
    // handlePrev: more than 3s into a file, Previous restarts
    // that file (a plain seek to 0, play state untouched)
    // instead of skipping. A current file that vanished
    // (deleted externally) steps to the LAST file — the
    // backward mirror of Next's restart-at-first.
    private void handleLibPrev() {
        if (service == null) {
            pendingDlPrev = true;
            return;
        }
        if (shownDl.isEmpty() && entries.isEmpty()) {
            if (!dlListLoaded) {
                pendingDlPrev = true;
                return;
            }
            pendingDlPrev = false;
            return;
        }
        pendingDlPrev = false;
        // v11.89: an ended track must not take the restart branch — after a natural
        // end with autoplay off, the position sits at the full duration (>3000), so
        // ⏮ used to seek to 0 and park the finished file paused, its ended state
        // consumed and the poll never advancing. An ended track falls through to the
        // previous-file walk below, like Next advances after an end.
        if (!service.hasTrackEnded() && service.getEffectivePosition() > 3000) { if (service.isBuffering()) service.restartFromStart(); else service.seekTo(0); return; }
        String cur = service.getCurrentUrl();
        // v8.11: heard-history Previous — when the sounding file is
        // still the file the last recorded auto-advance started
        // (libTrailNext), walk the trail instead of the shelf:
        // after a shuffle pick or a queue-head jump the
        // shelf-neighbour is a file never heard, while the trail
        // tail is the file actually heard before. Repeated presses
        // walk the chain (the consumed entry becomes the new
        // trailNext). Any manual move since the advance clears
        // the trail and falls through to list order below, so
        // Previous after a manual play behaves exactly as before.
        String trailPrev = consumeLibTrailPrev(cur);
        if (trailPrev != null) {
            // v11.17: record the redo step — the file being left is
            // what the next Next must return to (Room v8.26); cur
            // is still the pre-step file here, consume only moved
            // the trail pointers, and the play below has not run.
            pushLibRedo17(cur);
            String tTitle = null;
            for (Entry e : entries)
                if (e.file.getAbsolutePath().equals(trailPrev)) { tTitle = e.title; break; }
            if (tTitle == null) {
                String fn = new java.io.File(trailPrev).getName();
                if (fn.toLowerCase().endsWith(".mp3")) fn = fn.substring(0, fn.length() - 4);
                tTitle = fn;
            }
            saveLastLibrary(trailPrev, tTitle);
            service.play(trailPrev, tTitle, savedPosForFile(trailPrev));
            if (adapter != null) adapter.notifyDataSetChanged();
            // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
            // queue-only view (or no-ops when the played file has no queue row), instead
            // of a shelf index into a queue-ordered list.
            glideToDlPath(trailPrev);
            return;
        }
        java.util.List<Entry> list = shownDl;
        int idx = -1;
        for (int i = 0; i < list.size(); i++)
            if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
        if (idx < 0) {
            list = entries;
            for (int i = 0; i < list.size(); i++)
                if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
        }
        if (list.isEmpty()) return;
        Entry e = idx < 0 ? list.get(list.size() - 1)
                : list.get((idx - 1 + list.size()) % list.size());
        // v11.73: skip-dead-files — same class as the Next list branch: walk backward
        // from the pick (wrapping, like Previous itself) for the first file still on disk.
        // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
        if (!e.file.exists() || e.file.length() <= 0) {
            java.util.ArrayList<Integer> cand73 = new java.util.ArrayList<Integer>();
            if (idx < 0) {
                for (int ci = list.size() - 1; ci >= 0; ci--) cand73.add(ci);
            } else {
                for (int ci = idx - 1; ci >= 0; ci--) cand73.add(ci);
                for (int ci = list.size() - 1; ci > idx; ci--) cand73.add(ci);
            }
            Entry live73 = null;
            for (int ci : cand73) {
                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                if (list.get(ci).file.exists() && list.get(ci).file.length() > 0) { live73 = list.get(ci); break; }
            }
            if (live73 == null) {
                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                loadList();
                return;
            }
            e = live73;
        }
        saveLastLibrary(e.file.getAbsolutePath(), e.title);
        service.play(e.file.getAbsolutePath(), e.title,
                savedPosForFile(e.file.getAbsolutePath()));
        // v11.18: record the fallback step, Room v8.17 parity — the
        // trail branch above pushes redo, but this branch recorded
        // nothing, so a second Previous walked shelf neighbours
        // instead of the talk actually heard before. Recording the
        // step (live-shelf files only, idx >= 0, like the Next
        // branches' liveShelf guard) makes the next Previous walk
        // back to the file just left. Clear any stale redo first:
        // consume's invalid branch wipes the trail keys but leaves
        // libRedoTrail behind, and this record writes a fresh
        // libTrailNext that would otherwise make the redo gate
        // trust that stale stack. A deleted-current fallback
        // (idx < 0) keeps today's behaviour exactly.
        if (idx >= 0) {
            clearLibRedo17();
            noteLibTrail11(cur, e.file.getAbsolutePath());
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
        // queue-only view (or no-ops when the played file has no queue row), instead
        // of a shelf index into a queue-ordered list.
        glideToDlPath(e.file.getAbsolutePath());
    }

    // v1.93: saved resume position for a library file — the
    // service's saved spot counts when it names this file's path
    // OR the file's original talk URL (found through the v1.90
    // dlMap reverse lookup). A talk streamed from the Room and
    // then tapped in the library used to restart from 0, because
    // the old check only matched the file path, while the Room's
    // savedPosFor already matched both forms. Same >5s rule.
    private int savedPosForFile(String path) {
        try {
            android.content.SharedPreferences pp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String savedUrl = pp.getString("lastPosUrl", "");
            int savedPos = pp.getInt("lastPos", 0);
            org.json.JSONObject map =
                    new org.json.JSONObject(pp.getString("dlMap", "{}"));
            // v5.35: the global spot must not gate the per-talk
            // fallback below — an explicit stop clears the global
            // spot entirely, but other talks' map spots survive
            // it, and a cleared global used to return 0 here
            // before the fallback was ever reached. So the global
            // match is now a guarded block, not early returns.
            if (savedUrl.length() > 0 && savedPos > 5000) {
                if (path.equals(savedUrl)) return savedPos;
                java.util.Iterator<String> keys = map.keys();
                while (keys.hasNext()) {
                    String u = keys.next();
                    // v13.62 (F-1033-B-3): dlMap keys can be legacy
                    // http — compare by identity, not raw string.
                    if (SiteHttp.sameTalk(u, savedUrl)
                            && path.endsWith("/" + map.optString(u, "")))
                        return savedPos;
                }
            }
            // v5.35: per-talk fallback — the global spot above
            // only ever covered the most recent talk, so any
            // other half-heard file restarted from 0 even though
            // v5.34's map holds its spot (the service writes it
            // under both forms on every checkpoint/pause/seek).
            // Same >5s rule as the Room's savedPosFor. The
            // stream-form lookup covers a spot saved while
            // streaming, before this file was downloaded.
            int per = Prefs.talkPosGet(DownloadedActivity.this, path);
            if (per > 5000) return per;
            // v8.44: the stream-form fallback below used to take the
            // FIRST dlMap claimant whose filename matches this
            // file, so a dual-claimed file (two talks mapped to
            // one name, creatable by the delivered v8.39, v8.40
            // stops new ones) resumed at the OTHER talk's saved
            // spot — a wrong jump inside this audio, the playback
            // twin of the v8.42/v8.43 display/mark fixes. Count
            // claimants for this file's name first (same exactly-
            // one rule): ambiguous files skip the stream-form
            // fallback and start from 0 instead of a wrong spot;
            // single-claim files behave exactly as before. The
            // global branch above is already safe (it matches
            // u.equals(savedUrl) exactly) and is untouched.
            String base844 = path.substring(path.lastIndexOf('/') + 1);
            int claim844 = 0;
            java.util.Iterator<String> keysC = map.keys();
            while (keysC.hasNext()) {
                String uc = keysC.next();
                String fnc = map.optString(uc, "");
                if (fnc.length() > 0 && fnc.equals(base844)) claim844++;
            }
            if (claim844 == 1) {
                java.util.Iterator<String> keys2 = map.keys();
                while (keys2.hasNext()) {
                    String u = keys2.next();
                    if (path.endsWith("/" + map.optString(u, ""))) {
                        int per2 = Prefs.talkPosGet(DownloadedActivity.this, u);
                        if (per2 > 5000) return per2;
                    }
                }
            }
        } catch (Exception ignored) {}
        return 0;
    }
    // v1.47: last shown playback state — the list only rebinds when it
    // changes (below), instead of every second.
    private boolean lastDlPlaying = false;
    // v1.87: same for the buffering-active state (see the row icon
    // below) — a hold/un-hold tap while buffering changes the icon
    // without changing isPlaying() or the track, so the old rebind
    // condition never refreshed the row after that tap.
    private boolean lastDlActive = false;
    private String lastDlTrack = null;
    // v14.49 (slice 1706): the newly-sounding shelf row's melt — the Talks chooser's v14.48 twin, restated for the library. dlSoundPrevPath is the sounding shelf path the rows were last bound against (libRowPlayingPath, set by refreshLibQueuePreview earlier in the same tick); dlSoundFadePath is the armed path the helper below fades in; dlSoundPrimed stays false until the first tick evaluation adopts the tracker, so a load or rotation restore never arms a fade on top of the list pour (v2.12). Consumed by fadeSoundingDlRow, which nulls it — a second tick without a new sounding change is a no-op — and the download-landing / delete arms are separate, so the melts never overwrite each other.
    private String dlSoundFadePath = null;
    private String dlSoundPrevPath = null;
    private boolean dlSoundPrimed = false;
    // v14.61 (slice 1718): the just-finished (departing) shelf row's
    // melt — the Talks chooser's v14.60 twin, restated for the
    // library. dlPrevSoundFadePath is the armed path the helper
    // below fades in. dlSoundPrimed (same first-tick adoption as
    // the sounding arm) stays false until the first tick evaluation
    // adopts the tracker, so a load or rotation restore never arms
    // a fade on top of the list pour (v2.12); a change discovered
    // on a back-stack return (primed, same instance) melts the row
    // as the return beat, like the sounding arm. Consumed by
    // fadePrevSoundDlRow, which nulls it — a second tick without a
    // new departing change is a no-op — and the sounding
    // (dlSoundFadePath), download-landing and delete arms are
    // separate fields, so the melts never overwrite each other.
    // The departing row is never the new sounding row in the same
    // tick (the arm only fires when the fresh path differs from
    // the old one), so the two fades never land on the same view.
    private String dlPrevSoundFadePath = null;
    // v14.05 (slice 1100): failed state the rows were last bound
    // against — the v1.47 tick's playing/track/active change
    // detection never saw a failure: a first failure while playing
    // flips isPlaying, but a same-talk retry that fails again
    // moves no playing/track/active flag, so its ▶ would sit
    // until the next rebind while the strip already said ⚠.
    private boolean lastDlFailed = false;
    // v1.85: which ended file the refresh already handled — the
    // Room got this marker in v1.69, the library never did. Without
    // it, an ended file that left the shown list (a search typed
    // after it ended, or autoplay off at the time) and later came
    // back into the list re-triggered auto-advance long after the
    // end, as if it had just finished. A no-match or autoplay-off
    // end is consumed at once (marked handled); any new play clears
    // the flag via the service's reset completion flag below, so a
    // replayed file still ends handled again.
    private String dlEndedHandledFor = null;
    // v3.93: library playing-row clock — same H:MM:SS shape as the
    // Room's formatTime (v1.47), local so this file needs no import.
    // v13.51: Locale.US on the %02d calls (fully qualified, still
    // no import) — same Burmese-phone mixed-digit defect as Fx.fmtTime.
    private static String fmtDlTime(int ms) {
        int total = Math.max(0, ms / 1000);
        if (total >= 3600)
            return (total / 3600) + ":" + String.format(java.util.Locale.US, "%02d", (total % 3600) / 60)
                    + ":" + String.format(java.util.Locale.US, "%02d", total % 60);
        return (total / 60) + ":" + String.format(java.util.Locale.US, "%02d", total % 60);
    }

    private boolean dlResumeStripMode = false;
    // v6.02: the sayadaw whose portrait the library strip last
    // showed (null = photo hidden) — Main's v6.00 / Talks'
    // v6.01 strip-photo guard, mirrored, so the 1s tick never
    // re-loads a face.
    private String dlStripPhotoName = null;
    private boolean lastDlStripPhotoRing = false;
    // v15.35 (slice 1850): sounding strip ring breath state —
    // the fields the helpers below own. dlStripPhotoRingBreath
    // is the running loop (null when still);
    // dlStripPhotoRingBreathBg is the background drawable
    // it writes (the photo is a child of the ring frame, so the
    // breath animates the drawable's alpha, never the view's —
    // the portrait stays solid);
    // dlStripPhotoRingBreathPending marks a delayed start
    // still waiting out the 250ms crossfade;
    // dlStripPhotoRingBreathGen vetoes a stale delayed start
    // after a state flip or an onPause cancel.
    private android.animation.ValueAnimator dlStripPhotoRingBreath = null;
    private android.graphics.drawable.Drawable dlStripPhotoRingBreathBg = null;
    private boolean dlStripPhotoRingBreathPending = false;
    private int dlStripPhotoRingBreathGen = 0;

    // v6.02: sayadaw portrait on the library strip — Main's v6.00
    // and Talks' v6.01 mirror, completing portrait parity across
    // all three mini-player surfaces. The library strip was the
    // last text-only one: a listener browsing downloads while a
    // talk played saw only title over name. The portrait
    // resolves through AudioService's once-per-process catalog
    // map (the library holds no catalog list), shown through
    // ImageLoader.load so a never-cached portrait reads as that
    // sayadaw's own gold initial circle until its download lands,
    // exactly like a grid row. A library session with no recorded
    // sayadaw keeps today's text-only strip, never a guessed face.
    // Called at every strip visibility edge below, so a hidden
    // strip never leaves a stale face behind, and a session switch
    // lands the new face on the same tick.
    private void syncDlStripPhoto(String name) {
        android.view.View pv = findViewById(R.id.nowStripPhoto);
        if (pv == null) return;
        // v13.90 (slice 1082): strip portrait sounding gold ring — the
        // frame's background is the shelf ring drawable (reused, no new
        // drawable) while a live session sounds, and nothing otherwise,
        // so the sounding sayadaw reads in a still screenshot on every
        // strip. The predicate is the strip's own live rule
        // (liveSession + liveHasTrack, the same gate the strip sync's
        // live branch uses) with the v3.99 sounding identity: paused
        // still rings, an ended talk never rings, and the resume strip
        // (dead session) never rings — the portrait ring is what tells
        // a live strip from a resume strip in a still, the nav_glass
        // gold rim being identical in both modes. Change-only on the
        // flag below, before the name-equality return, so a
        // live-to-dead transition with the same sayadaw still clears
        // the ring on the next 1s tick; the frame owns visibility now,
        // the photo inside stays visible. No new view except the
        // ring-carrier frame, no new drawable, no new key.
        android.view.View ring = findViewById(R.id.nowStripPhotoRing);
        boolean ringing = name != null && name.length() > 0
                && AudioService.liveSession && AudioService.liveHasTrack && !AudioService.liveEnded;
        if (ringing != lastDlStripPhotoRing) {
            lastDlStripPhotoRing = ringing;
            // v15.35 (slice 1850): the breath owns the outgoing
            // background's alpha — cancel it before the
            // background is replaced, or its animator would
            // keep writing to a detached drawable and the
            // restore below would land on the wrong drawable.
            // A no-op when no breath runs (first gold, fresh
            // instance); the restore puts the old drawable back
            // to full alpha for any later reuse.
            stopDlStripPhotoRingBreath();
            if (ring != null) {
                // v14.16 (slice 1670): the ring crossfades in/out
                // instead of snapping — see Fx.crossfadeRing.
                Fx.crossfadeRing(ring, ringing ? R.drawable.shelf_ring_playing : 0);
            }
        }
        // v15.35 (slice 1850): arm the breath on a gold ring,
        // stop it anywhere else — the change block above fires
        // only on a state flip, so this unconditional arm is
        // the re-arm after an onPause cancel (a hidden view must
        // not keep animating, and an infinite animator would
        // pin the dead activity): onResume restarts the 1s
        // refresh (v1.71), which re-runs syncDlStripPhoto on
        // every tick while the ring state never moved. A running
        // breath or a pending start is a no-op. The strip ring
        // has no failed (red) state — gold while sounding,
        // nothing otherwise — so the arm condition is the ringing
        // predicate alone.
        if (ringing) armDlStripPhotoRingBreath();
        else stopDlStripPhotoRingBreath();
        // v16.50 (slice 2817, D5): strip EQ badge parity --
        // Main's strip dances its bars on the photo corner
        // (v16.44); this strip now wears the same pill. The
        // bind rides the photo sync, which runs at every
        // visibility edge, so resume/ended/hidden can never
        // strand it. Shown on the ring's sounding predicate,
        // dancing only while livePlaying, resting paused.
        android.view.View stripEqBadge2817 = findViewById(R.id.stripEqBadge);
        com.h2h.dhamma.EqBarsView stripEqBars2817 = stripEqBadge2817 == null ? null
                : (com.h2h.dhamma.EqBarsView) stripEqBadge2817.findViewById(R.id.stripEqBars);
        if (stripEqBars2817 != null) stripEqBars2817.setPlaying(ringing && AudioService.livePlaying);
        if (stripEqBadge2817 != null) Fx.crossfadeEqBadge(stripEqBadge2817, ringing);
        if (name == null || name.length() == 0) {
            dlStripPhotoName = null;
            if (ring != null) ring.setVisibility(android.view.View.GONE);
            else pv.setVisibility(android.view.View.GONE);
            return;
        }
        if (ring != null) ring.setVisibility(android.view.View.VISIBLE);
        else pv.setVisibility(android.view.View.VISIBLE);
        if (name.equals(dlStripPhotoName)) return;
        boolean firstPhoto = dlStripPhotoName == null;
        dlStripPhotoName = name;
        String url = AudioService.stripPhotoUrlForSayadaw(DownloadedActivity.this, name);
        // v14.22 (slice 1676): the photo crossfades on a sayadaw
        // change instead of swapping — see Fx.crossfadeStripPhoto.
        Fx.crossfadeStripPhoto((CircleImageView) pv, url, firstPhoto, new Runnable() {
            @Override public void run() {
                ImageLoader.load(DownloadedActivity.this, url, name, (CircleImageView) pv);
            }
        });
    }

    // v15.35 (slice 1850): sounding strip ring breath — the
    // twin of the Main strip ring breath (v15.35, slice 1847),
    // the Talks strip ring breath (v15.35, slice 1848) and the
    // Settings strip ring breath (v15.35, slice 1849): the
    // Downloaded strip is the surface a listener stares at
    // while browsing downloads mid-talk, and its gold ring only
    // ever crossfaded in and sat still while its talk played.
    // The ring now breathes 1.00->0.55 on a 900ms reverse loop,
    // the Library rhythm, while the session sounds — visible
    // the moment the user looks at the strip while browsing
    // the library. The photo is a child of the ring frame, so
    // the loop writes the background drawable's alpha, never
    // the view's: crossfadeRing paints with a TransitionDrawable
    // and never touches the view alpha, so the two never fight.
    // The start waits 260ms (the crossfade is 250ms) so the
    // breath never dims a fade-in, and the loop drops itself
    // the moment the background is replaced. The strip ring has
    // no failed (red) state — gold while sounding, nothing
    // otherwise — so the breath condition is the ringing
    // predicate alone.
    private void armDlStripPhotoRingBreath() {
        if (dlStripPhotoRingBreath != null || dlStripPhotoRingBreathPending) return;
        final android.view.View ring = findViewById(R.id.nowStripPhotoRing);
        if (ring == null) return;
        dlStripPhotoRingBreathPending = true;
        final int myGen = dlStripPhotoRingBreathGen;
        ring.postDelayed(new Runnable() {
            @Override public void run() {
                dlStripPhotoRingBreathPending = false;
                if (myGen != dlStripPhotoRingBreathGen) return;
                if (!lastDlStripPhotoRing) return;
                android.graphics.drawable.Drawable bg = ring.getBackground();
                if (bg == null) return;
                dlStripPhotoRingBreathBg = bg;
                android.animation.ValueAnimator breath = android.animation.ValueAnimator.ofInt(255, 140);
                breath.setDuration(900);
                breath.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                breath.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                breath.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        android.graphics.drawable.Drawable cur = dlStripPhotoRingBreathBg;
                        if (cur == null || ring.getBackground() != cur) {
                            // Background replaced (a crossfade) —
                            // drop the loop; the arm re-starts it
                            // on the new background if the ring
                            // is still gold. No gen bump: no
                            // delayed start can exist while a
                            // loop runs (the arm returns early).
                            dlStripPhotoRingBreath = null;
                            dlStripPhotoRingBreathBg = null;
                            a.cancel();
                            return;
                        }
                        cur.setAlpha(((Integer) a.getAnimatedValue()).intValue());
                    }
                });
                dlStripPhotoRingBreath = breath;
                breath.start();
            }
        }, 260);
    }

    private void stopDlStripPhotoRingBreath() {
        if (dlStripPhotoRingBreath == null && !dlStripPhotoRingBreathPending) return;
        dlStripPhotoRingBreathGen++;
        dlStripPhotoRingBreathPending = false;
        if (dlStripPhotoRingBreath != null) dlStripPhotoRingBreath.cancel();
        dlStripPhotoRingBreath = null;
        if (dlStripPhotoRingBreathBg != null) {
            // v15.37 (slice 1882): ease out, never snap — the
            // ring glides back to opaque over 200ms (Fx
            // easeRingAlphaToOpaque), which always lands
            // before any re-arm's 260ms delayed start.
            android.graphics.drawable.Drawable stoppedBg = dlStripPhotoRingBreathBg;
            dlStripPhotoRingBreathBg = null;
            Fx.easeRingAlphaToOpaque(stoppedBg);
        }
    }

    // v4.40: real mini-player on the library, the same strip as
    // Main (v4.15/v4.30) and Talks (v4.31) — the library was the
    // last playback surface without one, so a listener browsing
    // downloads had only the notification card for pause/next.
    // Same live rule (liveSession + lastKind/lastTitle prefs),
    // same title-over-sub split, same ★/😴/finished suffixes,
    // same font-size steps (14/16/20 + 12/14/16, v4.39 pattern)
    // and same service-tick progress — but NO ⏳ download query:
    // this screen's own 1s tick already shows live download
    // progress in the rows/footer (v4.27), and the tick stays a
    // cheap prefs/statics read. Tap glides to the playing file
    // when the session is a library one (the file is already on
    // this screen — no navigation), or returns to the Room for a
    // Room session, exactly like Main's strip tap; ⏯ toggles via
    // the service intent with no bind claim; Next routes like
    // Main's Next (lib -> this screen's ACTION_NEXT, room ->
    // Room's ACTION_NEXT); long-press stops the session outright.
    // v14.72 (slice 1730): the Downloaded resume strip's title melts on a
    // structural change instead of snapping — the 1s tick re-runs
    // syncDlStrip in resume mode, and the title carries the download
    // mark (the lib branch's inline in-progress check, the room branch
    // via Fx.stripResumeDownloadMark), so a download landing while the
    // shelf sits open flipped its ⏳ to ⬇ in one frame on the visible
    // strip; a ★ gained or lost on a favour/clear return flips the same
    // way. This screen is where downloads land, so the lib-branch flip
    // is the most likely one in the whole family to be seen. The sub
    // line carries no mark (sayadaw + the static saved spot) and the ▶
    // glyph never changes in resume mode, so the title is the only
    // writer here. Not fadeStripText: that helper is keyed on TALK
    // IDENTITY (the Room URL / library path), so a same-talk text change
    // writes instantly by design (v14.21) — the mark flip is exactly a
    // same-talk change, and routing the resume title through it would
    // melt nothing. The resume title has no live-ticking part (no
    // clock in the title; the sub's clock is the saved spot, which
    // never moves without a live session), so every change IS the
    // structure — the v14.65 skeleton rule, restated for the strip:
    // first resume sighting writes instantly (the 280ms slide-in
    // owns that entrance), steady ticks never touch the view, and a
    // change melts 250ms via Fx.fadeIn only while the view is
    // VISIBLE and settled (alpha >= 0.999f). A stale live dip is
    // cancelled first: the live branch's fadeStripText dip runs on
    // this same view, and a session dying inside its 90ms dip would
    // otherwise swap the stale live title over the resume text at
    // the dip end (its end-action only skips when the tag moved) —
    // the cancel listener restores alpha 1 and clears the tag, so
    // the resume write lands clean and the stale swap never fires.
    // The tracker resets where the strip leaves resume mode — the
    // live entry below (the live branch owns tx via fadeStripText
    // from then on) and both resume hide paths — so a later
    // re-appear with a different talk never melts under its own
    // slide-in. Rotation recreates the activity, so the tracker
    // resets there too. The live branch's stripTextLast tag is
    // untouched: fadeStripText keys on identity, not text, so a
    // resume write never desyncs its next live melt (v14.43 class).
    private String resumeStripTitle72 = null;
    private void meltResumeStripTitle72(android.widget.TextView tx, String want) {
        if (tx == null || want == null) return;
        Object aObj72 = tx.getTag(R.id.stripTextAnim);
        if (aObj72 instanceof android.animation.Animator) ((android.animation.Animator) aObj72).cancel();
        String prev72 = resumeStripTitle72;
        resumeStripTitle72 = want;
        if (prev72 == null) { tx.setText(want); return; }
        if (prev72.equals(want)) return;
        tx.setText(want);
        if (tx.getVisibility() == android.view.View.VISIBLE && tx.getAlpha() >= 0.999f) Fx.fadeIn(tx, 250);
    }

    private void syncDlStrip() {
        android.view.View strip = findViewById(R.id.nowStrip);
        if (strip == null) return;
        boolean night = cachedDlNight;
        // v16.61 (slice 2922, D3): Downloaded's night ink answers
        // warm white #FFF6E0, not pure white -- Main went warm
        // in D1 and Talks in D2, and cold white sat beside the
        // warm cream muted and gold on the dark-brown night
        // surfaces. Same swap at all nine Downloaded night-ink
        // sites; day ink #3B2314 untouched.
        int navText = night ? android.graphics.Color.parseColor("#FFF6E0")
                : android.graphics.Color.parseColor("#3B2314");
        int gold = android.graphics.Color.parseColor("#C9A227");
        // v13.03: real liquid glass — GlassBlur blurs the content behind this surface.
        GlassBlur.attach(strip, night);
        android.widget.TextView tx = findViewById(R.id.nowStripText);
        android.widget.TextView tg = findViewById(R.id.nowStripToggle);
        android.widget.TextView sb = findViewById(R.id.nowStripSub);
        android.widget.TextView nx = findViewById(R.id.nowStripNext);
        if (tx != null) tx.setTextColor(navText);
        // v10.94: strip glyphs follow navText, not forced white —
        // day mode paints the strip nav_glass (translucent white)
        // over the cream background, so pure-white glyphs were
        // invisible in day mode on all four strips (night is
        // unchanged: navText IS white on the dark glass).
        if (tg != null) tg.setTextColor(navText);
        // v16.60 (slice 2911, D2): the sub-line takes the
        // muted pair (night cream / day muted brown) so the
        // strip reads title-over-sub like every other
        // now-playing surface, not two lines of full ink.
        if (sb != null) sb.setTextColor(night
                ? android.graphics.Color.parseColor("#C9BBA3")
                : android.graphics.Color.parseColor("#7A6A58"));
        if (nx != null) nx.setTextColor(navText);
        android.widget.TextView pv = findViewById(R.id.nowStripPrev);
        if (pv != null) pv.setTextColor(navText);

        int fs = Prefs.fontSize(this);
        if (tx != null) tx.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fs == 0 ? 14 : (fs == 1 ? 16 : 20));
        if (sb != null) sb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fs == 0 ? 12 : (fs == 1 ? 14 : 16));
        // v10.39: bound-but-trackless leg of the live rule — the
        // v10.38 audit's named candidate, confirmed real. liveSession
        // alone cannot tell a live strip from a dead one in two
        // windows: (a) an explicit stop while this screen is bound
        // (a stopSelf cannot destroy a bound service, so onDestroy
        // never runs and liveSession stays true with no track), and
        // (b) a trackless rebind after a service death (a fresh
        // service's onCreate sets liveSession=true before any track
        // exists). In both, the old live branch painted a dead strip
        // from stale prefs (🎵 title + ▶, 0 progress): the first ▶
        // tap was a dead ACTION_TOGGLE (trackless → stopSelf), and
        // only a second tap, after the strip had flipped to resume
        // mode on its own, actually resumed. A bound service with
        // no track now takes the resume branch below at once: a ↺
        // strip when a >5s spot survives (one tap resumes), hidden
        // when the stop cleared the spot. Paused sessions are
        // untouched (play() sets the track synchronously, so a
        // paused talk still hasTrack), and the pre-bind window is
        // unchanged (service null → the old rule until the bind
        // lands, at most one tick). No new UI, no toast.
        if (!AudioService.liveSession || (service != null && !service.hasTrack())) {
            // v4.62: continue-listening strip on the library — the
            // mirror of Main's v4.60 strip and the Talks chooser's
            // v4.61 strip, completing dead-session resume parity
            // across all three mini-player surfaces. A reboot or
            // system kill used to leave the library with no strip
            // at all even though a saved Room spot (>5s, same
            // threshold) was waiting, so a listener browsing
            // downloads had to leave for the nav Player to re-find
            // the talk. When the last session was a Room talk with
            // such a spot (talk URL, or its downloaded file via
            // the dlMap suffix match), the strip now shows it
            // instead of vanishing: "↺ <title>" over "<sayadaw>
            // · mm:ss မှ ဆက်နားထောင်ရန်", with the favourite ★
            // when it applies; tap and ▶ both re-open the Room,
            // which resumes from that spot via its autoUrl +
            // saved-position path. A library session keeps the old
            // behaviour (strip hidden, the library's own row
            // resume untouched), and an explicit stop already
            // clears the spot (v1.57), so a stopped talk never
            // shows here. Next is hidden in this mode (advancing
            // needs a live track) and progress reads empty (no
            // duration survives a dead session).
            dlResumeStripMode = false;
            android.content.SharedPreferences rsp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String rKind = rsp.getString("lastKind", "");
            String rName = rsp.getString("lastName", "");
            String rTitle = rsp.getString("lastTitle", "");
            String rPage = rsp.getString("lastPage", "");
            String rUrl = rsp.getString("lastUrl", "");
            int rPos = rsp.getInt("lastPos", 0);
            String rSavedUrl = rsp.getString("lastPosUrl", "");
            boolean rMatch = false;
            if (rUrl.length() > 0 && rSavedUrl.length() > 0) {
                if (SiteHttp.sameTalk(rSavedUrl, rUrl)) rMatch = true;
                else {
                    try {
                        org.json.JSONObject map = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                        String fn = map.optString(rUrl, "");
                        // v13.62 (F-1033-B-3): legacy http dlMap key
                        // misses the raw lookup — try the identity form.
                        if (fn.length() == 0) fn = map.optString(SiteHttp.identityUrl(rUrl), "");
                        if (fn.length() > 0 && rSavedUrl.endsWith("/" + fn)) rMatch = true;
                    } catch (Exception ignored) {}
                }
            }
            // v4.63: continue-listening strip for a dead LIBRARY
            // session — the mirror of the v4.62 Room strip, and
            // the last dead-session gap: a reboot or system kill
            // used to leave every strip hidden after a downloaded
            // file was paused, even though its saved spot (>5s,
            // the same threshold) was waiting, so the listener
            // had to find the file's row by hand on every surface.
            // Same rule as the library's own row resume (path, or
            // its Room URL via the dlMap reverse lookup), same
            // presentation (↺ title over the offline sub line +
            // mm:ss resume cue, ★ when it applies, ▶, Next
            // hidden, progress empty). Tap and ▶ play the file
            // from the spot (see the strip tap below); long-press
            // dismisses the spot like the Room strip's.
            if ("lib".equals(rKind)) {
                String lTitle = rsp.getString("lastLibTitle", "");
                String lPath = rsp.getString("lastLibPath", "");
                boolean lMatch = false;
                // v14.01 (Settings F1 library half, all four strips):
                // a 0-byte file is not downloaded — the strip used to
                // claim ⬇ for a dead stub. The in-progress exception
                // keeps the v11.58 order (a live job reads ⏳ before
                // any exists/length check, like stripResumeDownloadMark).
                if (lPath.length() > 0 && rPos > 5000 && rSavedUrl.length() > 0
                        && new java.io.File(lPath).isFile()
                        && (new java.io.File(lPath).length() > 0
                            || Fx.stripInProgressDlFilenames(DownloadedActivity.this, rsp).contains(new java.io.File(lPath).getName()))) {
                    if (rSavedUrl.equals(lPath)) lMatch = true;
                    else {
                        try {
                            org.json.JSONObject map = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                            java.util.Iterator<String> keys = map.keys();
                            String fn = new java.io.File(lPath).getName();
                            while (keys.hasNext()) {
                                String u = keys.next();
                                if (SiteHttp.sameTalk(u, rSavedUrl) && fn.equals(map.optString(u, ""))) { lMatch = true; break; }
                            }
                        } catch (Exception ignored) {}
                    }
                }
                if (lTitle.length() == 0 || !lMatch) {
                    syncDlStripPhoto(null);
                    resumeStripTitle72 = null;
                    Fx.hideStrip(strip);
                    return;
                }
                // v8.45: the dead-library strip's star no longer takes
                // the first favourited dlMap claimant for the file's
                // name — the v8.44 ambiguity class, display-only here:
                // a dual-claimed file (two talks, one filename,
                // creatable by delivered v8.39; v8.40 stops new ones)
                // showed ★ when the OTHER talk was favourited and
                // this strip's talk was not. The strip's own talk is
                // already identified above (lMatch): rSavedUrl is
                // either the stream URL (a dlMap key) or the file
                // path itself. Stream form: check that URL only.
                // Path form: count claimants for the filename and
                // check only when exactly one claims it; >1 claims
                // shows no star rather than a possibly wrong one.
                // Single-claim and no-claim files behave exactly as
                // before (the old loop found the same claimant).
                boolean lFav = false;
                try {
                    java.util.Set<String> ft = rsp.getStringSet("favTalks", null);
                    if (ft != null) {
                        if (ft.contains(rSavedUrl)) lFav = true;
                        else if (rSavedUrl.equals(lPath)) {
                            String fn = new java.io.File(lPath).getName();
                            org.json.JSONObject map = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                            java.util.Iterator<String> keys = map.keys();
                            int nClaim = 0;
                            String onlyClaim = null;
                            while (keys.hasNext()) {
                                String u = keys.next();
                                if (fn.equals(map.optString(u, ""))) { nClaim++; onlyClaim = u; }
                            }
                            if (nClaim == 1 && onlyClaim != null && ft.contains(SiteHttp.identityUrl(onlyClaim))) lFav = true;
                        }
                    }
                } catch (Exception ignored) {}
                // v16.03 (slice 2285): the resume strip's listened tick, lib branch — the
                // same two-step resolve as the star above (stream-form rSavedUrl first, then
                // the exactly-one claimant for the path form), read against playedTalks
                // instead of favTalks (canonical compare, the 2282 card precedent); a
                // dual-claimed file never earns a tick (the v8.49 rule).
                boolean lListened = false;
                try {
                    java.util.Set<String> pt = rsp.getStringSet("playedTalks", null);
                    if (pt != null) {
                        if (pt.contains(SiteHttp.identityUrl(rSavedUrl))) lListened = true;
                        else if (rSavedUrl.equals(lPath)) {
                            String fn = new java.io.File(lPath).getName();
                            org.json.JSONObject map = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                            java.util.Iterator<String> keys = map.keys();
                            int nClaim = 0;
                            String onlyClaim = null;
                            while (keys.hasNext()) {
                                String u = keys.next();
                                if (fn.equals(map.optString(u, ""))) { nClaim++; onlyClaim = u; }
                            }
                            if (nClaim == 1 && onlyClaim != null && pt.contains(SiteHttp.identityUrl(onlyClaim))) lListened = true;
                        }
                    }
                } catch (Exception ignored) {}
                int lSec = rPos / 1000;
                String lTime = Fx.stripResumeTime(lSec);
                // v14.03 (slice 1098): same total + bar as the room branch —
                // legs are the saved URL, the file path, then the dlMap
                // single-claimant stream URL (a file downloaded after the
                // listen has no path-form duration yet).
                int lDur = Fx.stripResumeDuration(DownloadedActivity.this, rsp, rSavedUrl, lPath);
                String lClock = Fx.stripClockSuffix(rPos, lDur, Prefs.stripClockRemaining(DownloadedActivity.this));
                String lClockTxt = lClock.length() > 0 ? lClock : " · " + lTime;
                // v8.52: Main's v7.94 resume mark, mirrored — the proven file is offline, like Main's lib branch.
                // v16.55 (slice 2863, D4): both resume branches
                // name the mode the live strip names (2825) --
                // Fx.modeSuffix2822 appended after the listened
                // tick, empty at defaults, so a dead-session
                // strip no longer hides a non-default mode.
                // State text only; no strip button returns.
                String want72 = "↺ " + lTitle + (lFav ? " ★" : "") + (Fx.stripInProgressDlFilenames(DownloadedActivity.this, rsp).contains(new java.io.File(lPath).getName()) ? " ⏳" : " ⬇") + (lListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(DownloadedActivity.this, rsp) + Fx.resumeWaitSuffix2872(DownloadedActivity.this, rsp, true) + Fx.modeSuffix2822(DownloadedActivity.this);
                meltResumeStripTitle72(tx, want72);
                // v5.46: a dead library strip names its recorded
                // sayadaw like the live strip since v5.45, in the
                // Room strip's "name · mm:ss မှ ဆက်နားထောင်ရန်"
                // shape; an unrecorded download keeps today's
                // generic line, never a guessed name.
                String libSd = Fx.stripLibSayadaw(DownloadedActivity.this, rsp);
                if (sb != null) sb.setText(libSd != null ? libSd + Fx.stripQueuePosSuffix(rsp, rKind) + lClockTxt + Lang.t(DownloadedActivity.this, "resume_from") : Lang.t(DownloadedActivity.this, "downloaded_talk") + Fx.stripQueuePosSuffix(rsp, rKind) + lClockTxt + Lang.t(DownloadedActivity.this, "resume_from"));
                if (tg != null) tg.setText("▶");
                if (nx != null) Fx.crossfadeStripBtn(nx, false);
                // v7.35: Previous hides with Next in resume mode (Main/Talks v7.31) —
                // stepping back needs a live track exactly like advancing does, and
                // this strip never hid ⏮ here, so a ⏮ tap on a ↺ strip openly
                // ACTION_PREV-ed into a different talk instead of resuming this one.
                android.view.View pv0 = findViewById(R.id.nowStripPrev);
                if (pv0 != null) Fx.crossfadeStripBtn(pv0, false);
                android.widget.ProgressBar lPb = findViewById(R.id.nowStripProgress);
                if (lPb != null) Fx.stripResumeProgress(lPb, rPos, lDur);
                dlResumeStripMode = true;
                syncDlStripPhoto(libSd);
                Fx.showStrip(strip);
                return;
            }
            if (!"room".equals(rKind) || rName.length() == 0 || rTitle.length() == 0
                    || rPage.length() == 0 || rPos <= 5000 || !rMatch) {
                syncDlStripPhoto(null);
                resumeStripTitle72 = null;
                Fx.hideStrip(strip);
                return;
            }
            boolean rFav = false;
            try {
                java.util.Set<String> ft = rsp.getStringSet("favTalks", null);
                if (ft != null) rFav = ft.contains(rUrl);
            } catch (Exception ignored) {}
            // v16.03 (slice 2285): the resume strip's listened tick — the room branch's talk
            // earns the tick after the star/download mark when it is in playedTalks (canonical
            // compare, the 2280 strip order); a not-listened talk reads exactly as today.
            boolean rListened = false;
            try {
                java.util.Set<String> pt = rsp.getStringSet("playedTalks", null);
                if (pt != null) rListened = pt.contains(SiteHttp.identityUrl(rUrl));
            } catch (Exception ignored) {}
            int rSec = rPos / 1000;
            String rTime = Fx.stripResumeTime(rSec);
            // v14.03 (slice 1098): the ↺ strip gains its total — the stored
            // duration (v13.96) turns the position-only sub-line into
            // "pos / total" (or "−left" in remaining mode, the live strip's
            // own clock rule) and fills the bar; unknown duration keeps
            // today's exact line and empty bar.
            int rDur = Fx.stripResumeDuration(DownloadedActivity.this, rsp, rUrl, null);
            String rClock = Fx.stripClockSuffix(rPos, rDur, Prefs.stripClockRemaining(DownloadedActivity.this));
            // v8.52: Main's v7.94 resume download mark, mirrored — a ↺ strip here never said whether resuming streams or plays offline.
            String want72 = "↺ " + rTitle + (rFav ? " ★" : "") + Fx.stripResumeDownloadMark(DownloadedActivity.this, rsp, rUrl) + (rListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(DownloadedActivity.this, rsp) + Fx.resumeWaitSuffix2872(DownloadedActivity.this, rsp, false) + Fx.modeSuffix2822(DownloadedActivity.this);
            meltResumeStripTitle72(tx, want72);
            if (sb != null) sb.setText(rName + Fx.stripQueuePosSuffix(rsp, rKind) + (rClock.length() > 0 ? rClock : " · " + rTime) + Lang.t(DownloadedActivity.this, "resume_from"));
            if (tg != null) tg.setText("▶");
            if (nx != null) Fx.crossfadeStripBtn(nx, false);
                // v7.35: same Previous hide as the library resume branch above.
                android.view.View pv0 = findViewById(R.id.nowStripPrev);
                if (pv0 != null) Fx.crossfadeStripBtn(pv0, false);
            android.widget.ProgressBar rPb = findViewById(R.id.nowStripProgress);
            if (rPb != null) Fx.stripResumeProgress(rPb, rPos, rDur);
            dlResumeStripMode = true;
            syncDlStripPhoto(rName);
            Fx.showStrip(strip);
            return;
        }
        dlResumeStripMode = false;
        resumeStripTitle72 = null; // v14.72: live branch owns tx via fadeStripText from here
        // v15.26 (slice 1791): the strip Next/Prev buttons melt in/out instead of popping on the resume <-> live mode flip — both buttons ride Fx.crossfadeStripBtn from here (the two resume branches above hide through the same helper); the toggle glyph + title stay instant per v14.16.
        if (nx != null) Fx.crossfadeStripBtn(nx, true);
        // v7.35: Previous returns with Next on a live session (hidden only by the
        // resume branches above, never by layout).
        android.view.View pv0 = findViewById(R.id.nowStripPrev);
        if (pv0 != null) Fx.crossfadeStripBtn(pv0, true);
        android.content.SharedPreferences sp =
                getSharedPreferences("dhamma", MODE_PRIVATE);
        String kind = sp.getString("lastKind", "");
        // v13.94 (F-920 F-NEW-5): the strip names a stream still loading or
        // already failed — until now both read exactly like a paused talk
        // (▶ + title). Buffering borrows the Room's own word
        // (notif_state_buffering, the drawer-row / status-line prefix); a
        // failure borrows the Settings ⚠ mark. Error wins: the two states
        // are exclusive by construction (isBuffering() requires !trackError)
        // and both flags clear on every new play, so neither sticks to the
        // next talk. Resume mode is untouched (no live track there).
        String statePre94 = AudioService.liveTrackError ? "⚠ "
                : (AudioService.liveBuffering ? Lang.t(DownloadedActivity.this, "notif_state_buffering") + " " : "");
        String text = null;
        String subText = null;
        if ("room".equals(kind)) {
            String name = sp.getString("lastName", "");
            String title = sp.getString("lastTitle", "");
            if (name.length() > 0 && title.length() > 0) {
                text = "🎵 " + statePre94 + title;
                subText = name;
            }
        } else if ("lib".equals(kind)) {
            String title = sp.getString("lastLibTitle", "");
            if (title.length() > 0) {
                text = "🎵 " + statePre94 + title;
                // v5.45: a library session names its sayadaw when
                // one was recorded at download time, like a Room
                // session does above; an unrecorded download keeps
                // today's generic line, never a guessed name.
                String libSd = Fx.stripLibSayadaw(DownloadedActivity.this, sp);
                subText = libSd != null ? libSd : Lang.t(DownloadedActivity.this, "downloaded_talk");
            }
        }
        if (text == null) { syncDlStripPhoto(null); Fx.hideStrip(strip); return; }
        boolean stripFav = false;
        try {
            java.util.Set<String> ft = sp.getStringSet("favTalks", null);
            if (ft != null) {
                if ("room".equals(kind)) {
                    stripFav = ft.contains(sp.getString("lastUrl", ""));
                } else if ("lib".equals(kind)) {
                    String lp = sp.getString("lastLibPath", "");
                    if (lp.length() > 0) {
                        // v8.46: the live library strip's star no longer takes
                        // the first favourited dlMap claimant for the file's
                        // name — the v8.45 ambiguity class, display-only here
                        // and the last first-claimant star loop in this file:
                        // a dual-claimed file (two talks, one filename,
                        // creatable by delivered v8.39; v8.40 stops new ones)
                        // showed \u2605 when the OTHER talk was favourited
                        // and this strip's talk was not, while the strip's
                        // own toggle (Fx.stripFavUrl, v8.41 exactly-one)
                        // would have done nothing on it — display and
                        // toggle disagreed. Count claimants for the filename
                        // and star only when exactly one claims it and it
                        // is favourited; >1 claims shows no star rather than
                        // a possibly wrong one. Single-claim and no-claim
                        // files behave exactly as before (the old loop
                        // found the same claimant).
                        String fn = new java.io.File(lp).getName();
                        org.json.JSONObject map =
                                new org.json.JSONObject(sp.getString("dlMap", "{}"));
                        java.util.Iterator<String> keys = map.keys();
                        int nClaim46 = 0;
                        String onlyClaim46 = null;
                        while (keys.hasNext()) {
                            String u = keys.next();
                            if (fn.equals(map.optString(u, ""))) { nClaim46++; onlyClaim46 = u; }
                        }
                        if (nClaim46 == 1 && onlyClaim46 != null && ft.contains(onlyClaim46)) stripFav = true;
                    }
                }
            }
        } catch (Exception ignored) {}
        if (stripFav) text += " ★";
        // v14.02 (slice 1097): the live strip names a downloaded talk —
        // the Room title has carried ⬇ since v1.57 and the resume strips
        // since v13.66, but a live strip never did, so a sounding
        // downloaded talk read exactly like a stream. Room kind reuses
        // Fx.stripResumeDownloadMark (dlMap + length>0 gate, the same
        // helper the resume branch uses, in-progress-first so a partial
        // file never reads ⬇); only its ⬇ return is kept — the ⏳ return
        // would duplicate the app-wide " ⏳ N" suffix below. Library
        // kind is downloaded by definition; the file-exists guard keeps
        // a stale path from claiming the mark. Suffix, after ★, the
        // resume branches' own order.
        if ("room".equals(kind)) {
            String dlMarkLive = Fx.stripResumeDownloadMark(DownloadedActivity.this, sp, sp.getString("lastUrl", ""));
            if (" ⬇".equals(dlMarkLive)) text += dlMarkLive;
        } else if ("lib".equals(kind)) {
            String lpLive = sp.getString("lastLibPath", "");
            if (lpLive.length() > 0) {
                java.io.File lfLive = new java.io.File(lpLive);
                if (lfLive.isFile() && lfLive.length() > 0) text += " ⬇";
            }
        }
        // v16.02 (slice 2280): strip listened tick — the Room line
        // (v15.99) and the rows carry the tick, the strips never
        // did; it lands after the star and the offline mark, the
        // strip's own suffix order.
        text += Fx.stripListenedTick(DownloadedActivity.this, sp);
        text += Fx.bookmarkPlaylistSuffix3262(DownloadedActivity.this, sp); // v17.17 (slice 3262, D1): strip bookmark/playlist counts after the tick, before sleep -- the structural melt carries a count flip
        // v4.72: the strip's sleep mark gains the live countdown —
        // the Room line and the Settings sleep row already showed
        // it, but every mini-player only said 😴, so a listener
        // off the Room could not tell when playback would stop.
        // Running: "😴 M:SS"; pause-suspended: "😴 ⏸ M:SS"
        // (Room's order); no remaining: the bare mark, as before.
        // No bind: the service's liveSleepRemainingMs static,
        // refreshed by its own tick + every sleep edge.
        if (AudioService.liveSleepActive) {
            long sr = AudioService.liveSleepRemainingMs;
            // v4.82: the one-shot has no countdown — name it instead.
            if (AudioService.liveSleepEndOfTalk) text += AudioService.livePlaying
                    ? " 😴 " + Lang.t(DownloadedActivity.this, "sleep_end")
                    : " 😴 ⏸ " + Lang.t(DownloadedActivity.this, "sleep_end");
            else if (sr > 0) text += AudioService.livePlaying
                    ? " 😴 " + AudioService.sleepClock(sr)
                    : " 😴 ⏸ " + AudioService.sleepClock(sr);
            else text += " 😴";
        }
        // v5.67: the library strip names downloads in progress
        // (" ⏳ N") — the mirror of Main's v4.27 strip suffix.
        // A listener in the offline shelf saw only ★/😴/◈ here
        // while a download ran, even though the footer below
        // already counts ⏳ (v4.27) — the strip is what the eye
        // lands on first, and it is the surface with the Next
        // button, so the pending cue belongs on it too. Same
        // app-scoped rule as Main (Dhamma destination or a
        // dlMap source URL), same order (★/😴/⏳/◈), same 1s
        // tick refresh; zero adds nothing, resume mode returns
        // above, no new view. Suffix only.
        try {
            java.util.Set<String> dlUrls = null;
            try {
                org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
                dlUrls = new java.util.HashSet<String>();
                java.util.Iterator<String> keys = map.keys();
                while (keys.hasNext()) dlUrls.add(keys.next());
            } catch (Exception ignored) {}
            android.app.DownloadManager dm = (android.app.DownloadManager)
                    getSystemService(android.content.Context.DOWNLOAD_SERVICE);
            // v12.70: filter in the provider — the v11.76 Talks shape; this runs
            // on the 1s strip tick and used to pull every download on the main
            // thread and discard the finished ones in Java; the status check
            // below stays as a guard.
            android.database.Cursor c = dm.query(new android.app.DownloadManager.Query()
                    .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                            | android.app.DownloadManager.STATUS_PAUSED
                            | android.app.DownloadManager.STATUS_PENDING));
            int progN = 0;
            if (c != null) {
                try {
                    int statusCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                    int uriCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI);
                    int srcCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                    while (c.moveToNext()) {
                        int st = statusCol >= 0 ? c.getInt(statusCol) : -1;
                        if (st != android.app.DownloadManager.STATUS_RUNNING
                                && st != android.app.DownloadManager.STATUS_PAUSED
                                && st != android.app.DownloadManager.STATUS_PENDING) continue;
                        String local = uriCol >= 0 ? c.getString(uriCol) : null;
                        String src = srcCol >= 0 ? c.getString(srcCol) : null;
                        if ((local != null && local.contains("Dhamma/"))
                                || (src != null && dlUrls != null && (dlUrls.contains(src) || dlUrls.contains(SiteHttp.identityUrl(src))))) progN++;
                    }
                } finally { c.close(); }
            }
            if (progN > 0) text += " ⏳ " + progN;
        } catch (Exception ignored) {}
        // v4.68: the library strip reads the hand queue — the
        // mirror of Main's v4.67 strip suffix and the library
        // footer's v4.66 count. Same counting rule as Main, so
        // every strip agrees: Room sessions count this sayadaw's
        // saved queue (Prefs.savedQueue, the store the Room
        // restores from), library sessions count saved queue paths
        // that still exist as files (the shelf's stale-drop rule,
        // so a deleted file never inflates it). Suffix only, no
        // new view; the 1s tick re-reads it. Resume mode is
        // untouched (it returns above, Next hidden there);
        // zero/empty adds nothing.
        try {
            // v5.80: the strip's ◈ count skips the talk now playing —
            // the plain card's v5.43 waiting count already does, but
            // the strips counted the raw saved queue, so a playing
            // talk still saved (a service-restart play that never
            // passed the Room/library pop) read as one waiting on
            // every strip and zero on the card. Room skips lastUrl,
            // library skips lastLibPath — prefs the strip already
            // reads, so no new read and no tick cost. The ◈
            // button's visibility rule (saved queue non-empty,
            // v4.77) is untouched; an all-playing queue toasts
            // empty on open via the v5.88 gate (v5.87's Room
            // gate, mirrored for lib) — the raw gate before
            // v5.88 opened a one-row playing-only view instead.
            String curUrl = sp.getString("lastUrl", "");
            String curLib = sp.getString("lastLibPath", "");
            int qN = 0;
            if ("room".equals(kind)) {
                String saved = Prefs.savedQueue(DownloadedActivity.this,
                        sp.getString("lastName", ""));
                // v12.69: the drawer-header rule as a pure core —
                // dedup + skip the sounding talk (sim1272: a
                // repeated URL counted twice here and once in the
                // drawer header, v11.04). Ghosts are shed from
                // the store at list load (Room peek / chooser
                // prune), so this count agrees with the drawer
                // on a clean store.
                qN = Prefs.waitingQueueCountPure(saved, curUrl);
            } else if ("lib".equals(kind)) {
                String saved = Prefs.savedQueueLib(DownloadedActivity.this);
                if (saved.length() > 0) {
                    for (String line : saved.split("\n"))
                        if (line.trim().length() > 0
                                && new java.io.File(line.trim()).isFile()
                                && !line.trim().equals(curLib)) qN++;
                }
            }
            if (qN > 0) text += " · ◈ " + qN;
        } catch (Exception ignored) {}
        if (AudioService.liveEnded) text += " · " + Lang.t(DownloadedActivity.this, "notif_state_ended");
        // v16.51 (slice 2825, D4): the strip title gains the speed + repeat/shuffle suffix -- Fx.modeSuffix2822, the D1 widget helper with the notification card's v5.40/v5.41 composition (" · 1.5x · 🔂 🔀"), empty at defaults so a default strip reads exactly as before. State text on the existing title, not a button: the banned strip Speed/Repeat/Shuffle buttons stay out, no new view, no new Lang key. Appended after the liveEnded suffix on the strip's own 1s tick, so a mode change shows within a second on all four strips.
        text += Fx.modeSuffix2822(DownloadedActivity.this);
        // v14.21 (slice 1675): the strip title/sub fade on a talk
        // change, keyed on the talk itself (Room URL / library
        // path) — the composed strings tick every second (sleep
        // countdown on the title, live clock on the sub), so the
        // text can never be the key.
        String stripTalkId = "room".equals(kind) ? sp.getString("lastUrl", "") : sp.getString("lastLibPath", "");
        if (tx != null) Fx.fadeStripText(tx, text, stripTalkId);
        // v5.32: live clock on the strip — source line + elapsed/total.
        android.widget.ProgressBar pb = findViewById(R.id.nowStripProgress);
        // v16.01 (slice 2271): strip queue position — the Room's
        // "N / M" lands after the sayadaw name, before the clock.
        // v16.57 (slice 2883, D4): the strip sub also names the
        // finish-by wall time while playing ("-42:10 - 21:43",
        // speed-adjusted) -- the Room centre, notification card
        // and sleep pickers already do via the 2804 helper; the
        // strips showed the clock only. Self-gating: paused /
        // no-track / unknown length appends nothing.
        if (subText != null) subText += Fx.stripQueuePosSuffix(sp, kind) + Fx.stripClockSuffixForStrip(pb, AudioService.livePositionMs, AudioService.liveDurationMs, Prefs.stripClockRemaining(DownloadedActivity.this)) + Fx.sleepEndOfTalkSuffix2804(DownloadedActivity.this);
        if (sb != null && subText != null) Fx.fadeStripText(sb, subText, stripTalkId);
        Fx.syncStripProgress(pb); // v7.93: skips while a mini-seek drag is in flight
        if (tg != null) Fx.flipStripGlyph(tg, AudioService.livePlaying);
        // v6.02: live strip's portrait — Room names lastName, library
        // names its recorded sayadaw (Fx.stripLibSayadaw, null when
        // unrecorded); both resolve through syncDlStripPhoto's
        // catalog-map lookup, never a guessed face.
        syncDlStripPhoto("room".equals(kind) ? sp.getString("lastName", "")
                : ("lib".equals(kind) ? Fx.stripLibSayadaw(DownloadedActivity.this, sp) : null));
        Fx.showStrip(strip);
    }

    // v4.86: queue preview above the library strip — the mirror of
    // the Room's v4.83 preview + v4.84 row menu + v4.85 header.
    // The library footer already names a single next file
    // ("နောက်: …") but it is text only: no tap to play, no queue
    // menu, no count, and a hand queue reads only as ◈ marks
    // scattered through the shelf. Now up to 3 following talks
    // sit between the list and the strip, in true play order:
    // the pruned hand queue first (queue order, like Next's
    // queued-head-first rule, v4.57), else shelf order after the
    // playing file with wrap (shownDl first, entries fallback —
    // exactly Next's list pick, so the preview can never promise
    // a different next talk than the ▶ button plays). Hidden
    // for Room sessions (the Room itself owns that queue's
    // preview), while shuffle is on with no hand queue (the
    // order is unknowable — the Room's v4.83 rule), and whenever
    // nothing follows. Rows mirror the Room preview's marks
    // (★, ◈N) and gestures (tap plays like a row tap, with the
    // same queue-ahead trim + saved-spot resume; long-press
    // opens that file's own ⋮ queue menu via its display
    // position, so a filtered-out file simply gets no menu
    // instead of a wrong one). The gold header counts the whole
    // upcoming set and opens the queue-only view for a hand
    // queue, or glides the list to the next file in list mode.
    // The queue is pruned in memory only — the 1s tick must
    // never write prefs — and a signature owns rebuilds, so
    // steady rows are never rewritten on the tick.
    private String libQueuePreviewSig = null;
    // v15.13 (slice 1772): the file paths the preview box was last
    // built with (rows only, in slot order) — the departure capture
    // below identifies a removed row by path, not by slot text, so
    // a mark change on the same file never departs it. Cleared
    // when the box empties, so the v15.11 stale rest still attached
    // to the GONE box can never gate a departure; a re-appear
    // melts every child as an entrance, the v15.10 rule. Set at the
    // end of every non-empty rebuild below.
    private java.util.ArrayList<String> qpPrevPaths72 = null;
    // v4.90: the library row's now-playing path, set by the queue
    // preview refresh below (same tick, same gate) so getView
    // never reads prefs per row (the v2.03 cost class).
    private String libRowPlayingPath = null;
    private void refreshLibQueuePreview() {
        android.widget.LinearLayout box = findViewById(R.id.dlQueuePreview);
        libRowPlayingPath = null;
        if (box == null) return;
        java.util.ArrayList<Entry> rows = new java.util.ArrayList<Entry>();
        java.util.ArrayList<Integer> qMarks = new java.util.ArrayList<Integer>();
        java.util.ArrayList<Integer> shownPoss = new java.util.ArrayList<Integer>();
        int upcoming = 0;
        boolean hasHandQueue = false;
        // v10.43: bound-trackless stop — liveSession stays true but the mirror is false, so the service-death fallback never marks a stopped file as playing (bound path was already null-safe via getCurrentUrl).
        if (dlListLoaded && AudioService.liveSession && AudioService.liveHasTrack) {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if ("lib".equals(sp.getString("lastKind", ""))) {
                String cur = service != null ? service.getCurrentUrl()
                        : sp.getString("lastLibPath", "");
                if (cur != null && cur.length() > 0) {
                    // v4.90: the sounding file for the row mark —
                    // same gate as this preview (live lib session),
                    // so a streamed talk can never match a shelf
                    // path and a dead session clears the mark.
                    libRowPlayingPath = cur;
                    java.util.Set<String> live = new java.util.HashSet<String>();
                    for (Entry e : entries) live.add(e.file.getAbsolutePath());
                    java.util.ArrayList<String> q = new java.util.ArrayList<String>();
                    String saved = Prefs.savedQueueLib(DownloadedActivity.this);
                    if (saved != null) {
                        for (String u : saved.split("\n")) {
                            if (u.length() == 0 || q.contains(u)) continue;
                            if (live.contains(u) && !u.equals(cur)) q.add(u);
                        }
                    }
                    // v11.17: redo rows are computed before the pick
                    // so the chain below can outrank list order (and
                    // shuffle) while still losing to the hand queue.
                    java.util.ArrayList<Entry> redoRows17 = libRedoPreviewEntries17(cur);
                    if (!q.isEmpty()) {
                        hasHandQueue = true;
                        upcoming = q.size();
                        for (int qi = 0; qi < q.size() && rows.size() < 3; qi++) {
                            String p = q.get(qi);
                            for (Entry e : entries) {
                                if (e.file.getAbsolutePath().equals(p)) {
                                    rows.add(e);
                                    qMarks.add(qi + 1);
                                    int spos = -1;
                                    if (libQueueOnly) spos = qi;
                                    else for (int si = 0; si < shownDl.size(); si++)
                                        if (shownDl.get(si).file.getAbsolutePath().equals(p)) { spos = si; break; }
                                    shownPoss.add(spos);
                                    break;
                                }
                            }
                        }
                    } else if (!redoRows17.isEmpty()) {
                        // v11.17: redo outranks list order and shuffle
                        // (Room's forward-before-shuffle rule), so the
                        // rows name exactly what the ▶ button plays;
                        // upcoming counts the whole redo chain, like
                        // the hand queue counts its whole queue above.
                        upcoming = redoRows17.size();
                        for (int ri = 0; ri < redoRows17.size() && rows.size() < 3; ri++) {
                            Entry e = redoRows17.get(ri);
                            rows.add(e);
                            qMarks.add(0);
                            int spos = -1;
                            // v12.89: the long-press position is a
                            // DISPLAY position (sim1310 B) — the queue
                            // index in queue-only view, -1 when the
                            // row is not queued, mirroring the hand
                            // branch above.
                            if (libQueueOnly) spos = libQueueCache.indexOf(e.file.getAbsolutePath());
                            else for (int si = 0; si < shownDl.size(); si++)
                                if (shownDl.get(si).file.getAbsolutePath().equals(e.file.getAbsolutePath())) { spos = si; break; }
                            shownPoss.add(spos);
                        }
                    // v12.24: same effective-shuffle fix as the footer Up Next line
                    // below — this branch read only the session-only dlShuffle, so a
                    // GLOBAL shuffle (Room button / Settings, Prefs.shuffleOn) left
                    // the preview showing deterministic list-next rows (and an
                    // "upcoming N" count) while Next and auto-advance played random
                    // (v7.33 poll / v10.90 Next: either flag shuffles). A live queued
                    // head or a redo still outranks shuffle above, exactly as today.
                    } else if (!(dlShuffle || Prefs.shuffleOn(DownloadedActivity.this))) {
                        java.util.List<Entry> list = shownDl;
                        int idx = -1;
                        for (int i = 0; i < list.size(); i++)
                            if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
                        if (idx < 0) {
                            list = entries;
                            for (int i = 0; i < list.size(); i++)
                                if (list.get(i).file.getAbsolutePath().equals(cur)) { idx = i; break; }
                        }
                        if (idx >= 0 && list.size() > 1) {
                            upcoming = list.size() - 1;
                            for (int step = 1; step < list.size() && rows.size() < 3; step++) {
                                Entry e = list.get((idx + step) % list.size());
                                if (e.file.getAbsolutePath().equals(cur)) continue;
                                rows.add(e);
                                qMarks.add(0);
                                int spos = -1;
                                // v12.89: display position, as in the
                                // redo branch above (sim1310 B).
                                if (libQueueOnly) spos = libQueueCache.indexOf(e.file.getAbsolutePath());
                                else for (int si = 0; si < shownDl.size(); si++)
                                    if (shownDl.get(si).file.getAbsolutePath().equals(e.file.getAbsolutePath())) { spos = si; break; }
                                shownPoss.add(spos);
                            }
                        }
                    }
                }
            }
        }
        // v11.09: a Room session playing a downloaded file marks
        // its shelf row too — the v11.07 chooser mirror. The mark
        // above only covers lib sessions (lastKind lib), so a
        // talk sounding from its Room while the shelf sat open
        // read as an ordinary row here even though the strip
        // named it and the row's own live clock (v3.93) already
        // followed it by path. The Room plays the offline file
        // when one exists, so the service URL is the shelf path
        // itself: an exact path match against entries, never a
        // stream URL (which can never equal a path) and never a
        // dlMap guess, so no dual-claim ambiguity exists on this
        // side. Preview rows/upcoming stay lib-gated above —
        // only the row mark extends, and the 1s tick's
        // track-change rebind moves it at once on advance or
        // stop. A paused Room session keeps the mark, like a
        // paused lib session; a stopped/dead session clears it
        // through the liveHasTrack guard, like the lib path.
        if (libRowPlayingPath == null && dlListLoaded
                && AudioService.liveSession && AudioService.liveHasTrack) {
            // v13.17: unbound-window mirror — soundingLibPath() is the bound
            // currentUrl when bound and the persisted Room anchors (lastUrl ->
            // dlMap -> shelf entry) when unbound, so a Room session playing a
            // downloaded file marks its shelf row before onServiceConnected too.
            String svcCur = soundingLibPath();
            if (svcCur != null && svcCur.startsWith("/")) {
                for (Entry e : entries) {
                    if (e.file.getAbsolutePath().equals(svcCur)) {
                        libRowPlayingPath = svcCur;
                        break;
                    }
                }
            }
        }
        String headerText = Lang.t(DownloadedActivity.this, "dl_queue_head_prefix") + upcoming + Lang.t(DownloadedActivity.this, "dl_queue_head_suffix");
        StringBuilder sig = new StringBuilder();
        java.util.ArrayList<String> texts = new java.util.ArrayList<String>();
        // v5.48: preview rows name their sayadaw like the shelf rows
        // since v5.47 — the preview mixes talks from many sayadaws,
        // so a title-only row read anonymously when two sayadaws
        // share a talk title. The recorded name comes from the
        // per-load libSayadawMap (no JSON per row, the v1.57/v2.03
        // cost class); a file with no record keeps today's row
        // exactly, never a guessed name. The signature below
        // already covers the row text, so a name appearing after
        // a fresh loadList rebuilds the preview on the next tick.
        // v5.50: preview rows gain the ✓ finished mark the shelf
        // rows carry since v4.24 — an upcoming file already heard
        // to the end read exactly like an unheard one here, even
        // though the shelf below it carried ✓. From the per-load
        // libListenedFiles cache (the shelf's own check, no new
        // read), placed ★ ✓ ◈ in the shelf's order ahead of the
        // sayadaw name, so a finished upcoming file gains ✓ at
        // exactly the same moment its shelf row does. Preview rows
        // never carry the playing file (hand queue filters it,
        // list mode skips it), so no playing exclusion is needed,
        // and the signature below already covers the row text.
        for (int k = 0; k < rows.size(); k++) {
            Entry e = rows.get(k);
            String sd = libSayadawMap.get(e.file.getName());
            // v5.60: preview rows gain the ↺ resume mark the shelf
            // rows carry since v5.35 — an upcoming half-heard file
            // read exactly like a fresh one here, even though its
            // preview tap resumes from the saved spot (the click
            // handler below plays with savedPosForFile) and its
            // shelf row below says "· mm:ss မှ ဆက်". From the
            // per-load libResumeMap (the shelf's own cache, no
            // new read, same >5s rule by construction), placed
            // after the title like the Talks/Room title marks.
            // Preview rows never carry the playing file, so no
            // playing exclusion is needed, and the signature
            // below already covers the row text, so a spot
            // appearing after a fresh load rebuilds the preview
            // on the next tick.
            Integer rp = libResumeMap.get(e.file.getAbsolutePath());
            String resumeMark = rp != null ? " ↺ " + fmtDlTime(rp) : "";
            String row = "▸ " + (libFavFiles.contains(e.file.getName()) ? "★ " : "")
                    + (libListenedFiles.contains(e.file.getName()) ? "✓ " : "")
                    + (qMarks.get(k) > 0 ? "◈" + qMarks.get(k) + " " : "")
                    + (sd != null && sd.length() > 0 ? sd + " · " : "") + e.title + resumeMark;
            texts.add(row);
            sig.append(e.file.getAbsolutePath()).append('|').append(row).append('\n');
        }
        sig.append("H:").append(headerText).append('\n');
        String sigStr = sig.toString();
        if (sigStr.equals(libQueuePreviewSig == null ? "" : libQueuePreviewSig)
                && box.getChildCount() == rows.size() + 1) {
            int wantVis = rows.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE;
            // v15.11 (slice 1770): the empty-box early return used
            // to snap the box to GONE in one frame — the v14.38
            // empty-shelf shape restated for the box (see the
            // rebuild-path branch below): fade out 200ms instead,
            // so a box emptying on this path melts away with its
            // children instead of vanishing. This site is the
            // steady-state guard and only fires when the box still
            // holds exactly the empty content; the live emptying
            // lands in the branch below.
            if (wantVis == android.view.View.GONE) {
                if (box.getVisibility() != android.view.View.GONE) Fx.fadeOut(box, 200);
            } else if (box.getVisibility() != wantVis) box.setVisibility(wantVis);
            return;
        }
        libQueuePreviewSig = sigStr;
        if (rows.isEmpty()) {
            // v15.13 (slice 1772): the box is emptying — clear the
            // last build's row paths, so a re-appear never treats
            // the v15.11 stale rest still attached to the GONE box
            // as departures (a re-appear melts every child as an
            // entrance, the v15.10 rule).
            qpPrevPaths72 = null;
            // v15.11 (slice 1770): the box fades out instead of
            // vanishing — the v14.38 empty-shelf shape (Main
            // refreshFavShelf) restated for the preview box: the
            // session stopping / the queue draining (rows -> empty)
            // used to removeAllViews + GONE the whole gold "Up
            // Next" box in one frame, while its appearance melts
            // in (v15.10) and the shelf rows below melt (v14.49 /
            // v14.61 / v14.76). Fx.fadeOut (200ms, the v14.33
            // sleep-line rhythm), GONE at the end, gen-guarded
            // (v3.62) so a re-appear landing mid-fade never
            // strands it hidden. The children stay attached
            // during the fade — the box itself carries no
            // background (activity_downloaded.xml), so fading an
            // emptied box would fade nothing; the gold header +
            // rows melt away together. The stale children stay
            // attached to the GONE box meanwhile (invisible, no
            // space taken) and the next non-empty rebuild's
            // removeAllViews clears them before fresh children
            // are built. The steady-empty case is unchanged
            // (already GONE skips the fade).
            if (box.getVisibility() != android.view.View.GONE) Fx.fadeOut(box, 200);
            return;
        }
        // v15.12 (slice 1771): snapshot the live slot texts
        // before the wholesale rebuild below, so the melt at the
        // end of this method can fade only the changed child: the
        // v15.10 melt faded EVERY fresh child on every content
        // change, so a star landing on one preview row re-melted
        // the gold header and the two untouched rows with it,
        // while the shelf below already melts only the changed
        // row (v14.49 sounding, v14.61 departing, v14.76
        // menu-marked). Only when the box is VISIBLE: a GONE box
        // holds the v15.11 stale rest, which must never gate a
        // melt — a re-appear melts every child as an entrance,
        // the v15.10 rule.
        java.util.ArrayList<String> qpOldTexts71 = null;
        if (box.getVisibility() == android.view.View.VISIBLE) {
            qpOldTexts71 = new java.util.ArrayList<String>();
            for (int i71 = 0; i71 < box.getChildCount(); i71++) {
                android.view.View c71 = box.getChildAt(i71);
                qpOldTexts71.add(c71 instanceof android.widget.TextView
                        ? ((android.widget.TextView) c71).getText().toString() : "");
            }
        }
        // v15.13 (slice 1772): capture the departing rows' views
        // before the wholesale rebuild below destroys them — the
        // v15.00 (slice 1758) shelf shape restated for the box: a
        // row leaving the preview used to vanish in one frame with
        // removeAllViews, while the surviving rows re-melt (v15.12)
        // and the shelf fades a removed chip out in its old slot.
        // A row departs only when it is visibly gone: its path is
        // not among the new rows' paths AND its text is not among
        // the new rows' texts — the path half keeps a mark change
        // on the same file from departing (the file is still there,
        // it melts in place per v15.12), and the text half keeps a
        // same-text different-file swap from fading out a visually
        // identical row beside its identical fresh twin (v15.12
        // B8: nothing visibly changed). Only on a VISIBLE box (a
        // GONE box holds the v15.11 stale rest) and only while no
        // search is active — a keystroke-driven rebuild never fades
        // anything while typing, the v15.12 guard. The rebuild
        // rides the 1s tick, the sole call site, so a 250ms fade
        // always completes between ticks: no carry is needed (the
        // shelf's v15.05 case cannot land here) and the record is
        // local to this rebuild. The old slot texts come from the
        // v15.12 snapshot above (header at 0, rows at 1..n); the
        // paths come from qpPrevPaths72, and the two must align
        // with the live children or no departure is captured.
        java.util.ArrayList<android.view.View> qpDeparting72 = null;
        java.util.ArrayList<Integer> qpDepartingIdx72 = null;
        if (box.getVisibility() == android.view.View.VISIBLE
                && dlQuery.length() == 0 && qpPrevPaths72 != null
                && qpOldTexts71 != null
                && qpPrevPaths72.size() == box.getChildCount() - 1
                && qpOldTexts71.size() == box.getChildCount()) {
            java.util.HashSet<String> newPaths72 = new java.util.HashSet<String>();
            java.util.HashSet<String> newTexts72 = new java.util.HashSet<String>(texts);
            for (int k72 = 0; k72 < rows.size(); k72++)
                newPaths72.add(rows.get(k72).file.getAbsolutePath());
            for (int j72 = 0; j72 < qpPrevPaths72.size(); j72++) {
                String p72 = qpPrevPaths72.get(j72);
                String t72 = qpOldTexts71.get(j72 + 1);
                if (newPaths72.contains(p72) || newTexts72.contains(t72)) continue;
                android.view.View dv72 = box.getChildAt(j72 + 1);
                if (dv72 == null) continue;
                if (qpDeparting72 == null) {
                    qpDeparting72 = new java.util.ArrayList<android.view.View>();
                    qpDepartingIdx72 = new java.util.ArrayList<Integer>();
                }
                qpDeparting72.add(dv72);
                qpDepartingIdx72.add(j72 + 1);
            }
        }
        box.removeAllViews();
        if (box.getVisibility() != android.view.View.VISIBLE) box.setVisibility(android.view.View.VISIBLE);
        // v15.11 (slice 1770): re-arm — a re-appear landing
        // mid-fade-out rides back to full instead of letting a
        // stale fadeOut end action GONE the box: Fx.fadeIn bumps
        // the fade gen (v3.62), so the stale end action is
        // suppressed and the box rides back to full over 250ms
        // (the v14.38 re-arm shape, Main refreshFavShelf). A
        // steady VISIBLE box (alpha 1) never re-fades.
        if (box.getAlpha() < 0.999f) Fx.fadeIn(box, 250);
        float dens = getResources().getDisplayMetrics().density;
        int pad = (int) (10 * dens + 0.5f);
        int gap = (int) (4 * dens + 0.5f);
        int f = Prefs.fontSize(this);
        float sz = f == 0 ? 13 : (f == 1 ? 15 : 17);
        boolean night = cachedDlNight;
        int rowText = night ? android.graphics.Color.parseColor("#FFF6E0")
                : android.graphics.Color.parseColor("#3B2314");
        final boolean handQueue = hasHandQueue;
        android.widget.TextView header = new android.widget.TextView(this);
        header.setText(headerText);
        header.setTextColor(android.graphics.Color.parseColor("#C9A227"));
        header.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sz);
        header.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.setMaxLines(1);
        header.setPadding(pad, 0, pad, pad);
        header.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
        header.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                Fx.tap(DownloadedActivity.this);
                if (handQueue) openLibQueueView();
                else if (!rows.isEmpty()) glideToDlPath(rows.get(0).file.getAbsolutePath());
            }
        });
        Fx.press(header);
        box.addView(header);
        for (int k = 0; k < rows.size(); k++) {
            final Entry e = rows.get(k);
            final int shownPos = shownPoss.get(k);
            android.widget.TextView row = new android.widget.TextView(this);
            row.setText(texts.get(k));
            row.setTextColor(rowText);
            row.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sz);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setMaxLines(1);
            row.setBackgroundResource(night ? R.drawable.glass_btn_dark : R.drawable.glass_btn);
            row.setPadding(pad, pad, pad, pad);
            android.widget.LinearLayout.LayoutParams lp =
                    new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            if (k > 0) lp.topMargin = gap;
            row.setLayoutParams(lp);
            row.setOnClickListener(new android.view.View.OnClickListener() {
                @Override public void onClick(android.view.View v) {
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    String path = e.file.getAbsolutePath();
                    // v12.34: same deleted-after-scan guard as the
                    // shelf row tap (v11.65) — a file deleted after
                    // the scan (Files app, cleanup) used to reach
                    // service.play here with the generic "check
                    // internet" toast, leave the dead file as the
                    // last-library anchor, and trim the queue ahead
                    // of a file that would never play. Bound taps
                    // only, like v11.65: the pre-bind queue keeps
                    // its own flush check (v1.92). Toast the
                    // accurate line and rescan so the stale row
                    // disappears.
                    // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                    if (service != null && (!e.file.exists() || e.file.length() <= 0)) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                        loadList();
                        return;
                    }
                    if (service == null || !path.equals(service.getCurrentUrl()))
                        trimLibQueueAhead(path);
                    if (service == null) {
                        pendingDlPath = path;
                        pendingDlTitle = e.title;
                        pendingDlRestart = false;
                        return;
                    }
                    if (path.equals(service.getCurrentUrl())) {
                        service.toggle();
                        saveLastLibrary(path, e.title);
                    } else {
                        saveLastLibrary(path, e.title);
                        clearLibTrail13(); // v8.13
                        service.play(path, e.title, savedPosForFile(path));
                    }
                    if (adapter != null) adapter.notifyDataSetChanged();
                    glideToDlPath(path);
                }
            });
            if (shownPos >= 0) {
                row.setOnLongClickListener(new android.view.View.OnLongClickListener() {
                    @Override public boolean onLongClick(android.view.View v) {
                        showLibQueueMenu(shownPos);
                        return true;
                    }
                });
            }
            Fx.press(row);
            box.addView(row);
        }
        // v15.12 (slice 1771): melt only the changed child — the
        // wholesale rebuild above still rebuilds every child fresh
        // (fresh listeners, so a same-text row keeps the right
        // file), but the v15.10 (slice 1769) melt faded EVERY child
        // on every content change: a star landing on one preview
        // row re-melted the gold header and the two untouched rows
        // with it, while the shelf below melts only the changed
        // row (v14.49 sounding, v14.61 departing, v14.76
        // menu-marked). Each slot's new text (header at 0, rows at
        // 1..n) is compared against the snapshot taken before the
        // rebuild: an unchanged slot stays at alpha 1 — visually
        // identical, it was already there — a changed slot melts
        // 250ms (the v14.48 rhythm), and a brand-new slot (no old
        // text at that index) melts as an entrance. A GONE box
        // snapshots nothing, so a first appearance / re-appear
        // still melts every child. Skipped while a search is
        // active (dlQuery non-empty), as before: a keystroke-driven
        // rebuild never re-melts anything while typing. A removed
        // row no longer vanishes with its slot — the v15.13
        // (slice 1772) departure block below fades it out in its
        // old slot, the shelf's v15.00 shape for the box.
        if (dlQuery.length() == 0) {
            for (int i69 = 0; i69 < box.getChildCount(); i69++) {
                String newText71 = i69 == 0 ? headerText : texts.get(i69 - 1);
                boolean same71 = qpOldTexts71 != null && i69 < qpOldTexts71.size()
                        && newText71.equals(qpOldTexts71.get(i69));
                if (!same71) Fx.fadeIn(box.getChildAt(i69), 250);
            }
        }
        // v15.13 (slice 1772): melt a removed row out — the
        // mirror of the v15.12 melt-in above. Each departing row
        // captured before the rebuild is re-seated here in its old
        // slot AFTER the melt loop (so the melt indices above
        // still resolve the fresh children) and fades out 250ms
        // (the v14.48 rhythm) through Fx.fadeOutAndRemove, which
        // removes it from the box at the end and restores its
        // alpha. The box shows N+1 children for the 250ms — the
        // fading row beside the rebuilt ones — then the siblings
        // glide up one slot when it leaves (v15.14, slice 1773:
        // the shelf's v15.03 rank-close shape for the box, below).
        // Inserting in ascending old-index order keeps several
        // departures in their old relative order; the clamp covers
        // a departure past the new end (the removed last row). The
        // fade is gen-guarded (v3.62): a rebuild landing mid-fade
        // detaches the row first and the stale end action is a
        // no-op — unreachable on the 1s tick, but the guard holds
        // anyway. No translation reset on re-seat: a departing row
        // can never be mid-glide — a glide starts only at a
        // departure's own end action, and a departure is captured
        // from the settled previous build, 1s after the last
        // rebuild, so every glide finished >=750ms before capture
        // (and a still-fading departure is never glided, v15.09
        // below) — its translationY is 0 when it is re-seated.
        final java.util.ArrayList<android.view.View> dep73 = qpDeparting72;
        if (dep73 != null) {
            for (int i72 = 0; i72 < dep73.size(); i72++) {
                android.view.View dv72 = dep73.get(i72);
                int at72 = qpDepartingIdx72.get(i72);
                if (at72 > box.getChildCount()) at72 = box.getChildCount();
                box.addView(dv72, at72);
                // v15.14 (slice 1773): rank-close glide — the
                // shelf's v15.03 (slice 1761) shape transposed to
                // vertical. The shift is the distance every
                // trailing row travels when the rank closes: this
                // row's height plus its own top margin (the gap
                // the next row carries — a first row carries none,
                // so its shift is the height alone), measured, so
                // a density rounding quirk can never leave a 1px
                // step at the end of the glide. The design-value
                // fallback covers a row that has not been laid out
                // yet (one text line + 20dp padding + 4dp gap). The top is
                // the row's old-layout top, read here at re-seat:
                // it equals the settled top, because every row is
                // one line at the same text size with the same
                // padding and the header never changes height, so
                // the prefix above this slot totals the same in
                // the old and the new layout.
                final float shift73;
                {
                    float s73 = 0f;
                    if (dv72.getHeight() > 0) {
                        s73 = dv72.getHeight();
                        android.view.ViewGroup.LayoutParams lp73 =
                                dv72.getLayoutParams();
                        if (lp73 instanceof android.widget.LinearLayout.LayoutParams)
                            s73 += ((android.widget.LinearLayout.LayoutParams) lp73).topMargin;
                    }
                    if (s73 <= 0f) s73 = (int) ((sz * 1.2f + 24) * dens + 0.5f);
                    shift73 = s73;
                }
                final int top73 = dv72.getTop();
                Fx.fadeOutAndRemove(dv72, 250, new Runnable() {
                    @Override public void run() {
                        // v15.14 (slice 1773): glide the trailing
                        // rows home — each child still sitting
                        // BELOW the departed row (its layout top
                        // is greater than the departed top — the
                        // layout pass for this removal has not run
                        // yet, so the tops are the pre-removal
                        // ones) is parked one slot down of its new
                        // layout position and animated to 0 over
                        // 250ms, so the rank-close reads as one
                        // motion with the fade-out instead of a
                        // single-frame jump. The top comparison —
                        // not the shelf's captured slot index —
                        // keeps this correct when two departures
                        // share one rebuild: the second departure's
                        // end action still finds the trailing row
                        // below its top even though the first
                        // departure already left, and the glide
                        // accumulates from the row's current visual
                        // position (glideHomeY cancels only the
                        // recorded Y glide). No trailing row (the
                        // removed last row) glides nothing; the
                        // header (top 0) never qualifies.
                        for (int c73 = 0; c73 < box.getChildCount(); c73++) {
                            android.view.View ch73 = box.getChildAt(c73);
                            if (ch73 == null || ch73.getTop() <= top73) continue;
                            // v15.09 (slice 1768) for the box:
                            // never glide a still-fading departure
                            // — a second departure re-seated below
                            // this one is still fading out in its
                            // own slot, and this loop used to park
                            // it one slot down and slide it home
                            // while it faded. A departure's own end
                            // action closes its rank when it leaves,
                            // so skipping it here loses nothing.
                            if (dep73.contains(ch73)) continue;
                            Fx.glideHomeY(ch73, shift73, 250);
                        }
                    }
                });
            }
        }
        // v15.15 (slice 1774): park the promoted stack (scout
        // 1773-NEW-1) — when the first row departed (a departure
        // re-seated at old child index 1), the fresh first row took
        // its new k (0, no top margin) while the departed row still
        // occupies its slot, so the whole fresh stack sits one gap
        // above its settled tops for the 250ms fade. Every
        // persisting fresh
        // row (its path was in the old build) is parked down by the
        // gap at rebuild time, so it holds its old top through the
        // fade; the v15.14 glide parks from the current visual
        // position (translationY += shift), so the handoff at the
        // removal is continuous and the row glides the full
        // old-to-new distance. A brand-new row has no old top and
        // stays unparked — it melts in at its layout slot. A
        // middle/last departure changes no margin anywhere, so
        // nothing is parked. The park is a translationY, never a
        // layout change, so the LinearLayout stack and the v15.14
        // getTop() comparison are untouched, and the melt (alpha
        // only) never fights it. qpPrevPaths72 still holds the OLD
        // build's paths here (the update follows below).
        if (qpDepartingIdx72 != null && qpDepartingIdx72.contains(Integer.valueOf(1))) {
            int fresh74 = 0;
            for (int c74 = 0; c74 < box.getChildCount(); c74++) {
                android.view.View ch74 = box.getChildAt(c74);
                if (ch74 == null || dep73.contains(ch74)) continue;
                if (c74 == 0) continue; // the header has no row path
                if (!qpPrevPaths72.contains(rows.get(fresh74).file.getAbsolutePath())) {
                    fresh74++;
                    continue;
                }
                ch74.setTranslationY(gap);
                fresh74++;
            }
        }
        // v15.13 (slice 1772): record this build's row paths for
        // the next rebuild's departure capture above — the rows
        // the box was just built with, in slot order.
        qpPrevPaths72 = new java.util.ArrayList<String>();
        for (int k72 = 0; k72 < rows.size(); k72++)
            qpPrevPaths72.add(rows.get(k72).file.getAbsolutePath());
    }

    // v14.49 (slice 1706): melt the newly-sounding shelf row in at
    // its display position — the Talks chooser's v14.48 shape (post
    // after the rebind, resolve fresh, fade 250ms), restated for the
    // library's display mapping. The display position resolves the
    // v3.93 way: the queue index in queue-only view (the sounding
    // file is popped from the queue, so it has no row there), else
    // the shelf index in shownDl, so a search/filter that hides the
    // sounding file leaves no row (-1); a scrolled-out row
    // (getChildAt null) is skipped, never scrolled to — the return
    // glide (tryDlReturnGlide) only scrolls to an off-screen
    // sounding row on its own, and only fires when the row is
    // off-screen, so the two never fight: a row the glide moves was
    // skipped here, a row on screen never glides. Consume-once: a
    // second run without a new sounding change is a no-op. Guards:
    // the activity may be finishing/destroyed by the time the post
    // runs, and a rebind landing mid-fade (tick percent rebind,
    // return theme-dip swap, user filter/search change) is safe via
    // the v14.49 getView hygiene below, which restores row alpha 1
    // on any rebind, so a fade cut short can never strand the row
    // half-transparent. Fx.fadeIn is restart-safe (v3.52: a second
    // fade flows from the current alpha), so a second melt on the
    // same row in the same tick just restarts the glide and still
    // ends at alpha 1. The pulse lives on the state icon child, not
    // the row, and the listened title dim lives on titleView, so
    // neither reads the row alpha this fade moves.
    // v15.31 (slice 1825): the library row's ▶/⏸ state icon flips
    // instead of snapping — the last snap in the library
    // sounding-row transition (card v15.24, hairline v15.25,
    // title colour v15.30, row melt v14.49, departing melt v14.60):
    // the 1s tick's v1.47 rebind fires exactly on a playing/active/
    // track change, and getView swapped the glyph in one frame (bare
    // setText), so a strip pause while browsing the library, or an
    // auto-advance to the next file, snapped the icon while the card,
    // the title and the hairline melt beside it. The strip glyph
    // already flips (v14.20) and the Room play glyph already
    // dips/swaps/rises (v3.20).
    // Returns true when a dip-swap-rise started (the pulse block
    // below must then defer the pulse start to the rise end — the
    // flip owns the icon's alpha until then, and the v2.25 pulse
    // loop writing the same property would fight the dip).
    // First sighting of a path sets instantly (the list pour owns
    // the entrance) and cancels any flip still running on the
    // recycled view, so a stale dip can never swap a glyph onto
    // the wrong file; a rebind with the same glyph does nothing
    // (the v1.47 rebind only fires on state changes, so a steady
    // tick never re-animates a settled icon); a changed glyph
    // flips through Fx.flipDlStateGlyph (90ms dip, swap at the
    // bottom, 180ms rise — the v14.20 rhythm). The "last" record
    // is per file path (dlStateGlyphByPath), never the view tag.
    // A view whose text disagrees with a settled glyph (a flip
    // cancelled by a recycle mid-dip) is corrected instantly, but
    // never while a flip is running on that view.
    private boolean flipDlStateGlyph(android.widget.TextView state, String path, boolean active) {
        if (state == null) return false;
        String glyph = active ? "⏸" : "▶";
        String last = dlStateGlyphByPath.get(path);
        if (last == null) {
            Object aObj = state.getTag(R.id.dlStateGlyphAnim);
            if (aObj instanceof android.animation.Animator) ((android.animation.Animator) aObj).cancel();
            state.setText(glyph);
            dlStateGlyphByPath.put(path, glyph);
            return false;
        }
        if (glyph.equals(last)) {
            Object aObj = state.getTag(R.id.dlStateGlyphAnim);
            boolean flipRunning = aObj instanceof android.animation.Animator;
            if (!flipRunning && !glyph.equals(state.getText().toString())) state.setText(glyph);
            return false;
        }
        dlStateGlyphByPath.put(path, glyph);
        // The pulse loop (dlPulse) writes this same icon's alpha —
        // cancel it before the dip starts, or the two
        // ObjectAnimators fight per frame. Only when this view owns
        // the pulse; the stopping / handover branches below repeat
        // the cancel harmlessly. The v3.18 settle flag goes with it
        // (the flip's rise is the settle now).
        if (dlPulseView == state) {
            if (dlPulse != null) dlPulse.cancel();
            dlPulse = null;
            dlPulseView = null;
            dlPulseSettling = false;
        }
        final android.widget.TextView icon = state;
        Fx.flipDlStateGlyph(state, glyph, new Runnable() {
            @Override public void run() {
                // Rise end: start the pulse loop, but only if this
                // icon is still the claimed pulse view and no loop
                // is running — a pause during the flip cleared the
                // claim (stopping branch below), a handover claimed
                // another icon, a leave/destroy cleared it too.
                if (dlPulseView != icon || dlPulse != null) return;
                dlPulseSettling = false;
                dlPulse = android.animation.ObjectAnimator.ofFloat(icon, "alpha", 1f, 0.55f);
                dlPulse.setDuration(900);
                dlPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                dlPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                dlPulse.start();
            }
        });
        return true;
    }

    private void fadeSoundingDlRow() {
        final String path = dlSoundFadePath;
        dlSoundFadePath = null;
        if (path == null || dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null || isFinishing() || isDestroyed()) return;
                int dispPos = -1;
                if (libQueueOnly) {
                    dispPos = libQueueCache.indexOf(path);
                } else {
                    for (int i = 0; i < shownDl.size(); i++)
                        if (shownDl.get(i).file.getAbsolutePath().equals(path)) { dispPos = i; break; }
                }
                if (dispPos < 0) return;
                int first = dlListView.getFirstVisiblePosition();
                android.view.View row = dlListView.getChildAt(dispPos - first);
                if (row == null) return;
                Fx.fadeIn(row, 250);
            }
        });
    }

    // v14.61 (slice 1718): melt the just-finished (departing) shelf
    // row in at its display position — the fadeSoundingDlRow shape
    // above, restated for the DEPARTING file. The posted runnable
    // runs after the branch's rebind, resolves the display position
    // the v3.93 way (queue index in queue-only view, shelf index
    // in shownDl otherwise), and fades 250ms (the v14.49 rhythm);
    // a scrolled-out row (getChildAt null) is skipped, never
    // scrolled to — the return glide (tryDlReturnGlide) only
    // scrolls to an off-screen sounding row on its own, and only
    // fires when the row is off-screen, so the two never fight.
    // In queue-only view the departed file is usually already
    // popped from the queue, so indexOf returns -1 and the melt is
    // skipped — a missed melt, never a shimmer. Consume-once: a
    // second run without a new departing change is a no-op.
    // Guards: the activity may be finishing/destroyed by the time
    // the post runs, and a rebind landing mid-fade is safe via the
    // v14.49 getView hygiene, which restores row alpha 1 on any
    // rebind, so a fade cut short can never strand the row
    // half-transparent. Fx.fadeIn is restart-safe (v3.52), so a
    // sounding/landing melt on the same row in the same tick just
    // restarts the glide and still ends at alpha 1. The pulse lives
    // on the state icon child, not the row, and the listened title
    // dim lives on titleView, so neither reads the row alpha this
    // fade moves.
    private void fadePrevSoundDlRow() {
        final String path = dlPrevSoundFadePath;
        dlPrevSoundFadePath = null;
        if (path == null || dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null || isFinishing() || isDestroyed()) return;
                int dispPos = -1;
                if (libQueueOnly) {
                    dispPos = libQueueCache.indexOf(path);
                } else {
                    for (int i = 0; i < shownDl.size(); i++)
                        if (shownDl.get(i).file.getAbsolutePath().equals(path)) { dispPos = i; break; }
                }
                if (dispPos < 0) return;
                int first = dlListView.getFirstVisiblePosition();
                android.view.View row = dlListView.getChildAt(dispPos - first);
                if (row == null) return;
                Fx.fadeIn(row, 250);
            }
        });
    }

    // v14.76 (slice 1734): melt the shelf row you just marked in the
    // row menu — the Talks chooser's v14.75 twin, restated for the
    // library. The row-menu favourite toggle (★), the single-file
    // mark toggle (✓, v15.47 slice 1949) and the single-file queue
    // add/remove verbs (◈ on/off) used to end in the shared
    // saveLibQueue tail's bare notifyDataSetChanged, so the mark
    // snapped onto the row in one frame while every other library
    // arrival already has a beat (list pour v2.12, sounding row
    // v14.49, departing row v14.61, the download-landing and delete
    // arms). menuMarkFadePath76 holds the marked file's path until
    // fadeMenuMarkedDlRow consumes it; a second menu action without
    // a new mark is a no-op. The display position resolves the
    // v3.93 way (queue index in queue-only view, shelf index in
    // shownDl otherwise — the fadeSoundingDlRow shape verbatim), so
    // a star-only unstar drops the row via applyDlFilter before the
    // rebind and reads -1 (the row just leaves, as it does today),
    // and a queue-only removal reads -1 the same way. A
    // scrolled-out row is skipped, never scrolled to. The footer
    // is untouched: updateTotal owns its ★ count and Up Next line,
    // and this helper fades only the row. Not play-next (shifts
    // every queued row's ◈ number — the head row is the queue's own
    // beat), not queue-from-here / bulk verbs (many rows), not move
    // up/down/top/end (reorders several rows), not the download verb
    // (the tick owns the mark and the landing arm covers it), not
    // share/copy (mutate nothing). The v14.49 getView
    // hygiene restores row alpha 1 on any rebind, so a fade cut
    // short by a tick rebind can never strand the row
    // half-transparent; Fx.fadeIn is restart-safe (v3.52), so a
    // sounding/landing melt on the same row in the same tick just
    // restarts the glide. The 1s tick cannot double-melt: the fav
    // branch adopts the v7.45 snapshots synchronously (the Talks
    // v10.88 rule), so the tick sees no fav change; queue flips
    // have no tick snapshot (libQueueCache IS the live cache, and
    // the tick arms no melt for a pure mark change anyway, v14.49).
    // Consume-once: the field is nulled here.
    private String menuMarkFadePath76 = null;
    // v15.41 (slice 1913): the long-press favourite burst — the
    // Main grid fav tap bursts (1877), the Room altar
    // long-press bursts (1844) and the Talks dialog fav toggle
    // bursts (1912), but this screen's dialog fav toggle only
    // toasted + faded the row. menuMarkBurstFav41 carries the
    // toggle's new state (null = no burst — the queue branches
    // sharing the helper below must never burst); dlFavBurstView
    // / dlFavBurstGen are the burst view + generation guard,
    // the Main 1877 shape.
    private Boolean menuMarkBurstFav41 = null;
    private android.widget.TextView dlFavBurstView = null;
    private int dlFavBurstGen = 0;
    private void fadeMenuMarkedDlRow() {
        final String path = menuMarkFadePath76;
        menuMarkFadePath76 = null;
        // v15.41 (slice 1913): the fav-burst arm — consumed here,
        // at entry, with the path field above, so a later menu
        // action can never inherit a stale burst (the queue
        // branches leave it null and never burst).
        final Boolean burstFav41 = menuMarkBurstFav41;
        menuMarkBurstFav41 = null;
        if (path == null || dlListView == null) return;
        dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null || isFinishing() || isDestroyed()) return;
                int dispPos = -1;
                if (libQueueOnly) {
                    dispPos = libQueueCache.indexOf(path);
                } else {
                    for (int i = 0; i < shownDl.size(); i++)
                        if (shownDl.get(i).file.getAbsolutePath().equals(path)) { dispPos = i; break; }
                }
                if (dispPos < 0) return;
                int first = dlListView.getFirstVisiblePosition();
                android.view.View row = dlListView.getChildAt(dispPos - first);
                if (row == null) return;
                Fx.fadeIn(row, 250);
                if (burstFav41 != null) {
                    final android.view.View burstRow41 = row;
                    final boolean burstNowFav41 = burstFav41.booleanValue();
                    row.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (burstRow41 == null || !burstRow41.isShown() || isFinishing() || isDestroyed()) return;
                            showDlFavBurst(burstNowFav41, burstRow41);
                        }
                    }, 160);
                }
            }
        });
    }

    // v15.41 (slice 1913): the Downloaded long-press favourite
    // burst — the Main-grid 1877 shape at the marked row's
    // centre (48sp gold U+2605 on add, muted U+2606 on remove;
    // 180ms grow to 1.15x, 420ms shrink + fade; gen-guarded,
    // restart-safe). Fired only from fadeMenuMarkedDlRow when
    // the fav branch armed menuMarkBurstFav41; the queue
    // branches share that helper and never arm it, so they
    // never burst.
    private void showDlFavBurst(boolean nowFav, android.view.View row) {
        try {
            android.view.View content = findViewById(android.R.id.content);
            if (content == null || !(content instanceof android.view.ViewGroup) || row == null) return;
            if (dlFavBurstView == null) {
                android.widget.TextView tv = new android.widget.TextView(this);
                tv.setVisibility(View.GONE);
                tv.setClickable(false);
                tv.setFocusable(false);
                tv.setGravity(android.view.Gravity.CENTER);
                tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 48);
                tv.setShadowLayer(6f, 0f, 2f, 0x99000000);
                ((android.view.ViewGroup) content).addView(tv,
                        new android.widget.FrameLayout.LayoutParams(
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
                dlFavBurstView = tv;
            }
            final android.widget.TextView tv = dlFavBurstView;
            tv.animate().cancel();
            dlFavBurstGen++;
            final int myGen = dlFavBurstGen;
            tv.setText(nowFav ? "\u2605" : "\u2606");
            tv.setTextColor(nowFav ? 0xFFC9A227 : 0xFFB8A284);  // slice 2902 warm muted
            tv.setVisibility(View.VISIBLE);
            tv.measure(android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                       android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
            int w = tv.getMeasuredWidth();
            int h = tv.getMeasuredHeight();
            tv.setPivotX(w / 2f);
            tv.setPivotY(h / 2f);
            int[] rowLoc = new int[2];
            int[] contentLoc = new int[2];
            row.getLocationOnScreen(rowLoc);
            content.getLocationOnScreen(contentLoc);
            float cx = (rowLoc[0] - contentLoc[0]) + row.getWidth() / 2f;
            float cy = (rowLoc[1] - contentLoc[1]) + row.getHeight() / 2f;
            if (content.getWidth() > 0) cx = Math.max(w / 2f, Math.min(content.getWidth() - w / 2f, cx));
            if (content.getHeight() > 0) cy = Math.max(h / 2f, Math.min(content.getHeight() - h / 2f, cy));
            tv.setX(cx - w / 2f);
            tv.setY(cy - h / 2f);
            tv.setScaleX(0.5f);
            tv.setScaleY(0.5f);
            tv.setAlpha(1f);
            tv.animate().scaleX(1.15f).scaleY(1.15f).setDuration(180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (myGen != dlFavBurstGen) return;
                            tv.animate().scaleX(1f).scaleY(1f).alpha(0f).setDuration(420)
                                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                    .withEndAction(new Runnable() {
                                        @Override public void run() {
                                            if (myGen != dlFavBurstGen) return;
                                            tv.setVisibility(View.GONE);
                                            tv.setAlpha(1f);
                                        }
                                    }).start();
                        }
                    }).start();
        } catch (Exception ignored) {}
    }

    private void wireDlStrip() {
        android.view.View nowStrip = findViewById(R.id.nowStrip);
        if (nowStrip != null) {
            Fx.stripSwipe(nowStrip);
            // v4.73: the strip's progress bar seeks (see Fx.miniSeekBar).
            Fx.miniSeekBar(DownloadedActivity.this, nowStrip);
            // v5.33: tap the strip's sub line (sayadaw + clock) flips
            // the shared clock mode elapsed/total <-> remaining and
            // re-syncs at once (the 1s tick would catch it anyway).
            // The sub view consumes the tap, so it no longer opens
            // the player — the title line still does. Its long-press
            // forwards to the strip, so stop/dismiss is unchanged.
            // Resume strips show no clock (they return before the
            // live branch), so a flip there is invisible until the
            // next live session, which then shows the chosen mode.
            // v13.83 (Downloaded F1): the flip is a no-op there — the sub
            // line is only a clock control while a live session is
            // showing (mirror of Main's v13.12 M7 guard).
            android.widget.TextView stripSub = findViewById(R.id.nowStripSub);
            if (stripSub != null) {
                // v16.91 (slice 3132): no Fx.press(stripSub)
                // here -- it clobbered stripSwipe's sub-line
                // fling listener (swipe from the clock line
                // was dead); that listener now carries the
                // press squash itself, flip untouched.
                stripSub.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // v13.83 (Downloaded F1, sim1413): the flip is a live-mode
                        // affordance only — a resume strip shows no
                        // clock, so a flip there was invisible at tap
                        // time and silently re-timed the next live
                        // session. In resume mode (same live recheck
                        // as the dismiss branch, v12.58) the tap is a
                        // deliberate no-op instead of a silent mutation.
                        // Mirror of Main's v13.12 M7 guard.
                        if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) return;
                        Prefs.setStripClockRemaining(DownloadedActivity.this, !Prefs.stripClockRemaining(DownloadedActivity.this));
                        Fx.tap(DownloadedActivity.this);
                        Fx.morph(v);
                        syncDlStrip();
                    }
                });
                stripSub.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { return nowStrip.performLongClick(); }
                });
            }
            nowStrip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        String lp = sp.getString("lastLibPath", "");
                        if (lp.length() > 0 && new java.io.File(lp).isFile()) {
                            Fx.tap(DownloadedActivity.this);
                            Fx.morph(v);
                            // v4.63: in dead-library resume mode
                            // the tap plays the file from its saved
                            // spot (same path the Main/Talks strips
                            // take through autoPlayPath) instead of
                            // merely gliding to its row — the live
                            // session below still only glides,
                            // because that track is already playing.
                            // v12.58: live recheck, not just the cached flag — dlResumeStripMode
                            // refreshes on the 1s tick, so a session dying <1s before this tap left
                            // the flag false and the tap merely glided to the row without auto-playing
                            // the saved spot (one extra tap to resume). The strip's own branch test
                            // is !liveSession || !liveHasTrack, so re-checking the same statics here
                            // can only route a genuinely dead session to resume, never a live one.
                            // (Talks v12.57 fixed the same site; Settings/Downloaded mirrors are the
                            // cross-screen sweep that run named.)
                            if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                                autoPlayPath = lp;
                                autoPlayDone = false;
                                jumpPath = lp;
                                jumpDone = false;
                                hideKeyboard(v);
                                applyJumpOnce();
                                applyAutoPlayOnce();
                                return;
                            }
                            hideKeyboard(v);
                            glideToDlPath(lp);
                            return;
                        }
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "no_file_playing"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(DownloadedActivity.this, RoomActivity.class);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.putExtra("autoUrl", sp.getString("lastUrl", ""));
                    i.putExtra("autoTitle", sp.getString("lastTitle", ""));
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    // v15.29 (slice 1815): shared-element open — the strip
                    // photo grows into the Room header portrait. This tap
                    // carries no CLEAR_TOP flags, so it always creates a
                    // fresh Room and always takes the shared open;
                    // Fx.goShared falls back to Fx.go itself when the
                    // photo is hidden or not laid out.
                    Fx.goShared(DownloadedActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
            nowStrip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    // v4.62: in resume mode there is no session to
                    // stop — a long-press instead dismisses the
                    // saved spot (lastPos only; the talk itself is
                    // untouched, so reopening it starts from the
                    // beginning) and the next sync hides the strip.
                    // v12.58: same live recheck as the transport buttons (v11.89) — the cached
                    // flag can lag a just-died session by up to one 1s tick, and a stale-false
                    // flag here ACTION_STOPs a trackless service (phantom "talk_stopped" toast,
                    // saved spot NOT dismissed) instead of dismissing it. (Talks v12.57 fixed
                    // the same site; Settings/Downloaded mirrors are the cross-screen sweep.)
                    if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        // v5.34: same as Main's dismiss — the
                        // per-talk spot goes with the global one.
                        String dismissUrl = getSharedPreferences("dhamma", MODE_PRIVATE)
                                .getString("lastPosUrl", "");
                        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                                .putInt("lastPos", 0).putString("lastPosUrl", "").apply();
                        if (dismissUrl.length() > 0) Prefs.talkPosRemoveBoth(DownloadedActivity.this, dismissUrl);
                        Fx.tap(DownloadedActivity.this);
                        Fx.morph(v);
                        // v13.28: this dismiss clears ONE talk's resume spot, not the
                        // history — it used to toast hist_cleared ("History cleared"),
                        // the key Settings' real clear-history uses. Same key as Main's
                        // identical dismiss (resume_cleared).
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "resume_cleared"), Toast.LENGTH_SHORT).show();
                        syncDlStrip();
                        return true;
                    }
                    Intent svc = new Intent(DownloadedActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_STOP);
                    startService(svc);
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "talk_stopped"), Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        }
        // v16.62 (slice 2931, D2): the strip toggle morphs on
        // click but never squashed under the finger, while
        // prev/next beside it already press -- the most-tapped
        // strip control read dead on DOWN. Fx.press wires the
        // shared DOWN squash / UP spring-back; click and the
        // long-press stop are untouched (it returns false).
        android.view.View nowToggle = findViewById(R.id.nowStripToggle);
        if (nowToggle != null) {
            Fx.press(nowToggle);
            nowToggle.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v4.62: in resume mode there is no live track
                    // to toggle — the ▶ button re-opens the Room
                    // like the strip tap, which resumes from the
                    // saved spot.
                    // v11.89: same live recheck as Settings v11.88 — the cached flag can lag
                    // a just-died session by up to one 1s tick, and a stale-false flag here
                    // ACTION_TOGGLEd a trackless service (dead tap, tap twice to resume).
                    if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    Intent svc = new Intent(DownloadedActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_TOGGLE);
                    startService(svc);
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    hideKeyboard(v);
                }
            });
            nowToggle.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    // v4.62: resume mode has no session to stop —
                    // hand the long-press to the strip, which
                    // dismisses the saved spot instead of toasting
                    // a phantom stop.
                    // v12.58: same live recheck as the Toggle click (v11.89) — v11.89 fixed
                    // the click but missed this long-press, while Settings v11.90 fixed both;
                    // a stale-false flag here ACTION_STOPs a trackless service instead of
                    // delegating to the strip dismiss (which the DB fix above makes live-aware).
                    if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) return strip2.performLongClick();
                        return true;
                    }
                    Intent svc = new Intent(DownloadedActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_STOP);
                    startService(svc);
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "talk_stopped"), Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        }
        android.view.View nowNext = findViewById(R.id.nowStripNext);
        if (nowNext != null) {
            Fx.press(nowNext);
            nowNext.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.35: same resume-mode guard as Main/Talks v7.34 — Toggle and
                    // Forward already resume the ↺ talk here, but Next had no guard:
                    // a tick-window ⏭ tap ACTION_NEXT-ed into a trackless Room (or
                    // a library ACTION_NEXT with no live file) instead of resuming
                    // the saved talk like every other strip transport button.
                    // v11.89: live recheck as well (Settings v11.88) — the cached flag
                    // can lag a just-died session by up to one 1s tick, and a stale-false
                    // flag here played file #1 (or opened a trackless Room) instead of
                    // resuming the ↺ talk.
                    if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    hideKeyboard(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(DownloadedActivity.this, DownloadedActivity.class);
                        li.setAction(ACTION_NEXT);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(DownloadedActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(DownloadedActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_NEXT);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(DownloadedActivity.this, i);
                    else Fx.goShared(DownloadedActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }

        android.view.View nowPrev = findViewById(R.id.nowStripPrev);
        if (nowPrev != null) {
            Fx.press(nowPrev);
            nowPrev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.35: belt-and-braces for the tick window between a session
                    // dying and the next sync hiding this button (Main v7.31) — a
                    // resume-mode ⏮ tap resumes the ↺ talk like ▶/⏩ do, instead
                    // of ACTION_PREV-ing into a different talk.
                    // v11.89: live recheck as well (Settings v11.88) — the cached flag
                    // can lag a just-died session by up to one 1s tick, and a stale-false
                    // flag here played the LAST file (or opened a trackless Room).
                    if (dlResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(DownloadedActivity.this);
                    Fx.morph(v);
                    hideKeyboard(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(DownloadedActivity.this, DownloadedActivity.class);
                        li.setAction(ACTION_PREV);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(DownloadedActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(DownloadedActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_PREV);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(DownloadedActivity.this, i);
                    else Fx.goShared(DownloadedActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }
    }

    private Handler refreshHandler = new Handler();
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            // v14.03: re-post in finally — a throw inside syncDlStrip,
            // refreshLibQueuePreview or the service-end block below used
            // to kill the 1s tick outright, freezing strip title/clock/
            // progress/glyph plus the footer and queue preview until the
            // next onPause/onResume cycle. Main got the same guard in
            // v11.78 and Talks in v11.76; the library tick was the last
            // one without it (the 2026-11-06 strip audit's Slice B
            // claimed all four ticks shared the guard — true only for
            // Main + Talks). No early return lives in this body, and
            // every step runs on the UI thread, so the re-post cannot
            // resurrect a tick stopped by onPause/onDestroy.
            try {
            // v7.45: rebind the shelf rows when a row mark changes
            // under the library — the Room drawer's v7.43 gap and
            // the chooser's v7.44 gap, restated here (see the
            // dlMarkFav45/dlMarkPlayed45 field note). First tick
            // adopts the sets silently; a later difference
            // rebuilds the filename cache and rebinds once.
            // The tick's own end block writes playedTalks and
            // already adds the file to libListenedFiles, so its
            // change surfaces here at most one tick later as a
            // harmless second rebind, never a missed mark.
            try {
                if (entries != null && adapter != null) {
                    android.content.SharedPreferences pp45 =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    java.util.Set<String> fav45 = pp45.getStringSet("favTalks", null);
                    java.util.Set<String> played45 = pp45.getStringSet("playedTalks", null);
                    java.util.Set<String> favCopy45 = fav45 == null
                            ? new java.util.HashSet<String>()
                            : new java.util.HashSet<String>(fav45);
                    java.util.Set<String> playedCopy45 = played45 == null
                            ? new java.util.HashSet<String>()
                            : new java.util.HashSet<String>(played45);
                    if (dlMarkFav45 == null || dlMarkPlayed45 == null) {
                        dlMarkFav45 = favCopy45;
                        dlMarkPlayed45 = playedCopy45;
                    } else if (!favCopy45.equals(dlMarkFav45)
                            || !playedCopy45.equals(dlMarkPlayed45)) {
                        dlMarkFav45 = favCopy45;
                        dlMarkPlayed45 = playedCopy45;
                        refreshLibMarkCache();
                        // v7.56: filter membership follows the same
                        // external mark change — the v7.45 rebind
                        // above fixed the row marks but never
                        // re-ran the filter, so a starred-only
                        // shelf kept an unfavourited file and a
                        // new-only shelf kept a finished one (and
                        // a landed download stayed out of the
                        // starred view) until the next load, sort
                        // or search. The Talks chooser closed this
                        // same gap in v7.55; here, only while a
                        // filter view is active (mode 0 membership
                        // is unchanged by a mark), re-run
                        // applyDlFilter on the freshly rebuilt
                        // mark caches instead of a bare notify —
                        // it notifies itself, keeps the current
                        // search narrowing, shows the existing
                        // empty word when the view empties, and
                        // never re-pours (no pour flag is armed
                        // on this path) or jumps scroll (no jump
                        // flag set). The mode itself is kept, so
                        // the filter button and hint stay true.
                        if (dlFilterMode != 0) {
                            try { applyDlFilter(); }
                            catch (Exception ignored2) { adapter.notifyDataSetChanged(); }
                        } else {
                            adapter.notifyDataSetChanged();
                        }
                        // v7.50: the footer reads the same caches
                        // (libFavFiles/libListenedFiles/libResumeMap)
                        // the rows just rebound from, but nothing
                        // refreshed it on this path — its star /
                        // finished / half-heard counts and its Up
                        // Next marks kept the old values until the
                        // next load, return, track change or
                        // download-progress tick. Refresh it here,
                        // change-only like the rebind, so steady
                        // ticks still never touch it; updateTotal
                        // owns its own fade guards, as the
                        // track-change and progress callers do.
                        try { updateTotal(); } catch (Exception ignored) {}
                    }
                }
            } catch (Exception ignored) {}
            syncDlStrip(); // v4.40: mini-player rides the existing 1s tick (no new tick)
            refreshLibQueuePreview(); // v4.86: queue preview rides the same tick
            refreshDlContinueRow(); // v16.00 (slice 2266): the Continue row rides the same tick, after the queue preview — libRowPlayingPath is fresh by then
            // v1.40: offline continuous play — when a downloaded file
            // ends, move to the next file in the shown list.
            // v1.55: end is the service's real completion flag, not
            // position-near-duration — the old guess admitted a false
            // trigger: pausing a file in its last second jumped to
            // the next file. A manual pause now stays put.
            if (service != null && service.hasTrack()) {
                boolean playing = service.isPlaying();
                // v1.85: while anything plays, its end is not handled
                // yet — the same clear-while-playing rule the Room's
                // poll uses, so replaying a file whose earlier end
                // was consumed still advances when it ends again.
                if (playing) dlEndedHandledFor = null;
                // v1.84: a file ending while the library sat in the
                // back stack used to be missed forever — the 1s
                // refresh stops onPause, so the dlWasPlaying edge
                // (true only on the tick right after playing) was
                // already false on return, and the real completion
                // flag sat unconsumed. The flag alone is the trigger
                // now (a manual pause never sets it, a stop clears
                // it, and play() resets it, so advancing once is
                // exact); the Room's poll already worked this way.
                // v1.85: but the flag alone is NOT once-only here —
                // the Room guards it with endedHandledFor (v1.69)
                // and the library never did, so a stale end
                // re-fired when its file re-entered the shown list.
                if (!playing && service.hasTrackEnded()) {
                    String cur = service.getCurrentUrl();
                    if (cur != null && !cur.equals(dlEndedHandledFor)) {
                        // v7.75: a Room session's end is never the
                        // library's to handle — the service either
                        // advances it itself or defers it to the
                        // Room poll (sleep-end-of-talk, shuffle,
                        // data-gate, autoplay-off, repeat-off at
                        // last), and this poll used to fire on ANY
                        // ended track while the shelf sat
                        // foreground: a Room talk ending here
                        // consumed the Room's sleep one-shot (so
                        // the Room later advanced instead of
                        // stopping), and a Room-downloaded file
                        // ending here could even be replayed and
                        // re-anchored as a library session under
                        // the shared repeat-one pref, or eat a
                        // waiting library queue head. Every
                        // library play writes lastKind="lib"
                        // (saveLastLibrary) and every Room play
                        // writes "room" (saveLastTalk), so the
                        // anchor separates the sessions exactly.
                        // A foreign end is marked handled here
                        // (never re-fired) and left for its own
                        // screen; the played ✓ below stays
                        // unguarded — the service already marks
                        // every natural end, and the set-add is
                        // idempotent on the same key.
                        boolean foreignEnd75 = !"lib".equals(
                                getSharedPreferences("dhamma", MODE_PRIVATE)
                                        .getString("lastKind", ""));
                        if (foreignEnd75) dlEndedHandledFor = cur;
                        // v4.29: a file listened to the end here
                        // never earned its ✓ — playedTalks was only
                        // ever written by the Room's end block,
                        // keyed by stream URL, so offline-only
                        // listening stayed unmarked on this shelf
                        // and in the Room drawer (same key). Reverse
                        // the dlMap (filename -> URL, the strip's
                        // own lookup) and mark it once per end,
                        // inside this guard; the cache gains the
                        // file name at once, so the track-change
                        // rebind shows ✓ without a reload. A file
                        // with no dlMap entry simply has no URL.
                        // v8.42: exactly-one match, never the first
                        // match — the v8.41 strip rule, completing
                        // the played-mark side it deferred. The
                        // service mark above is fixed the same way,
                        // so an ambiguous file cannot regain a
                        // wrong ✓ through this block either; it
                        // simply earns no ✓ (and no cache entry)
                        // until its claim is unambiguous again.
                        try {
                            String fn = new java.io.File(cur).getName();
                            org.json.JSONObject map = new org.json.JSONObject(
                                    getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                            java.util.Iterator<String> keys = map.keys();
                            String hit = null;
                            int matches = 0;
                            while (keys.hasNext()) {
                                String u = keys.next();
                                if (fn.equals(map.optString(u, ""))) { hit = u; matches++; }
                            }
                            if (matches == 1) {
                                android.content.SharedPreferences pp =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> played = new java.util.HashSet<String>(
                                        pp.getStringSet("playedTalks", new java.util.HashSet<String>()));
                                // v14.85 (slice 1743): bank the canonical form — the old raw add planted an http twin the row cache (canonical read) missed on the next loadList, so the ✓ evaporated on reload and never showed in the chooser/drawer.
                                if (played.add(SiteHttp.identityUrl(hit))) {
                                    pp.edit().putStringSet("playedTalks", played).apply();
                                    libListenedFiles.add(fn);
                                }
                            }
                        } catch (Exception ignored) {}
                        boolean advanced = false;
                        boolean sleepStopped = false;
                        // v4.82: one-shot "stop at end of talk" — the
                        // file keeps its ✓ above, the flag is
                        // consumed once, and nothing advances; the
                        // stop toast below is suppressed with it.
                        if (service != null && service.isSleepEndOfTalk() && !foreignEnd75) {
                            service.consumeSleepEndOfTalk();
                            dlEndedHandledFor = cur;
                            Toast.makeText(DownloadedActivity.this,
                                    Lang.t(DownloadedActivity.this, "sleep_end_stopped"),
                                    Toast.LENGTH_LONG).show();
                            sleepStopped = true;
                        }
                        // v11.77: a bedtime stop is pending (minute timer fired mid-fade and this
                        // file ended before the fade-end pause) — nothing advances or replays; the
                        // end stays handled, like the one-shot stop above.
                        boolean sleepStopPending77 = service != null && service.isSleepStopPending() && !foreignEnd75;
                        // v7.33: repeat-one for the library — the Room's
                        // v4.35 rule, mirrored here. The library strip's
                        // repeat button (v5.27) writes Prefs.repeatMode
                        // and its glyph reads it, but this poll never
                        // read the pref at all: with repeat-one on, a
                        // downloaded file ending advanced to the next
                        // file instead of replaying, so the strip lied.
                        // Repeat-one now outranks autoplay and the hand
                        // queue exactly like the Room (sleep-end-of-talk
                        // above still outranks it), restarting this file
                        // from 0 via the 2-arg play. Guarded to a real
                        // shelf file: a Room stream ending while this
                        // screen is foreground must never be re-recorded
                        // as a library session by saveLastLibrary.
                        if (!sleepStopped && !sleepStopPending77 && !foreignEnd75 && Prefs.repeatMode(DownloadedActivity.this) == 2) {
                            Entry rep = null;
                            for (Entry e : entries)
                                if (e.file.getAbsolutePath().equals(cur)) { rep = e; break; }
                            // v11.66: skip-dead-files — rep comes from entries (the last scan), so
                            // a file deleted after it must not be replayed dead: the old code
                            // anchored it and died on the generic "check internet" toast. Say so
                            // once and fall through to the autoplay / list logic below (which now
                            // skips dead picks itself); autoplay-off still ends in the consume
                            // block's finished toast, which is true — the file did finish.
                            // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                            if (rep != null && rep.file.exists() && rep.file.length() > 0) {
                                saveLastLibrary(rep.file.getAbsolutePath(), rep.title);
                                service.play(rep.file.getAbsolutePath(), rep.title);
                                dlEndedHandledFor = cur;
                                // v8.69: the repeat-one replay toast names its sayadaw — the
                                // library mixes downloads from many sayadaws, so a title-only
                                // announcement read anonymously when two sayadaws share a talk
                                // title, the same gap class the v8.67 auto-advance toasts closed
                                // in this very poll block. Same per-load libSayadawMap, same
                                // title · sayadaw order; an unrecorded or v8.43-ambiguous file
                                // keeps today's toast byte-identical — never a guessed name.
                                String repSd69 = libSayadawMap.get(rep.file.getName());
                                String repSdSuffix69 = (repSd69 != null && repSd69.length() > 0)
                                        ? " · " + repSd69 : "";
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "replay_prefix") + (libFavFiles.contains(rep.file.getName()) ? "★ " : "") + rep.title + repSdSuffix69, Toast.LENGTH_SHORT).show();
                                advanced = true;
                            } else if (rep != null) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                            }
                        }
                        if (!sleepStopped && !sleepStopPending77 && !advanced && !foreignEnd75 && Prefs.autoplay(DownloadedActivity.this)) {
                            // v4.57: the hand queue outranks
                            // shuffle + list order on natural end
                            // too — the Room's queued-head-first
                            // advance (v4.32), mirrored here. A
                            // queued file plays with the same
                            // announcement + glide as the list
                            // advance below; autoplay-off still
                            // stops (this block is autoplay-only),
                            // and an empty queue falls through to
                            // the shuffle / list-next loop.
                            // v11.66: skip-dead-files — takeLibQueueHead matches against entries
                            // (the last scan), so a queued file deleted after it used to be played
                            // dead. Dead heads are already popped by the take, so keep taking
                            // until a live head or an empty queue; say so once if any were dropped.
                            Entry qn = null;
                            boolean droppedDeadQn66 = false;
                            while (true) {
                                Entry cand66 = takeLibQueueHead();
                                if (cand66 == null) break;
                                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                                if (cand66.file.exists() && cand66.file.length() > 0) { qn = cand66; break; }
                                droppedDeadQn66 = true;
                            }
                            if (droppedDeadQn66)
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                            if (qn != null) {
                                saveLastLibrary(qn.file.getAbsolutePath(), qn.title);
                                // v12.20: resume the pick's saved spot
                                // (see the redo branch above).
                                service.play(qn.file.getAbsolutePath(), qn.title,
                                        savedPosForFile(qn.file.getAbsolutePath()));
                                noteLibTrail11(cur, qn.file.getAbsolutePath());
                                // v11.17: a queued advance is a branch — it
                                // invalidates the redo stack, like the
                                // manual queue-head Next above.
                                clearLibRedo17();
                                // v5.97: the queued-head auto-advance toast gains its ★ — the Room's
                                // auto-advance toast has carried ★ since v4.14, but this mirror toast
                                // named the just-started file bare, so a favourited file read exactly
                                // like any other. Same cache as the footer (v4.24) and rows (v1.93),
                                // so the toast agrees with both by construction; ◈ deliberately
                                // absent — the file just started playing, and a playing file never
                                // carries ◈ (v5.96 rule, same as the Room toast).
                                // v8.67: the queued-head auto-advance toast names its sayadaw — the
                                // library mixes downloads from many sayadaws, so a title-only
                                // announcement read anonymously when two sayadaws share a talk
                                // title, the same gap class the v8.66 footer line closed; the
                                // announcement's whole purpose (v4.17) is to tell a listener
                                // looking away what started playing. From the per-load
                                // libSayadawMap (same cache as the footer), placed after the
                                // title, matching the footer/Next-preview title · sayadaw
                                // order; an unrecorded or v8.43-ambiguous file keeps today's
                                // toast byte-identical — never a guessed name.
                                String qnSd67 = libSayadawMap.get(qn.file.getName());
                                String qnSdSuffix67 = (qnSd67 != null && qnSd67.length() > 0)
                                        ? " · " + qnSd67 : "";
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "next_prefix") + (libFavFiles.contains(qn.file.getName()) ? "★ " : "") + qn.title + qnSdSuffix67, Toast.LENGTH_SHORT).show();
                                // v11.73: queue-aware follow — glideToDlPath scrolls to the queue row in
                                // queue-only view (or no-ops when the played file has no queue row), instead
                                // of a shelf index into a queue-ordered list.
                                glideToDlPath(qn.file.getAbsolutePath());
                                advanced = true;
                            } else if (playLibRedoAdvance17(cur)) {
                                // v11.17: a file ending naturally after a
                                // back-step redoes to the file just left
                                // (Room parity: forward outranks shuffle
                                // and list-next, and outranks the
                                // repeat-off stop inside the loop below).
                                advanced = true;
                            } else
                            for (int i = 0; i < shownDl.size(); i++) {
                                if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                                    // v1.81: the last file used to stop
                                    // dead — the Room's continuous play
                                    // has wrapped to the first talk since
                                    // v1.43, the library never did. Wrap
                                    // the same way (a one-file list replays).
                                    // v4.16: shuffle-continuous — with
                                    // dlShuffle on, auto-advance picks
                                    // a random shown file other than
                                    // the one that just ended (a
                                    // one-file list replays, exactly
                                    // like the ordered wrap below).
                                    // v7.33: repeat-off + strip shuffle for the
                                    // library — the Room's v4.35/v4.36 rules,
                                    // mirrored here. The strip shuffle button
                                    // (v5.27) toggles Prefs.shuffleOn, but this
                                    // loop only ever read the session-only
                                    // dlShuffle, so a strip-shuffle advance
                                    // walked list order; and repeat-off was
                                    // ignored entirely, so the last file
                                    // wrapped instead of stopping. Effective
                                    // shuffle is now either flag; repeat-off
                                    // stops at the last shown file (the
                                    // break leaves advanced false, so the
                                    // consume block below toasts "ပြီးပါပြီ"
                                    // exactly like autoplay-off), unless a
                                    // hand queue was already consumed above
                                    // or shuffle is on — the Room's two
                                    // exceptions, in the same order.
                                    boolean effShuffle33 = dlShuffle || Prefs.shuffleOn(DownloadedActivity.this);
                                    if (Prefs.repeatMode(DownloadedActivity.this) == 0 && !effShuffle33 && i == shownDl.size() - 1) break;
                                    // v11.66: skip-dead-files — shownDl is the last scan, so a file
                                    // deleted after it (split-screen cleanup, external delete) used
                                    // to be played dead here: generic "check internet" toast plus a
                                    // dead last-library anchor. Build the candidate order today's
                                    // single pick used (ordered: forward with repeat-all wrap, a
                                    // one-file list replays; shuffle: a random other file, shuffled
                                    // order so the first live pick keeps today's distribution) and
                                    // take the first file that still exists. If every candidate is
                                    // gone, say so once, mark the end handled, and stop — never
                                    // anchor or play dead, and never refire on the next tick.
                                    java.util.ArrayList<Integer> candIdx66 = new java.util.ArrayList<Integer>();
                                    if (effShuffle33 && shownDl.size() > 1) {
                                        for (int ci = 0; ci < shownDl.size(); ci++) if (ci != i) candIdx66.add(ci);
                                        java.util.Collections.shuffle(candIdx66);
                                    } else if (shownDl.size() == 1) {
                                        candIdx66.add(0);
                                    } else {
                                        for (int ci = i + 1; ci < shownDl.size(); ci++) candIdx66.add(ci);
                                        if (Prefs.repeatMode(DownloadedActivity.this) != 0)
                                            for (int ci = 0; ci < i; ci++) candIdx66.add(ci);
                                    }
                                    Entry next = null;
                                    int nextIdx = -1;
                                    boolean skippedDead66 = false;
                                    for (int ci : candIdx66) {
                                        // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                                        if (shownDl.get(ci).file.exists() && shownDl.get(ci).file.length() > 0) { next = shownDl.get(ci); nextIdx = ci; break; }
                                        skippedDead66 = true;
                                    }
                                    if (next == null) {
                                        if (skippedDead66) {
                                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                                            dlEndedHandledFor = cur;
                                            advanced = true;
                                        }
                                        break;
                                    }
                                    // v1.93: an auto-advanced file is a
                                    // library session too — record it,
                                    // or Main's Mp3 Player nav points
                                    // at the previous session instead.
                                    saveLastLibrary(next.file.getAbsolutePath(), next.title);
                                    // v12.20: resume the pick's saved spot
                                    // (see the redo branch above).
                                    service.play(next.file.getAbsolutePath(), next.title,
                                            savedPosForFile(next.file.getAbsolutePath()));
                                    noteLibTrail11(cur, next.file.getAbsolutePath());
                                    // v11.17: a list/shuffle advance is a
                                    // branch — it invalidates any redo
                                    // stack the gate above declined.
                                    clearLibRedo17();
                                    // v4.17: auto-advance announces the
                                    // next file — the Room got this
                                    // announcement in v4.14, but a
                                    // library file ending used to
                                    // switch tracks with only the
                                    // row pulse + glide to say so, so
                                    // a listener looking away never
                                    // learned what started playing.
                                    // Same "နောက်: " text, shuffle
                                    // picks included (next is already
                                    // the picked file here).
                                    // v5.97: the list/shuffle auto-advance toast gains its ★, same mirror
                                    // gap as the queued-head toast above — the Room's toast (v4.14)
                                    // names a favourite, this one did not. Same libFavFiles cache;
                                    // ◈ deliberately absent (playing file, v5.96 rule).
                                    // v8.67: the list/shuffle auto-advance toast names its sayadaw —
                                    // same gap class as the queued-head toast above (v8.66 footer
                                    // series): a title-only announcement on a multi-sayadaw shelf
                                    // reads anonymously. Same per-load libSayadawMap, same
                                    // title · sayadaw order, same byte-identical fallback for
                                    // unrecorded/ambiguous files.
                                    String nxSd67 = libSayadawMap.get(next.file.getName());
                                    String nxSdSuffix67 = (nxSd67 != null && nxSd67.length() > 0)
                                            ? " · " + nxSd67 : "";
                                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "next_prefix") + (libFavFiles.contains(next.file.getName()) ? "★ " : "") + next.title + nxSdSuffix67, Toast.LENGTH_SHORT).show();
                                    // v2.63: the list glides to the new file — the Room
                                    // got this follow on every talk change (v2.32),
                                    // but a library auto-advance used to switch the
                                    // playing file with no scroll at all, so when the
                                    // next file sat off-screen nothing visibly
                                    // followed the music. smoothScrollToPosition
                                    // glides to the same row the Room glides to;
                                    // the rebind below still only fires on a real
                                    // track change, and a filtered-out file never
                                    // reaches this branch, so there is nothing to
                                    // glide to. Visual only.
                                    // v11.73: queue-aware follow (see the Next/Previous branches) —
                                    // glideToDlPath scrolls to the queue row in queue-only view.
                                    glideToDlPath(next.file.getAbsolutePath());
                                    advanced = true;
                                    break;
                                }
                            }
                        }
                        // No match (file filtered out of the shown
                        // list) or autoplay off: consume the end now
                        // instead of leaving it to fire later when
                        // the file happens to reappear in the list.
                        if (!advanced && !sleepStopped && !foreignEnd75) {
                            dlEndedHandledFor = cur;
                            // v12.39: the footer's ◈ count goes stale when this tick's queue take
                            // shrank the queue and nothing played — the v12.01 D1 prune (another
                            // window popped the head, split-screen) and the v11.66 dead-head drop
                            // (a queued file deleted after the last scan) both persist through
                            // saveLibQueue, which never rebinds the footer, and the tick only
                            // refreshes it on a track change (v4.66) — but a repeat-off last-file
                            // end plays nothing, so the footer kept naming the dropped heads
                            // ("· ◈ N") until the next load or track change. Rebind it here, at
                            // the exact no-advance point, the v4.66 convention (queue verbs with
                            // no play rebind the footer at once); one DownloadManager query per
                            // ended-without-advance talk, and a no-op value when the queue did
                            // not change.
                            try { updateTotal(); } catch (Exception ignored) {}
                            // v4.29: autoplay-off ends here stopped
                            // silently — the Room got its finished
                            // toast above and this screen's only end
                            // notice was the advance announcement
                            // (v4.17). Toast only when the ended
                            // file is in the shown list: a filtered-
                            // out file has no visible title to name
                            // (its path would lie), so it stays
                            // silent like before.
                            for (int i = 0; i < shownDl.size(); i++) {
                                if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                                    // v8.69: the finished toast names its sayadaw too — same
                                    // poll block, same multi-sayadaw shelf, same gap class as
                                    // the replay toast above; the listener looking away learns
                                    // whose talk ended, not just its title. Same per-load
                                    // libSayadawMap, same title · sayadaw order, same
                                    // byte-identical fallback for unrecorded/ambiguous files.
                                    String finSd69 = libSayadawMap.get(shownDl.get(i).file.getName());
                                    String finSdSuffix69 = (finSd69 != null && finSd69.length() > 0)
                                            ? " · " + finSd69 : "";
                                    Toast.makeText(DownloadedActivity.this,
                                            Lang.t(DownloadedActivity.this, "dl_finished_prefix") + shownDl.get(i).title + finSdSuffix69,
                                            Toast.LENGTH_SHORT).show();
                                    break;
                                }
                            }
                        }
                    }
                }
            } else if (service != null && !service.hasTrackEnded()) {
                // A new play resets the service flag, so a replayed
                // file ends handled again instead of inheriting the
                // previous end's consumed marker.
                // v1.86: but not while the service is merely unbound
                // yet (the first tick after a rotation) — clearing
                // there would wipe the just-restored marker before
                // the bind can confirm the flag is really gone.
                dlEndedHandledFor = null;
            }
            // v14.61 (slice 1718): arm the departing shelf row's melt
            // BEFORE the tracker below adopts the fresh path — the
            // v14.49 shape, restated for the row that just STOPPED
            // sounding (the Talks chooser's v14.60 twin). Only a
            // sounding-path change AWAY from a non-empty old path
            // arms it: the old row loses its ▶ + gold title + gold
            // card (v4.90/v13.84) and gains ✓ + the 0.6 listened
            // title dim (v13.84, rowListened from libListenedFiles)
            // on this same rebind, so it used to snap its marks in
            // one frame while the new sounding row melted beside it
            // (v14.49). The ✓ is already in place when the melt
            // fires: the end block above writes playedTalks and adds
            // the file to libListenedFiles before the arm, the v7.45
            // block refreshes the mark cache on the tick path, and
            // the arm fires on the tick AFTER the advance
            // (refreshLibQueuePreview runs before the end block, so
            // the advance tick still reads the old path) — no
            // residual race like the chooser's v14.60 one. A stop
            // arms too (fresh path null — the old row still loses
            // ▶ + gold); a same-path replay (repeat-one) arms
            // nothing (fresh == old); a marks-only change or an
            // end/failure/buffering flip without a path change arms
            // nothing (the v14.48 deliberate rule — the sounding
            // row's own mark swap is a different class). Computed
            // before the v14.49 block below because that block sets
            // dlSoundPrimed true on first evaluation and adopts the
            // tracker right after — this arm must read the
            // pre-adoption primed value and the pre-adoption old
            // path, the chooser's v14.60 arm order. Unprimed first
            // evaluation adopts silently — the entrance pour (v2.12)
            // already carries the row. The fire sits in the same
            // v1.47 rebind block as the sounding fire, so whenever
            // the sounding melt fires the departing melt fires
            // beside it (the v14.49 guarantee: a sounding change
            // implies a track change, and the armed tick carries
            // the preparing→playing flip).
            String prevSoundTarget61 = "";
            if (dlSoundPrimed
                    && dlSoundPrevPath != null && dlSoundPrevPath.length() > 0
                    && !dlSoundPrevPath.equals(libRowPlayingPath)) {
                prevSoundTarget61 = dlSoundPrevPath;
            }
            // v14.49 (slice 1706): arm the newly-sounding shelf row's melt — the Talks chooser's v14.48 arm, restated for the library. libRowPlayingPath is fresh for this tick (refreshLibQueuePreview above set it from the live lib session, or the v13.17 Room-session mirror, before the end block), so a change to a NEW non-empty shelf path arms it: auto-advance while browsing, Next from the strip or the notification, a library advance. A play/pause flip (same path), a mark-only change (the v7.45 block above rebinds the same rows with no new sounding file), an end / failure / buffering flip (same path, the ▶ leaves with the rebind) and a path changing to empty (stopped — no row to melt) never arm. dlSoundPrimed stays false until the first tick evaluation adopts the tracker, so a load or rotation restore never melts on top of the list pour (v2.12); a change discovered on a back-stack return (primed, same instance) melts the row as the return beat. The tracker adopts every tick, so the arm can never go stale: a sounding change implies a track change, one of the v1.47 conditions below, so the rebind below always fires on an armed tick.
            String soundTarget49 = "";
            if (!dlSoundPrimed) {
                dlSoundPrimed = true;
            } else if (libRowPlayingPath != null && libRowPlayingPath.length() > 0
                    && !libRowPlayingPath.equals(dlSoundPrevPath)) {
                soundTarget49 = libRowPlayingPath;
            }
            dlSoundPrevPath = libRowPlayingPath;
            // v1.47: rebind only when the playing state or track changed
            // — the old every-second rebind flickered rows and fought
            // with scrolling while a file played.
            boolean curPlaying = service != null && service.hasTrack() && service.isPlaying();
            String curTrack = service != null ? service.getCurrentUrl() : null;
            boolean trackChanged = curTrack == null ? lastDlTrack != null : !curTrack.equals(lastDlTrack);
            // v1.87: the buffering-active state too (see the row icon
            // below) — a hold/un-hold tap while buffering flips the
            // icon without touching isPlaying() or the track.
            boolean curActive = service != null && service.hasTrack()
                    && (service.isPlaying()
                            || (service.isBuffering() && !service.isHoldPaused()));
            if (adapter != null && (curPlaying != lastDlPlaying || trackChanged
                    || curActive != lastDlActive
                    || AudioService.liveTrackError != lastDlFailed)) {
                adapter.notifyDataSetChanged();
                lastDlPlaying = curPlaying;
                lastDlTrack = curTrack;
                lastDlActive = curActive;
                lastDlFailed = AudioService.liveTrackError;
                if (soundTarget49.length() > 0) { dlSoundFadePath = soundTarget49; fadeSoundingDlRow(); }
                if (prevSoundTarget61.length() > 0) { dlPrevSoundFadePath = prevSoundTarget61; fadePrevSoundDlRow(); }
                // v15.57 (slice 2002): the sounding change above moves the playing file (advance, stop, or a new session while browsing) — refresh the jump button's cached target and repaint it. Change-only: steady ticks never touch the button (the 1994 Talks shape).
                refreshDlPlayingTarget();
                paintDlPlayingBtnFromList();
                // v15.58 (slice 2007): a finish moves the first unheard file too (the finished row leaves the pick) — refresh the ↓ button's cached target and repaint it. Change-only: steady ticks never touch the button.
                refreshDlUnheardTarget();
                paintDlUnheardBtnFromList();
            }
            // v4.66: a Next landing while the shelf sits open used
            // to leave the footer's Up Next line pointing at the
            // old track until the next load — the tick already
            // detects the track change above, so the footer
            // rebinds on that signal alone (one DownloadManager
            // query per track change, never per tick).
            if (trackChanged) {
                // v14.59 (slice 1716): arm the footer melt — the
                // Up Next line below is about to move to the next
                // talk (see updateTotal's else branch); the
                // sounding row melts on this same signal (v14.49).
                dlFooterTrackChange59 = true;
                try { updateTotal(); } catch (Exception ignored) {}
            }
            // v3.93: library playing-row live position — the playing
            // row pulsed (v2.25) but never said where in the file
            // the listener was, so a long downloaded talk gave no
            // sense of progress without leaving for the Room. The
            // row's existing size+date subtitle now carries
            // "elapsed / total" while its file is the service track
            // (playing or paused — a paused row still shows where
            // it stopped). Updated IN PLACE on the visible row only,
            // never via notifyDataSetChanged, so the v1.47
            // no-flicker rule survives: no rebind, no scroll fight,
            // and a scrolled-off playing row is simply skipped.
            // Guards: duration 0 (buffering/unprepared) leaves the
            // plain subtitle; a filtered-out track has no row to
            // update; any state/track change rebinds through
            // getView above, which restores the plain subtitle, and
            // the next tick re-applies the clock to the new row —
            // so a stale clock can live at most one tick, and a
            // stopped session rebinds via the playing-state change.
            // No new view, no new button: the subtitle line is
            // reused, and the Room/Main/Talks screens are untouched.
            if (service != null && service.hasTrack() && dlListView != null) {
                String cur = service.getCurrentUrl();
                int dur = service.getDuration();
                if (cur != null && dur > 0) {
                    // v12.89: one display-position resolution for the
                    // live clock (sim1310 A) — the ListView shows the
                    // shelf in shelf view but libQueueCache order in
                    // queue-only view, so the shelf index is a display
                    // position only in shelf view. In queue-only view
                    // the sounding file's queue index is the row (no
                    // row when it is not queued — a queue-head play
                    // pops it), and the file need not be in shownDl
                    // at all (a search can filter it out while the
                    // queue view still shows it); the N/M comes from
                    // the same list as the position. A stale queue
                    // slot maps to null and writes nothing, like
                    // every other libEntryAtDisplay consumer.
                    int dispPos = -1;
                    int dispTotal = shownDl.size();
                    Entry tickEntry = null;
                    if (libQueueOnly) {
                        int qi = libQueueCache.indexOf(cur);
                        if (qi >= 0) {
                            dispPos = qi;
                            dispTotal = libQueueCache.size();
                            tickEntry = libEntryAtDisplay(qi);
                        }
                    } else {
                        for (int i = 0; i < shownDl.size(); i++) {
                            if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                                dispPos = i;
                                tickEntry = shownDl.get(i);
                                break;
                            }
                        }
                    }
                    if (tickEntry != null) {
                            android.view.View row = dlListView.getChildAt(
                                    dispPos - dlListView.getFirstVisiblePosition());
                            if (row != null) {
                                android.widget.TextView sz =
                                        row.findViewById(R.id.dlSize);
                                if (sz != null) {
                                    double mb = tickEntry.len / 1048576.0;
                                    // v4.12: the playing subtitle also
                                    // carries the time left ("-mm:ss",
                                    // language-neutral like the
                                    // elapsed/total pair it extends),
                                    // so a long offline talk reads
                                    // its remaining length without
                                    // leaving the library for the
                                    // Room. Same in-place update, same
                                    // no-rebind rule as the v3.93 clock.
                                    // v4.15: the playing subtitle also
                                    // carries its queue position
                                    // ("N / M" in the shown list), so
                                    // continuous play reads where in
                                    // the queue the file sits without
                                    // counting rows. Same in-place
                                    // update, same no-rebind rule as
                                    // the v3.93 clock it extends.
                                    // v4.25: the playing subtitle also
                                    // carries the live sleep countdown
                                    // ("· 😴 mm:ss", "· 😴 ⏸ mm:ss"
                                    // suspended, "· 😴 ရပ်တော့မယ်"
                                    // fading) — the library is the
                                    // third playback surface after
                                    // the Room and Main, and its
                                    // listener otherwise had no
                                    // bedtime cue. Same in-place
                                    // 1s tick, same no-rebind rule;
                                    // a rebind restores the plain
                                    // subtitle and the next tick
                                    // re-adds the suffix, exactly
                                    // like the v3.93 clock it extends.
                                    // The suspended read carries the
                                    // Settings guard, so a remainder
                                    // orphaned by a turned-off setting
                                    // never shows as live.
                                    // v15.40 (slice 1911): the structural class of the
                                    // sleep suffix — the mm:ss digits inside the
                                    // counting / suspended suffixes tick every second
                                    // and are live, never structural, so the class
                                    // keys on the conditions, not the digits.
                                    String sufClass40 = "-";
                                    String sleepSuf = "";
                                    try {
                                        long lRem = service.getSleepRemainingMs();
                                        long lSusp = service.getSleepSuspendedMs();
                                        if (service.isSleepFading()) { sleepSuf = " · 😴 " + Lang.t(DownloadedActivity.this, "notif_sleep_fading"); sufClass40 = "F"; }
                                        else if (lRem > 0) { sleepSuf = " · 😴 " + fmtDlTime((int) lRem); sufClass40 = "C"; }
                                        else if (lSusp > 0 && Prefs.sleepMinutes(DownloadedActivity.this) > 0) {
                                            sleepSuf = " · 😴 ⏸ " + fmtDlTime((int) lSusp); sufClass40 = "S";
                                        }
                                    } catch (Exception ignored) {}
                                    // v4.29: a finished file used to
                                    // keep its live clock line
                                    // (total / total) with a ▶ icon,
                                    // reading exactly like a paused
                                    // file — the in-place tick suffix
                                    // names the end, same mechanism
                                    // as the sleep suffix above. A
                                    // replay clears the service flag
                                    // before the next tick.
                                    boolean ended40 = service.hasTrackEnded();
                                    String endedSuf = ended40 ? " · " + Lang.t(DownloadedActivity.this, "notif_state_ended") : "";
                                    String tickSd = libSayadawMap.get(tickEntry.file.getName());
                                    // v15.40 (slice 1911): the sleep / ended suffixes
                                    // are structural — they appear and disappear while
                                    // the clock ticks every second, so a melt on the
                                    // whole line would shimmer once a second (the
                                    // 1909 rejection of Fx.meltText here). Gate on the
                                    // suffix CLASS only (the 1716 footer idiom: strip
                                    // the live parts, compare the skeleton): the key
                                    // is built from the same conditions as the
                                    // suffixes, so the ticking mm:ss / position /
                                    // remaining digits can never false-fire it. A
                                    // class change fades the line in once (250ms);
                                    // the first tick for a track adopts, so a fresh
                                    // row never fades under its own entrance, and a
                                    // replayed track's ended-clear fades because the
                                    // text really does change.
                                    String sufKey40 = sufClass40 + (ended40 ? "E" : "-");
                                    boolean sufFade40 = false;
                                    if (dlRowSufKey40 == null || !cur.equals(dlRowSufCur40)) {
                                        dlRowSufKey40 = sufKey40;
                                        dlRowSufCur40 = cur;
                                    } else if (!sufKey40.equals(dlRowSufKey40)) {
                                        dlRowSufKey40 = sufKey40;
                                        sufFade40 = true;
                                    }
                                    sz.setText((tickSd != null ? tickSd + " · " : "") + String.format("%.1f MB · %s · %s / %s · −%s · %d/%d%s", mb,
                                            android.text.format.DateFormat.format("dd/MM/yyyy",
                                                    tickEntry.mod),
                                            fmtDlTime(service.getPosition()), fmtDlTime(dur),
                                            fmtDlTime(Math.max(0, dur - service.getPosition())),
                                            dispPos + 1, dispTotal, sleepSuf + endedSuf));
                                    if (sufFade40) Fx.fadeIn(sz, 250);
                                }
                            }
                    }
                }
            }
            // v4.00: live library refresh (see the field note) — a
            // directory signature that holds steady for two ticks
            // reloads the list with a pour; a merely growing file
            // never fires, and the first tick just adopts the
            // current signature without reloading.
            try {
                String sig = dlDirSignature();
                if (dlDirSig == null) { dlDirSig = sig; dlDirPendingSig = null; }
                else if (sig.equals(dlDirSig)) { dlDirPendingSig = null; dlDirPendingTicks = 0; }
                else if (sig.equals(dlDirPendingSig)) {
                    if (++dlDirPendingTicks >= 1) {
                        dlDirPendingSig = null; dlDirPendingTicks = 0;
                        // v15.19 (slice 1782): rank-close glide for the live arrival — the v4.00 pour re-lays every visible row out at its NEW top and then pours it from +24dp, so a survivor that moved one slot (a landing inserts at the top under the newest-first sort; a live removal pulls survivors up) teleported a full rowHeight in the first frame after the rebind. Capture the visible rows' old tops + display positions here, before loadList() below rebinds the list (the same shape as the v15.16 single-delete / v15.17 delete-all captures: identity-keyed by file path via libEntryAtDisplay while shownDl still holds the OLD list — loadList rescans after). The posted runnable after loadList parks each moved survivor at its old top and glides it home; getView's pour-skip below covers a row whose old position differs from its new one, so no pour fights the glide. A filtered-out arrival (search active, new file not matching) leaves every shift at 0, so arming the map unconditionally here is harmless; a live removal glides survivors UP the same way (shift != 0 either direction). No header view on dlListView (none added anywhere), so display positions are pure row positions.
                        final java.util.HashMap<String, Integer> tops82 = new java.util.HashMap<String, Integer>();
                        dlArrGlidePos = new java.util.HashMap<String, Integer>();
                        if (dlListView != null) {
                            int first82 = dlListView.getFirstVisiblePosition();
                            for (int i82 = 0; i82 < dlListView.getChildCount(); i82++) {
                                android.view.View ch82 = dlListView.getChildAt(i82);
                                if (ch82 == null) continue;
                                Entry e82 = libEntryAtDisplay(first82 + i82);
                                if (e82 == null) continue;
                                String p82 = e82.file.getAbsolutePath();
                                tops82.put(p82, Integer.valueOf(ch82.getTop()));
                                dlArrGlidePos.put(p82, Integer.valueOf(first82 + i82));
                            }
                        }
                        final java.util.HashMap<String, Integer> pos82 = dlArrGlidePos;
                        dlLiveArrival = true;
                        loadList();
                        // v15.19 (slice 1782): rank-close glide — the posted runnable runs after the layout the loadList above scheduled, so each visible child sits at its NEW top; a surviving row whose old top differs from its new top is parked at its old top and glides home over 250ms via Fx.glideHomeY (the v15.16 shape, identity-keyed by path so recycling is irrelevant; the v15.18 chooser shape, made symmetric — a landing pushes survivors DOWN (shift < 0) and a live removal pulls them UP (shift > 0), both glide). Rows that did not move have shift 0 and are untouched; a brand-new row has no old top and pours via the v4.00 guard. The glide is an ObjectAnimator, so the getView hygiene's animate().cancel() (ViewPropertyAnimator only) can never kill it, and a tick rebind landing mid-glide just rebinds content under the running glide; the glide always ends at translationY 0, so no reset is needed. A newer arrival arming its own map first makes this post stand down without gliding or clearing (its own post owns the glide now — the v15.18 guard, one stricter than the v15.17 delete post); the field is cleared only if it still holds this arrival's map.
                        if (dlListView != null) dlListView.post(new Runnable() {
                            @Override public void run() {
                                if (dlListView == null) {
                                    if (dlArrGlidePos == pos82) dlArrGlidePos = null;
                                    return;
                                }
                                if (dlArrGlidePos != pos82) return;
                                int first82 = dlListView.getFirstVisiblePosition();
                                for (int i82 = 0; i82 < dlListView.getChildCount(); i82++) {
                                    android.view.View ch82 = dlListView.getChildAt(i82);
                                    if (ch82 == null) continue;
                                    Entry e82 = libEntryAtDisplay(first82 + i82);
                                    if (e82 == null) continue;
                                    Integer old82 = tops82.get(e82.file.getAbsolutePath());
                                    if (old82 == null) continue;
                                    float shift82 = old82.intValue() - ch82.getTop();
                                    if (shift82 != 0) Fx.glideHomeY(ch82, shift82, 250);
                                }
                                if (dlArrGlidePos == pos82) dlArrGlidePos = null;
                            }
                        });
                    }
                } else { dlDirPendingSig = sig; dlDirPendingTicks = 0; }
            } catch (Exception ignored) {}
            // v4.27: live download progress — the tick rescans
            // and refreshes the footer only when the in-progress
            // set changed, so percents tick up without touching
            // the delete/return fade guards in updateTotal.
            try { if (scanDlProgress()) updateTotal(); } catch (Exception ignored) {}
            // v16.13 (slice 2398, D2): the Downloading section repaints on its own jobs gate beside the footer scan above — a second job's percent can move while the first job's does not, so the footer's changed-flag cannot gate it; the refresh itself no-ops when the jobs signature is unchanged.
            try { refreshDlDownloadingSection98(); } catch (Exception ignored) {}
            } finally { refreshHandler.postDelayed(this, 1000); }
        }
    };

    // v4.00: sorted ".mp3 name:length" signature of Downloads/Dhamma.
    private String dlDirSignature() {
        try {
            java.io.File dir = new java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma");
            java.io.File[] files = dir.isDirectory() ? dir.listFiles() : null;
            if (files == null) return "";
            java.util.List<java.io.File> mp3s = new java.util.ArrayList<java.io.File>();
            for (java.io.File f : files)
                if (f.isFile() && f.getName().toLowerCase().endsWith(".mp3")) mp3s.add(f);
            java.util.Collections.sort(mp3s, new java.util.Comparator<java.io.File>() {
                @Override public int compare(java.io.File a, java.io.File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            StringBuilder sb = new StringBuilder();
            for (java.io.File f : mp3s) sb.append(f.getName()).append(':').append(f.length()).append(';');
            return sb.toString();
        } catch (Exception ignored) { return ""; }
    }

    // v4.27: scan DownloadManager for this app's in-progress
    // downloads (RUNNING/PAUSED/PENDING, destination under
    // Downloads/Dhamma or a source URL in the Room's dlMap).
    // Returns true when the summary changed, so the 1s tick
    // refreshes the footer only then; updateTotal rescans too,
    // so a loadList pass always draws a fresh footer.
    private boolean scanDlProgress() {
        int count = 0;
        String firstTitle = "";
        int firstPct = -1;
        java.util.List<DlProgJob98> jobs98 = new java.util.ArrayList<DlProgJob98>();
        try {
            java.util.Set<String> dlUrls = null;
            try {
                org.json.JSONObject map = new org.json.JSONObject(
                        getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                dlUrls = new java.util.HashSet<String>();
                java.util.Iterator<String> keys = map.keys();
                while (keys.hasNext()) dlUrls.add(keys.next());
            } catch (Exception ignored) {}
            android.app.DownloadManager dm = (android.app.DownloadManager)
                    getSystemService(android.content.Context.DOWNLOAD_SERVICE);
            // v12.70: filter in the provider — the v11.76 Talks shape; this runs
            // on the library's 1s refresh tick and used to pull every download on
            // the main thread and discard the finished ones in Java; the status
            // check below stays as a guard.
            android.database.Cursor c = dm.query(new android.app.DownloadManager.Query()
                    .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                            | android.app.DownloadManager.STATUS_PAUSED
                            | android.app.DownloadManager.STATUS_PENDING));
            if (c != null) {
                try {
                    int statusCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                    int uriCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI);
                    int srcCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                    int titleCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE);
                    int doneCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                    int totalCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                    while (c.moveToNext()) {
                        int st = statusCol >= 0 ? c.getInt(statusCol) : -1;
                        if (st != android.app.DownloadManager.STATUS_RUNNING
                                && st != android.app.DownloadManager.STATUS_PAUSED
                                && st != android.app.DownloadManager.STATUS_PENDING) continue;
                        String local = uriCol >= 0 ? c.getString(uriCol) : null;
                        String src = srcCol >= 0 ? c.getString(srcCol) : null;
                        boolean ours = (local != null && local.contains("Dhamma/"))
                                || (src != null && dlUrls != null && (dlUrls.contains(src) || dlUrls.contains(SiteHttp.identityUrl(src))));
                        if (!ours) continue;
                        count++;
                        // v16.13 (slice 2398, D2): one section row per job — the title is the DownloadManager title (the talk title the enqueue set, the footer's own source); an empty title falls back to the filename (local URI basename, else the dlMap name for the source URL), decoded the Entry way, so the row still names its talk. The pct is the footer's own done/total, -1 while the total is unknown (a PENDING job whose headers have not arrived) — the row then shows no number and no bar, the footer's bare-⏳ rule. v16.47 (slice 2788, D3): done/total/status are kept on the job so the row can name MB landed and mark a paused job; the footer derivation below is byte-untouched.
                        String jobTitle98 = titleCol >= 0 && c.getString(titleCol) != null ? c.getString(titleCol) : "";
                        long jobDone98 = doneCol >= 0 ? c.getLong(doneCol) : -1;
                        long jobTot98 = totalCol >= 0 ? c.getLong(totalCol) : -1;
                        int jobPct98 = (jobDone98 >= 0 && jobTot98 > 0) ? (int) (jobDone98 * 100 / jobTot98) : -1;
                        if (jobTitle98.length() == 0) jobTitle98 = dlProgJobTitle98(local, src);
                        jobs98.add(new DlProgJob98(jobTitle98, jobPct98, jobDone98, jobTot98,
                                st == android.app.DownloadManager.STATUS_PAUSED));
                        if (firstTitle.length() == 0) {
                            firstTitle = titleCol >= 0 && c.getString(titleCol) != null ? c.getString(titleCol) : "";
                            long done = doneCol >= 0 ? c.getLong(doneCol) : -1;
                            long tot = totalCol >= 0 ? c.getLong(totalCol) : -1;
                            if (done >= 0 && tot > 0) firstPct = (int) (done * 100 / tot);
                        }
                    }
                } finally { c.close(); }
            }
        } catch (Exception ignored) {}
        String sig = count + "|" + firstTitle + "|" + firstPct;
        boolean changed = !sig.equals(dlProgSig);
        dlProgSig = sig;
        dlProgCount = count;
        dlProgFirstTitle = firstTitle;
        dlProgFirstPct = firstPct;
        // v16.13 (slice 2398, D2): publish the jobs + their own signature — the section refresh gates on this (count + every title + every pct), so a second job's percent ticking repaints the section even when the footer's first-job sig above did not change. A failed query leaves jobs98 empty, so the section hides — the fail-open rule.
        dlProgJobs98 = jobs98;
        StringBuilder sig98 = new StringBuilder();
        sig98.append(count);
        for (DlProgJob98 j98 : jobs98) sig98.append('|').append(j98.title).append('|').append(dlProgDetail2788(j98));
        // v16.52 (slice 2835, D4): the header's aggregate MB
        // remaining joins the signature, so the section
        // repaints exactly when that displayed figure moves
        // (two jobs each shifting under a rounding step can
        // move the sum while every row detail stands still).
        sig98.append('|').append(dlProgRemainingSuffix2835());
        dlProgJobsSig98 = sig98.toString();
        return changed;
    }

    // v16.13 (slice 2398, D2): repaint the "Downloading" section — the header ("⏳ N" + the footer's own dl_downloading_suffix word) + one row per live job from the scanDlProgress pass above. Change-gated on the jobs signature (count + every title + every pct): a percent ticking repaints only while it moves, a steady download touches no view, and an empty job list hides the section (GONE takes no space). Rows are built in code and carry NO click / long-press / swipe handling — no file exists yet, so a tap can never play a dead file; a landing job drops out of this list on the next scan and appears as a normal library row on the next loadList.
    private void refreshDlDownloadingSection98() {
        android.view.View section = findViewById(R.id.dlDownloadingSection);
        if (section == null || !(section instanceof android.view.ViewGroup)) return;
        if (dlProgJobsSig98.equals(dlProgJobsPainted98)) return;
        dlProgJobsPainted98 = dlProgJobsSig98;
        android.view.ViewGroup g98 = (android.view.ViewGroup) section;
        // v16.64 (slice 2952, D4): capture the show edge before
        // the rebuild -- only a GONE->VISIBLE arrival melts in
        // (fadeIn 250 below); percent-tick repaints while the
        // section is already up never re-fade.
        boolean dlSectionWasHidden2952 =
                section.getVisibility() != android.view.View.VISIBLE;
        g98.removeAllViews();
        if (dlProgJobs98 == null || dlProgJobs98.isEmpty()) {
            dlProgFrac2841.clear(); // v16.53 (slice 2841, D1): no jobs, no remembered fractions -- the next download grows in fresh
            section.setVisibility(android.view.View.GONE);
            return;
        }
        section.setVisibility(android.view.View.VISIBLE);
        boolean night = cachedDlNight;
        float d98 = getResources().getDisplayMetrics().density;
        android.widget.TextView h98 = new android.widget.TextView(this);
        h98.setText("⏳" + Lang.t(this, "dl_downloading_suffix"));
        h98.setTextColor(android.graphics.Color.parseColor("#C9A227"));
        h98.setTextSize(13);
        h98.setTypeface(null, android.graphics.Typeface.BOLD);
        h98.setPadding(0, (int) (2 * d98), 0, (int) (6 * d98));
        g98.addView(h98);
        for (DlProgJob98 j98 : dlProgJobs98) g98.addView(dlProgRow98(j98, night, d98));
        // v16.64 (slice 2952, D4): the section used to pop in
        // one frame when a download started; it melts in now.
        // Disappearance stays a snap -- children cleared, the
        // landed library row masks the exit.
        if (dlSectionWasHidden2952) Fx.fadeIn(section, 250);
    }

    // v16.13 (slice 2398, D2): one downloading row — title (15sp, the Play-new / Continue row size; single line, ellipsised) + live "N%" in gold beside it, over a thin gold bar (the v13.97 listened-hairline shape: 3dp track #33C9A227, gold fill weighted pct/100). An unknown pct (PENDING, no total yet) shows no number and no bar — the footer's bare-⏳ rule — never a guessed 0%.
    // v16.47 (slice 2788, D3): the row's gold detail cluster -- "12.3 / 45.6 MB \u00B7 27%" when both byte counts are known, "12.3 MB" while the total has not arrived, and a \u23F8 mark in front only for a DownloadManager-paused job. Unknown or zero landed bytes stay silent (never a guessed size); a paused job with no byte reading still shows the bare mark. The same string joins the repaint signature, so the section repaints exactly when the displayed MB/pause fact changes.
    private static String dlProgDetail2788(DlProgJob98 job98) {
        String detail2788 = "";
        if (job98.done >= 0 && job98.total > 0)
            detail2788 = String.format("%.1f / %.1f MB \u00B7 %d%%",
                    job98.done / 1048576.0, job98.total / 1048576.0, job98.pct);
        else if (job98.done > 0)
            detail2788 = String.format("%.1f MB", job98.done / 1048576.0);
        if (job98.paused)
            detail2788 = detail2788.length() == 0 ? "\u23F8" : "\u23F8 " + detail2788;
        return detail2788;
    }

    // v16.52 (slice 2835, D4): the aggregate MB still to land
    // across every live job, as a numeric suffix
    // (" \u00B7 33.3 MB", the row detail's own "%.1f MB" shape)
    // for the section header -- the count alone never said
    // how much is left. Only jobs with both byte counts
    // known contribute (an unknown total or landed count is
    // never guessed), each clamped at zero so an over-read
    // job cannot subtract from the others, and the suffix
    // stays silent under the 0.05 MB rounding floor so it
    // never reads "0.0 MB" in the last seconds. No new
    // Lang key (numeric suffix, the slice-2777 idiom).
    private String dlProgRemainingSuffix2835() {
        long rem2835 = 0;
        if (dlProgJobs98 != null)
            for (DlProgJob98 j2835 : dlProgJobs98)
                if (j2835.total > 0 && j2835.done >= 0)
                    rem2835 += Math.max(0, j2835.total - j2835.done);
        return rem2835 >= 52429
                ? " \u00B7 " + String.format("%.1f MB", rem2835 / 1048576.0) : "";
    }

    // v16.47 (slice 2790, D5): the MB a delete confirmation will
    // free, as a numeric suffix (" \u00B7 123.4 MB", the footer's own
    // "%.1f MB" shape) -- every delete confirm named only a talk
    // count (or, single-row, just the title), so freeing space
    // meant guessing which delete actually buys room. The sum is
    // Entry.len (scan-time size, the row's own figure) over exactly
    // the population that confirm will delete, deduped by path so
    // a duplicated display row can never double-count a file.
    // Zero/unknown bytes stay silent -- never a guessed size. No
    // new Lang key (numeric suffix, the slice-2777 idiom).
    private static String dlFreedSuffix2790(long bytes2790) {
        return bytes2790 > 0
                ? " \u00B7 " + String.format("%.1f MB", bytes2790 / 1048576.0) : "";
    }

    private android.view.View dlProgRow98(DlProgJob98 job98, boolean night, float d98) {
        android.widget.LinearLayout row98 = new android.widget.LinearLayout(this);
        row98.setOrientation(android.widget.LinearLayout.VERTICAL);
        row98.setPadding(0, (int) (6 * d98), 0, (int) (6 * d98));
        android.widget.LinearLayout line98 = new android.widget.LinearLayout(this);
        line98.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.TextView t98 = new android.widget.TextView(this);
        t98.setText(job98.title);
        t98.setTextColor(night ? android.graphics.Color.parseColor("#FFF6E0") : android.graphics.Color.parseColor("#3B2314"));
        t98.setTextSize(15);
        t98.setSingleLine(true);
        t98.setEllipsize(android.text.TextUtils.TruncateAt.END);
        android.widget.LinearLayout.LayoutParams lp98 = new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        line98.addView(t98, lp98);
        String detail2788 = dlProgDetail2788(job98);
        if (detail2788.length() > 0) {
            android.widget.TextView p98 = new android.widget.TextView(this);
            p98.setText(detail2788);
            p98.setTextColor(android.graphics.Color.parseColor("#C9A227"));
            p98.setTextSize(13);
            p98.setSingleLine(true);
            android.widget.LinearLayout.LayoutParams pp98 = new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            pp98.leftMargin = (int) (8 * d98);
            line98.addView(p98, pp98);
        }
        row98.addView(line98);
        if (job98.pct >= 0) {
            android.widget.LinearLayout track98 = new android.widget.LinearLayout(this);
            track98.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            track98.setWeightSum(1f);
            // v16.53 (slice 2841, D1): the bar is a pill and it
            // glides -- track and fill were square
            // setBackgroundColor blocks and the fill snapped a
            // whole percent step per repaint, the last snapping
            // progress surface (the strip glides, the week bars
            // grow). Same colours, 2dp corners on the 3dp bar;
            // the fill weight eases from the job's last painted
            // fraction to the new one over 350ms Decelerate,
            // growing in from 0 on a first sighting. A steady
            // repaint starts no animator, and a superseded
            // glide only writes a detached row's layoutParams.
            android.graphics.drawable.GradientDrawable trackBg2841 =
                    new android.graphics.drawable.GradientDrawable();
            trackBg2841.setColor(android.graphics.Color.parseColor("#33C9A227"));
            trackBg2841.setCornerRadius(2f * d98);
            track98.setBackground(trackBg2841);
            android.widget.LinearLayout.LayoutParams tp98 = new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT, (int) (3 * d98));
            tp98.topMargin = (int) (4 * d98);
            float frac98 = job98.pct / 100f;
            if (frac98 < 0f) frac98 = 0f;
            if (frac98 > 1f) frac98 = 1f;
            android.view.View fill98 = new android.view.View(this);
            android.graphics.drawable.GradientDrawable fillBg2841 =
                    new android.graphics.drawable.GradientDrawable();
            fillBg2841.setColor(android.graphics.Color.parseColor("#C9A227"));
            fillBg2841.setCornerRadius(2f * d98);
            fill98.setBackground(fillBg2841);
            Float prev2841 = dlProgFrac2841.get(job98.title);
            final float from2841 = prev2841 == null ? 0f : prev2841.floatValue();
            dlProgFrac2841.put(job98.title, frac98);
            final android.widget.LinearLayout.LayoutParams fillLp2841 =
                    new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, from2841);
            final android.widget.LinearLayout.LayoutParams spaceLp2841 =
                    new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f - from2841);
            track98.addView(fill98, fillLp2841);
            android.view.View space98 = new android.view.View(this);
            track98.addView(space98, spaceLp2841);
            if (from2841 != frac98) {
                final android.widget.LinearLayout track2841 = track98;
                android.animation.ValueAnimator glide2841 =
                        android.animation.ValueAnimator.ofFloat(from2841, frac98);
                glide2841.setDuration(350);
                glide2841.setInterpolator(new android.view.animation.DecelerateInterpolator());
                glide2841.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        float f2841 = ((Float) a.getAnimatedValue()).floatValue();
                        fillLp2841.weight = f2841;
                        spaceLp2841.weight = 1f - f2841;
                        track2841.requestLayout();
                    }
                });
                glide2841.start();
            }
            row98.addView(track98, tp98);
        }
        return row98;
    }

    // v16.13 (slice 2398, D2): the fallback title for a job whose DownloadManager title column is empty — the filename (local URI basename first, else the dlMap name for the source URL, identity form per the v13.60 rule), decoded the Entry way, so the row names its talk exactly the way the library row will once it lands. "" when no name exists anywhere (never a raw URL as a title).
    private String dlProgJobTitle98(String local, String src) {
        if (local != null) {
            String dec = android.net.Uri.decode(local);
            if (dec != null) {
                int slash = dec.lastIndexOf('/');
                if (slash >= 0 && slash + 1 < dec.length()) {
                    String t98 = dlProgTitleFromFilename98(dec.substring(slash + 1));
                    if (t98.length() > 0) return t98;
                }
            }
        }
        try {
            if (src != null) {
                org.json.JSONObject map = new org.json.JSONObject(
                        getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                String fn98 = map.optString(SiteHttp.identityUrl(src), "");
                if (fn98 == null || fn98.length() == 0) fn98 = map.optString(src, "");
                if (fn98 != null && fn98.length() > 0) {
                    String t98 = dlProgTitleFromFilename98(fn98);
                    if (t98.length() > 0) return t98;
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    // v16.13 (slice 2398, D2): a download filename as a talk title — the Entry title steps (strip .mp3, %XX-decode keeping '+' literal, '_'/'-' to spaces, strip a trailing " _8-hex" collision suffix).
    private static String dlProgTitleFromFilename98(String fn) {
        if (fn == null) return "";
        String n = fn;
        if (n.toLowerCase().endsWith(".mp3")) n = n.substring(0, n.length() - 4);
        try { n = java.net.URLDecoder.decode(n.replace("+", "%2B"), "UTF-8"); }
        catch (Exception ignored) {}
        n = n.replace('_', ' ').replace('-', ' ').trim();
        n = n.replaceAll(" [0-9a-f]{8}$", "");
        return n;
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            service = ((AudioService.LocalBinder) b).getService();
            // v1.62: play a row queued before the bind completed.
            // v1.92: only if the file is still there — a file
            // deleted between the tap and the bind used to reach
            // play() as a ghost path and fail with just an error
            // toast, while the rotation-restore path (v1.67) already
            // checked existence. Say the file is gone instead.
            if (pendingDlPath != null) {
                String p = pendingDlPath;
                String t = pendingDlTitle;
                pendingDlPath = null;
                pendingDlTitle = null;
                boolean restart = pendingDlRestart;
                pendingDlRestart = false;
                // v1.93: a tap queued before the bind used to play
                // from 0 even when the file had a saved spot — the
                // row-tap resume (v1.90) only ran on the bound path.
                // Same saved spot + session anchor as a live tap.
                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                if (new File(p).exists() && new File(p).length() > 0) {
                    saveLastLibrary(p, t);
                    // v8.13: a queued manual pick clears the trail too, except a queued
                    // continue tap (autoPlayDone + path == autoPlayPath), which resumes
                    // the same session the trail belongs to, so its chain stays valid.
                    if (!(autoPlayDone && p.equals(autoPlayPath))) clearLibTrail13();
                    service.play(p, t, restart ? 0 : savedPosForFile(p));
                    // v2.95: a play-all/random tap queued before the
                    // bind used to start with no glide either — the
                    // bound path above glides, so the queued path
                    // must too (a queued row tap glides to its own
                    // already-visible row, which is a no-op scroll).
                    glideToDlPath(p);
                }
                else Toast.makeText(DownloadedActivity.this,
                        Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                if (adapter != null) adapter.notifyDataSetChanged();
            }
            if (pendingDlNext) handleLibNext();
            if (pendingDlPrev) handleLibPrev(); // v4.23
            // v1.80: same live sync as the Room's bind callback —
            // a speed/sleep change made in Settings while a library
            // file played never reached the current file (the Room
            // has synced since v1.58, the library never did).
            syncLiveSettings();
            // v3.95: the bind-side retry of the fresh-open glide
            // (the loadList-side call ran before the bind).
            tryDlFreshGlide();
        }
        @Override public void onServiceDisconnected(ComponentName n) { service = null; }
    };

    // v1.80: mirror of the Room's syncLiveSettings (same rules: speed
    // applies paused too, the sleep timer only touches a playing
    // file, a changed sleep setting restarts the countdown, an
    // unchanged one never restarts it).
    private void syncLiveSettings() {
        if (service == null) return;
        service.setSpeed(Prefs.defaultSpeed(this));
        if (!service.isPlaying()) return;
        int mins = Prefs.sleepMinutes(this);
        long remaining = service.getSleepRemainingMs();
        // v4.82: same one-shot guard as the Room sync — a minute
        // pref changed since arming cancels it, an unchanged pref
        // is a routine return and leaves it alone.
        if (service.isSleepEndOfTalk() && mins != service.getSleepEndArmedPref())
            service.cancelSleepEndOfTalk();
        if (!service.isSleepEndOfTalk() && mins > 0 && (remaining == 0 || mins != service.getSleepSetMinutes()))
            service.setSleepMinutes(mins);
        else if (!service.isSleepEndOfTalk() && mins == 0 && remaining > 0) service.setSleepMinutes(0);
    }

    // v1.51: rotating the phone used to wipe the library search text
    // (the sort choice already survived via Prefs since v1.47).
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("dlQuery",
                dlSearchField != null ? dlSearchField.getText().toString() : dlQuery);
        // v4.95: the library filter mode survives rotation — the
        // mirror of Main's v4.26 favOnly save. The loadList
        // guard clears it again if its set emptied, and its hint
        // refresh follows the flag either way. The old boolean
        // key is honoured once for a restore saved by v4.94.
        outState.putInt("dlFilterMode", dlFilterMode);
        // v4.58: queue-only view survives rotation like the
        // chooser's flag (v4.56); the first loadList's queue
        // prune + the adapter's getCount heal drop it again if
        // the queue did not survive the rebuild.
        outState.putBoolean("libQueueOnly", libQueueOnly);
        if (dlListView != null) outState.putInt("dlScrollPos", dlListView.getFirstVisiblePosition());
        // v1.67: a row tap queued before the bind used to vanish on
        // rotation — same lost-queue class as the Room's pending tap.
        if (pendingDlPath != null) {
            outState.putString("pendingDlPath", pendingDlPath);
            outState.putString("pendingDlTitle", pendingDlTitle);
            outState.putBoolean("pendingDlRestart", pendingDlRestart);
        }
        // v1.86: a consumed end must survive rotation — the old code
        // lost the marker, so with autoplay newly turned on in
        // Settings a long-finished file advanced again on return as
        // if it had just ended (the service flag itself survives).
        if (dlEndedHandledFor != null) outState.putString("dlEndedHandledFor", dlEndedHandledFor);
        // v2.05: a queued library Next + an unlanded jump must survive
        // rotation too — the Room has saved pendingNext since v1.76,
        // the library saved only pendingDlPath since v1.67, so a Next
        // queued via onNewIntent (or a jump not yet landed) vanished
        // on rotation, while a fresh-open Next re-fired (see onCreate).
        outState.putBoolean("pendingDlNext", pendingDlNext);
        outState.putBoolean("pendingDlPrev", pendingDlPrev); // v4.23: same rotation rule as Next
        outState.putBoolean("pendingDlQueue", pendingDlQueue); // v4.77
        if (jumpPath != null) {
            outState.putString("jumpPath", jumpPath);
            outState.putBoolean("jumpDone", jumpDone);
        }
        // v4.63: an unplayed continue target survives rotation
        // through the same bundle rule as jumpPath; a played one
        // stays done, so a rotation never replays it.
        if (autoPlayPath != null) {
            outState.putString("autoPlayPath", autoPlayPath);
            outState.putBoolean("autoPlayDone", autoPlayDone);
        }
        // v5.79: the armed pick-up/drop move survives rotation
        // with the shelf — the bind and the drop tap both
        // re-validate against libQueueCache, so a held file
        // deleted mid-rotation simply never paints or drops.
        if (moveHeldPath != null) outState.putString("moveHeldPath", moveHeldPath);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_downloaded);
        // v1.94: fresh open only — a rotation recreates the screen
        // with a saved scroll position, which must win over a jump.
        if (savedInstanceState == null) jumpPath = getIntent().getStringExtra("jumpPath");
        // v4.63: fresh open only, like jumpPath — a rotation
        // restores its own state below instead of re-firing.
        if (savedInstanceState == null) autoPlayPath = getIntent().getStringExtra("autoPlayPath");
        // v2.12: arm the first-load cascade (see dlFirstLoad).
        dlFirstLoad = (savedInstanceState == null);
        // v3.95: arm the fresh-open playing-file glide (see
        // tryDlFreshGlide) — a rotation recreates with its own
        // saved scroll position, which must win over a glide.
        dlFreshGlidePending = (savedInstanceState == null);
        // v2.05: the Room's v1.76 rotation rule, applied here — the
        // old unconditional arm re-read the same ACTION_NEXT intent
        // after a rotation and advanced AGAIN, skipping a talk, even
        // though the Next had already been handled. The intent only
        // arms the flag on first creation; a recreation restores the
        // flag from the bundle instead, so an already-handled Next
        // (pendingDlNext false) never re-fires while a still-queued
        // one (true) still survives to the bind/loadList flush.
        // A jump not yet landed is restored the same way — a done
        // jump stays done, so the rotation scroll position still
        // wins over it (see applyJumpOnce).
        if (savedInstanceState != null) {
            pendingDlNext = savedInstanceState.getBoolean("pendingDlNext", false);
            pendingDlPrev = savedInstanceState.getBoolean("pendingDlPrev", false); // v4.23
            pendingDlQueue = savedInstanceState.getBoolean("pendingDlQueue", false); // v4.77
            String savedJump = savedInstanceState.getString("jumpPath");
            if (savedJump != null) {
                jumpPath = savedJump;
                jumpDone = savedInstanceState.getBoolean("jumpDone", false);
            }
            String savedAuto = savedInstanceState.getString("autoPlayPath");
            if (savedAuto != null) {
                autoPlayPath = savedAuto;
                autoPlayDone = savedInstanceState.getBoolean("autoPlayDone", false);
            }
            // v5.79: restore the armed pick-up/drop move (see
            // onSaveInstanceState); loadList's cache refresh
            // validates it before any row binds or drops.
            String savedMove = savedInstanceState.getString("moveHeldPath");
            if (savedMove != null) moveHeldPath = savedMove;
        } else if (ACTION_NEXT.equals(getIntent().getAction())) {
            pendingDlNext = true;
        } else if (ACTION_PREV.equals(getIntent().getAction())) { // v4.23
            pendingDlPrev = true;
        } else if (ACTION_QUEUE.equals(getIntent().getAction())) { // v4.77
            pendingDlQueue = true;
        }
        // v1.90: keep-screen-on was honoured on the Room and the
        // Talks chooser but never here — a long downloaded talk
        // could dim the screen mid-listen despite the setting.
        if (Prefs.keepScreenOn(this))
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyTheme();
        // v13.37: Downloaded D6 — every view wired in onCreate is
        // now null-guarded (same M9/F5 class as Main v13.32,
        // Settings v13.34, Talks v13.36): a renamed or missing id
        // leaves its button unwired instead of exiting the
        // library at once on open. All ids exist in
        // activity_downloaded.xml today, so no live behaviour
        // changes; applyTheme / wireDlStrip / syncDlStrip were
        // already guarded and are untouched.
        // v1.42: play the whole shown list in order from the first file
        // (offline continuous play, v1.40, advances to the next one).
        android.view.View playAllBtn = findViewById(R.id.btnDlPlayAll);
        if (playAllBtn != null) Fx.press(playAllBtn);
        if (playAllBtn != null) playAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Entry first0 = firstDisplayEntry();
                if (first0 == null) {
                    // v2.02: same filtered-empty wording fix as the
                    // random button above — "no downloads yet" lied
                    // when the filter, not the folder, was empty.
                    Toast.makeText(DownloadedActivity.this, entries.isEmpty()
                            ? Lang.t(DownloadedActivity.this, "dl_none_yet")
                            : Lang.t(DownloadedActivity.this, "no_search_match"), Toast.LENGTH_SHORT).show();
                    return;
                }
                // v2.41: header click beat — same accepted-tap rule
                // as random-play above (queued pre-bind morphs too);
                // only the empty-list refusal above skips it.
                // v4.22: play-all starts in place, same keyboard
                // rule as random-play (refusal keeps the keyboard).
                hideKeyboard(v);
                Fx.morph(v);
                // v1.63: same queue fix as random-play above — a tap
                // before the bind used to be dropped with a toast.
                Entry e = first0;
                if (replayCurrentLibFile(e)) return;
                // v11.65: same deleted-after-scan guard as the row tap
                // — a stale Play All pick used to die with the generic
                // "check internet" toast and anchor a dead file.
                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                if (!e.file.exists() || e.file.length() <= 0) {
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                    loadList();
                    return;
                }
                if (libQueueOnly) trimLibQueueAhead(e.file.getAbsolutePath());
                if (service == null) {
                    pendingDlPath = e.file.getAbsolutePath();
                    pendingDlTitle = e.title;
                    pendingDlRestart = false;
                    return;
                }
                // v1.93: play-all honours the first file's saved spot
                // like a row tap — same restart-from-0 gap as random.
                saveLastLibrary(e.file.getAbsolutePath(), e.title);
                clearLibTrail13(); // v8.13
                service.play(e.file.getAbsolutePath(), e.title,
                        savedPosForFile(e.file.getAbsolutePath()));
                adapter.notifyDataSetChanged();
                glideToDlPath(e.file.getAbsolutePath()); // v2.95
            }
        });
        // v16.00 (slice 2266): wire the Continue row — one tap
        // plays the picked half-heard file in place from its saved
        // spot (the row tap's own funnel — see refreshDlContinueRow;
        // a missing row simply never wires, a stale pick refuses
        // before any sound or queue touch).
        dlContinueRow = findViewById(R.id.dlContinueRow);
        dlContinueTitle = findViewById(R.id.dlContinueTitle);
        dlContinueHair = findViewById(R.id.dlContinueHair);
        dlContinueHairFill = findViewById(R.id.dlContinueHairFill);
        dlContinueHairSpace = findViewById(R.id.dlContinueHairSpace);
        // v16.62 (slice 2933, D4): the header action rows
        // morph on click but never squashed under the
        // finger -- they read dead on DOWN while the shelf
        // rows answer. Fx.press wires the shared DOWN
        // squash / UP spring-back at each row's wiring
        // site; the click morph is untouched (it returns
        // false) and the fades own alpha only.
        if (dlContinueRow != null) Fx.press(dlContinueRow);
        if (dlContinueRow != null) dlContinueRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String path66 = dlContinuePickPath;
                if (path66 == null || path66.length() == 0) return;
                Entry e66 = null;
                if (entries != null) for (Entry e : entries) if (e != null && e.file != null && e.file.getAbsolutePath().equals(path66)) { e66 = e; break; }
                if (e66 == null) return;
                hideKeyboard(v);
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                if (service != null && (!e66.file.exists() || e66.file.length() <= 0)) {
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                    loadList();
                    return;
                }
                if (service == null || !path66.equals(service.getCurrentUrl())) trimLibQueueAhead(path66);
                if (service == null) {
                    pendingDlPath = path66;
                    pendingDlTitle = e66.title;
                    pendingDlRestart = false;
                    return;
                }
                if (path66.equals(service.getCurrentUrl())) {
                    service.toggle();
                    saveLastLibrary(path66, e66.title);
                } else {
                    saveLastLibrary(path66, e66.title);
                    clearLibTrail13();
                    service.play(path66, e66.title, savedPosForFile(path66));
                }
            }
        });
        // v1.30: delete the whole offline library at once (confirm
        // first; pauses playback if the playing file is being deleted)
        android.view.View deleteAllBtn = findViewById(R.id.btnDlDeleteAll);
        if (deleteAllBtn != null) Fx.press(deleteAllBtn);
        if (deleteAllBtn != null) deleteAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (entries.isEmpty()) {
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "nothing_to_delete"), Toast.LENGTH_SHORT).show();
                    return;
                }
                // v4.28: the last v4.22 keyboard gap in the library
                // — confirming delete-all empties the whole list,
                // so a keyboard left up would cover the empty word
                // that follows the dialog. The nothing-to-delete
                // refusal above keeps it (a refusal, like the
                // v4.22 empty-list refusals); a real opener hides
                // it before the dialog shows.
                hideKeyboard(v);
                // v2.41: header click beat — the tap succeeded in
                // opening the confirm dialog, so it morphs now
                // (cancelling the dialog leaves the beat, as with a
                // Settings toggle tap); only the nothing-to-delete
                // refusal above skips it.
                Fx.morph(v);
                // v16.47 (slice 2790, D5): the confirm names the MB it
                // frees -- Entry.len summed over the whole entries
                // shelf, exactly the population the deletion loop
                // below removes (and the storage bar's own
                // population). Live jobs delete-all cancels are not
                // landed files, so their partial bytes are never
                // counted: the figure is the landed library freed,
                // never an overstatement.
                long freed2790 = 0;
                for (Entry e2790 : entries) if (e2790.len > 0) freed2790 += e2790.len;
                // v16.63 (slice 2941, D3): dialog-answer adoption
                // on Downloaded -- every dialog here (delete-all,
                // row menu, shown/subset deletes, playlist
                // chooser/create, single-row delete) wires its
                // buttons through Fx.answered so they squash +
                // tap-blip like every app surface (see D1 Fx);
                // list rows stay platform rows, buttons only.
                Fx.answered(new android.app.AlertDialog.Builder(DownloadedActivity.this)
                        .setTitle(Lang.t(DownloadedActivity.this, "del_all_title"))
                        .setMessage(Lang.t(DownloadedActivity.this, "del_all_msg_head") + entries.size() + Lang.t(DownloadedActivity.this, "del_all_msg_tail") + dlFreedSuffix2790(freed2790))
                        .setPositiveButton(Lang.t(DownloadedActivity.this, "del_all_btn"), new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int which) {
                                // v2.93: premium delete-all list fade-out —
                                // mirroring the v2.92 single-row fade-out.
                                // Confirming delete-all used to vanish every
                                // row in the same frame as the dialog close
                                // (the empty word then faded in via v2.59,
                                // so the exit moved in a different rhythm
                                // from the entrance that followed it). The
                                // whole list now fades to 0 over 200ms
                                // (decelerate, alpha-only) and only then
                                // are the files removed and the list
                                // refreshed, so the empty-word fade follows
                                // the list fade. The finish path runs once
                                // on end OR cancel (a detach mid-fade must
                                // never swallow the deletion), restores
                                // alpha to 1 before the refresh so remaining
                                // rows after a partial failure never rebind
                                // faded, and re-enables the list it disabled
                                // for the fade so no row tap can start a
                                // file mid-fade that is about to be deleted.
                                // A detached list (rotation during the
                                // dialog) deletes instantly, as in v2.92.
                                // Visual only; counts, toasts and the
                                // partial-failure path are unchanged.
                                final Runnable doDeleteAll = new Runnable() {
                                    @Override public void run() {
                                int count = entries.size();
                                // v15.17 (slice 1780): rank-close glide for the partial delete-all — the v2.94 survivor pour below goes through loadList + applyDlFilter, never through doDelete's capture, so a survivor used to teleport up by (rows deleted above it x rowHeight - 24dp) at the first frame after the v2.93 whole-list fade and only drift the last 24dp of the pour. Capture the visible rows' old tops + display positions here, before the deletion loop + loadList below rebind the list (the same shape as the v15.16 single-delete capture: identity-keyed by file path via libEntryAtDisplay while shownDl / libQueueCache still hold the OLD list — the loop only deletes files and prunes the map, and loadList rescans after). The posted runnable after loadList parks each trailing survivor at its old top and glides it home; getView's v15.16 pour-skip already covers a row whose old position sits above its new one, so no getView change is needed. A full success leaves no rows to glide and an all-failed delete leaves every shift at 0, so arming the map unconditionally here is harmless in both edge cases; the v2.93 whole-list fade runs before this runnable, so the tops read here are the layout tops the fade never moved.
                                final java.util.HashMap<String, Integer> tops81 = new java.util.HashMap<String, Integer>();
                                dlDelGlidePos = new java.util.HashMap<String, Integer>();
                                if (dlListView != null) {
                                    int first81 = dlListView.getFirstVisiblePosition();
                                    for (int i81 = 0; i81 < dlListView.getChildCount(); i81++) {
                                        android.view.View ch81 = dlListView.getChildAt(i81);
                                        if (ch81 == null) continue;
                                        Entry e81 = libEntryAtDisplay(first81 + i81);
                                        if (e81 == null) continue;
                                        String p81 = e81.file.getAbsolutePath();
                                        tops81.put(p81, Integer.valueOf(ch81.getTop()));
                                        dlDelGlidePos.put(p81, Integer.valueOf(first81 + i81));
                                    }
                                }
                                final java.util.HashMap<String, Integer> pos81 = dlDelGlidePos;
                                // v7.87: delete-all used to delete only landed
                                // files, leaving live DownloadManager jobs
                                // running — a Wi-Fi-waiting or mid-download
                                // job landed afterwards and repopulated
                                // the library the confirm dialog had just
                                // emptied, so "all deleted" was untrue
                                // whenever a batch was still in flight.
                                // Cancel this app's live jobs first (the
                                // same app scope scanDlProgress uses:
                                // a Downloads/Dhamma destination, or a
                                // source URL in dlQueued/dlMap), then
                                // delete the landed files below. The
                                // cancelled URLs drop from dlQueued at
                                // once so the batch verbs stop skipping
                                // them as "already queued"; their dlMap
                                // entries stay, exactly like a failed
                                // job's, so a re-download reuses the
                                // mapped filename.
                                // v10.18: paused-card download-mark sync, Downloaded
                                // delete-all cancel-drop leg of v10.06/v10.14/
                                // v10.15/v10.16/v10.17 — cancelLiveDownloads()
                                // below cancels live jobs and drops their URLs
                                // from dlQueued at once, with no card refresh
                                // in this path (v10.09 covers only a job that
                                // LANDS). A batch cancelled here while its
                                // talk sits PAUSED kept its hourglass on the
                                // card until the next tap (rebuilds run every
                                // 15s only while playing, never while paused).
                                // Snapshot dlQueued first, then send the
                                // no-bind refresh intent (v10.09/v10.15 shape:
                                // liveSession guard, never starts a dead
                                // service) only when a dropped URL is the
                                // sounding talk — room: dropped == lastUrl;
                                // library: dlMap[dropped] file == lastLibPath
                                // file, read fresh (dlMap entries stay after
                                // a cancel, so the guard still resolves).
                                java.util.Set<String> queuedBefore1018 = new java.util.HashSet<String>();
                                try {
                                    org.json.JSONArray qb1018 = new org.json.JSONArray(
                                            getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlQueued", "[]"));
                                    for (int i1018 = 0; i1018 < qb1018.length(); i1018++)
                                        queuedBefore1018.add(qb1018.optString(i1018));
                                } catch (Exception ignored) {}
                                cancelLiveDownloads();
                                if (AudioService.liveSession) {
                                    try {
                                        android.content.SharedPreferences rsp1018 =
                                                getSharedPreferences("dhamma", MODE_PRIVATE);
                                        org.json.JSONArray qa1018 = new org.json.JSONArray(rsp1018.getString("dlQueued", "[]"));
                                        java.util.Set<String> queuedAfter1018 = new java.util.HashSet<String>();
                                        for (int i1018 = 0; i1018 < qa1018.length(); i1018++)
                                            queuedAfter1018.add(qa1018.optString(i1018));
                                        String lastUrl1018 = rsp1018.getString("lastUrl", "");
                                        String libPath1018 = rsp1018.getString("lastLibPath", "");
                                        org.json.JSONObject map1018 = new org.json.JSONObject(rsp1018.getString("dlMap", "{}"));
                                        boolean cardTalk1018 = false;
                                        for (String dropped1018 : queuedBefore1018) {
                                            if (queuedAfter1018.contains(dropped1018)) continue;
                                            if (SiteHttp.sameTalk(dropped1018, lastUrl1018)) { cardTalk1018 = true; break; }
                                            if (libPath1018.length() > 0) {
                                                String fn1018 = map1018.optString(dropped1018, "");
                                                if (fn1018.length() > 0 && fn1018.equals(new java.io.File(libPath1018).getName())) { cardTalk1018 = true; break; }
                                            }
                                        }
                                        if (cardTalk1018) {
                                            android.content.Intent rsv1018 = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                                            rsv1018.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                                            startService(rsv1018);
                                        }
                                    } catch (Exception ignored) {}
                                }
                                java.util.Set<String> deletedNames = new java.util.HashSet<String>();
                                // v11.73: unbound-window mirror (see single delete) — the sounding path is
                                // read once before the loop; the service state cannot change mid-loop.
                                String sounding73 = soundingLibPath();
                                for (Entry e : new ArrayList<Entry>(entries)) {
                                    // v1.56: a pause left a stale track pointing
                                    // at the deleted file — end the session
                                    // cleanly instead (see stopAndClear).
                                    if (sounding73.length() > 0 && e.file.getAbsolutePath().equals(sounding73)) {
                                        if (service != null) service.stopAndClear();
                                        else {
                                            android.content.Intent stop73 = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                                            stop73.setAction(AudioService.ACTION_STOP);
                                            startService(stop73);
                                        }
                                    }
                                    // v1.98: only a file actually deleted
                                    // earns a map prune below — a failed
                                    // delete must keep its map entry.
                                    if (e.file.delete()) deletedNames.add(e.file.getName());
                                }
                                pruneDlMapForFilenames(deletedNames);
                                // v1.63: delete-all deletes every file, so a
                                // tap queued before the bind (v1.62) now
                                // points at a deleted file — clear it, or
                                // the bind would play (and fail) a ghost.
                                pendingDlPath = null;
                                pendingDlTitle = null;
                                pendingDlRestart = false;
                                // v2.59: delete-all empty-state fade — only
                                // when every file really deleted (a partial
                                // failure leaves rows, so no fade is armed);
                                // loadList + applyDlFilter below show the
                                // empty view with the fade (see loadList).
                                dlEmptyFade = (count > 0 && deletedNames.size() == count);
                                // v2.94: premium partial delete-all row pour —
                                // the v2.55 pour never covered delete-all
                                // (an emptied list has no rows to pour, and
                                // its empty view fades via dlEmptyFade), but
                                // a delete-all that only partly succeeds
                                // leaves rows behind, and those rows used to
                                // rebind instantly after the v2.93 list
                                // fade-out, flatter than the single-delete
                                // pour. Arming dlDeleteChange here (only
                                // when some files really deleted and some
                                // remain) makes the survivors pour in via
                                // the existing v2.55 guard + key check and
                                // fades the footer via the v2.56 guard
                                // (loadList calls updateTotal before
                                // applyDlFilter consumes the flag). A
                                // full success keeps the empty-fade path
                                // untouched, and an all-failed delete
                                // arms nothing, so its unchanged rows
                                // never replay. v15.17: the survivors
                                // glide home from their old tops
                                // instead of pouring (the capture at
                                // the top of this runnable + the posted
                                // glide after loadList; getView's v15.16
                                // pour-skip keeps the pour off a
                                // gliding row). Visual only.
                                if (deletedNames.size() > 0 && deletedNames.size() < count)
                                    dlDeleteChange = true;
                                loadList();
                                // v15.17 (slice 1780): rank-close glide — the posted runnable runs after the layout the loadList above scheduled, so each visible child sits at its NEW top; a surviving row whose old top sits above its new top is parked at its old top and glides home over 250ms via Fx.glideHomeY (the v15.16 shape, identity-keyed by path so recycling is irrelevant). Rows above every deleted file have shift 0 and are untouched; a row entering from below has no old top and pours via the v2.55 guard. The glide is an ObjectAnimator, so the getView hygiene's animate().cancel() (ViewPropertyAnimator only) can never kill it, and a tick rebind landing mid-glide just rebinds content under the running glide; the glide always ends at translationY 0, so no reset is needed. The field is cleared only if it still holds this delete-all's map (a later delete arming its own map first must not be cleared by this post).
                                if (dlListView != null) dlListView.post(new Runnable() {
                                    @Override public void run() {
                                        if (dlListView == null) {
                                            if (dlDelGlidePos == pos81) dlDelGlidePos = null;
                                            return;
                                        }
                                        int first81 = dlListView.getFirstVisiblePosition();
                                        for (int i81 = 0; i81 < dlListView.getChildCount(); i81++) {
                                            android.view.View ch81 = dlListView.getChildAt(i81);
                                            if (ch81 == null) continue;
                                            Entry e81 = libEntryAtDisplay(first81 + i81);
                                            if (e81 == null) continue;
                                            Integer old81 = tops81.get(e81.file.getAbsolutePath());
                                            if (old81 == null) continue;
                                            float shift81 = old81.intValue() - ch81.getTop();
                                            if (shift81 > 0) Fx.glideHomeY(ch81, shift81, 250);
                                        }
                                        if (dlDelGlidePos == pos81) dlDelGlidePos = null;
                                    }
                                });
                                // v8.72: delete-all used to toast the ATTEMPTED count
                                // (entries.size()), so a partial failure — some files
                                // undeletable, their rows still listed — still claimed
                                // every talk deleted. Single delete (v2.92) and the
                                // subset deletes already report truthfully (actual
                                // deleted count, "ဖျက်မရပါ" when none); delete-all
                                // now matches them: the real deleted count, or the
                                // failure toast when nothing went. The rows on
                                // screen already showed the truth; only the toast lied.
                                if (deletedNames.isEmpty())
                                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "delete_failed"), Toast.LENGTH_SHORT).show();
                                else
                                    Toast.makeText(DownloadedActivity.this, deletedNames.size() + Lang.t(DownloadedActivity.this, "deleted_suffix"), Toast.LENGTH_SHORT).show();
                                    }
                                };
                                if (dlListView != null && dlListView.getVisibility() == android.view.View.VISIBLE
                                        && dlListView.getWindowToken() != null) {
                                    dlListView.setEnabled(false);
                                    android.animation.ObjectAnimator fade =
                                            android.animation.ObjectAnimator.ofFloat(dlListView, "alpha", 0f);
                                    fade.setDuration(200);
                                    fade.setInterpolator(new android.view.animation.DecelerateInterpolator());
                                    fade.addListener(new android.animation.AnimatorListenerAdapter() {
                                        boolean done = false;
                                        void finish() {
                                            if (done) return;
                                            done = true;
                                            dlListView.setAlpha(1f);
                                            dlListView.setEnabled(true);
                                            doDeleteAll.run();
                                        }
                                        @Override public void onAnimationEnd(android.animation.Animator a) { finish(); }
                                        @Override public void onAnimationCancel(android.animation.Animator a) { finish(); }
                                    });
                                    fade.start();
                                } else {
                                    doDeleteAll.run();
                                }
                            }
                        })
                        .setNegativeButton(Lang.t(DownloadedActivity.this, "del_btn_no"), null));
            }
        });
        // v1.21: search the offline library by file title
        final android.widget.EditText dlSearch = findViewById(R.id.searchDl);
        dlSearchField = dlSearch;
        // v16.64 (slice 2950, D2): Downloaded search
        // answers focus like Main -- gold ring eases
        // in while typing (Fx.searchFocusRing, D1).
        if (dlSearch != null) Fx.searchFocusRing(dlSearch);
        // v16.68 (slice 2990, D2): the field answers the
        // finger too, not only focus -- DOWN squash like
        // every other tap target. Press returns false, so
        // focus, cursor and keyboard are untouched.
        if (dlSearch != null) Fx.press(dlSearch);
        if (dlSearch != null) dlSearch.setHint(Lang.t(DownloadedActivity.this, "dl_search_hint"));
        // v4.20: keyboard Search key dismisses the keyboard — same
        // missing editor action as the Main search: the Search key
        // did nothing, and the live filter already ran per keystroke.
        if (dlSearch != null) dlSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        if (dlSearch != null) dlSearch.setSingleLine(true);
        if (dlSearch != null) dlSearch.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(android.widget.TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                    android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                    return true;
                }
                return false;
            }
        });
        // v1.86: restore the consumed-end marker (see onSaveInstanceState).
        if (savedInstanceState != null) {
            String handled = savedInstanceState.getString("dlEndedHandledFor", "");
            if (handled.length() > 0) dlEndedHandledFor = handled;
        }
        // v1.67: restore a tap queued before the bind (see
        // onSaveInstanceState) — only if the file is still there, so
        // the bind never plays a file deleted mid-rotation.
        if (savedInstanceState != null) {
            String pp = savedInstanceState.getString("pendingDlPath", "");
            // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
            if (pp.length() > 0 && new File(pp).exists() && new File(pp).length() > 0) {
                pendingDlPath = pp;
                pendingDlTitle = savedInstanceState.getString("pendingDlTitle", "");
                pendingDlRestart = savedInstanceState.getBoolean("pendingDlRestart", false);
            }
        }
        // v1.51: restore the pre-rotation search text (see
        // onSaveInstanceState) — its listener re-runs the filter.
        if (savedInstanceState != null) {
            // v4.95: restore the library filter mode beside the
            // query (saved above); the first loadList's cache guard
            // clears it again if its set emptied, and its hint
            // refresh follows the flag either way.
            dlFilterMode = 0; // v17.20 cleanup: filter chips removed — saved filter ignored, all talks show.
            libQueueOnly = savedInstanceState.getBoolean("libQueueOnly", false);
            String savedQ = savedInstanceState.getString("dlQuery", "");
            dlQuery = savedQ.trim().toLowerCase();
            // v13.16: the box text alone used to lie — setText fires
            // before the watcher is attached (:5065), and the watcher
            // is the only dlQuery writer, so a rotated search showed
            // the query while the list stayed unfiltered. The filter
            // query is restored here, in the watcher's exact
            // normalization; the first loadList filters with it.
            if (savedQ.length() > 0 && dlSearch != null) dlSearch.setText(savedQ);
            // v1.55: the scroll restore is consumed by the first
            // loadList() after creation (see loadList), so a later
            // sort/delete never jumps back to the old position.
            savedDlScroll = savedInstanceState.getInt("dlScrollPos", -1);
        }
        // v11.73: permission-denied retry — the empty word itself re-asks for the audio
        // permission (no new element). A denial used to strand the screen on a lie with
        // no in-screen way back; only a recreation re-prompted. The tap no-ops whenever
        // the permission is already held, so the truly-empty / no-match words are inert.
        android.view.View emptyTap73 = findViewById(R.id.emptyText);
        if (emptyTap73 != null) {
            Fx.press(emptyTap73);
            emptyTap73.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!hasReadPermission()) requestReadPermission();
                }
            });
        }
        // v15.45 (slice 1938): empty-library Browse button — the
        // empty word itself only re-asks a missing permission; a
        // truly empty library had no way forward in-screen. The
        // button finishes back to the catalogue (Main's grid, or
        // the sayadaw's talks when opened from there); its
        // visibility is owned by refreshDlEmptyCta, so this bind
        // is tap-only and never shows it.
        dlBrowseBtn = findViewById(R.id.btnDlBrowse);
        // v16.68 (slice 2991, D3): Browse answers the finger
        // on DOWN too, not only morphing on click -- the
        // shared squash every other button carries. Press
        // returns false, so the tap below is untouched.
        if (dlBrowseBtn != null) Fx.press(dlBrowseBtn);
        if (dlBrowseBtn != null) dlBrowseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                finish();
            }
        });
        // v1.38: one-tap clear for the library search
        android.view.View clearBtn = findViewById(R.id.btnClearDlSearch);
        dlClearBtn = clearBtn; // v15.33 (slice 1837): the ✕ melts with the query
        // v16.68 (slice 2991, D3): the clear x answers the
        // finger on DOWN too, not only morphing on click.
        // Press returns false, so the tap and the long-press
        // reset below are untouched.
        if (clearBtn != null) Fx.press(clearBtn);
        if (clearBtn != null) clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v2.41: header click beat — morphs only when there
                // is actually a search to clear, so tapping an
                // already-empty search never reads as a change.
                if (dlSearch != null && dlSearch.getText().length() > 0) Fx.morph(v);
                if (dlSearch != null) dlSearch.setText("");
            }
        });
        // v4.19: long-press the ✕ resets the whole library view —
        // tap (v2.41) only clears the query, so a listener who had
        // also switched the sort to A-Z still sat in a filtered,
        // re-sorted list with no one-gesture way home. The mirror
        // of Main's Home-nav long-press reset-browse (v4.18):
        // query cleared AND sort back to latest-download, via the
        // sort long-press's own reset steps (v4.14). An already
        // default view just blips.
        if (clearBtn != null) clearBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                // v4.21: a reset that leaves you mid-list is only half
                // a reset — Main's reset-browse (v4.18) scrolls to the
                // top, but this one re-sorted + cleared and stayed
                // wherever the list sat. A real change (sort or query)
                // now posts back to the top after the reload + filter;
                // an already-default view still just blips, per v4.19.
                boolean viewChanged = (dlSearch != null && dlSearch.getText().length() > 0)
                        || dlFilterMode != 0;
                // v4.95: the full reset also clears the library
                // filter view — the mirror of Main's Home-nav
                // reset (v4.19), so a reset always returns to the
                // full shelf, never to a filtered view the listener
                // forgot was on. The hint follows the mode.
                boolean filterWas = dlFilterMode != 0;
                if (dlFilterMode != 0) { dlFilterMode = 0; refreshDlFavHint(); }
                if (dlSearch != null && dlSearch.getText().length() > 0) dlSearch.setText("");
                // A filter-view reset with no sort change and no query
                // reaches neither reload path above, so re-filter
                // directly — otherwise the filtered shelf would sit
                // there after its own reset. Harmless when another
                // path already re-filtered (a second rebuild of the
                // same shown set, no pour, no scroll).
                // v12.37: the footer follows the filter reset too (see the
                // filter-cycle note above) — without this the Up Next
                // line kept naming the filtered next after the reset.
                // v14.24 (slice 1678): the reset also changes the
                // filter view (filtered -> all) — arm the same
                // pour. When a sort change already re-filtered
                // through loadList above, the shared key stands
                // the second pass down, so it never double-pours.
                if (filterWas) { dlFilterChange = true; applyDlFilter(); updateTotal(); }
                if (viewChanged && dlListView != null)
                    dlListView.post(new Runnable() { @Override public void run() { dlListView.setSelection(0); } });
                return true;
            }
        });
        // v4.18: long-press the library search field itself clears
        // the query — the mirror of Main's search long-press
        // (v4.17). The ✕ button above still works; this is the
        // gesture for a thumb already on the keyboard row, and an
        // empty query just blips. The field's watcher re-runs the
        // filter, like a typed edit.
        if (dlSearch != null) dlSearch.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(DownloadedActivity.this);
                if (dlSearch.getText().length() > 0) dlSearch.setText("");
                else {
                    // v4.95: long-press an EMPTY library search
                    // cycles the filter views — အားလုံး -> ★ သာ
                    // -> အသစ်သာ -> အားလုံး — the mirror of the
                    // chooser's v4.94 filter button. A non-empty
                    // query still clears (v4.18), so the two
                    // gestures never collide: clearing needs text,
                    // filtering needs none. The filter runs through
                    // applyDlFilter (never a reload, so the scroll
                    // position and sort survive it), the hint gains
                    // its prefix, and the keyboard hides — the
                    // list just changed underneath it (v4.22 rule),
                    // and no retype is imminent. An empty set just
                    // says so; the filter still engages, and the
                    // empty view carries its own word (below).
                    // v13.75 (slice 1066): the cycle now delegates to
                    // setDlFilterMode — the same body, so a chip tap
                    // and the long-press can never disagree.
                    // v17.20 cleanup: hidden filter cycle removed — empty-query long-press just blips.
                }
                return true;
            }
        });
        // the last header surface v2.08 missed (rows got it then).
        // Visual only; clicks still work (Fx.press returns false).
        for (int id : new int[]{R.id.btnDlPlayAll,
                R.id.btnDlDeleteAll, R.id.btnClearDlSearch}) {
            View b = findViewById(id);
            if (b != null) Fx.press(b);
        }
        // v4.13: tap the library header to glide back to the top
        // (same tap-to-top as Main's app name, v4.12, and the Talks
        // title, v4.12 — on the existing header, no new view).
        // A long offline list is the same reach-the-top problem
        // the other two screens already solved this way.
        View dlHeaderView = findViewById(R.id.dlHeader);
        // v16.69 (slice 3000, D1): the library header answers
        // the finger on DOWN like the Main and Talks titles
        // (v16.68) -- it was the third tap-to-top header and
        // the only one still dead until the click blip. It
        // is not in the header-button press loop above.
        // Fx.press returns false: tap-to-top and the
        // long-press glide are untouched.
        if (dlHeaderView != null) Fx.press(dlHeaderView);
        if (dlHeaderView != null) dlHeaderView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v4.21: the header tap-to-top was the one header tap
                // with no beat at all — Main's app name and the Talks
                // title both blip on the same gesture (v4.12), so a
                // library header tap read as dead. Tap-only beat,
                // like those two titles; no morph on a header.
                Fx.tap(DownloadedActivity.this);
                // v4.28: the header tap was also the one list-moving
                // library gesture the v4.22 keyboard rule missed —
                // Main's app-name tap (v4.22) hides it, but this tap
                // scrolled under an open keyboard that kept covering
                // the list it had just moved. Hide it with the scroll.
                hideKeyboard(v);
                if (dlListView != null) dlListView.smoothScrollToPosition(0);
            }
        });
        // v4.15: long-press the library header glides back to the
        // playing file (tap still goes to the top, v4.13) — the
        // play-path glides (v2.63/v2.95/v2.96) only fire on a play
        // start, so after scrolling away the playing row was a
        // hunt. A track outside the shown (filtered) list, or no
        // track at all, toasts instead of gliding nowhere.
        if (dlHeaderView != null) dlHeaderView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (service != null && service.hasTrack()) {
                    String cur = service.getCurrentUrl();
                    if (cur != null) {
                        for (int i = 0; i < shownDl.size(); i++) {
                            if (shownDl.get(i).file.getAbsolutePath().equals(cur)) {
                                // v4.21: the glide path was silent — every
                                // other scroll-to-playing long-press blips
                                // on success (Main title v4.18, Talks title
                                // v4.15, drawer title v4.15); the no-track
                                // toast below stays silent, like theirs.
                                Fx.tap(DownloadedActivity.this);
                                // v4.28: same v4.22 keyboard rule as the
                                // header tap above — a successful glide
                                // moves the list, so the keyboard hides
                                // with it; the no-track toast below is a
                                // refusal and keeps the keyboard, like
                                // the v4.22 empty-list refusals.
                                hideKeyboard(v);
                                glideToDlPath(cur);
                                return true;
                            }
                        }
                    }
                }
                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "no_file_playing"), Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        wireDlPlayingBtn(); // v15.57 (slice 2002): jump-to-playing-file button on this list
        wireDlTopBtn(); // v15.57 (slice 2003): back-to-top button on this list
        wireDlUnheardBtn(); // v15.58 (slice 2007): jump-to-first-unheard button on this list
        // v2.19: premium library header entrance — the header used
        // to sit flat while the rows cascaded below it (v2.12), the
        // same top-dead pattern the Talks title (v2.16), Main header
        // (v2.17) and Main nav (v2.18) had before their entrances:
        // on a fresh open only, header, subtitle, button rows and
        // search row now fade + rise in order via the existing
        // Fx.entrance() family, ahead of the row cascade that follows
        // once the list loads. Rotations (saved state) and back-stack
        // returns never replay it, and applyTheme() touches only
        // colour/size, never alpha/translation, so the entrance ends
        // cleanly at full opacity. The two button rows are existing
        // layouts given ids only — no view added.
        // v16.60 (slice 2914, D5): the entrance used to stop
        // at the search row -- the filter chips and the
        // total line below it snapped in flat while every
        // row above poured. Both now join as the final
        // entrance steps; the search-count and storage
        // lines stay out (gone by default, they melt in
        // on their own paths when they appear).
        if (savedInstanceState == null)
            Fx.entrance(findViewById(R.id.dlHeader), findViewById(R.id.dlSubtitle),
                    findViewById(R.id.btnDlPlayAll),
                    findViewById(R.id.btnDlDeleteAll), findViewById(R.id.dlSearchRow));
        if (dlSearch != null) dlSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                dlQuery = s.toString().trim().toLowerCase();
                // v4.58: a typed search redefines the shown list,
                // so it exits queue-only view first — the queue
                // order is not a search result.
                if (libQueueOnly) libQueueOnly = false;
                dlSearchKeystroke = true;
                applyDlFilter();
                dlSearchKeystroke = false;
                // v12.37: the footer follows the search too — a
                // keystroke that narrows the shown list used to leave
                // the Up Next line naming a filtered-out file until
                // the next track change. One DM query per keystroke,
                // the same price the 1s tick already pays.
                updateTotal();
            }
        });
        adapter = new DlAdapter();
        dlListView = findViewById(R.id.list);
        // v16.54 (slice 2851, D2): gold overscroll edge glow
        // on the downloaded list (Fx.goldEdge2851).
        Fx.goldEdge2851(dlListView);
        if (dlListView != null) dlListView.setAdapter(adapter);
        wireDlSwipe50(); // v15.47 (slice 1950): Downloaded row swipe
        wireDlStrip(); // v4.40: real mini-player on the library
        if (dlListView != null) dlListView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                // v4.22: a row tap plays in place (no navigation
                // to auto-hide the keyboard), so a search keyboard
                // stayed up over the list after the pick — hide
                // it first, queued pre-bind taps included.
                hideKeyboard(v);
                // v2.40: library-row click beat — the row squashed under
                // the finger (v2.08 press) but a tap landing on it had
                // no beat of its own, unlike nav (v2.36), Settings
                // choices (v2.37), Talks rows (v2.38) and Main cards
                // (v2.39), so playing a downloaded talk felt flatter
                // than every other tap. It now pops with the shared
                // Fx.morph beat (v2.09); the press squash's UP
                // spring-back is replaced by the morph exactly as on
                // nav, and the beat reads fully because the tap plays
                // in place with no navigation covering it. The queued
                // pre-bind path morphs too — the tap is accepted and
                // plays the moment the service connects (v1.62).
                // v4.20: the library rows were morph-only — the Talks
                // rows blip + morph on tap, but playing a downloaded
                // talk played no blip at all (and the library has no
                // start bell to cover it, unlike the Room). Tap first,
                // then the morph below, like the Talks rows.
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                // v4.58: queue-only mapping — a stale queue slot
                // is a no-op tap, never a shelf-index crash.
                Entry e = libEntryAtDisplay(pos);
                if (e == null) return;
                // v5.78: drop tap for an armed pick-up/drop move
                // — runs before the trim + play below, so a drop
                // never also plays the tapped file. The drop
                // inserts the held path immediately BEFORE the
                // tapped row's path (index measured after the
                // removal), so it reads as "put it in front of
                // this one" in full-shelf, queue-only, filter
                // and search views alike, since all resolve
                // through libEntryAtDisplay. The footer rebinds
                // here (the queue head can move); the queue
                // preview above the strip refreshes on the next
                // 1s tick, like every other queue change.
                if (moveHeldPath != null) {
                    String tappedPath = e.file.getAbsolutePath();
                    if (!libQueueCache.contains(moveHeldPath)) {
                        moveHeldPath = null;
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                        if (adapter != null) adapter.notifyDataSetChanged();
                        return;
                    }
                    if (tappedPath.equals(moveHeldPath)) {
                        moveHeldPath = null;
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "move_cancelled"), Toast.LENGTH_SHORT).show();
                        if (adapter != null) adapter.notifyDataSetChanged();
                        return;
                    }
                    // v11.22: a held file that started playing since
                    // the arm (strip/library Next consumed the queue
                    // head) must not drop anywhere — the arm dies
                    // with a queue_changed toast.
                    // v11.28: the drop leg was the last bound-only
                    // sounding check in the move family — v11.27
                    // mirrored the arm and the up/down/top/end
                    // verbs, but this guard still read
                    // service.getCurrentUrl(), so unbound (bind
                    // pending/dropped, liveSession true) a sounding
                    // held file still in the cache passed it and
                    // the drop re-inserted it before the tapped
                    // row, replaying it after the next file.
                    // soundingLibPath() is the bound currentUrl
                    // when bound, so this changes only the
                    // unbound window, like v11.27.
                    if (moveHeldPath.equals(soundingLibPath())) {
                        moveHeldPath = null;
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                        if (adapter != null) adapter.notifyDataSetChanged();
                        return;
                    }
                    if (!libQueueCache.contains(tappedPath)) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_tap_only"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String heldTitle = "";
                    for (int i = 0; i < entries.size(); i++)
                        if (entries.get(i).file.getAbsolutePath().equals(moveHeldPath)) { heldTitle = entries.get(i).title; break; }
                    java.util.ArrayList<String> q2 = new java.util.ArrayList<String>(libQueueCache);
                    q2.remove(moveHeldPath);
                    q2.add(q2.indexOf(tappedPath), moveHeldPath);
                    moveHeldPath = null;
                    saveLibQueue(q2, null, true);
                    updateTotal();
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "moved_item") + heldTitle, Toast.LENGTH_SHORT).show();
                    return;
                }
                // v4.57: jumping to a queued file drops the queue
                // ahead of it (trimLibQueueAhead, the v4.43 Room
                // rule) — except the playing row's toggle tap,
                // which changes no track and must not touch the
                // queue. The pending pre-bind tap trims too: it
                // plays on bind, so it is a jump like any other.
                // v11.65: a row whose file was deleted after the scan
                // (Files app, cleanup) must not reach service.play —
                // the bound path had no exists check, so it died
                // with the generic "check internet" toast and left
                // the dead file as the last-library anchor (the
                // queued pre-bind path already toasts dl_file_gone
                // at flush). Toast the accurate line and rescan so
                // the stale row disappears; the pre-bind queue keeps
                // its own flush check, so this guards bound taps only.
                // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                if (service != null && (!e.file.exists() || e.file.length() <= 0)) {
                    Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                    loadList();
                    return;
                }
                if (service == null || !e.file.getAbsolutePath().equals(service.getCurrentUrl()))
                    trimLibQueueAhead(e.file.getAbsolutePath());
                if (service == null) {
                    // v1.62: queue instead of dropping the tap (see
                    // pendingDlPath above) — the bind usually lands
                    // a moment later, and the tap used to be lost.
                    pendingDlPath = e.file.getAbsolutePath();
                    pendingDlTitle = e.title;
                    pendingDlRestart = false;
                    return;
                }
                String path = e.file.getAbsolutePath();
                if (path.equals(service.getCurrentUrl())) {
                    service.toggle();
                    saveLastLibrary(path, e.title);
                } else {
                    // v1.90: same resume rule as the Room's list tap —
                    // a file paused earlier (then stopped, or after
                    // an app restart) used to restart from 0 even
                    // though its saved position was still in prefs.
                    // v1.93: via savedPosForFile, so a spot saved
                    // under the talk's original URL (streamed from
                    // the Room) counts too, not just the file path.
                    saveLastLibrary(path, e.title);
                    clearLibTrail13(); // v8.13
                    service.play(path, e.title, savedPosForFile(path));
                }
                adapter.notifyDataSetChanged();
                // v2.96: premium row-tap play glide — every other
                // library play-start path already glides its row
                // into view (auto-advance / notification Next
                // v2.63, play-all / random / queued pre-bind
                // v2.95), but a direct row tap played with no
                // scroll at all, so a row tapped while only half
                // visible at the list's edge stayed half-cut
                // under its new pulse, unlike every other start.
                // The tapped row now glides into view with the
                // same glideToDlPath; a fully visible row is a
                // no-op scroll, and the toggle branch glides too
                // so a half-visible playing row always reads
                // whole. Visual only.
                glideToDlPath(path);
            }
        });
        // v4.17: long-press a library row restarts that file from
        // the beginning — a tap resumes from the saved spot
        // (v1.90), so replaying a favourite passage from 0 meant
        // seeking by hand. Same morph + glide as the tap; the
        // playing row's long-press seeks to 0 and resumes if
        // paused, mirroring the Room Play long-press (v4.13).
        // Before the service binds, the restart queues like a tap
        // (pendingDlRestart) instead of dropping.
        if (dlListView != null) dlListView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                // v4.20: the restart long-press was morph-only, like
                // the row tap above — it now blips too, so restarting
                // a file sounds like every other long-press.
                // v4.22: same in-place keyboard rule as the row tap.
                hideKeyboard(v);
                Fx.tap(DownloadedActivity.this);
                Fx.morph(v);
                // v4.58: queue-only mapping, same stale-slot guard
                // as the row tap above.
                Entry e = libEntryAtDisplay(pos);
                if (e == null) return true;
                if (service == null) {
                    pendingDlPath = e.file.getAbsolutePath();
                    pendingDlTitle = e.title;
                    pendingDlRestart = true;
                    return true;
                }
                String path = e.file.getAbsolutePath();
                if (path.equals(service.getCurrentUrl())) {
                    // v10.54: a long-press restart while this file was still
                    // buffering used to seekTo(0) + resume() — but seekTo drops
                    // a 0 while unprepared (the v1.69 ms>0 guard, so the stored
                    // resume spot survives) and resume() no-ops on a buffering,
                    // unheld player, so the file opened at its saved spot
                    // instead of from the beginning. The Room's long-press
                    // already restarts a buffering talk through a fresh play
                    // (v4.13); this mirror missed that branch. Restart through
                    // a fresh play here too — play() re-prepares with a 0 seek.
                    if (service.isBuffering()) service.play(path, e.title, 0);
                    else {
                        service.seekTo(0);
                        if (!service.isPlaying()) service.resume();
                    }
                    saveLastLibrary(path, e.title);
                } else {
                    // v11.65: same deleted-after-scan guard as the row
                    // tap — a stale restart pick used to die with the
                    // generic "check internet" toast and anchor a dead
                    // file. The playing-file branch above needs none:
                    // a sounding file exists by definition.
                    // v13.71 (audit-1369 F4): 0-byte file is not a playable download - length gate.
                    if (!e.file.exists() || e.file.length() <= 0) {
                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                        loadList();
                        return true;
                    }
                    saveLastLibrary(path, e.title);
                    clearLibTrail13(); // v8.13
                    service.play(path, e.title, 0);
                }
                adapter.notifyDataSetChanged();
                glideToDlPath(path);
                return true;
            }
        });
        if (hasReadPermission()) {
            loadList();
        } else {
            requestReadPermission();
        }
        Intent svc = new Intent(this, AudioService.class);
        startService(svc);
        bound = bindService(svc, connection, Context.BIND_AUTO_CREATE);
        refreshHandler.post(refreshRunnable);
    }

    // v1.60: theme was only applied in onCreate — changing day/night
    // in Settings while the library sat in the back stack left stale
    // colours (and stale row colours) until the screen was recreated.
    @Override
    protected void onResume() {
        super.onResume();
        // v1.81: count this screen as on top (see AppForeground).
        AppForeground.activityResumed();
        // v8.55: the share chooser is gone by now — a later onPause
        // is a real leave again (Room/Talks suppress pattern).
        suppressDlSharePause = false;
        // v11.92: same — the permission dialog is gone by now.
        suppressPermPause92 = false;
        // v7.79: publish this screen as the top library (see topLib).
        topLib = true;
        // v1.90: same live keep-screen-on read as the Room/Talks
        // onResume — a Settings toggle made while this screen sat
        // in the back stack applies on return, not on recreation.
        if (Prefs.keepScreenOn(this))
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // v3.01: premium library return theme/font dip, mirroring
        // Main v2.98 / Talks v2.99 / Room v3.00 — changing Day/Night
        // or the font size in Settings and coming back to the
        // library used to recolour + resize the whole screen in one
        // frame, while the other screens dip. A real change since
        // applyTheme last ran now dips with the existing
        // Fx.themeDip (140ms down to 0.55, swap at the dip, 260ms
        // rise to exactly alpha 1). Guards: the onCreate pass just
        // set cachedDlNight/cachedDlFont, so the first onResume and
        // rotations never dip (no diff); a return with nothing
        // changed stays instant, so back-stack navigation never dips
        // pointlessly; the dip's swap is applyTheme itself plus the
        // search-box sizing, and it rebinds the rows — the row bind
        // reads the CACHED theme, so without the rebind the rows
        // would keep the old colours until the next scroll bind;
        // applyTheme touches only colour/size, never alpha or
        // translation, so it never fights the fresh-open header
        // entrance (v2.19) or the return-change row pour (v2.57),
        // both of which live on children while the dip lives on
        // the root; the dip's root.animate().cancel() touches no
        // child animation.
        android.view.View dlRoot = findViewById(R.id.root);
        // v11.45: same language-dip gap as the Talks chooser —
        // applyTheme below always re-read the labels, so nothing
        // went stale, but a language pick swapped instantly while
        // Main/Room dipped. Now a language change dips too,
        // mirroring Main v3.84 / Room v3.86; the null guard keeps
        // the first onResume and rotations dip-free, and the dip's
        // swap is applyTheme itself, which re-syncs cachedDlLang.
        if ((Prefs.isNight(this) != cachedDlNight
                || Prefs.fontSize(this) != cachedDlFont
                || (cachedDlLang != null && !Prefs.lang(this).equals(cachedDlLang))) && dlRoot != null) {
            Fx.themeDip(dlRoot, new Runnable() {
                @Override public void run() {
                    applyTheme();
                    applyDlSearchSize();
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
            });
        } else {
            applyTheme();
            applyDlSearchSize();
        }
        // v1.62: re-read the folder on return — a download that
        // finished while this screen sat in the back stack (or a
        // permission granted later in system settings) never appeared
        // until a sort/search forced a reload. The search text, sort
        // choice and scroll position survive loadList (see v1.51/55).
        // v1.72: that reload used to jump the list back to the top on
        // every return — it ran right after onCreate and undid the
        // v1.55 rotation scroll restore too. Keep the position across
        // the reload (guarded, so a shrunk list never over-scrolls).
        int keepScroll = dlListView != null ? dlListView.getFirstVisiblePosition() : -1;
        // v1.74: same notification rebuild as the Room's onResume —
        // a notifications toggle made in Settings while a file sat
        // paused left the old card until the next play/pause tap.
        if (service != null) service.refreshNotification();
        else if (AudioService.liveSession) {
            // v10.32: unbound leg of the v1.74 onResume card refresh — the
            // Room's v10.31 leg closed its own onResume gap, but the
            // library's copy is bound-only with NO bind-callback
            // refresh at all (its onServiceConnected syncs settings
            // and glides, never rebuilds the card), so the refresh
            // was missed in BOTH unbound windows: a fresh open's
            // onResume runs before onServiceConnected fires, and
            // the library lives on after onServiceDisconnected
            // (service death, no rebind until recreation) — a
            // Settings notification toggle made in either window
            // left the old card until the next tap, and the
            // v10.19 receiver leg never fires here (no download
            // completion on a plain return). The no-bind intent
            // is the v10.03 shape, liveSession-guarded, never
            // starts a dead service; the handler stopSelfs when
            // trackless, and a rebuild with no toggle change
            // paints the identical card. No new UI, no toast.
            try {
                android.content.Intent rsv1032 = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                rsv1032.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                startService(rsv1032);
            } catch (Exception ignored) {}
        }
        // v1.80: same live Settings sync as the Room's onResume —
        // the bind callback above covers a fresh bind, this covers
        // returning from Settings with the service already bound.
        syncLiveSettings();
        // v2.57: arm the return-change entrance only on a real
        // return (paused earlier, list already loaded once) — the
        // onCreate-then-onResume pass has dlWasPaused false, so a
        // fresh open keeps its own first-load cascade (v2.12).
        if (dlWasPaused && dlListLoaded) { dlReturnChange = true; dlReturnGlidePending = true; }
        dlWasPaused = false;
        loadList();
        if (keepScroll > 0 && keepScroll < libDisplayCount() && dlListView != null)
            dlListView.setSelection(keepScroll);
        if (adapter != null) adapter.notifyDataSetChanged();
        // v3.96: return-glide (see tryDlReturnGlide) — runs after the
        // keep-scroll restore above, so it only overrides that
        // position when the playing file actually changed.
        tryDlReturnGlide();
        // v1.71: restart the 1s refresh (see onPause) — remove first
        // so the onCreate post plus this one never double up the loop.
        refreshHandler.removeCallbacks(refreshRunnable);
        refreshHandler.post(refreshRunnable);
        // v10.09: listen for download completions while foreground —
        // card-only hook, the Main v10.08 leg for this screen. Audit
        // result: the list, footer and strip are already live here
        // (v4.00 signature reload, v4.27 progress scan, 1s tick),
        // so the ONLY stale surface was the shade/lock-screen card
        // of a PAUSED sounding talk — the service's 15s card chain
        // re-posts only while playing or buffering (v1.83), never
        // while paused, so a download landing for the paused talk
        // left the card on ⏳ until the next tap (same class as the
        // Main/Talks/Room paused-card staleness). Any completion
        // fires it (the broadcast is device-wide), but the card send
        // is gated on the finished job being the sounding talk, so
        // unrelated system downloads never re-post the card and
        // never start a dead service (liveSession guard, v10.03
        // shape). No toast — the card's own mark flipping ⏳→⬇
        // is the feedback. No loadList here: the v4.00 tick reloads
        // the list on its own within ~2s of the landing.
        if (!libDlCompleteRegistered) {
            if (libDlCompleteReceiver == null) {
                libDlCompleteReceiver = new android.content.BroadcastReceiver() {
                    @Override public void onReceive(android.content.Context c, android.content.Intent in) {
                        // v12.30: a FAILED job used to die silently here — this receiver
                        // never toasted at all (its own comment said "No toast") and the
                        // list simply never gained the file (the v4.00 tick reloads on its
                        // own within ~2s), so a listener who queued a download (Wi-Fi wait,
                        // then a network drop mid-file) saw nothing land and heard no word
                        // why (same hole Talks v12.29 closed on its screen, Room v12.30 on
                        // its own). A failure now toasts "download_failed" + the talk title,
                        // the same string shape as the enqueue catch. Separate try, FIRST in
                        // onReceive: the v10.19 prune leg below is liveSession-gated and the
                        // card-sync block returns early on !liveSession, but a download can
                        // fail while nothing plays, so the toast is not gated on a live
                        // session. Gated on the source URL being a talk this app queued
                        // (dlMap — no talk list lives on this screen), so an unrelated system
                        // download failing while this screen is open never toasts here; the
                        // prune below touches dlQueued only, never dlMap, so the gate reads
                        // true whenever this block runs. Title falls back COLUMN_TITLE -> URL.
                        // The broadcast fires once per job, so the toast fires once. Success
                        // toasts nothing — the row appearing in the list is the feedback —
                        // except a successful 0-byte landing (v14.07 block below), which
                        // toasts download_failed because no row ever appears for it.
                        try {
                            long failId = in.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                            if (failId >= 0) {
                                android.app.DownloadManager dmFail = (android.app.DownloadManager)
                                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                                android.database.Cursor curFail = dmFail.query(
                                        new android.app.DownloadManager.Query().setFilterById(failId));
                                if (curFail != null) {
                                    try {
                                        if (curFail.moveToFirst()) {
                                            int stColFail = curFail.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                                            if (stColFail >= 0 && curFail.getInt(stColFail) == android.app.DownloadManager.STATUS_FAILED) {
                                                int srcColFail = curFail.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                                                String failUrl = srcColFail >= 0 ? curFail.getString(srcColFail) : null;
                                                if (failUrl != null && failUrl.length() > 0) {
                                                    boolean oursFail = false;
                                                    try {
                                                        org.json.JSONObject mapFail = new org.json.JSONObject(
                                                                getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                                                        oursFail = mapFail.has(failUrl) || mapFail.has(SiteHttp.identityUrl(failUrl));
                                                    } catch (Exception ignored) {}
                                                    if (oursFail) {
                                                        String failTitle = null;
                                                        int titleColFail = curFail.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE);
                                                        if (titleColFail >= 0) failTitle = curFail.getString(titleColFail);
                                                        if (failTitle == null || failTitle.length() == 0) failTitle = failUrl;
                                                        android.widget.Toast.makeText(DownloadedActivity.this,
                                                                Lang.t(DownloadedActivity.this, "download_failed") + failTitle,
                                                                android.widget.Toast.LENGTH_LONG).show();
                                                    }
                                                }
                                            }
                                        }
                                    } finally { curFail.close(); }
                                }
                            }
                        } catch (Exception ignored) {}
                        // v14.07 (audit-1356 L1): a SUCCESSFUL job can still land a 0-byte
                        // file (empty 200 body, truncated write) — DownloadManager reports
                        // success, so the failure block above stays silent, and loadList
                        // (v13.66) excludes the file, so no row ever appears: the download
                        // vanished with no word. Toast download_failed + title for that
                        // case, same string shape as the failure block. Gated on dlMap
                        // (ours only) and on the mapped file existing with length 0 — a
                        // missing file is not toasted (deleted between landing and this
                        // callback, not our failure to report). Separate try, same
                        // fire-once broadcast. Success with a real file still toasts
                        // nothing — the row appearing is the feedback.
                        try {
                            long doneId = in.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                            if (doneId >= 0) {
                                android.app.DownloadManager dmDone = (android.app.DownloadManager)
                                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                                android.database.Cursor curDone = dmDone.query(
                                        new android.app.DownloadManager.Query().setFilterById(doneId));
                                if (curDone != null) {
                                    try {
                                        if (curDone.moveToFirst()) {
                                            int stColDone = curDone.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                                            if (stColDone >= 0 && curDone.getInt(stColDone) == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                                                int srcColDone = curDone.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                                                String doneUrl = srcColDone >= 0 ? curDone.getString(srcColDone) : null;
                                                if (doneUrl != null && doneUrl.length() > 0) {
                                                    String mappedDone = null;
                                                    try {
                                                        org.json.JSONObject mapDone = new org.json.JSONObject(
                                                                getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                                                        mappedDone = mapDone.optString(doneUrl, "");
                                                        // v13.59 (887 F-NEW-1, F944-1): dlMap keys are https — look an http source up under its canonical form too.
                                                        if (mappedDone == null || mappedDone.length() == 0) mappedDone = mapDone.optString(SiteHttp.identityUrl(doneUrl), "");
                                                    } catch (Exception ignored) {}
                                                    if (mappedDone != null && mappedDone.length() > 0) {
                                                        java.io.File landedDone = new java.io.File(
                                                                new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                                                                        android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma"), mappedDone);
                                                        if (landedDone.isFile() && landedDone.length() == 0) {
                                                            String doneTitle = null;
                                                            int titleColDone = curDone.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE);
                                                            if (titleColDone >= 0) doneTitle = curDone.getString(titleColDone);
                                                            if (doneTitle == null || doneTitle.length() == 0) doneTitle = doneUrl;
                                                            android.widget.Toast.makeText(DownloadedActivity.this,
                                                                    Lang.t(DownloadedActivity.this, "download_failed") + doneTitle,
                                                                    android.widget.Toast.LENGTH_LONG).show();
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } finally { curDone.close(); }
                                }
                            }
                        } catch (Exception ignored) {}
                        // v10.19: paused-card download-mark sync, Downloaded
                        // prune-drop leg (see pruneLibQueuedDownloads1019
                        // above) — this receiver fires for FAILED jobs
                        // too, but the v10.09 leg below covers only a
                        // job that LANDS, so a failed job's entry (and
                        // a PAUSED sounding talk's hourglass) survived
                        // until some Room/Talks rescan pruned it.
                        // Prune first, then refresh the card only when
                        // a dropped URL is the sounding talk (v10.17/
                        // v10.18 guard shape, read fresh). A landed
                        // job may repaint twice (this prune + the
                        // v10.09 leg below); both paint the identical
                        // card. liveSession guard: never starts a dead
                        // service. No loadList, no toast here.
                        if (AudioService.liveSession) {
                            try {
                                java.util.Set<String> dropped1019 = pruneLibQueuedDownloads1019();
                                if (!dropped1019.isEmpty()) {
                                    android.content.SharedPreferences rsp1019 =
                                            getSharedPreferences("dhamma", MODE_PRIVATE);
                                    String lastUrl1019 = rsp1019.getString("lastUrl", "");
                                    String libPath1019 = rsp1019.getString("lastLibPath", "");
                                    org.json.JSONObject map1019 = new org.json.JSONObject(rsp1019.getString("dlMap", "{}"));
                                    boolean cardTalk1019 = false;
                                    for (String droppedUrl1019 : dropped1019) {
                                        if (SiteHttp.sameTalk(droppedUrl1019, lastUrl1019)) { cardTalk1019 = true; break; }
                                        if (libPath1019.length() > 0) {
                                            String fn1019 = map1019.optString(droppedUrl1019, "");
                                            if (fn1019.length() > 0 && fn1019.equals(new java.io.File(libPath1019).getName())) { cardTalk1019 = true; break; }
                                        }
                                    }
                                    if (cardTalk1019) {
                                        android.content.Intent rsv1019 = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                                        rsv1019.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                                        startService(rsv1019);
                                    }
                                }
                            } catch (Exception ignored) {}
                        }
                        // Card sync: the finished job's source URL is
                        // the DownloadManager COLUMN_URI (fallback:
                        // the landed Dhamma/ basename reverse-mapped
                        // through dlMap — no talk list on this screen,
                        // so no mapped-name fallback like Talks has).
                        // Guard reads prefs fresh at fire time, NOT
                        // any onCreate snapshot: room = source ==
                        // lastUrl; library = dlMap[source] file ==
                        // lastLibPath file (v10.03 shape).
                        try {
                            if (!AudioService.liveSession) return;
                            String srcUrl = null;
                            long doneId = in.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                            if (doneId >= 0) {
                                android.app.DownloadManager dmDone = (android.app.DownloadManager)
                                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                                android.database.Cursor cur = dmDone.query(
                                        new android.app.DownloadManager.Query().setFilterById(doneId));
                                if (cur != null) {
                                    try {
                                        if (cur.moveToFirst()) {
                                            int srcCol = cur.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                                            int uriCol = cur.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI);
                                            srcUrl = srcCol >= 0 ? cur.getString(srcCol) : null;
                                            if (srcUrl == null || srcUrl.length() == 0) {
                                                String localDone = uriCol >= 0 ? cur.getString(uriCol) : null;
                                                if (localDone != null && localDone.contains("Dhamma/")) {
                                                    String landed = localDone.substring(localDone.lastIndexOf('/') + 1);
                                                    android.content.SharedPreferences rsp0 =
                                                            getSharedPreferences("dhamma", MODE_PRIVATE);
                                                    org.json.JSONObject map0 = new org.json.JSONObject(rsp0.getString("dlMap", "{}"));
                                                    java.util.Iterator<String> keys0 = map0.keys();
                                                    // v11.83: exactly-one claimant, never the
                                                    // first match (the v8.43–v8.50 rule) — a
                                                    // dual-claimed file used to reverse-map to
                                                    // the wrong talk here. Ambiguous means no
                                                    // card refresh for this completion, never
                                                    // a wrong one.
                                                    int claimB7 = 0;
                                                    while (keys0.hasNext()) {
                                                        String k = keys0.next();
                                                        if (landed.equals(map0.optString(k, ""))) { srcUrl = k; claimB7++; }
                                                    }
                                                    if (claimB7 != 1) srcUrl = null;
                                                }
                                            }
                                        }
                                    } finally { cur.close(); }
                                }
                            }
                            if (srcUrl == null || srcUrl.length() == 0) return;
                            android.content.SharedPreferences rsp =
                                    getSharedPreferences("dhamma", MODE_PRIVATE);
                            // v13.59 (887 F-NEW-1, F944-2): identity
                            // compare — the DM source may be the http
                            // form of the stored https talk.
                            boolean cardTalk = SiteHttp.sameTalk(srcUrl, rsp.getString("lastUrl", ""));
                            if (!cardTalk) {
                                String libPath = rsp.getString("lastLibPath", "");
                                if (libPath.length() > 0) {
                                    org.json.JSONObject dlMapCard = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                                    String fn = dlMapCard.optString(srcUrl, "");
                                    if (fn.length() == 0) fn = dlMapCard.optString(SiteHttp.identityUrl(srcUrl), "");
                                    cardTalk = fn.length() > 0 && fn.equals(new java.io.File(libPath).getName());
                                }
                            }
                            if (cardTalk) {
                                android.content.Intent rsv = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                                rsv.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                                startService(rsv);
                            }
                        } catch (Exception ignored) {}
                    }
                };
            }
            try {
                android.content.IntentFilter f = new android.content.IntentFilter(
                        android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    registerReceiver(libDlCompleteReceiver, f, android.content.Context.RECEIVER_NOT_EXPORTED);
                } else {
                    registerReceiver(libDlCompleteReceiver, f);
                }
                libDlCompleteRegistered = true;
            } catch (Exception ignored) {}
        }
    }

    // v1.71: same class as the Room's poll — the 1s refresh ran even
    // with the library in the back stack (only onDestroy stopped it).
    @Override
    protected void onPause() {
        super.onPause();
        // v7.79: no library is on top any more (see topLib) — the
        // service may advance a library session again, and the
        // poll re-syncs on return if it did.
        topLib = false;
        // v3.96: anchor the return-glide on the track playing when
        // the library is left — a track change landing between the
        // last 1s poll tick and this pause (e.g. a row tap followed
        // at once by the Player nav) must still count as the
        // leave-time track, or the return would glide to a file
        // the library already showed when it was left.
        if (service != null && service.hasTrack()) {
            String anchor = service.getCurrentUrl();
            if (anchor != null && anchor.length() > 0) lastSeenDlPlayingPath = anchor;
        }
        // v2.57: mark a real pause for the return-change entrance
        // (see onResume) — a rotation recreates the activity, so
        // this marker never survives into a fresh instance.
        dlWasPaused = true;
        // v1.81: report the leave + schedule the background check
        // (see AppForeground) — the immediate guard below already
        // pauses on Home from here; the check covers the rest.
        AppForeground.activityPaused();
        // v8.55: a share chooser gets the Room/Talks 10s delay, not
        // 600ms — a slow share pick must not pause mid-pick, while
        // leaving through a target app still pauses within 10s.
        // v11.92: same 10s delay for the permission dialog.
        if (suppressDlSharePause || suppressPermPause92) AppForeground.scheduleBackgroundCheck(this, 10000);
        else AppForeground.scheduleBackgroundCheck(this);
        refreshHandler.removeCallbacks(refreshRunnable);
        // v15.35 (slice 1850): same for the strip ring breath —
        // a hidden view must not keep animating, and an infinite
        // animator would pin the dead activity past a rotation.
        // The restarted tick re-arms it on return (the
        // unconditional arm after the ring change block in
        // syncDlStripPhoto). Every destroy path passes
        // through onPause, so no separate onDestroy finish is
        // needed.
        stopDlStripPhotoRingBreath();
        // v10.09: stop listening while hidden — onResume re-registers.
        if (libDlCompleteRegistered && libDlCompleteReceiver != null) {
            try { unregisterReceiver(libDlCompleteReceiver); } catch (Exception ignored) {}
            libDlCompleteRegistered = false;
        }
        // v2.25: stop the playing-row pulse with the poll — a
        // detached view must never keep breathing, and onResume's
        // reload rebinds the playing row, which restarts it.
        if (dlPulse != null) dlPulse.cancel();
        dlPulse = null;
        // v3.14: onPause still resets instantly (like the Room's
        // v3.13 reset) but cancels a running stop-fade first, so no
        // mid-fade value is ever written after the reset.
        // v3.18: also clears a running pulse-start settle, so its
        // end action never starts a loop on a detached view.
        // v3.19: view + flag cleared BEFORE the cancel, or a
        // cancelled settle's end action fires with its guards
        // still passing and starts a loop on the detached view.
        if (dlPulseView != null) { android.view.View pvPause = dlPulseView; dlPulseView = null; dlPulseSettling = false; pvPause.animate().cancel(); pvPause.setAlpha(1f); }
        // v1.73: background playback off pauses here too — the Room
        // has had this guard since v1.71, but leaving the library
        // kept playing even with the setting off. Same guard: not on
        // finish, not on rotation.
        // v1.75: same buffering-leave gap as the Room — a file
        // still preparing when the library is left with
        // background playback off used to start playing anyway.
        // v8.55: ...unless the pause is only the share chooser
        // opening (see suppressDlSharePause) — a transient sheet is
        // not leaving the library, and background-off must not stop
        // the file the listener is about to share (Room v1.74 rule).
        // v11.92: same for the permission dialog (see
        // suppressPermPause92) — answering the prompt is not leaving.
        // v10.67: same toggle as the Room leave guard — a held
        // buffering file already opens paused, so the guard's pause()
        // would un-park it on leaving the library. Skip held talks.
        if (!suppressDlSharePause && !suppressPermPause92 && !Prefs.backgroundEnabled(this) && service != null
                && (service.isPlaying() || service.isBuffering()) && !service.isHoldPaused()
                && !isFinishing() && !isChangingConfigurations()) {
            service.pause();
        }
        // v15.42 (slice 1923): save the seen-set for the dot —
        // the paths on the shelf as this visit leaves, so the
        // next visit dots only files that landed since. Written
        // on every pause (rotation included — the new instance
        // recomputes against it, so nothing re-dots); a failed
        // load never touches it, and a file landing between
        // the last scan and this pause is not in `entries`, so
        // it is not saved as seen and still dots on return.
        // Bounded by the library size (exactly the current
        // entries, never growing).
        try {
            java.util.Set<String> seenDl42 = new java.util.HashSet<String>();
            for (Entry e : entries) seenDl42.add(e.file.getAbsolutePath());
            getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                    .putStringSet("dlSeenFiles", seenDl42).apply();
        } catch (Exception ignored) {}
    }

    // v1.94: system Back faded nowhere on this screen, while Talks
    // and Room have faded since v1.77 — same soft fade here.
    @Override
    public void onBackPressed() {
        super.onBackPressed();
        overridePendingTransition(R.anim.nav_in, R.anim.nav_out);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // v13.08: detach the liquid-glass surfaces — the drawable is
        // the view's background and its callback pins the dead view +
        // its destroyed activity in GlassBlur's static map on every
        // rotation (the v13.05 weak view ref did not fix this).
        GlassBlur.detach(findViewById(R.id.nowStrip));
        GlassBlur.detach(findViewById(R.id.searchDl));
        refreshHandler.removeCallbacks(refreshRunnable);
        // v2.25: same pulse stop as onPause (destroy without pause
        // must not leak the infinite animator either).
        if (dlPulse != null) dlPulse.cancel();
        dlPulse = null;
        // v3.14: cancel a running stop-fade with the pulse, so a
        // destroy mid-fade never writes to a detached view.
        // v3.18: also clears a running pulse-start settle.
        // v3.19: view + flag cleared BEFORE the cancel, same
        // cancelled-settle end-action guard as onPause.
        if (dlPulseView != null) { android.view.View pvDestroy = dlPulseView; dlPulseView = null; dlPulseSettling = false; pvDestroy.animate().cancel(); }
        // v1.85: same guard as the Room's onDestroy — unbinding after
        // the service already died (onServiceDisconnected does not
        // clear bound) threw instead of ending quietly.
        if (bound) {
            try { unbindService(connection); } catch (Exception ignored) {}
            bound = false;
        }
    }

    private boolean hasReadPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(android.Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestReadPermission() {
        // v11.92: arm the pause suppress before the system dialog
        // opens (see suppressPermPause92) — both callers funnel here.
        suppressPermPause92 = true;
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{android.Manifest.permission.READ_MEDIA_AUDIO}, 2);
        } else {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 2);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == 2) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                // v2.83: arm the grant fade (see loadList) before
                // the reload, so the permission-denied empty word
                // (faded in by v2.64) can fade out instead of
                // snapping away when the files appear.
                dlPermGrantFade = true;
                loadList();
            } else {
                Toast.makeText(this, Lang.t(this, "dl_perm_need"), Toast.LENGTH_LONG).show();
                // v2.64: premium permission-denied empty-state fade —
                // search (v2.51) and delete-to-empty (v2.59) faded
                // the empty word, but a denied audio-permission
                // answer still snapped it VISIBLE in one frame
                // beside the permission toast, the last empty-view
                // path without motion. A GONE -> VISIBLE empty view
                // now fades in with the existing Fx.fadeIn (250ms,
                // alpha-only); an already-visible view just resets
                // to full alpha, so a repeated denial never
                // flickers. Toast text and the view itself are
                // untouched; no new element. Visual only.
                // v11.73: name the real problem — the word used to stay the layout default
                // ("nothing downloaded yet") on a denial, a lie on a phone that has downloads.
                // applyDlFilter's empty branch below keeps this text on every reload while the
                // permission is missing; the tap retry is armed in onCreate.
                android.widget.TextView emptyDeny = findViewById(R.id.emptyText);
                if (emptyDeny != null) emptyDeny.setText(Lang.t(this, "dl_perm_need"));
                if (emptyDeny != null) {
                    if (emptyDeny.getVisibility() != android.view.View.VISIBLE) {
                        emptyDeny.setVisibility(android.view.View.VISIBLE);
                        Fx.fadeIn(emptyDeny, 250);
                    } else if (emptyDeny.getAlpha() >= 0.999f) {
                        // v3.62: route through Fx.cancelFade (see
                        // Fx.fadeOut guard) — a raw cancel here could
                        // let a running fadeOut's end action hide the
                        // word the denial just showed.
                        Fx.cancelFade(emptyDeny);
                        emptyDeny.setAlpha(1f);
                    } else {
                        // v3.56: premium denied-empty re-appearance continuity — the
                        // v3.53 Talks/Room retry fix, applied to the one empty-view
                        // show branch it never reached. The v2.64 already-visible
                        // branch above cancelled whatever fade was running and set
                        // alpha straight to 1, but a denial landing inside the
                        // 200ms v2.80/v2.83 empty-view fade-out still finds the
                        // view VISIBLE (fadeOut only goes GONE at the end), so a
                        // half-faded empty word snapped back to full in one
                        // frame. A settled word (alpha ~1, a repeated denial)
                        // keeps the old instant reset with no pointless fade,
                        // while a mid-fade word now glides back to 1 over
                        // 250ms (decelerate) on the same ViewPropertyAnimator
                        // channel Fx.fadeOut uses, so a later fade-out cancels
                        // the glide and fades from its current alpha, and a
                        // further denial re-glides from wherever it sits.
                        // No end action, so a cancel can never strand the
                        // view; the GONE branch, the fade-in duration and
                        // the toast are untouched. Visual only.
                        // v3.62: route through Fx.cancelFade so the
                        // glide really runs from the mid-fade alpha
                        // instead of 1->1 on a view a fired fadeOut
                        // end action just hid.
                        Fx.cancelFade(emptyDeny);
                        emptyDeny.animate().alpha(1f).setDuration(250)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    }
                }
            }
        }
    }

    // v11.55: filenames in Downloads/Dhamma currently owned by a
    // live DownloadManager job (RUNNING/PAUSED/PENDING), so the
    // library lists only finished files. Destination match first
    // (the local URI, percent-decoded, under Dhamma/); jobs whose
    // local URI is not a plain file path fall back to the Room's
    // dlMap source-URL -> filename mapping, the same two legs
    // scanDlProgress uses to count "ours" jobs.
    private java.util.Set<String> inProgressDlFilenames() {
        java.util.Set<String> out = new java.util.HashSet<String>();
        try {
            java.util.Map<String, String> dlMap = new java.util.HashMap<String, String>();
            try {
                org.json.JSONObject map = new org.json.JSONObject(
                        getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                java.util.Iterator<String> keys = map.keys();
                while (keys.hasNext()) {
                    String u = keys.next();
                    // v13.60: canonicalise the key — a pre-v13.59
                    // enqueue could have stored the http retry form,
                    // so a raw key would miss the lookup below.
                    dlMap.put(SiteHttp.identityUrl(u), map.optString(u, ""));
                }
            } catch (Exception ignored) {}
            android.app.DownloadManager dm = (android.app.DownloadManager)
                    getSystemService(android.content.Context.DOWNLOAD_SERVICE);
            // v13.27 (F9): filter in the provider — the status check
            // below stays as a guard.
            android.database.Cursor c = dm.query(new android.app.DownloadManager.Query()
                    .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                            | android.app.DownloadManager.STATUS_PAUSED
                            | android.app.DownloadManager.STATUS_PENDING));
            if (c != null) {
                try {
                    int statusCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                    int uriCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI);
                    int srcCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                    while (c.moveToNext()) {
                        int st = statusCol >= 0 ? c.getInt(statusCol) : -1;
                        if (st != android.app.DownloadManager.STATUS_RUNNING
                                && st != android.app.DownloadManager.STATUS_PAUSED
                                && st != android.app.DownloadManager.STATUS_PENDING) continue;
                        String local = uriCol >= 0 ? c.getString(uriCol) : null;
                        String src = srcCol >= 0 ? c.getString(srcCol) : null;
                        boolean added = false;
                        if (local != null) {
                            String dec = android.net.Uri.decode(local);
                            if (dec != null && dec.contains("Dhamma/")) {
                                int slash = dec.lastIndexOf('/');
                                if (slash >= 0 && slash + 1 < dec.length()) {
                                    out.add(dec.substring(slash + 1));
                                    added = true;
                                }
                            }
                        }
                        // v13.60: the DM job's source URL is the
                        // transport form (http once this launch proved
                        // TLS refused) while dlMap keys are https —
                        // compare by identity, not raw string.
                        if (!added && src != null && dlMap.containsKey(SiteHttp.identityUrl(src))) {
                            String fn = dlMap.get(SiteHttp.identityUrl(src));
                            if (fn != null && fn.length() > 0) out.add(fn);
                        }
                    }
                } finally { c.close(); }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void loadList() {
        entries.clear();
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "Dhamma");
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                List<File> mp3s = new ArrayList<File>();
                // v11.55: a talk still downloading is NOT a downloaded
                // talk yet — DownloadManager writes straight into
                // Downloads/Dhamma, so the partial file used to sit
                // in this list as if finished: tapping it played a
                // truncated file that then "ended" early (and could
                // auto-advance + earn a listened mark), its partial
                // bytes inflated the footer total, and Play All /
                // Random / Next could all pick it. In-progress
                // jobs (RUNNING/PAUSED/PENDING) are now excluded
                // here; the footer still names them via the v4.27
                // ⏳ line, and the tick's directory signature
                // still includes their growing lengths, so the
                // finished file appears on the first reload after
                // the download lands. A DM query failure fails
                // open (empty set = the old behaviour), never an
                // empty library.
                java.util.Set<String> inProg = inProgressDlFilenames();
                for (File f : files) {
                    // v13.66 (audit-1369 F1 length-gate pass): a 0-byte file left by a
                    // failed / cancelled / killed download is not a finished download —
                    // the v11.55 in-progress exclusion only covers live jobs, so the dead
                    // file used to sit in this list as if downloaded and every play path
                    // could pick it. The play()-top guard (v13.64) already refuses it
                    // with the accurate toast; this gate keeps it out of the library
                    // altogether, mirroring refreshDownloadedSet :3393 / Settings :2524.
                    if (f.isFile() && f.getName().toLowerCase().endsWith(".mp3")
                            && !inProg.contains(f.getName()) && f.length() > 0) mp3s.add(f);
                }
                Collections.sort(mp3s, new Comparator<File>() {
                    @Override public int compare(File a, File b) {
                        return Long.compare(b.lastModified(), a.lastModified());
                    }
                });
                for (File f : mp3s) entries.add(new Entry(f));
            }
        }
        // v2.59: when a delete-all armed dlEmptyFade, leave the empty
        // view GONE here so applyDlFilter below still sees it as
        // GONE -> VISIBLE and fades it in; it shows it itself.
        android.view.View emptyV = findViewById(R.id.emptyText);
        // v2.64: a permission-denied fade (above) running when a
        // reload lands must not strand the view half-transparent:
        // cancel it and reset alpha before this direct set, the
        // same hiding hygiene as v2.51. The dlEmptyFade path
        // below is unaffected — applyDlFilter starts its own fade.
        // v2.83: premium permission-grant empty-view fade-out,
        // the last path in the empty-view motion series without
        // one (search fade-out since v2.80, fade-ins since
        // v2.51/v2.59/v2.64). Granting the audio permission after
        // a denial used to snap the denied empty word GONE in
        // this direct set, in the same frame the files appeared,
        // while a search match fades it out (v2.80). When the
        // grant flag is armed and the reload really found files
        // under a visible empty word, leave the view alone here
        // so applyDlFilter's else branch fades it out with the
        // existing Fx.fadeOut (200ms, alpha-only); fadeOut
        // cancels any running denied fade-in itself, so a
        // grant landing mid-fade never strands it. Every other
        // path keeps the direct set: first loads, rotations,
        // sort/delete/return reloads never arm the flag and
        // never fade anything, and a grant that finds no files
        // still shows the word instantly as before. The flag
        // is consumed on every loadList pass, so a later reload
        // can never inherit it.
        boolean permGrantFade = dlPermGrantFade;
        dlPermGrantFade = false;
        // v14.15 (L1, sixth pass slice 16): emptyV was the last bare
        // deref in loadList — R.id.emptyText exists in the layout so
        // this is unreachable today, the same class as the Settings
        // L5 titleText guards (v14.14). Guard the whole chain; a null
        // emptyV now skips the empty-view update and loadList still
        // runs (the permGrantFade flag consume above stays outside).
        if (emptyV != null) {
            if (permGrantFade && !entries.isEmpty()
                    && emptyV.getVisibility() == View.VISIBLE) {
                // leave visible for applyDlFilter's v2.80 fade-out
            } else if (!dlEmptyFade && emptyV.getVisibility() == View.VISIBLE
                    && emptyV.getAlpha() < 0.999f) {
                // v3.61: premium loadList empty-view re-appearance continuity — the
                // v3.58 show-branch fix applied to the reload path it never reached.
                // A reload (sort tap, return, onResume, a download finishing) landing
                // inside the 200ms v2.80 fade-out used to hit the else branch below,
                // which cancelled the fade and reset alpha straight to 1 before
                // applyDlFilter ever saw the mid-fade state — so the v3.58 glide
                // branches could never fire on a reload, and the word either snapped
                // back to full (still empty) or vanished mid-fade (rows matched).
                // A mid-fade word is now left alone here, exactly like the v2.83
                // grant path above, and applyDlFilter decides from its real state:
                // a still-empty word glides back to 1 via the v3.58 branch, a
                // matched-again word fades out afresh from its current alpha via
                // Fx.fadeOut (which cancels and restarts from that alpha, so no cut).
                // Settled words (alpha ~1, first loads, rotations, unchanged reloads)
                // keep the old instant reset with no pointless fade, and dlEmptyFade
                // still forces GONE below so its fade-in branch still sees a
                // GONE -> VISIBLE word. Visual only; visibility/text behaviour
                // of every other path is untouched.
            } else {
                emptyV.animate().cancel();
                emptyV.setAlpha(1f);
                if (dlEmptyFade) emptyV.setVisibility(View.GONE);
                else emptyV.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            }
        }
        refreshLibMarkCache();
        // v7.45: adopt the tick snapshots on every load, so a
        // loadList that itself picked up a changed mark set
        // never earns a redundant tick rebind right after it.
        try {
            android.content.SharedPreferences pp45 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            java.util.Set<String> fav45 = pp45.getStringSet("favTalks", null);
            java.util.Set<String> played45 = pp45.getStringSet("playedTalks", null);
            dlMarkFav45 = fav45 == null
                    ? new java.util.HashSet<String>()
                    : new java.util.HashSet<String>(fav45);
            dlMarkPlayed45 = played45 == null
                    ? new java.util.HashSet<String>()
                    : new java.util.HashSet<String>(played45);
        } catch (Exception ignored) {}
        refreshLibQueueCache(); // v4.57: prune the hand queue against the fresh shelf, same load point as the ★/✓ marks.
        // v4.95: rotation-restore guard for the library filter
        // view — the mirror of Main's v4.26 guard. The mode is
        // restored in onCreate before the cache exists, so the
        // check belongs here, on the first rebuilt cache: a
        // restored mode whose set emptied (favourites cleared,
        // everything listened, or files deleted while this screen
        // was dead) falls back to the full shelf instead of a
        // blank filtered one, and the hint follows the mode
        // either way.
        // v11.73: first load only — this guard used to run on EVERY loadList, so a
        // star-only / unlistened-only filter the listener deliberately engaged on an
        // empty set (see the cycle handler: "the filter still engages") was silently
        // cleared by the next sort/delete/return/rotation reload. The guard's own
        // purpose is the restore case (a set emptied while this screen was dead), which
        // only the first loadList of this instance can see; later loads leave the
        // listener's choice alone.
        if (!dlFilterGuardDone73) {
            dlFilterGuardDone73 = true;
            if (dlFilterMode == 1 && libFavFiles.isEmpty()) dlFilterMode = 0;
            if (dlFilterMode == 2 && allDlListened()) dlFilterMode = 0;
            // v17.16 (slice 3257, FIX): the listened-only
            // restore arm the guard never had -- a restored
            // mode-3 view whose listened set emptied while
            // this screen was dead falls back like the rest.
            if (dlFilterMode == 3 && libListenedFiles.isEmpty()) dlFilterMode = 0;
            // v17.15 (slice 3252, D3+D4): a restored
            // bookmark/playlist view whose cache emptied
            // while this screen was dead falls back too.
            if (dlFilterMode == 4 && libBmCount3237.isEmpty()) dlFilterMode = 0;
            if (dlFilterMode == 5 && libPlCount3242.isEmpty()) dlFilterMode = 0;
        }
        refreshDlFavHint();
        // v11.89: refresh the in-progress count on this load, not only on the
        // 1s tick — the empty view below reads dlProgCount, so a fresh open
        // onto an in-progress download used to say "nothing downloaded yet"
        // while the footer already showed ⏳.
        try { scanDlProgress(); } catch (Exception ignored) {}
        try { refreshDlDownloadingSection98(); } catch (Exception ignored) {} // v16.13 (slice 2398, D2): first paint on a fresh open, beside the loadList scan above.
        // v12.37: filter first, footer second — updateTotal's Up Next
        // line reads shownDl, but this used to run before applyDlFilter
        // rebuilt it, so a sort tap named the next file under the OLD
        // order, a return reload skipped a just-landed file, and a
        // delete named the deleted file itself, while Next already
        // played the fresh list (the tick's mark-adoption path at
        // v7.45 already runs them in this order). The delete/return
        // flags are snapshotted across applyDlFilter (which consumes
        // them for the row pour) and restored for updateTotal's fade
        // guard, then cleared — the v2.56/v2.58 footer fade still
        // fires exactly when it did, and no stale flag survives.
        boolean delCh37 = dlDeleteChange, retCh37 = dlReturnChange;
        applyDlFilter();
        dlDeleteChange = delCh37; dlReturnChange = retCh37;
        updateTotal();
        dlDeleteChange = false; dlReturnChange = false;
        // v1.55: first load after a rotation jumps back to the saved
        // scroll position instead of the top (consumed here, so later
        // loadList calls from sort/delete keep their own position).
        if (savedDlScroll >= 0 && savedDlScroll < libDisplayCount() && dlListView != null)
            dlListView.setSelection(savedDlScroll);
        savedDlScroll = -1;
        // v2.05: the list is populated from here on — a jump that
        // could not land before now knows its target is really
        // absent (see applyJumpOnce), instead of merely not loaded.
        dlListLoaded = true;
        // v2.12: premium library cascade — the last list surface
        // without one (Main grid since v2.07, Talks since v2.07,
        // Room sheet since v2.10). Same 45ms-step fade + rise via
        // Fx.staggerChildren, posted so it runs after this load's
        // layout pass; rows scrolled into view later are untouched,
        // and the flag is consumed here so onResume's reloads,
        // sort/delete reloads and rotations never replay it.
        if (dlFirstLoad) {
            dlFirstLoad = false;
            if (dlListView != null && !shownDl.isEmpty())
                Fx.staggerChildren(dlListView);
        }
        // v1.94: jump to the file the listener came to resume (see
        // jumpPath) — after the rotation restore above, so a fresh
        // open lands on the file and a rotation never re-jumps.
        applyJumpOnce();
        // v4.63: dead-library continue — the strip tap's
        // autoPlayPath plays the file from its saved spot on
        // this same load tail, so the listener lands listening,
        // not merely scrolled to the row.
        applyAutoPlayOnce();
        // v3.95: fresh-open glide to the playing file (no-op
        // before the bind — the bind callback retries it).
        tryDlFreshGlide();
        if (pendingDlNext) handleLibNext();
        if (pendingDlPrev) handleLibPrev(); // v4.23
        if (pendingDlQueue) openLibQueueView(); // v4.77
        // v4.00: adopt the directory signature this load just
        // scanned, so the tick's live refresh never re-fires for
        // a change this load already showed (sort/delete/return
        // reloads included) — only a genuinely newer change, held
        // steady for two ticks, reloads again.
        dlDirSig = dlDirSignature();
        dlDirPendingSig = null;
        dlDirPendingTicks = 0;
    }









    // v15.21 (slice 1784): capture the visible rows' old tops + display positions for the set-change rank-close glide — the v15.18 chooser shape transposed to the Library: identity-keyed by file path via libEntryAtDisplay while shownDl still holds the OLD list (applyDlFilter rebuilds it right after). Stands down (returns null, arms nothing) on the first load / rotation restore (dlListLoaded false), when the adapter or the list is null, and when a delete or a live arrival already owns this rebind — their maps are armed and their flags still set at capture time, so their own glides own the motion and this one never double-glides.
    private java.util.HashMap<String, Integer> captureDlSetGlide() {
        if (!dlListLoaded || adapter == null || dlListView == null) return null;
        if (dlDelGlidePos != null || dlArrGlidePos != null) return null;
        if (dlDeleteChange || dlLiveArrival) return null;
        final java.util.HashMap<String, Integer> tops84 = new java.util.HashMap<String, Integer>();
        dlSetGlidePos = new java.util.HashMap<String, Integer>();
        dlSetGlideFirst84 = dlListView.getFirstVisiblePosition();
        int first84 = dlSetGlideFirst84;
        for (int i84 = 0; i84 < dlListView.getChildCount(); i84++) {
            android.view.View ch84 = dlListView.getChildAt(i84);
            if (ch84 == null) continue;
            Entry e84 = libEntryAtDisplay(first84 + i84);
            if (e84 == null) continue;
            String p84 = e84.file.getAbsolutePath();
            tops84.put(p84, Integer.valueOf(ch84.getTop()));
            dlSetGlidePos.put(p84, Integer.valueOf(first84 + i84));
        }
        return tops84;
    }

    // v15.21 (slice 1784): the posted glide — runs after the layout the notify inside applyDlFilter scheduled, so each visible child sits at its NEW top; a surviving row whose old top differs from its new top is parked at its old top and glides home over 250ms via Fx.glideHomeY (the v15.19 shape, identity-keyed by path so recycling is irrelevant; the v15.18 chooser shape, made symmetric — a narrowing change pulls survivors UP and a widening change pushes them DOWN, both glide). Rows that did not move have shift 0 and are untouched; a brand-new row has no old top and pours via the v2.49/v2.54/v2.57/v14.24 guard. The glide is an ObjectAnimator, so the getView hygiene's animate().cancel() (ViewPropertyAnimator only) can never kill it, and a tick rebind landing mid-glide just rebinds content under the running glide; the glide always ends at translationY 0, so no reset is needed. A newer set change arming its own map first makes this post stand down without gliding or clearing (its own post owns the glide now — the v15.18 guard, one stricter than the v15.17 delete post); the first-visible check below is the backstop for any window move the disarm before the notify did not catch (the search jump-to-top is disarmed there, not here). The field is cleared only if it still holds this change's map.
    private void postDlSetGlide(final java.util.HashMap<String, Integer> tops84) {
        final java.util.HashMap<String, Integer> pos84 = dlSetGlidePos;
        final int first84 = dlSetGlideFirst84;
        if (dlListView != null) dlListView.post(new Runnable() {
            @Override public void run() {
                if (dlListView == null) {
                    if (dlSetGlidePos == pos84) dlSetGlidePos = null;
                    return;
                }
                if (dlSetGlidePos != pos84) return;
                if (dlListView.getFirstVisiblePosition() != first84) {
                    dlSetGlidePos = null;
                    return;
                }
                int first84r = dlListView.getFirstVisiblePosition();
                for (int i84 = 0; i84 < dlListView.getChildCount(); i84++) {
                    android.view.View ch84 = dlListView.getChildAt(i84);
                    if (ch84 == null) continue;
                    Entry e84 = libEntryAtDisplay(first84r + i84);
                    if (e84 == null) continue;
                    Integer old84 = tops84.get(e84.file.getAbsolutePath());
                    if (old84 == null) continue;
                    float shift84 = old84.intValue() - ch84.getTop();
                    if (shift84 != 0) Fx.glideHomeY(ch84, shift84, 250);
                }
                if (dlSetGlidePos == pos84) dlSetGlidePos = null;
            }
        });
    }

    // v15.33 (slice 1837): the library search clear ✕ melts with the query — btnClearDlSearch is the last of the three search ✕ controls that never hid: Talks fades it (v14.44), Main fades it (slice 1836), but the Library's ✕ sat permanently visible beside an empty search box, inert on tap (the v2.41 morph guard means an empty query earns no beat at all). The ✕ fades in 250ms (the app's settled Fx.fadeIn) when a gesture-driven filter pass leaves a non-empty query, and fades out 200ms (the v14.33 sleep-line rhythm) when the query empties; silent passes (rotation / restore) land instantly, the v1.53 rule. Shown for a non-empty query only — the ✕ is a clear control, not a no-match marker, so it never waits on the entries or the results. A mid-fadeOut re-show flows back on from its current alpha (Fx.fadeIn is restart-safe, v3.52, and its gen bump stands the fade-out's end action down, so it can never strand the view GONE), and a silent pass on a mid-fadeOut view parks it at full alpha instead. The ✕ keeps its Button + glass_btn look (applyTheme repaints it); only its visibility melts. The tap, long-press reset and morph guard are untouched.
    private void refreshDlClear(boolean animate) {
        if (dlClearBtn == null) return;
        if (dlQuery != null && dlQuery.length() > 0) {
            if (dlClearBtn.getVisibility() != android.view.View.VISIBLE) {
                dlClearBtn.setVisibility(android.view.View.VISIBLE);
                if (animate) Fx.fadeIn(dlClearBtn, 250);
                else dlClearBtn.setAlpha(1f);
            } else if (animate && dlClearBtn.getAlpha() < 0.999f) {
                Fx.fadeIn(dlClearBtn, 250);
            } else if (!animate) {
                dlClearBtn.animate().cancel();
                dlClearBtn.setAlpha(1f);
            }
        } else {
            if (dlClearBtn.getVisibility() == android.view.View.VISIBLE) {
                if (animate) Fx.fadeOut(dlClearBtn, 200);
                else {
                    dlClearBtn.animate().cancel();
                    dlClearBtn.setVisibility(android.view.View.GONE);
                    dlClearBtn.setAlpha(1f);
                }
            }
        }
    }

    private void applyDlFilter() {
        // v15.21 (slice 1784): capture BEFORE the rebuild below moves the rows — the posted glide after the notify parks each moved survivor at its old top (see captureDlSetGlide); a null return means the capture stood down (first load, delete/arrival rebind) and nothing posts.
        java.util.HashMap<String, Integer> tops84 = captureDlSetGlide();
        shownDl.clear();
        // v1.51: space-insensitive match, same as the main list (v1.47)
        // and the chooser (v1.48) — typing a title without its spaces
        // now finds it here too.
        // v1.91: NFC-normalise both sides, like the main list
        // (v1.90) — Myanmar stacking/keystroke variants that look
        // identical but differ in code-point order now match here
        // too; space-insensitive match unchanged.
        // v10.71: digit-fold both sides (Fx.foldDigits) — a downloaded
        // title numbered in Myanmar digits now matches a Latin-digit
        // keystroke and vice versa, like the Main and Talks searches.
        // v10.72: flat match strips all whitespace (Fx.stripWhitespace),
        // not just the plain space — a non-breaking space in a title,
        // sayadaw name or pasted query used to survive the flat strip.
        String q = Fx.foldDigits(java.text.Normalizer.normalize(dlQuery,
                java.text.Normalizer.Form.NFC).toLowerCase());
        for (Entry e : entries) {
            // v4.95: library filter views — mode 1 keeps only ★
            // files, mode 2 keeps only unlistened files, mode 3
            // (v16.19, slice 2470) keeps only listened files,
            // all from the v4.24 per-load mark cache instead of
            // re-parsing prefs per row. A typed query still
            // narrows within
            // the view, exactly like Main's v4.19 filter; sort,
            // Play All, Random and the Next/Prev stepping all read
            // shownDl, so they follow the filter with no further
            // change.
            if (dlFilterMode == 1 && !libFavFiles.contains(e.file.getName())) continue;
            if (dlFilterMode == 2 && libListenedFiles.contains(e.file.getName())) continue;
            // v16.19 (slice 2470): mode 3 is the exact complement
            // of mode 2 over libListenedFiles — listened only.
            if (dlFilterMode == 3 && !libListenedFiles.contains(e.file.getName())) continue;
            // v17.15 (slice 3252, D3+D4): modes 4/5 keep only
            // bookmarked / in-playlists files -- the filename
            // caches hold count>0 entries only, so containsKey
            // is the filter population the chip counts name.
            if (dlFilterMode == 4 && !libBmCount3237.containsKey(e.file.getName())) continue;
            if (dlFilterMode == 5 && !libPlCount3242.containsKey(e.file.getName())) continue;
            // v8.04: search also matches the sayadaw name — every
            // row visibly shows it in its subtitle (libSayadawMap,
            // built per load by refreshLibMarkCache before this
            // filter runs), yet the match above tested the title
            // only, so typing a sayadaw's name found nothing on
            // the shelf even though Main (name + group) and the
            // Talks chooser (title) both search what their rows
            // show. Same NFC + lowercase + space-insensitive
            // rules as the title test; a file with no recorded
            // sayadaw simply falls back to title-only, and the
            // filter modes, sort, Play All, Random and Next/Prev
            // all read shownDl, so they follow with no change.
            boolean sdMatch = false;
            if (q.length() > 0) {
                String sd = libSayadawMap.get(e.file.getName());
                if (sd != null && sd.length() > 0) sdMatch = Fx.titleMatches(sd, dlQuery);
            }
            // v13.64 (F-1022-C-1 / F-972-B-1): title + sayadaw tests
            // go through Fx.titleMatches — a Zawgyi-typed query now
            // finds the Unicode title, as Main (v13.61) and Talks
            // (v13.60) already do; the empty-query pass-through stays.
            if (q.length() == 0 || Fx.titleMatches(e.title, dlQuery) || sdMatch) shownDl.add(e);
        }
        // v2.49: premium filter-change entrance — the first library
        // load pours in (v2.12 cascade), but every search after it
        // used to snap the new results in instantly, the exact gap
        // Main's grid closed in v2.48. A real keystroke (this flag
        // is set only by the search watcher, and dlListLoaded is
        // only true after the first loadList) that actually changes
        // the shown set now resets the per-bind guard, so the new
        // rows pour in with the same fade + rise as the first load.
        // A keystroke that leaves the set unchanged never resets it,
        // so fast typing does not flicker; rotations restore before
        // the first load (dlListLoaded false) and sort/delete reloads
        // call this directly without the flag, so neither re-pours.
        // Visual only.
        if (dlSearchKeystroke && dlListLoaded && adapter != null) {
            StringBuilder kb = new StringBuilder();
            kb.append(shownDl.size());
            for (int i = 0; i < shownDl.size() && i < 3; i++) kb.append('|').append(shownDl.get(i).title);
            String key = kb.toString();
            if (!key.equals(lastDlShownKey)) {
                lastDlAnimPos = -1;
                lastDlShownKey = key;
                // v4.21: same top-of-results rule as Main's grid
                // (v4.21) — a keystroke that changes the shown set
                // returns the list to the top, so the first matches
                // never sit above the viewport. Consumed after the
                // notify below; sort/delete/return reloads never set
                // the flag, so their scroll positions stay put.
                dlSearchJumpTop = true;
            }
        }
        // v2.55: premium delete-change entrance — search (v2.49) and
        // sort (v2.54) pours closed their gaps, but a confirmed
        // single delete still snapped the remaining rows up into
        // their new places in one frame, flatter than every other
        // list change. A delete that actually shrinks the shown list
        // now resets the same per-bind guard, so the remaining rows
        // pour in with the library cascade's own fade + rise (45ms
        // steps, 300ms, decelerate, via the getView guard below).
        // The key is size + first 3 titles, so a delete that leaves
        // the shown list unchanged (impossible from a shown row's
        // own button, but guarded anyway) never replays; the flag
        // is consumed on this pass either way, so a later onResume
        // reload can never inherit it, and an emptied list never
        // leaves the guard armed for a later bind. Delete-all never
        // sets the flag (no rows left to pour; its empty view stays
        // instant per v2.51), and rotations restore before the
        // first load (dlListLoaded false), so neither re-pours.
        // Visual only.
        if (dlDeleteChange) {
            dlDeleteChange = false;
            if (dlListLoaded && adapter != null && !shownDl.isEmpty()) {
                StringBuilder kb = new StringBuilder();
                kb.append(shownDl.size());
                for (int i = 0; i < shownDl.size() && i < 3; i++) kb.append('|').append(shownDl.get(i).title);
                String key = kb.toString();
                if (!key.equals(lastDlShownKey)) {
                    lastDlAnimPos = -1;
                    lastDlShownKey = key;
                }
            }
        }
        // v2.57: premium return-change entrance — search (v2.49),
        // sort (v2.54) and delete (v2.55) pours closed their gaps,
        // but the onResume reload (v1.62) still snapped in a changed
        // list: a download that finished while this screen sat in
        // the back stack appeared at the top in one frame, flatter
        // than every other list change. A real return whose reload
        // actually changes the shown set now resets the same
        // per-bind guard, so the changed rows pour in with the
        // library cascade's own fade + rise (45ms steps, 300ms,
        // decelerate, via the getView guard below). The key is
        // size + first 3 titles, so a return that leaves the list
        // unchanged (Settings, Room play, plain back-stack return)
        // never replays; the flag is consumed on this pass either
        // way, so a later sort/delete reload can never inherit it,
        // and an emptied list never leaves the guard armed for a
        // later bind. Fresh opens (dlWasPaused false) and rotations
        // (new instance, marker false) never arm it. Visual only.
        if (dlReturnChange) {
            dlReturnChange = false;
            if (dlListLoaded && adapter != null && !shownDl.isEmpty()) {
                StringBuilder kb = new StringBuilder();
                kb.append(shownDl.size());
                for (int i = 0; i < shownDl.size() && i < 3; i++) kb.append('|').append(shownDl.get(i).title);
                String key = kb.toString();
                if (!key.equals(lastDlShownKey)) {
                    lastDlAnimPos = -1;
                    lastDlShownKey = key;
                }
            }
        }
        // v4.00: live-arrival entrance — the tick's live refresh
        // (see the field note) resets the same per-bind guard, so
        // a download that lands while the library is open pours
        // in with the library cascade's own fade + rise, exactly
        // like the v2.57 return pour for a back-stack download.
        // The key is size + first 3 titles, so a filtered-out
        // arrival (search active, new file not matching) leaves
        // the shown set unchanged and never re-pours; the flag
        // is consumed on this pass either way, so a later
        // sort/delete reload can never inherit it, and an
        // emptied list never leaves the guard armed for a later
        // bind. Visual only.
        if (dlLiveArrival) {
            dlLiveArrival = false;
            if (dlListLoaded && adapter != null && !shownDl.isEmpty()) {
                StringBuilder kb = new StringBuilder();
                kb.append(shownDl.size());
                for (int i = 0; i < shownDl.size() && i < 3; i++) kb.append('|').append(shownDl.get(i).title);
                String key = kb.toString();
                if (!key.equals(lastDlShownKey)) {
                    lastDlAnimPos = -1;
                    lastDlShownKey = key;
                }
            }
        }
        // v14.24 (slice 1678): premium filter-change entrance —
        // search (v2.49), sort (v2.54), delete (v2.55), return
        // (v2.57) and live-arrival (v4.00) pours closed their
        // gaps, but a filter-chip tap (or the search long-press
        // cycle, or the clear-button long-press reset — all three
        // change dlFilterMode and re-filter through applyDlFilter)
        // still snapped the new rows in in one frame: none of
        // the five pour blocks arms on a mode change
        // (dlSearchKeystroke is set only by the search watcher).
        // A mode change that actually changes the shown set now
        // resets the same per-bind guard, so the new rows pour
        // in with the library cascade's own fade + rise (45ms
        // steps, 300ms, decelerate, via the getView guard below).
        // The key is size + first 3 titles, the same shape as
        // the four sibling blocks, so a mode change that leaves
        // the shown set alone (every file already starred) never
        // replays; the flag is consumed on this pass either way,
        // so a later reload can never inherit it, and an emptied
        // list never leaves the guard armed for a later bind.
        // Known narrow limit, shared with the siblings: a
        // tail-only swap between the star and new views with
        // identical size and first 3 titles still snaps —
        // upgrading all five blocks to the chooser's full key
        // (v14.23) is a separate sweep, not this piece.
        // Visual only.
        if (dlFilterChange) {
            dlFilterChange = false;
            if (dlListLoaded && adapter != null && !shownDl.isEmpty()) {
                StringBuilder kb = new StringBuilder();
                kb.append(shownDl.size());
                for (int i = 0; i < shownDl.size() && i < 3; i++) kb.append('|').append(shownDl.get(i).title);
                String key = kb.toString();
                if (!key.equals(lastDlShownKey)) {
                    lastDlAnimPos = -1;
                    lastDlShownKey = key;
                }
            }
        }
        // v1.55: CRASH FIX — restoring a saved search in onCreate fires
        // this filter before the adapter exists (it is created later in
        // onCreate), so rotating with a library search typed crashed on
        // a null adapter. The list rebinds anyway on the first loadList.
        // v15.21 (slice 1784): disarm the set-change glide when the search jump-to-top below is about to move the window (dlSearchJumpTop set by the v2.49 branch above, and the list scrolled) — the recorded old tops are stale viewport coordinates then, so the pour owns the new window instead; clearing here, before the notify, means the getView skip never sees an armed map and nothing posts. When the list already sits at the top the jump is a no-op and the glide runs.
        if (tops84 != null && dlSearchJumpTop && dlListView != null && dlListView.getFirstVisiblePosition() > 0) {
            dlSetGlidePos = null;
            tops84 = null;
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (dlSearchJumpTop) {
            dlSearchJumpTop = false;
            if (dlListView != null && dlListView.getFirstVisiblePosition() > 0)
                dlListView.setSelection(0);
        }
        // v2.02: a search matching nothing used to leave a blank
        // list with no word — loadList only shows the empty view
        // when there are no downloads at all, so a filtered-empty
        // list read as a broken list. Reuse the existing empty view
        // (text only, no new element): the no-match word while the
        // filter matches nothing, the original text when there are
        // truly no downloads, hidden as soon as a row matches again
        // (clearing the search or typing a matching letter restores
        // the list through this same path).
        android.widget.TextView empty = findViewById(R.id.emptyText);
        if (empty != null) {
            // v2.59: premium delete-to-empty empty-state fade —
            // search (v2.51) faded the empty word on a no-match
            // keystroke, but a confirmed delete that emptied the
            // library still snapped it in instantly (v2.55 noted
            // delete-all's empty view stayed instant, and the
            // single-delete path showed it directly too). The
            // delete handlers above arm dlEmptyFade only when the
            // list really emptied, so the GONE -> VISIBLE empty
            // view now fades in with the same 250ms Fx.fadeIn.
            // Consumed here on every pass, so a later reload can
            // never inherit it; first loads, rotations, sort and
            // unchanged reloads never set it and stay instant.
            boolean fadeEmpty = dlEmptyFade;
            dlEmptyFade = false;
            // v14.25 (slice 1679): filter-change empty-state fade —
            // consumed on every pass, so a later reload can never
            // inherit it; a chip tap that lands on rows consumes it
            // harmlessly in the else branch below, and a chip tap
            // from one empty set to another swaps the already-visible
            // text with no fade (v2.51 rule), since wasGone is false.
            boolean filterEmptyFade = dlFilterEmptyFade;
            dlFilterEmptyFade = false;
            if (origEmptyText == null) origEmptyText = Lang.t(DownloadedActivity.this, "dl_empty");
            // v2.51: premium empty-state fade — v2.49 made the rows
            // pour in on a filter change, but the empty word that
            // replaces them still snapped in instantly: a search
            // matching nothing jumped from pouring rows to a flat
            // "ရှာမတွေ့ပါ" line in one frame. On a real search
            // keystroke after the first load, a GONE -> VISIBLE
            // empty view now fades in with the existing Fx.fadeIn
            // (250ms, decelerate, alpha-only), choreographed with
            // the rows vanishing beneath it. Only that path fades:
            // an already-visible view just swaps its text (no
            // flicker on fast typing), first loads, rotations,
            // sort/delete reloads and the truly-empty library stay
            // instant as before, and hiding cancels any running
            // fade so a later show never strands at half alpha.
            // v14.25: a filter-chip tap to an empty set fades the
            // same way (dlFilterEmptyFade, armed in
            // setDlFilterMode); the condition below ORs it in.
            // Visual only; no new element, text unchanged.
            boolean wasGone = empty.getVisibility() != android.view.View.VISIBLE;
            // v15.45 (slice 1938): the Browse button's verdict,
            // armed by the truly-empty branch below, consumed by
            // the single tail call after the chain.
            boolean wantBrowse38 = false;
            boolean fadeBrowse38 = false;
            if (entries.isEmpty()) {
                // v11.73: a missing audio permission is not an empty library — the denial
                // branch above sets this text, but the next loadList used to overwrite it
                // with "nothing downloaded yet". Keep the permission line while unreadable.
                // v11.89: an empty shelf with a download in progress is not an empty
                // library either — say so (the footer already showed ⏳ while this word
                // said "nothing downloaded yet"). dlProgCount is refreshed by loadList
                // above, so a fresh open reads it correctly.
                empty.setText(!hasReadPermission()
                        ? Lang.t(DownloadedActivity.this, "dl_perm_need")
                        : dlProgCount > 0
                        ? "⏳ " + dlProgCount + Lang.t(DownloadedActivity.this, "dl_downloading_suffix")
                        : origEmptyText);
                // v15.45 (slice 1938): arm the Browse button —
                // the library is truly empty here (the permission
                // and in-progress sub-texts above are the same
                // facts the core reads), so the button shows only
                // when nothing is downloading and the permission
                // is held; the fade rides the empty word's own.
                wantBrowse38 = DlEmptyCta.visible(entries.isEmpty(), hasReadPermission(), dlProgCount > 0);
                fadeBrowse38 = wasGone && (dlSearchKeystroke || fadeEmpty || filterEmptyFade) && dlListLoaded;
                if (wasGone && (dlSearchKeystroke || fadeEmpty || filterEmptyFade) && dlListLoaded) {
                    empty.setVisibility(android.view.View.VISIBLE);
                    Fx.fadeIn(empty, 250);
                } else if (empty.getAlpha() >= 0.999f) {
                    // v2.80: a fade-out running (below) must not
                    // finish under a freshly shown view — cancel
                    // it and restore full alpha, the same hygiene
                    // as the v2.64 permission-denied show branch.
                    // A settled word keeps this instant reset.
                    empty.animate().cancel();
                    empty.setAlpha(1f);
                    empty.setVisibility(android.view.View.VISIBLE);
                } else {
                    // v3.58: premium filter-empty re-appearance continuity — the
                    // v3.56 denied-empty fix, applied to the two applyDlFilter
                    // show branches it never reached. A show landing inside the
                    // 200ms v2.80 fade-out (fast retype to a non-matching
                    // letter while the word is still fading out) found the view
                    // still VISIBLE and snapped its half-faded word straight to
                    // alpha 1 in one frame — the same snap v3.56 fixed for the
                    // denied branch. A settled word keeps the instant reset
                    // above; a mid-fade word now glides back to 1 over 250ms
                    // (decelerate) on the same channel Fx.fadeOut uses, so a
                    // later fade-out cancels the glide and fades from its
                    // current alpha. No end action, so a cancel can never
                    // strand the view; text, visibility and the fade-in
                    // branch above are untouched. Visual only.
                    // v3.62: route through Fx.cancelFade so the glide
                    // really runs from the mid-fade alpha instead of
                    // 1->1 on a view a fired fadeOut end action hid.
                    Fx.cancelFade(empty);
                    empty.animate().alpha(1f).setDuration(250)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    empty.setVisibility(android.view.View.VISIBLE);
                }
            } else if (shownDl.isEmpty()) {
                // v4.95: a filtered shelf with no file in its set
                // says so in its own word, not the search no-match
                // word — a typed query still earns the no-match
                // word, since the query (not the filter) is what
                // failed then. The truly-empty library branch above
                // keeps its own text; this branch only runs with
                // files on the shelf but none shown.
                empty.setText(dlFilterMode == 1 && dlQuery.length() == 0
                        ? Lang.t(DownloadedActivity.this, "no_fav_talk")
                        : dlFilterMode == 2 && dlQuery.length() == 0
                        ? Lang.t(DownloadedActivity.this, "all_listened")
                        : dlFilterMode == 3 && dlQuery.length() == 0
                        ? Lang.t(DownloadedActivity.this, "empty_no_listened")
                        : dlFilterMode == 4 && dlQuery.length() == 0
                        ? Lang.t(DownloadedActivity.this, "empty_no_bookmarked") // v17.15 (slice 3252, D3)
                        : dlFilterMode == 5 && dlQuery.length() == 0
                        ? Lang.t(DownloadedActivity.this, "empty_no_playlist") // v17.15 (slice 3252, D4)
                        : Lang.t(DownloadedActivity.this, "no_search_match"));
                if (wasGone && (dlSearchKeystroke || fadeEmpty || filterEmptyFade) && dlListLoaded) {
                    empty.setVisibility(android.view.View.VISIBLE);
                    Fx.fadeIn(empty, 250);
                } else if (empty.getAlpha() >= 0.999f) {
                    // v2.80: same fade-out cancel as above.
                    // A settled word keeps this instant reset.
                    empty.animate().cancel();
                    empty.setAlpha(1f);
                    empty.setVisibility(android.view.View.VISIBLE);
                } else {
                    // v3.58: same filter-empty re-appearance continuity as the
                    // truly-empty branch above (the v3.56 denied-empty rule) —
                    // a no-match show landing inside the 200ms v2.80 fade-out
                    // glides back to 1 over 250ms instead of snapping.
                    // No end action, so a cancel can never strand the view;
                    // text, visibility and the fade-in branch above are
                    // untouched. Visual only.
                    // v3.62: route through Fx.cancelFade (same guard as
                    // the truly-empty branch above) so the glide really
                    // runs from the mid-fade alpha.
                    Fx.cancelFade(empty);
                    empty.animate().alpha(1f).setDuration(250)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    empty.setVisibility(android.view.View.VISIBLE);
                }
            } else {
                // v2.80: premium library empty-view fade-out,
                // mirroring the v2.78 Room / v2.79 Talks retry
                // fade-outs — the empty word used to snap GONE
                // the instant rows matched again (clearing the
                // search, typing a matching letter), while every
                // empty-view show already fades in (v2.51 search,
                // v2.59 delete-to-empty, v2.64 permission-denied).
                // A visible view now fades to 0 over 200ms
                // (decelerate, alpha-only, existing Fx.fadeOut)
                // and only then goes GONE at full alpha; an
                // already-hidden view stays hidden with no
                // animation, so first loads and rotations never
                // fade anything. A reload landing mid-fade is
                // already covered — loadList cancels the view's
                // animation and resets alpha before its direct
                // set — and a show landing mid-fade cancels it
                // in the branches above, so no path strands the
                // view half-transparent or hides a fresh show.
                // Visual only; text and filter behaviour untouched.
                if (empty.getVisibility() == android.view.View.VISIBLE) {
                    Fx.fadeOut(empty, 200);
                } else {
                    empty.animate().cancel();
                    empty.setAlpha(1f);
                    empty.setVisibility(android.view.View.GONE);
                }
            }
            // v15.45 (slice 1938): the Browse button follows the
            // empty word's verdict — one call for all three
            // branches (want/fade set above; false/false unless
            // the truly-empty branch armed them).
            refreshDlEmptyCta(wantBrowse38, fadeBrowse38);
        }
        // v14.40 (slice 1695): consume the chip-melt flag here —
        // the tail is the only repaint on the setDlFilterMode path
        // (the mode change runs through applyDlFilter), so a melt
        // armed by a chip tap or the long-press cycle must land
        // here, after the rows pour. Consumed on every pass, so a
        // later reload can never inherit it; every other caller
        // (search keystroke, sort, loadList, rotation, theme)
        // keeps the instant repaint.
        if (dlFilterMelt) {
            dlFilterMelt = false;
        } else {
        }
        // v15.21 (slice 1784): post the set-change glide after the notify above (and after the search jump-to-top, so the post's window guard sees the post-jump first visible position).
        if (tops84 != null) postDlSetGlide(tops84);
        // v15.33 (slice 1837): the ✕ follows the query on every filter pass — a watcher keystroke animates (dlSearchKeystroke is set only by the search watcher), sort/delete/loadList/rotation passes land instantly.
        refreshDlClear(dlSearchKeystroke);
        // v15.57 (slice 2002): a rebuild can move the playing file (new list, new filter) — refresh the jump button's cached target, then repaint it from the new position (the 1994 Talks shape).
        refreshDlPlayingTarget();
        paintDlPlayingBtnFromList();
        // v15.58 (slice 2007): a rebuild can also move the first unheard file (new list, new filter, a mark) — refresh the ↓ button's cached target, then repaint it from the new position.
        refreshDlUnheardTarget();
        paintDlUnheardBtnFromList();
        // v15.57 (slice 2003): a rebuild can also land the list deep (new list, new filter) — repaint the top button from the new position too (the 1940 Talks shape; the same posted read covers the rotation restore, which setSelections right after this filter pass in loadList).
        paintDlTopBtnFromList();
        // v16.04 (slice 2294): the Play-all button names its count — the
        // same text the restyle block sets, repainted here because
        // applyTheme runs only on create/return while applyDlFilter
        // runs on every search/filter/sort change too; without this
        // the count would go stale after a keystroke until the next
        // return. Null-safe before onCreate wires the button.
        android.widget.Button pb94 = findViewById(R.id.btnDlPlayAll);
        if (pb94 != null) pb94.setText(Lang.t(DownloadedActivity.this, "dl_play_all_btn"));
        // v16.66 (slice 2969, D1): Delete-All names its count
        // beside Play-All -- the destructive button was the
        // one that never said how much it would remove,
        // though its confirm dialog names the number + the
        // freed MB. Population is entries.size(), the whole
        // landed shelf the confirm message and the deletion
        // loop use -- never libDisplayCount(), the filtered
        // display Play-All plays. Repainted here on every
        // filter rebuild and in applyTheme on return, the
        // pb94 two-site idiom, so it never goes stale after
        // a delete. Same dl_delete_all_btn word, ASCII
        // digits in parens; no new Lang key.
        android.widget.Button db2969 = findViewById(R.id.btnDlDeleteAll);
        if (db2969 != null) db2969.setText(Lang.t(DownloadedActivity.this, "dl_delete_all_btn"));
    }

    // v15.45 (slice 1938): empty-library Browse button — show it
    // only for a truly empty library (DlEmptyCta.visible: library
    // empty, permission held, nothing downloading); a no-match
    // search or an empty filter set keeps it hidden, like the
    // empty word keeps its own text. Change-gated on
    // dlBrowseShown, so steady reloads never re-touch it; the
    // show fades 250ms with the empty word when it just
    // appeared, else instant; the hide fades 200ms with the
    // empty word's own fade-out, else instant GONE. The tap
    // (wired in onCreate beside emptyTap73) finishes back to
    // the catalogue — the button's label is the shipped "back"
    // key, set from Lang in applyTheme like the other buttons.
    private void refreshDlEmptyCta(boolean show, boolean fadeIn) {
        if (show == dlBrowseShown) return;
        dlBrowseShown = show;
        if (dlBrowseBtn == null) dlBrowseBtn = findViewById(R.id.btnDlBrowse);
        if (dlBrowseBtn == null) return;
        if (show) {
            dlBrowseBtn.setVisibility(android.view.View.VISIBLE);
            if (fadeIn) Fx.fadeIn(dlBrowseBtn, 250);
            else { dlBrowseBtn.animate().cancel(); dlBrowseBtn.setAlpha(1f); }
        } else {
            if (dlBrowseBtn.getVisibility() == android.view.View.VISIBLE) Fx.fadeOut(dlBrowseBtn, 200);
            else { dlBrowseBtn.animate().cancel(); dlBrowseBtn.setAlpha(1f); dlBrowseBtn.setVisibility(android.view.View.GONE); }
        }
    }

    // v1.19: footer total — count + combined size of the offline library
    // v2.56: premium delete-change footer fade — the rows pour in
    // on a confirmed single delete (v2.55), but the footer total
    // above them used to snap to its new count/MB in the same frame,
    // so the header of the list changed in a different rhythm from
    // the rows below it. When the delete handler has armed
    // dlDeleteChange (armed before applyDlFilter for the row pour,
    // re-armed for this call after the filter consumes it — v12.37)
    // and the text really changes,
    // the new total fades in with the existing Fx.fadeIn (250ms,
    // alpha-only, same as the v2.51 empty-state fade). Every other
    // update (first load, sort, search, unchanged onResume) stays
    // instant and resets alpha to 1, so a fade interrupted by a
    // reload never strands the footer half-faded. Visual only;
    // text unchanged.
    // v2.58: premium return-change footer fade — the rows pour in
    // on a real return-change (v2.57), but the footer total above
    // them still snapped to its new count/MB in the same frame, so
    // the list's header changed in a different rhythm from the rows
    // below it. v12.37: the call now runs AFTER applyDlFilter (the
    // footer reads the fresh shown list), and the caller snapshots
    // the delete/return flags across the filter and restores them
    // for this call, so the same text-change guard still covers
    // it: a return whose reload really changes the total fades it
    // in with the same 250ms alpha-only fade, while a return that
    // leaves the total unchanged stays instant (the guard fails,
    // and the row pour's own key check stays the arbiter for the
    // rows). (v2.81 supersedes the emptied case: an emptied list now
    // fades the footer out — see the v2.81 block on updateTotal.)
    // v2.81: premium library-footer fade-out — the mirror of the
    // v2.56/v2.58 fade-ins. A changed total already fades in, but
    // the emptying case was left instant: deleting the last file
    // snapped "စုစုပေါင်း N ပုဒ် · X MB" to blank in the same frame
    // the empty word faded in (v2.59/v2.80), so the footer's exit
    // moved in a different rhythm from the empty view's entrance.
    // A non-empty -> empty total now keeps its old text and fades
    // to 0 over 200ms (decelerate, alpha-only, same rhythm as the
    // v2.80 empty-view fade-out), and only then clears its text
    // and goes GONE at full alpha, so a later total starts clean.
    // An already-empty total stays instant (first loads, rotations
    // and unchanged reloads never fade anything, since oldText is
    // already ""); a reload landing mid-fade leaves the fade to
    // finish (the list is still empty, so its end state is still
    // right); a non-empty reload cancels the fade, restores
    // VISIBLE + full alpha and sets the new total, so the fade
    // can never hide a fresh total. Visual only; text unchanged.
    // v4.22: hide the library search keyboard — same gap as
    // Main's v4.22 sites: only the IME Search action (v4.20)
    // ever hid it, so every in-place play/sort action left it
    // covering the list it had just changed. Refusals (empty
    // list) and retype-imminent actions (clear-search, Random
    // shuffle toggle, row delete) deliberately keep it.
    private void hideKeyboard(android.view.View v) {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private void updateTotal() {
        scanDlProgress();
    }

    // v16.05 (slice 2301): the Downloaded footer's list-total formatter — the Room pair (2295) restated here: h/m with Myanmar digits on the Burmese UI, Latin digits otherwise; seconds-only past the minute floor read as seconds, like History.
    private String qTotalNum2301(long n) {
        String s = Long.toString(n);
        return Lang.index(this) == 0 ? Prefs.statsDigitsPure(s) : s;
    }

    private String qTotalFmtDur2301(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return qTotalNum2301(h) + " " + Lang.t(this, "hs_hour")
                + " " + qTotalNum2301(m) + " " + Lang.t(this, "hs_min");
        if (m > 0) return qTotalNum2301(m) + " " + Lang.t(this, "hs_min");
        return qTotalNum2301(s) + " " + Lang.t(this, "hs_sec");
    }

    // v3.01: the v1.94 search-box sizing, extracted unchanged so
    // both the instant path and the themeDip swap in onResume
    // apply it — the swap must size the box at the dip, not leave
    // it resizing instantly while the rest of the screen dips.
    private void applyDlSearchSize() {
        if (dlSearchField != null) {
            int f = Prefs.fontSize(this);
            dlSearchField.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    f == 0 ? 14 : (f == 1 ? 16 : 20));
        }
    }

    // v1.98: this screen's header/subtitle/search/empty lines never
    // followed night mode or the font size — the root went dark
    // (v1.60) but the header stayed maroon on dark, the subtitle /
    // empty / total stayed muted, and the search box kept its dark
    // ink text, so typed text was invisible at night and the header
    // read low-contrast. Colour every existing header line for the
    // theme (gold header + grey notes at night, maroon + muted by
    // day) and scale header / subtitle / empty / action buttons
    // with the Settings font size (header 20/24/30, subtitle
    // 12/13/16, empty 14/15/18, buttons 14/16/18); rows and the
    // footer total already scaled since v1.96. All views are
    // looked up here (not via fields) because onCreate calls this
    // before the search field is assigned.
    private void applyTheme() {
        boolean night = Prefs.isNight(this);
        cachedDlNight = night;
        Fx.applySystemBars(this, night); // v13.07: bars follow the theme
        cachedDlFont = Prefs.fontSize(this);
        cachedDlLang = Prefs.lang(this);
        View root = findViewById(R.id.root);
        if (root != null) root.setBackgroundResource(night ? R.drawable.bg_gradient_night : R.drawable.bg_gradient_day);
        int f = Prefs.fontSize(this);
        TextView header = findViewById(R.id.dlHeader);
        if (header != null) {
            // v9.92: the library header was layout Burmese in all 12 languages
            // (applyTheme set only colour/size) while the subtitle/buttons below
            // it went Lang-driven in v9.89 — set it from the EXISTING key
            // "downloaded", whose Burmese column is byte-equal to the layout
            // text, so Burmese display is unchanged and a language change in
            // Settings now re-reads the header on return via applyTheme.
            header.setText(Lang.t(this, "downloaded"));
            header.setTextColor(night ? android.graphics.Color.parseColor("#C9A227")
                    : android.graphics.Color.parseColor("#7A2E1F"));
            header.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    f == 0 ? 20 : (f == 1 ? 24 : 30));
        }
        int muted = night ? android.graphics.Color.parseColor("#C9BBA3")
                : android.graphics.Color.parseColor("#7A6A58");
        TextView subtitle = findViewById(R.id.dlSubtitle);
        if (subtitle != null) {
            subtitle.setText(Lang.t(this, "dl_subtitle"));
            subtitle.setTextColor(muted);
            subtitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    f == 0 ? 12 : (f == 1 ? 13 : 16));
        }
        TextView empty = findViewById(R.id.emptyText);
        if (empty != null) {
            empty.setTextColor(muted);
            empty.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    f == 0 ? 14 : (f == 1 ? 15 : 18));
        }
        android.widget.EditText search = findViewById(R.id.searchDl);
        if (search != null) {
            // v1.99: the search box kept the default light-theme
            // EditText look at night while the main screen's box has
            // used the themed rounded drawables since v1.17 — same
            // drawables here, so the box reads as one element in
            // both themes instead of a leftover light widget.
            // v13.03: real liquid glass — GlassBlur blurs the content behind this surface.
            GlassBlur.attachSearch(search, night);
            search.setTextColor(night ? android.graphics.Color.parseColor("#FFF6E0")
                    : android.graphics.Color.parseColor("#3B2314"));
            search.setHintTextColor(muted);
        }
        // v2.01: the list divider kept the light theme's default dark
        // line in both themes — the Talks list got a themed divider
        // in v2.00 and this one never did. Same colours (dark grey
        // at night, surface by day), re-applied on return with the
        // rest; the layout already reserves the 1dp height.
        android.widget.ListView dlList = findViewById(R.id.list);
        if (dlList != null) dlList.setDivider(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        float btn = f == 0 ? 14 : (f == 1 ? 16 : 18);
        for (int id : new int[]{R.id.btnDlPlayAll,
                R.id.btnDlDeleteAll, R.id.btnClearDlSearch, R.id.btnDlBrowse}) {
            android.widget.Button b = findViewById(id);
            if (b != null) {
                b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn);
                // v2.00: these action buttons kept the default
                // light-theme face at night — readable, but the
                // only light widgets on a dark screen, same class
                // as the Settings action buttons fixed in v1.99.
                // Same unselected choice-button colours (dark face
                // + white text at night, surface face + ink text
                // by day); re-applied on return with the rest.
                b.setBackgroundResource(night ? R.drawable.glass_btn_night : R.drawable.glass_btn);
                b.setTextColor(night
                        ? android.graphics.Color.parseColor("#FFF6E0")
                        : android.graphics.Color.parseColor("#3B2314"));
            }
        }
        // v9.89: the three action buttons + the truly-empty message were
        // layout Burmese in all 12 languages (never set from Lang) —
        // set them here, where applyTheme already runs on create and
        // on every return (before loadList re-applies the filter, so
        // the empty cache refresh below cannot clobber a filter word).
        // The Random text reset must re-apply the session shuffle
        // mark, or a return with shuffle on would lose its 🔀 prefix.
        android.widget.Button pb = findViewById(R.id.btnDlPlayAll);
        // v16.04 (slice 2294): the Play-all button names its count — the
        // display count it will play through (libDisplayCount: the shown
        // list, or the queue in queue-only view — the same list
        // firstDisplayEntry plays from, so the number is exactly what
        // the tap will play). ASCII digits in parens, the v15.96
        // header-count idiom; the label stays dl_play_all_btn, no new
        // Lang key.
        if (pb != null) pb.setText(Lang.t(this, "dl_play_all_btn"));
        android.widget.Button db = findViewById(R.id.btnDlDeleteAll);
        // v16.66 (slice 2969, D1): the count rides the
        // applyTheme repaint too (see the applyDlFilter
        // site) -- entries.size(), the whole shelf.
        if (db != null) db.setText(Lang.t(this, "dl_delete_all_btn"));
        // v15.45 (slice 1938): the empty-library Browse button
        // says "back" — it finishes to the catalogue. Reuses the
        // shipped key (no new Lang key); the layout text is the
        // same shipped Burmese, asserted by the patch.
        android.widget.Button bb38 = findViewById(R.id.btnDlBrowse);
        if (bb38 != null) bb38.setText(Lang.t(this, "back"));
        origEmptyText = Lang.t(this, "dl_empty");
        // v16.13 (slice 2398, D2): the Downloading section's rows carry theme colours (title white/ink) — a day/night flip must repaint them, so drop the painted gate and rebuild now (the next tick would do it anyway, but applyTheme repaints everything else at once).
        dlProgJobsPainted98 = null;
        try { refreshDlDownloadingSection98(); } catch (Exception ignored) {}
    }

    // v1.98: prune the Room's URL->filename map ("dlMap", v1.90) for
    // files that no longer exist — deleting a downloaded talk left
    // its map entry claiming that filename forever, so the map only
    // grew and a later download could inherit a deleted file's
    // hash-suffixed name instead of its plain one. Only entries
    // naming a file actually deleted here are removed; entries for
    // files the library does not list (e.g. legacy extension-less
    // downloads) are untouched.
    // v7.87: cancel this app's live DownloadManager jobs (PENDING,
    // RUNNING or PAUSED only — a finished job's lingering row is
    // never removed, and a row with an unreadable status is left
    // alone rather than cancelled on a guess) and drop their source
    // URLs from dlQueued. App scope mirrors scanDlProgress: a
    // Downloads/Dhamma destination, or a source URL this app queued
    // (dlQueued) or mapped (dlMap). Every step is guarded, so a
    // DownloadManager failure here never blocks the file deletion
    // that follows; the Room/Talks prunes would drop the queue
    // entries on their next rescan anyway, this just makes the
    // delete-all itself total at once.
    private void cancelLiveDownloads() {
        // v13.68 (audit-1369 F11): dlMap/dlSayadaw/dlQueued read-modify-write - serialize on DlLock.LOCK (see DlLock).
        synchronized (DlLock.LOCK) {
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            java.util.Set<String> queued = new java.util.HashSet<String>();
            try {
                org.json.JSONArray qa = new org.json.JSONArray(sp.getString("dlQueued", "[]"));
                for (int i = 0; i < qa.length(); i++) queued.add(qa.optString(i));
            } catch (Exception ignored) {}
            java.util.Set<String> mapped = new java.util.HashSet<String>();
            try {
                org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
                java.util.Iterator<String> keys = map.keys();
                while (keys.hasNext()) mapped.add(keys.next());
            } catch (Exception ignored) {}
            java.util.Set<String> cancelledSrc = new java.util.HashSet<String>();
            try {
                android.app.DownloadManager dm = (android.app.DownloadManager)
                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                // v13.27 (F9): filter in the provider — the status check
                // below stays as a guard.
                android.database.Cursor c = dm.query(new android.app.DownloadManager.Query()
                        .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                                | android.app.DownloadManager.STATUS_PAUSED
                                | android.app.DownloadManager.STATUS_PENDING));
                if (c != null) {
                    try {
                        int idCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_ID);
                        int statusCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS);
                        int uriCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI);
                        int srcCol = c.getColumnIndex(android.app.DownloadManager.COLUMN_URI);
                        while (c.moveToNext()) {
                            int st = statusCol >= 0 ? c.getInt(statusCol) : -1;
                            if (st != android.app.DownloadManager.STATUS_RUNNING
                                    && st != android.app.DownloadManager.STATUS_PAUSED
                                    && st != android.app.DownloadManager.STATUS_PENDING) continue;
                            String local = uriCol >= 0 ? c.getString(uriCol) : null;
                            String src = srcCol >= 0 ? c.getString(srcCol) : null;
                            // v13.59 (887 F-NEW-1, F944-3): queued /
                            // mapped hold https keys — the DM source
                            // may be the http form; bank the canonical
                            // form so the dlQueued prune below finds it.
                            boolean ours = (local != null && local.contains("Dhamma/"))
                                    || (src != null && (queued.contains(src) || mapped.contains(src)
                                            || queued.contains(SiteHttp.identityUrl(src)) || mapped.contains(SiteHttp.identityUrl(src))));
                            if (!ours) continue;
                            if (idCol >= 0) {
                                try { dm.remove(c.getLong(idCol)); } catch (Exception ignored) {}
                                if (src != null) cancelledSrc.add(SiteHttp.identityUrl(src));
                            }
                        }
                    } finally { c.close(); }
                }
            } catch (Exception ignored) {}
            if (!cancelledSrc.isEmpty()) {
                try {
                    org.json.JSONArray qa = new org.json.JSONArray(sp.getString("dlQueued", "[]"));
                    org.json.JSONArray out = new org.json.JSONArray();
                    for (int i = 0; i < qa.length(); i++) {
                        String u = qa.optString(i);
                        if (!cancelledSrc.contains(u)) out.put(u);
                    }
                    sp.edit().putString("dlQueued", out.toString()).apply();
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        }
    }

    private void pruneDlMapForFilenames(java.util.Set<String> deletedNames) {
        // v13.68 (audit-1369 F11): dlMap/dlSayadaw/dlQueued read-modify-write - serialize on DlLock.LOCK (see DlLock).
        synchronized (DlLock.LOCK) {
        if (deletedNames == null || deletedNames.isEmpty()) return;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONObject map =
                    new org.json.JSONObject(sp.getString("dlMap", "{}"));
            java.util.Iterator<String> keys = map.keys();
            java.util.List<String> drop = new java.util.ArrayList<String>();
            while (keys.hasNext()) {
                String k = keys.next();
                if (deletedNames.contains(map.optString(k, ""))) drop.add(k);
            }
            // v8.29: a deleted file used to orphan its resume spot —
            // the spot was saved under the file-path form (offline
            // pause/checkpoint), and deleting the file pruned the
            // dlMap entry that linked the two forms, so the
            // service's finish-clear (which resolves the saved
            // form through that link) could never match the later
            // streamed finish: the finished talk kept its resume
            // bar, its per-talk spot and its half-heard count, and
            // replaying it resumed at the old pause minute instead
            // of starting from the beginning. Every delete path
            // (single, all, subsets) funnels through here, so the
            // translation happens here, while the map still links
            // the forms: a path-form spot is re-pointed at its
            // stream URL (progress preserved, and a later stream
            // finish now clears it by exact match), a stream spot
            // is never overwritten by an older path spot (the
            // stream entry wins when both exist), and a path
            // entry with no stream form left is dropped with the
            // file instead of lingering under the cap or wrongly
            // resuming a later talk that reuses the filename. A
            // global spot naming a deleted file with no stream
            // form is cleared, not left pointing at a phantom
            // minute. Played/favourite marks are untouched — only
            // resume spots move, never history.
            for (String name : deletedNames) {
                String path = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma/" + name)
                        .getAbsolutePath();
                // v8.50: exactly-one claimant, never the first
                // match — the Prefs fix above, at the delete
                // re-point. A dual-claimed file's old first-match
                // re-pointed its path-form spot (and the global
                // spot, when it named the deleted file) at the
                // OTHER talk's stream URL, so the wrong talk
                // kept a resume minute for audio it never
                // played — the delete-time twin of the write/
                // clear bug. An ambiguous file now re-points
                // nowhere: its path spot is dropped with the
                // file and a global spot naming it is cleared,
                // exactly like a file with no dlMap entry. The
                // drop list above already removes every
                // claimant, so no claim survives either way.
                String streamUrl = null;
                int claim850 = 0;
                java.util.Iterator<String> k2 = map.keys();
                while (k2.hasNext()) {
                    String k = k2.next();
                    if (name.equals(map.optString(k, ""))) { streamUrl = k; claim850++; }
                }
                if (claim850 != 1) streamUrl = null;
                int pathPos = Prefs.talkPosGet(DownloadedActivity.this, path);
                if (pathPos > 0) {
                    // v12.20: only a >5s spot migrates to the stream
                    // form — every reader requires >5000, so a
                    // 1-5000ms spot stored here was dead weight in
                    // the 100-line cap. The path entry is still
                    // dropped either way.
                    // v13.62 (F-1033-B-2): PutBoth, not Put — with a
                    // legacy http streamUrl the migrated spot was
                    // http-only and the per-talk fallback missed it.
                    if (streamUrl != null && pathPos > 5000 && Prefs.talkPosGet(DownloadedActivity.this, streamUrl) == 0)
                        Prefs.talkPosPutBoth(DownloadedActivity.this, streamUrl, pathPos);
                    Prefs.talkPosRemove(DownloadedActivity.this, path);
                }
                String savedUrl = sp.getString("lastPosUrl", "");
                if (path.equals(savedUrl)) {
                    if (streamUrl != null)
                        sp.edit().putString("lastPosUrl", SiteHttp.identityUrl(streamUrl)).apply();
                    else
                        sp.edit().putInt("lastPos", 0).putString("lastPosUrl", "").apply();
                }
            }
            if (!drop.isEmpty()) {
                for (String k : drop) map.remove(k);
                // v11.83: the delete orphaned these URLs' dlQueued
                // entries — no prune leg ever drops an unmapped,
                // jobless entry (every leg keeps it: the mapped
                // check needs a dlMap name), so without this the
                // talk showed ⏳ forever and every enqueue toasted
                // "already queued": it could never be re-downloaded
                // short of clearing prefs. The file is gone and its
                // job is done, so the queue entry is meaningless.
                // v13.67 (audit-1369 F12): both keys land in ONE
                // apply() — the old code wrote dlMap, then re-read
                // dlQueued and wrote it in a second apply(), so a
                // process death between the two left the deleted
                // URL's queue entry behind with no map entry (the
                // v11.83 symptom above). Both new strings are built
                // first — dlQueued is still re-read fresh here, after
                // the dlMap string is built and before any write, so
                // the second key is as current as before — then one
                // chained editor writes them together. A dlQueued
                // parse failure still leaves dlMap landing (the apply
                // sits outside the try, as before). Same single-apply
                // pass as audit-1370 C4 / F10. The resume-spot applies
                // in the loop above stay separate (different keys,
                // audit latent note only).
                String newMapStr = map.toString();
                String newQueuedStr = null;
                try {
                    org.json.JSONArray qa = new org.json.JSONArray(sp.getString("dlQueued", "[]"));
                    org.json.JSONArray out = new org.json.JSONArray();
                    boolean qChanged = false;
                    for (int i = 0; i < qa.length(); i++) {
                        String u = qa.optString(i);
                        if (drop.contains(u)) { qChanged = true; continue; }
                        out.put(u);
                    }
                    if (qChanged) newQueuedStr = out.toString();
                } catch (Exception ignored) {}
                android.content.SharedPreferences.Editor ed =
                        sp.edit().putString("dlMap", newMapStr);
                if (newQueuedStr != null) ed.putString("dlQueued", newQueuedStr);
                ed.apply();
            }
        } catch (Exception ignored) {}
        }
    }

    // v4.57: the library's own queue menu — the Talks chooser's
    // showTalkQueueMenu (v4.47–v4.53) ported to downloaded
    // files. Identity is the file path (not a talk URL), the
    // list is the shown shelf for from-here and the full entries
    // shelf for whole-list, and the playing file is the
    // service's current path (a Room stream URL can never equal
    // a file path, so no kind check is needed). Every mutation
    // goes through saveLibQueue, so ◈ marks, Next, auto-advance
    // and the row-tap trim all see it at once.
    // v4.59: the favourites / unlistened bulk verbs ARE ported
    // now — v4.57 declined them as having no file-level meaning,
    // but the v4.24 per-load mark caches (libFavFiles /
    // libListenedFiles, filenames via the dlMap reverse lookup)
    // give exactly that meaning, and the rows already show the
    // ★/✓ marks, so one tap queues the shelf's favourites or
    // its not-yet-listened files in shelf order, skipping the
    // playing file and already-queued paths like the chooser.
    // v11.24: sounding library path with the unbound window covered -- the row menu's
    // queue-membership reads all used bound-only identity (service != null ?
    // getCurrentUrl() : "\\0"), so in the fast-open window before onServiceConnected
    // (or after a service death) a live library session's sounding file read as
    // not-playing: the menu offered it play-next / add / from-here / shown-set /
    // queue-all, and the v11.12/v11.14 tap-time re-checks read the same bound-only
    // cur and could not catch it either -- the sounding file landed in the queue
    // and replayed after the next talk, exactly the defect those runs fixed for the
    // bound case. The mirror is the v10.43 row-mark gate itself (liveSession +
    // liveHasTrack + lastKind "lib" -> lastLibPath), so the menu can never disagree
    // with the row's own playing mark. v13.17 adds the Room leg below: a Room
    // session playing a downloaded file reads the same way unbound (lastKind
    // "room" -> lastUrl -> the dlMap filename -> the shelf entry with that
    // name), so the menu can never disagree with the Room row mark either; a
    // streamed Room talk (no dlMap entry) and a file gone from the shelf
    // resolve to "" like a stopped session, never a guessed name, and ""
    // equals no shelf path, so every skip comparison keeps its old meaning on
    // those paths. The shelf scan also keeps the v11.59 rule for free: a file
    // still downloading has no shelf entry, so it never resolves as sounding.
    private String soundingLibPath() {
        if (service != null) {
            String c = service.getCurrentUrl();
            return c == null ? "" : c;
        }
        if (!AudioService.liveSession || !AudioService.liveHasTrack) return "";
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if ("lib".equals(sp.getString("lastKind", ""))) {
                String lp = sp.getString("lastLibPath", "");
                return lp == null ? "" : lp;
            }
            // v13.17: Room leg — the v11.24 mirror covered lib sessions only, so
            // unbound a Room session playing a downloaded file still read as
            // not-playing everywhere this helper is used (menu gates, delete
            // guards, the v11.73 confirm re-checks), while bound the same file
            // was skipped because getCurrentUrl() IS the shelf path. Resolve
            // through the persisted anchors the service already writes on every
            // play: lastUrl is the stream URL even for an offline play, and the
            // dlMap names its shelf file; the scan matches the shelf entry, so
            // a streamed talk (no dlMap entry) or a deleted file resolves to ""
            // and nothing is ever guessed.
            if ("room".equals(sp.getString("lastKind", ""))) {
                String lastUrl = sp.getString("lastUrl", "");
                if (lastUrl != null && lastUrl.length() > 0) {
                    org.json.JSONObject map = new org.json.JSONObject(
                            sp.getString("dlMap", "{}"));
                    String fn = map.optString(SiteHttp.identityUrl(lastUrl), "");
                    if (fn.length() > 0) {
                        for (Entry e : entries) {
                            if (e.file.getName().equals(fn))
                                return e.file.getAbsolutePath();
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    // v13.17: bound-or-live "a track is sounding" — the same shape as
    // soundingLibPath() above: bound, the service is the authority (its
    // hasTrack() is already true in the prepare window, before onPrepared
    // sets the static mirror); unbound, the v10.40 static mirror
    // (liveSession + liveHasTrack) covers the fast-open window before
    // onServiceConnected (and the post-death window), where service == null
    // would otherwise read "no track" while a talk is sounding. The
    // statics are cleared exactly where currentTitle/currentUrl are nulled
    // (AudioService stopPlayback/onDestroy), so the two legs can never
    // disagree about a stopped session.
    private boolean hasSoundingTrack() {
        if (service != null) return service.hasTrack();
        return AudioService.liveSession && AudioService.liveHasTrack;
    }

    // v15.46 (slice 1944): the bundled-catalog resolver for a
    // sayadaw NAME — the v7.08 handover's resolver, verbatim
    // (RoomActivity.catalogEntryForSayadaw): exact-name match
    // over assets/sayadaws.json, returning {group, page, photo}
    // or null. A bad row never hides the rows after it (the
    // v13.30 skip); a missing asset or a bad file reads as null,
    // never a crash. The Downloaded row menu uses it for the
    // "go to sayadaw's talks" verb; the Room drawer loads the
    // new-set off the same page slot (slice 1925).
    private String[] catalogEntryForSayadaw(String name) {
        if (name == null || name.length() == 0) return null;
        java.io.InputStream in = null;
        try {
            in = getAssets().open("sayadaws.json");
            java.io.ByteArrayOutputStream baos =
                    new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) > 0) baos.write(buf, 0, read);
            org.json.JSONArray arr = new org.json.JSONArray(
                    new String(baos.toByteArray(), "UTF-8"));
            for (int i = 0; i < arr.length(); i++) {
                // v13.30 (Catalog F3): a bad row must not hide every
                // sayadaw after it — skip a non-object entry instead
                // of aborting the whole loop out of getJSONObject.
                org.json.JSONObject o;
                try { o = arr.getJSONObject(i); } catch (Exception ignored) { continue; }
                if (!name.equals(o.optString("name", ""))) continue;
                String group = o.optString("group", "");
                String page = o.isNull("page_url") ? ""
                        : o.optString("page_url", "");
                String photo = o.isNull("photo_url") ? ""
                        : o.optString("photo_url", "");
                if (photo.length() == 0 && !o.isNull("photo"))
                    photo = o.optString("photo", "");
                return new String[]{group, page, photo};
            }
        } catch (Exception ignored) {
        } finally {
            if (in != null) { try { in.close(); } catch (Exception ignored) {} }
        }
        return null;
    }


    // v15.47 (slice 1950): "Swipe a Downloaded row" — the first
    // gesture on the library shelf: a row dragged left marks (or
    // un-marks) that one file listened, a row dragged right queues
    // it next, with the gold underlay + action label revealed
    // under the card as it travels. The shelf is a ListView, so
    // there is no ItemTouchHelper — the gesture lives on the
    // ListView's own touch stream (the Talks pull-refresh idiom,
    // v15.34): DOWN records the row + both offers, MOVE arms only
    // once the drag is horizontally dominant past touch slop (a
    // vertical scroll never arms, a diagonal never arms), and from
    // the arm on the listener consumes the stream so the list
    // cannot scroll under the finger. The card (cardInner) is what
    // translates — the root keeps its press squash, its pour and
    // its rank-close glide, all on other properties/views — and a
    // tick rebind landing mid-drag never snaps it (getView skips
    // the translation reset on the live swipe card). The commit
    // threshold is a third of the row, never less than 96dp; below
    // it the card glides home over 200ms Decelerate (the app's
    // melt rhythm), above it the action fires on animation end
    // (a cancelled settle never fires — the cancel flag). LEFT
    // reuses the 1949 mark toggle (DlMark + the same prefs /
    // snapshot / toast sequence — the 1949 branches are frozen by
    // sim1949, so the swipe has its own apply method mirroring
    // them); RIGHT reuses the play-next branch the same way
    // (queue copy + saveLibQueue + updateTotal + the
    // queue_next_prefix toast). No new Lang key: the underlay
    // paints the existing menu_play_next_short / dl_menu_mark_one
    // / dl_menu_unmark_one words. Never arms while a pick-up/drop
    // move is held, never on the playing row (both verbs exclude
    // it), never right on an already-queued row, never left on a
    // file with no dlMap link.
    private void wireDlSwipe50() {
        if (dlListView == null) return;
        // v16.51 (slice 2826, D5): the pull header views + label
        // (Lang "retry", the Talks pull label's own word -- no new
        // key); wired here because the pull chains into this
        // listener below, the Talks v15.96 shape.
        dlPullHeader2826 = findViewById(R.id.dlPullHeader2826);
        dlPullSpinner2826 = findViewById(R.id.dlPullSpinner2826);
        dlPullLabel2826 = findViewById(R.id.dlPullLabel2826);
        if (dlPullLabel2826 != null)
            dlPullLabel2826.setText(Lang.t(this, "retry"));
        dlListView.setOnTouchListener(new android.view.View.OnTouchListener() {
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent ev) {
                // v16.51 (slice 2826, D5): the swipe claims
                // horizontal-dominant drags first, the pull claims
                // the rest -- one listener owns the list (the Talks
                // v15.96 chain). A swipe DOWN returns false, so the
                // pull still tracks; a swipe that arms stands the
                // pull down first and consumes the gesture, so the
                // pull never sees it.
                return dlSwipeOnTouch50(ev) || dlPullOnTouch2826(ev);
            }
        });
    }

    private boolean dlSwipeOnTouch50(android.view.MotionEvent ev) {
        if (dlListView == null) return false;
        int action = ev.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            dlSwipeReset50();
            if (moveHeldPath != null) return false;
            int pos = dlListView.pointToPosition((int) ev.getX(), (int) ev.getY());
            if (pos == android.widget.AdapterView.INVALID_POSITION) return false;
            Entry e = libEntryAtDisplay(pos);
            if (e == null) return false;
            String path = e.file.getAbsolutePath();
            boolean playing = path.equals(soundingLibPath());
            boolean queued = !playing && libQueueCache.contains(path);
            boolean leftOk = DlMark.canOffer(dlSwipeUrl50(e.file.getName()), playing);
            boolean rightOk = DlSwipe.offerRight(playing, queued);
            if (!leftOk && !rightOk) return false;
            if (dlSwipeSlop50 < 0) dlSwipeSlop50 = android.view.ViewConfiguration.get(DownloadedActivity.this).getScaledTouchSlop();
            dlSwipeEntry50 = e;
            dlSwipePath50 = path;
            dlSwipeLeftOk50 = leftOk;
            dlSwipeRightOk50 = rightOk;
            dlSwipeDownX50 = ev.getX();
            dlSwipeDownY50 = ev.getY();
            return false;
        }
        if (dlSwipeEntry50 == null) return false;
        if (action == android.view.MotionEvent.ACTION_MOVE) {
            float dx = ev.getX() - dlSwipeDownX50;
            float dy = ev.getY() - dlSwipeDownY50;
            if (!dlSwipeArmed50) {
                if (!DlSwipe.dominant(dx, dy, dlSwipeSlop50)) return false;
                int dir = DlSwipe.direction(dx);
                if (dir == DlSwipe.LEFT && !dlSwipeLeftOk50) { dlSwipeReset50(); return false; }
                if (dir == DlSwipe.RIGHT && !dlSwipeRightOk50) { dlSwipeReset50(); return false; }
                if (dir == DlSwipe.NONE) return false;
                int pos = dlListView.pointToPosition((int) dlSwipeDownX50, (int) dlSwipeDownY50);
                if (pos == android.widget.AdapterView.INVALID_POSITION) { dlSwipeReset50(); return false; }
                android.view.View row = dlListView.getChildAt(pos - dlListView.getFirstVisiblePosition());
                if (row == null) { dlSwipeReset50(); return false; }
                android.view.View card = row.findViewById(R.id.cardInner);
                if (card == null) { dlSwipeReset50(); return false; }
                dlSwipeArmed50 = true;
                dlSwipeDir50 = dir;
                dlSwipeRow50 = row;
                dlSwipeCard50 = card;
                // v16.51 (slice 2826, D5): the pull stands down
                // first -- a swipe that arms owns the gesture from
                // here, so the pull header collapses and its
                // tracking stops instead of growing under the
                // travelling card (the Talks v15.96 stand-down).
                dlPullTracking2826 = false;
                dlPullSetHeight2826(0);
                dlPullSetArmed2826(false);
                // The DOWN already started the row's press squash
                // (Fx.press, v2.08); the swipe takes over from here
                // and the row never sees UP, so release the squash
                // now (the v3.48 hygiene lines) instead of leaving
                // the row stuck at 0.96 until its next rebind.
                row.animate().cancel();
                Fx.cancelPress(row);
                row.setScaleX(1f);
                row.setScaleY(1f);
                dlListView.requestDisallowInterceptTouchEvent(true);
            }
            if (dlSwipeCard50 != null) {
                dlSwipeCard50.setTranslationX(DlSwipe.clampDir(ev.getX() - dlSwipeDownX50, dlSwipeDir50, dlSwipeCard50.getWidth()));
            }
            return true;
        }
        if (action == android.view.MotionEvent.ACTION_UP) {
            if (!dlSwipeArmed50) { dlSwipeReset50(); return false; }
            final android.view.View card = dlSwipeCard50;
            final Entry e = dlSwipeEntry50;
            final int dir = dlSwipeDir50;
            float dx = card == null ? 0f : card.getTranslationX();
            boolean fire = card != null && DlSwipe.commit(dx, card.getWidth(), dlSwipeMinCommit50());
            dlSwipeSettle50(card, dir, e, fire);
            return true;
        }
        if (action == android.view.MotionEvent.ACTION_CANCEL
                || action == android.view.MotionEvent.ACTION_POINTER_DOWN) {
            if (!dlSwipeArmed50) { dlSwipeReset50(); return false; }
            dlSwipeSettle50(dlSwipeCard50, dlSwipeDir50, null, false);
            return true;
        }
        return false;
    }

    // v16.51 (slice 2826, D5): pull-to-refresh -- the Talks
    // v15.34 header, restated for the library: a downward drag
    // at the top of the list grows the header above the list
    // frame (damped 0.5, arm at 72dp, cap 144dp), the label
    // crossfades muted -> gold when armed, and releasing past
    // the threshold re-runs the EXISTING loadList() -- never a
    // second scan path; the query, filter and sort in force are
    // kept and the shown set is rebuilt from the re-scanned
    // shelf. The header IS the refresh indicator while it runs
    // (gold spinner + settle 56dp, collapse 200ms Decelerate --
    // the app's own melt rhythm). The pull never consumes an
    // event -- row taps, long-press and the pick-up/drop move
    // all keep working; a pull simply never starts while a move
    // is held. Rotation restores the list, never a pull in
    // flight: the fresh instance starts GONE.
    private boolean dlPullAtTop2826() {
        if (dlListView == null) return false;
        if (dlListView.getFirstVisiblePosition() != 0) return false;
        View first = dlListView.getChildAt(0);
        return first == null || first.getTop() >= 0;
    }

    private int dlPullDp2826(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private int dlPullMuted2826() {
        return android.graphics.Color.parseColor(Prefs.isNight(DownloadedActivity.this) ? "#C9BBA3" : "#7A6A58");
    }

    private void dlPullSetHeight2826(int px) {
        if (dlPullHeader2826 == null) return;
        android.view.ViewGroup.LayoutParams lp = dlPullHeader2826.getLayoutParams();
        lp.height = px;
        dlPullHeader2826.setLayoutParams(lp);
        dlPullHeader2826.setVisibility(px > 0 ? View.VISIBLE : View.GONE);
    }

    private void dlPullSetArmed2826(boolean armed) {
        if (dlPullArmed2826 == armed) return;
        dlPullArmed2826 = armed;
        if (dlPullLabel2826 == null) return;
        Fx.crossfadeTextColor(dlPullLabel2826, armed
                ? android.graphics.Color.parseColor("#C9A227")
                : dlPullMuted2826());
    }

    private void dlPullHeightTo2826(int px, long durationMs) {
        if (dlPullHeader2826 == null) return;
        if (dlPullHeightAnim2826 != null) dlPullHeightAnim2826.cancel();
        final int start = dlPullHeader2826.getHeight();
        if (start == px) return;
        final android.animation.ValueAnimator anim =
                android.animation.ValueAnimator.ofInt(start, px);
        dlPullHeightAnim2826 = anim;
        anim.setDuration(durationMs);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                dlPullSetHeight2826((Integer) a.getAnimatedValue());
            }
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (dlPullHeightAnim2826 == anim) dlPullHeightAnim2826 = null;
            }
        });
        anim.start();
    }

    private void dlPullCollapse2826() {
        if (dlPullHeader2826 == null || dlPullHeader2826.getVisibility() != View.VISIBLE) return;
        dlPullHeightTo2826(0, 200);
    }

    private void dlPullFinish2826() {
        if (!dlPullRefreshing2826) return;
        dlPullRefreshing2826 = false;
        // v16.65 (slice 2962, D4): the spinner melts out with
        // the 200ms header collapse instead of snapping GONE
        // while the header is still closing (Fx.fadeOut ends
        // GONE with alpha restored, generation-guarded, so a
        // re-pull mid-fade supersedes it cleanly).
        if (dlPullSpinner2826 != null) Fx.fadeOut(dlPullSpinner2826, 200);
        if (dlPullLabel2826 != null) Fx.setTextColorNow(dlPullLabel2826, dlPullMuted2826());
        dlPullCollapse2826();
    }

    private boolean dlPullOnTouch2826(android.view.MotionEvent ev) {
        if (dlListView == null || dlPullHeader2826 == null) return false;
        int action = ev.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            if (dlPullRefreshing2826) return false;
            if (moveHeldPath != null) return false;
            if (!dlPullAtTop2826()) return false;
            dlPullStartY2826 = ev.getY();
            dlPullLastY2826 = ev.getY();
            dlPullTracking2826 = true;
            return false;
        }
        if (action == android.view.MotionEvent.ACTION_MOVE) {
            float y = ev.getY();
            if (!dlPullTracking2826) {
                // Scrolled up to the top inside this same gesture:
                // arm here, so a continuous scroll-then-pull works
                // like the platform pull (no lift needed).
                if (dlPullRefreshing2826 || moveHeldPath != null) { dlPullLastY2826 = y; return false; }
                if (dlPullAtTop2826() && y > dlPullLastY2826) {
                    dlPullStartY2826 = y;
                    dlPullTracking2826 = true;
                }
                dlPullLastY2826 = y;
                return false;
            }
            dlPullLastY2826 = y;
            float dy = y - dlPullStartY2826;
            if (dy <= 0) {
                dlPullSetHeight2826(0);
                dlPullSetArmed2826(false);
                return false;
            }
            if (dlPullHeightAnim2826 != null) { dlPullHeightAnim2826.cancel(); dlPullHeightAnim2826 = null; }
            int h = Math.min((int) (dy * 0.5f), dlPullDp2826(144));
            dlPullSetHeight2826(h);
            dlPullSetArmed2826(h >= dlPullDp2826(72));
            return false;
        }
        if (action == android.view.MotionEvent.ACTION_UP
                || action == android.view.MotionEvent.ACTION_CANCEL) {
            if (!dlPullTracking2826) return false;
            dlPullTracking2826 = false;
            dlPullStartY2826 = -1f;
            dlPullLastY2826 = -1f;
            if (action == android.view.MotionEvent.ACTION_CANCEL || !dlPullArmed2826) {
                dlPullSetArmed2826(false);
                dlPullCollapse2826();
                return false;
            }
            dlPullArmed2826 = false;
            dlPullRefreshing2826 = true;
            // v16.65 (slice 2962, D4): the spinner fades in
            // over the same 200ms the header settles to its
            // hold height, instead of snapping VISIBLE at
            // full alpha on release (fadeIn leaves visibility
            // to the caller, hence VISIBLE first; a re-pull
            // during the finish fade re-targets from the
            // alpha the spinner actually has).
            if (dlPullSpinner2826 != null) {
                dlPullSpinner2826.setVisibility(View.VISIBLE);
                Fx.fadeIn(dlPullSpinner2826, 200);
            }
            dlPullHeightTo2826(dlPullDp2826(56), 200);
            loadList();
            // loadList is a synchronous local scan -- no network
            // landing to settle on (Talks settles in pullFinish
            // from its load landing) -- so the header holds its
            // settle briefly, the spinner reading as the refresh,
            // then collapses.
            if (dlPullHeader2826 != null) dlPullHeader2826.postDelayed(new Runnable() {
                @Override public void run() { dlPullFinish2826(); }
            }, 300);
            return false;
        }
        return false;
    }

    // The 96dp commit floor in px — DlSwipe.commit takes the floor
    // as an argument so the pure core never reads a resource.
    private float dlSwipeMinCommit50() {
        return 96f * getResources().getDisplayMetrics().density;
    }

    // Glide the card home over 200ms Decelerate (the app's melt
    // rhythm), then fire the verb — the glide is the feedback, the
    // toast follows it. A cancelled settle never fires: the cancel
    // flag is checked on animation end, so a fresh DOWN that cuts
    // a settle short cannot queue a stale verb. The swipe fields
    // stay set until the animation ends, so a tick rebind landing
    // mid-glide never snaps the card (getView's guard).
    private void dlSwipeSettle50(final android.view.View card, final int dir, final Entry e, final boolean fire) {
        if (dlSwipeSettle50 != null) dlSwipeSettle50.cancel();
        dlSwipeSettle50 = null;
        if (card == null) { dlSwipeReset50(); return; }
        final float start = card.getTranslationX();
        if (start == 0f) { dlSwipeReset50(); return; }
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofFloat(start, 0f);
        dlSwipeSettle50 = anim;
        anim.setDuration(200);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                card.setTranslationX((Float) a.getAnimatedValue());
            }
        });
        final boolean[] cancelled50 = new boolean[1];
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(android.animation.Animator a) {
                cancelled50[0] = true;
            }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (dlSwipeSettle50 == anim) dlSwipeSettle50 = null;
                if (!cancelled50[0] && fire && e != null && dir == DlSwipe.LEFT) applySwipeMark50(e);
                else if (!cancelled50[0] && fire && e != null && dir == DlSwipe.RIGHT) applySwipeQueueNext50(e);
                dlSwipeReset50();
            }
        });
        anim.start();
    }

    private void dlSwipeReset50() {
        if (dlSwipeSettle50 != null) {
            android.animation.ValueAnimator a = dlSwipeSettle50;
            dlSwipeSettle50 = null;
            a.cancel();
        }
        dlSwipeCard50 = null;
        dlSwipeRow50 = null;
        dlSwipeArmed50 = false;
        dlSwipeDir50 = 0;
        dlSwipeEntry50 = null;
        dlSwipePath50 = null;
        dlSwipeLeftOk50 = false;
        dlSwipeRightOk50 = false;
        dlSwipeDownX50 = 0f;
        dlSwipeDownY50 = 0f;
    }

    // This file's original link for the swipe-left mark — the v6.53
    // dlMap reverse lookup, exactly-one match (the v8.42 rule),
    // duplicated here rather than extracted from showLibQueueMenu:
    // that method's finals are frozen by sim1949's offer-line
    // checks, and a shared helper would rewire the 1949 mark
    // branch's inputs. A dual-claimed file resolves to null (no
    // offer, never a wrong link), like the menu.
    private String dlSwipeUrl50(String fileName) {
        if (fileName == null || fileName.length() == 0) return null;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONObject map =
                    new org.json.JSONObject(sp.getString("dlMap", "{}"));
            java.util.Iterator<String> keys = map.keys();
            String hit = null;
            int matches = 0;
            while (keys.hasNext()) {
                String k = keys.next();
                if (fileName.equals(map.optString(k, ""))) { hit = k; matches++; }
            }
            return matches == 1 ? hit : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    // The swipe-left commit — the 1949 single-file mark toggle,
    // fired by the gesture instead of the row menu: same DlMark
    // call, same prefs write, same libListenedFiles step, same
    // applyDlFilter re-pour, same menuMarkFadePath76 melt, same
    // v14.76 snapshot adopt, same verb toast. The 1949 branches
    // stay byte-identical (sim1949 freezes them); this method is
    // their gesture twin, not a refactor of them.
    private void applySwipeMark50(Entry t) {
        if (t == null || t.file == null) return;
        String path = t.file.getAbsolutePath();
        String cur = soundingLibPath();
        if (path.equals(cur)) {
            android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String url = dlSwipeUrl50(t.file.getName());
        if (url == null) return;
        boolean listened = libListenedFiles.contains(t.file.getName());
        DlMark.Result r50 = null;
        try {
            android.content.SharedPreferences sp50 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            java.util.Set<String> cur50 = sp50.getStringSet("playedTalks", new java.util.HashSet<String>());
            r50 = listened
                    ? DlMark.unmark(cur50, SiteHttp.identityUrl(url), url)
                    : DlMark.mark(cur50, SiteHttp.identityUrl(url));
            sp50.edit().putStringSet("playedTalks", r50.set).apply();
        } catch (Exception ignored) {}
        if (r50 != null && r50.changed) {
            if (listened) libListenedFiles.remove(t.file.getName());
            else libListenedFiles.add(t.file.getName());
        }
        applyDlFilter();
        if (path != null) menuMarkFadePath76 = path;
        try {
            android.content.SharedPreferences pp50 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            java.util.Set<String> played50 = pp50.getStringSet("playedTalks", null);
            dlMarkPlayed45 = played50 == null
                    ? new java.util.HashSet<String>()
                    : new java.util.HashSet<String>(played50);
        } catch (Exception ignored) {}
        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this,
                (r50 != null && r50.changed)
                        ? (listened ? "dl_menu_unmark_one" : "dl_menu_mark_one")
                        : (listened ? "nothing_to_unmark" : "already_listened")),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    // The swipe-right commit — the play-next branch fired by the
    // gesture: same sounding re-check, same head insert, same
    // saveLibQueue funnel (the just-added path is the keep, so the
    // v12.08 drop step can never eat it), same updateTotal, same
    // queue_next_prefix toast with the sayadaw suffix.
    private void applySwipeQueueNext50(Entry t) {
        if (t == null || t.file == null) return;
        String path = t.file.getAbsolutePath();
        String cur = soundingLibPath();
        if (path.equals(cur)) {
            android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        refreshLibQueueCache();
        java.util.ArrayList<String> q50 = new java.util.ArrayList<String>(libQueueCache);
        q50.remove(path);
        q50.add(0, path);
        java.util.Set<String> keep50 = new java.util.HashSet<String>();
        keep50.add(path);
        saveLibQueue(q50, keep50, true);
        updateTotal();
        String sd50 = libSayadawMap.get(t.file.getName());
        String suffix50 = (sd50 != null && sd50.length() > 0) ? " · " + sd50 : "";
        android.widget.Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_next_prefix") + t.title + suffix50, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void showLibQueueMenu(final int shownPos) {
        if (shownPos < 0 || shownPos >= libDisplayCount()) return;
        Fx.tap(DownloadedActivity.this);
        final Entry t = libEntryAtDisplay(shownPos);
        if (t == null) {
            healLibQueueOnly();
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        final String path = t.file.getAbsolutePath();
        // v6.53: this row's shareable identity — the library mirror
        // of the chooser's v6.52 single-talk share and the drawer's
        // trailing share. The library's row menu had no single-file
        // share at all (its long-press restarts the file, and only
        // the 2+-linked shown set could be shared, v6.46), so a
        // listener opening the ⋮ menu found queue, delete, mark,
        // play and shown-set verbs but no way to share the file
        // itself. Unlike the chooser's unconditional offer, this
        // one is link-gated: a file's original link comes only
        // from the dlMap reverse lookup by filename (the v6.46
        // rule), and a file with no dlMap entry has no link to
        // share — offering it would mean a title-only share or a
        // guessed URL, both worse than no offer (the v1.47 /
        // stripShareText lesson). The sayadaw, when one was
        // recorded at download time, comes from dlSayadaw for
        // that URL (v5.45); an older download keeps the
        // title-only format, exactly like stripShareText. The
        // offer and the handler below read these same finals,
        // so they can never disagree, and the playing file is
        // included (link-gated only, like the chooser's playing
        // rows): the menu row is the file itself, and the strip
        // share already covers the sounding session.
        final String shareUrl653;
        final String shareSayadaw653;
        {
            String u653 = null;
            String sd653 = null;
            try {
                android.content.SharedPreferences sp653 =
                        getSharedPreferences("dhamma", MODE_PRIVATE);
                org.json.JSONObject map653 =
                        new org.json.JSONObject(sp653.getString("dlMap", "{}"));
                java.util.Iterator<String> keys653 = map653.keys();
                // v8.42: exactly-one match, never the first match —
                // the v8.41 strip-share rule, extended to the
                // library row's own share/favourite/copy verbs.
                // A dual-claimed file's old first-match link let
                // the row share (and copy, and star-toggle) name
                // the WRONG talk; every one of those offers is
                // gated on shareUrl653 != null below, so an
                // ambiguous file now simply shows none of them
                // instead of a wrong one. Zero matches still
                // resolves to null, as before.
                String hit653 = null;
                int matches653 = 0;
                while (keys653.hasNext()) {
                    String k653 = keys653.next();
                    if (t.file.getName().equals(map653.optString(k653, ""))) { hit653 = k653; matches653++; }
                }
                u653 = matches653 == 1 ? hit653 : null;
                if (u653 != null) {
                    org.json.JSONObject sdMap653 =
                            new org.json.JSONObject(sp653.getString("dlSayadaw", "{}"));
                    String n653 = sdMap653.optString(u653, "");
                    if (n653.length() > 0) sd653 = n653;
                }
            } catch (Exception ignored) {}
            shareUrl653 = u653;
            shareSayadaw653 = sd653;
        }
        // v15.46 (slice 1944): this row's sayadaw resolved
        // through the bundled catalog for the "go to
        // sayadaw's talks" verb below — one asset parse per
        // menu open, the same cost the share block above
        // already pays for its reverse lookup. A miss reads
        // as no-go (never a crash, never a dead tap).
        final String[] goCat44 = catalogEntryForSayadaw(shareSayadaw653);
        refreshLibQueueCache();
        final java.util.ArrayList<String> queue = new java.util.ArrayList<String>(libQueueCache);
        boolean playing = path.equals(soundingLibPath()); // v11.24: unbound-window mirror, not bound-only
        final boolean queued = !playing && queue.contains(path);
        java.util.ArrayList<String> items = new java.util.ArrayList<String>();
        // v13.15: key list parallel to items — dialogs dispatch on keys,
        // not on re-evaluated labels (language-proof).
        java.util.ArrayList<String> itemKeys = new java.util.ArrayList<String>();
        if (!playing && !queued) { items.add(Lang.t(DownloadedActivity.this, "menu_play_next_short")); itemKeys.add("menu_play_next_short"); items.add(Lang.t(DownloadedActivity.this, "menu_queue_add")); itemKeys.add("menu_queue_add"); }
        if (!playing) { items.add(Lang.t(DownloadedActivity.this, "menu_queue_from_here")); itemKeys.add("menu_queue_from_here"); }
        // v15.57 (slice 2001): "Play from here" — the row menu's first play verb, right after queue-from-here (same !playing gate): queue this file + every shown file below it AND play the anchor now, so a run starts mid-shelf in one tap. The chooser gained the same verb in v15.45 (slice 1942); the library had only queue-from-here (queue, no playback) and the row tap (play one file, no run). Reuses the 1942 menu_play_from_here key — 0 new Lang keys.
        if (!playing) { items.add(Lang.t(DownloadedActivity.this, "menu_play_from_here")); itemKeys.add("menu_play_from_here"); }
        // v15.46 (slice 1944): "go to sayadaw's talks" —
        // the row menu's first navigation verb: a
        // downloaded talk's sayadaw (shareSayadaw653,
        // recorded at download time) resolved through
        // the bundled catalog opens that sayadaw's Talks
        // list inside the app, so a listener who liked a
        // downloaded talk can reach the full catalogue
        // without going back to Main and searching.
        // Offered on any row whose sayadaw resolves to
        // a page URL — playing or not, the navigation
        // never touches playback — and hidden while the
        // sayadaw is unknown or unlisted (GoSayadaw.canGo).
        if (GoSayadaw.canGo(goCat44)) { items.add(Lang.t(DownloadedActivity.this, "menu_go_sayadaw")); itemKeys.add("menu_go_sayadaw"); }
        // v17.22 cleanup: bulk shown/queued/subset verb rows removed (elderly-first); plain per-talk actions only.
        if (queued) { items.add(Lang.t(DownloadedActivity.this, "menu_queue_remove")); itemKeys.add("menu_queue_remove"); }
        // v6.53: share this one file — ahead of the single-file favourite (v7.90) and copy, like the
        // chooser's v6.52 share and the drawer's trailing share,
        // so the shown-set share above stays the set verb and
        // this one stays the single-file verb. Link-gated only
        // (see the shareUrl653 block above): a file with no
        // dlMap entry simply shows no share entry, never a
        // title-only share and never a guessed link.
        if (shareUrl653 != null) { items.add(Lang.t(DownloadedActivity.this, "dl_menu_share")); itemKeys.add("dl_menu_share"); }
        // v15.59 (slice 2012): "Share at this minute" — the
        // Downloaded library row menu's minute-share verb: the
        // row renders its saved spot ("↺ 12:34", from
        // libResumeMap) but the plain share above carries the
        // bare title, so a friend receiving the share got no
        // minute at all. Same verb the Bookmarks rail has had
        // since v15.55 (slice 1993) and the Favourite-talks rail
        // since slice 2011, through the same
        // BmShare.shareAtMinuteText core (the row's own
        // fmtDlTime rendering in the title slot — fmtDlTime and
        // BmRail.fmtTime are the same M:SS / H:MM:SS shape, so
        // the friend sees exactly the minute the row shows).
        // Gated on the link (shareUrl653 != null, like the text
        // share) + !playing (the sounding file's saved spot is
        // stale — its live position is on the strip; the DlMark
        // rule) + a resume spot (libResumeMap.get(path) != null
        // — the map holds only spots > 5000 ms by construction,
        // so the verb appears exactly when the row shows a spot
        // and never offers a dead verb on a fresh file).
        // Inserted right after the text share, so the share
        // verbs sit together in the order text, minute, file
        // (the 1993/2008/2011 rail order). Library-only, not in
        // RailMenu.keys — the library menu is its own dialog.
        final Integer rp12 = libResumeMap.get(path);
        if (shareUrl653 != null && !playing && rp12 != null) { items.add(Lang.t(DownloadedActivity.this, "dl_menu_share_minute")); itemKeys.add("dl_menu_share_minute"); }
        // v15.48 (slice 1954): share this one FILE itself — right
        // after the v6.53 text share, so the two share verbs sit
        // together: the text share sends the talk's title + link,
        // this one sends the actual downloaded .mp3 through the
        // TalkFileProvider content:// URI. Gated on the file
        // existing on disk, NOT on the dlMap link (the v6.53
        // shareUrl653 gate): the file itself is the shareable
        // thing, so a file with no dlMap entry still shares, and a
        // file deleted between scan and menu simply shows no
        // entry. No narrowed gate, no queue gate — sharing is not
        // a play order. The v6.53 offer above stays byte-identical.
        if (t.file != null && t.file.exists()) { items.add(Lang.t(DownloadedActivity.this, "dl_menu_share_file")); itemKeys.add("dl_menu_share_file"); }
        // v7.90: favourite this one file — the library mirror of the
        // Talks chooser's v7.88 and the Room drawer's v7.89 single-talk
        // verbs, and the last mirror surface those runs flagged: the
        // library's row menu had shown-set star/un-star verbs (v6.42/
        // v6.43, narrowed views only) and the strip star for the
        // sounding file, but no per-row toggle — a listener in the
        // full library who wanted just this file starred had to play
        // it first or star it in the Room/chooser. Offered right
        // after share, like the chooser/drawer dialogs, and gated on
        // the same shareUrl653 final as share/copy (see the v6.53
        // block): a file with no dlMap entry has no source URL, so
        // nothing to star — it simply shows no entry, never a guessed
        // link. The label reads libFavFiles, the same cache the row's
        // own ★ mark renders from, so it can never disagree with the
        // visible mark; the playing file is included, like share and
        // copy beside it: starring is not a play order.
        if (shareUrl653 != null) { items.add(libFavFiles.contains(t.file.getName())
                ? Lang.t(DownloadedActivity.this, "menu_fav_remove")
                : Lang.t(DownloadedActivity.this, "menu_fav_add")); itemKeys.add(libFavFiles.contains(t.file.getName())
                ? "menu_fav_remove"
                : "menu_fav_add"); }
        // v15.47 (slice 1949): mark this one file listened /
        // un-mark it — the library mirror of the v7.90 per-row
        // favourite toggle, and the last mirror surface those runs
        // flagged: the library had shown-set mark/un-mark verbs
        // (v6.44/v6.45, narrowed views only) but no per-row toggle,
        // so a listener who wanted just this file marked had to
        // play it to the end or narrow the library down to it
        // first. Offered right after the star, like the chooser/
        // drawer dialogs, and gated on DlMark.canOffer — the same
        // shareUrl653 final as share/fav/copy, plus !playing (the
        // bulk rule: the sounding file earns its mark by
        // finishing). The label reads libListenedFiles, the same
        // cache the row's own mark renders from, so it can never
        // disagree with the visible mark; a file with no dlMap
        // entry simply shows no entry, never a guessed link.
        if (DlMark.canOffer(shareUrl653, playing)) { String markKey49 = DlMark.labelKey(libListenedFiles.contains(t.file.getName())); items.add(Lang.t(DownloadedActivity.this, markKey49)); itemKeys.add(markKey49); }
        // v15.73 (slice 2097): "Add to playlist" — the library row menu's playlist verb
        // (the Room's showPlaylistAddDialog, v12.65–v12.80, on this screen's menu):
        // a downloaded talk is the listener's own kept copy, so filing it in one of
        // their own lists (morning / bedtime — the seed lists
        // Prefs seeds on first read, premium backlog #2) is the
        // natural flow, and the library was the last list surface
        // with a row menu that lacked the verb (Favourites 2091,
        // New talks 2092, Bookmarks 2093, History 2095, the Room
        // bar 2096 — the sixth live offer). Offered right after
        // the mark toggle, so the collect verbs (favourite, mark,
        // playlist) sit together and the copy link stays last
        // (the v6.56 order); gated on DlPlAdd.canOffer — the same
        // shareUrl653 final as share/fav/copy (the v8.42
        // exactly-one-match rule: a file with no dlMap entry, or
        // a dual-claimed one, shows no entry, never a guessed
        // link). The playing file is included, like share and
        // copy beside it: filing is not a play order.
        // Playlist-add landed in slice 2097.
        if (DlPlAdd.canOffer(shareUrl653)) { items.add(Lang.t(DownloadedActivity.this, "pl_add")); itemKeys.add("pl_add"); }
        // v6.56: copy this one file's link — the library mirror
        // of the chooser's v6.54 and the drawer's v6.55 single-talk
        // copies, and the last mirror surface those runs flagged:
        // the library could share one file (v6.53) and copy a
        // narrowed set's links (v6.49), but a listener who wanted
        // just this file's link pasted elsewhere (a note, another
        // app without the share sheet) had to share it through
        // the sheet and copy from there, or narrow the library
        // to it — which the shown-set copy never offers for a
        // lone file at all. Last in the menu after 'မျှဝေမယ်',
        // so the shown-set copy above stays the set verb and
        // this one stays the single-file verb; link-gated on
        // the same shareUrl653 final as the share entry (see
        // the shareUrl653 block above), so the offer and the
        // handler below can never disagree — a file with no
        // dlMap entry simply shows no copy entry, never a bare
        // title, never a guessed link — and the playing file
        // is included, like the share beside it: a link is not
        // a play order.
        if (shareUrl653 != null) { items.add(Lang.t(DownloadedActivity.this, "dl_menu_copy_link")); itemKeys.add("dl_menu_copy_link"); }
        if (items.isEmpty()) {
            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "file_playing"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] opts = items.toArray(new String[0]);
        final String[] optKeys = itemKeys.toArray(new String[0]);
        final java.util.ArrayList<String> q = queue;
        Fx.answered(new android.app.AlertDialog.Builder(DownloadedActivity.this)
                .setTitle(t.title)
                .setItems(opts, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        // v14.15 (L2, sixth pass slice 16): dead local removed — dispatch is entirely on choiceKey below.
                        final String choiceKey = optKeys[which];
                        String cur = soundingLibPath(); // v11.24: unbound-window mirror, so the v11.12/v11.14 re-checks and every bulk skip see the sounding file even with no bind
                        // v12.00: drop entries the library advance already popped --
                        // the v11.98 Talks-funnel rule, applied to this dialog's
                        // frozen snapshot. The menu copied libQueueCache at open
                        // (:6805), but the 1s tick pops the head on a natural end
                        // (takeLibQueueHead at :3262) while the dialog sits open,
                        // and headset/notification Next does the same through
                        // handleLibNext -- so q can still hold a head the service
                        // already popped and persisted without. Every branch below
                        // falls through to the shared saveLibQueue(q) tail (:10407),
                        // which writes verbatim, so a bulk verb tapped after the
                        // pop resurrected the sounding talk and it replayed after
                        // the next talk. Prune here, at tap time, before any branch
                        // adds anything: an entry absent from the fresh saved read
                        // is gone -- popped, cleared or pruned elsewhere. Runs even
                        // when the fresh read is empty (a cleared/consumed queue
                        // must not resurrect wholesale); the single-path and bulk
                        // adds below all happen after this prune, so they survive
                        // to the tail untouched. Mutates only the in-memory
                        // snapshot, so an early-return branch still persists
                        // nothing. Library entries are bare file paths (no v2
                        // lines), so the fresh set is a plain newline split.
                        try {
                            String savedLib00 = Prefs.savedQueueLib(DownloadedActivity.this);
                            java.util.Set<String> savedLibPaths00 = new java.util.HashSet<String>();
                            if (savedLib00 != null && savedLib00.length() > 0) {
                                for (String p00 : savedLib00.split("\n")) {
                                    if (p00.length() > 0) savedLibPaths00.add(p00);
                                }
                            }
                            for (int i00 = q.size() - 1; i00 >= 0; i00--) {
                                if (!savedLibPaths00.contains(q.get(i00))) q.remove(i00);
                            }
                        } catch (Exception ignored) {}
                        // v12.08: pre-verb snapshot for the funnel keep --
                        // the shared saveLibQueue tail below now drops any
                        // entry absent from the fresh saved read, so the
                        // paths THIS verb adds (single play-next / add,
                        // bulk queue-shown / from-here / next-shown and
                        // their star/new twins) must be passed as the
                        // keep set, or the funnel would drop them as
                        // stale at once (sim1208 L14). Captured AFTER
                        // the v12.00 prune above, so the baseline is
                        // exactly the saved-read entries; the diff at
                        // the tail is the verb's own adds, branch-agnostic
                        // (removes / reorders / no-touch verbs add
                        // nothing, so their keep is empty). Early-return
                        // branches never reach the tail, so nothing is
                        // persisted for them.
                        final java.util.ArrayList<String> preQ08 = new java.util.ArrayList<String>(q);
                        // v8.70: single-file queue toasts name the sayadaw too -- the same
                        // anonymous-title gap the v8.67/v8.69 poll toasts closed: on a
                        // multi-sayadaw shelf a title alone does not say whose talk was
                        // just queued next / appended. Same per-load libSayadawMap, same
                        // title · sayadaw order; unrecorded or ambiguous files keep
                        // today's toast byte-identical, never a guessed name. The bulk
                        // queue toasts below stay count-only (no single title to name).
                        String qSd70 = libSayadawMap.get(t.file.getName());
                        String qSdSuffix70 = (qSd70 != null && qSd70.length() > 0)
                                ? " · " + qSd70 : "";
                        if ("menu_play_next_short".equals(choiceKey)) {
                            // v11.12: tap-time sounding re-check — the row menu's
                            // gate (playing, at build time) excluded the sounding
                            // file, but the dialog can stay open across a library
                            // auto-advance, so this file can BE sounding by tap time.
                            // cur is already read fresh at tap time above for the
                            // other verbs; this verb ignored it. Leave the queue
                            // copy untouched on a hit (the shared save tail below
                            // is skipped by the return, so nothing is persisted).
                            if (path.equals(cur)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            q.remove(path);
                            q.add(0, path);
                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_next_prefix") + t.title + qSdSuffix70, Toast.LENGTH_SHORT).show();
                        } else if ("menu_queue_add".equals(choiceKey)) {
                            // v11.14: tap-time sounding re-check — the mirror of the v11.12
                            // play-next leg above, which this append verb never got: the
                            // offer gate ran at menu-build time (!playing), but the dialog
                            // can sit open across a library auto-advance, and the advance
                            // falls through to list-next when the queue has no live head,
                            // so this very file can BE sounding by tap time. Appending it
                            // then leaves the sounding file in the queue, and after the
                            // next file ends the advance pops it and plays it a second
                            // time. The bulk verbs and play-next already re-read cur at
                            // tap time; this verb now does the same, and a hit toasts
                            // "queue changed" and returns before the shared save tail,
                            // so the queue copy is never persisted.
                            if (path.equals(cur)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (!q.contains(path)) q.add(path);
                            if (path != null) menuMarkFadePath76 = path;
                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "added_to_queue") + ": " + t.title + qSdSuffix70, Toast.LENGTH_SHORT).show();
                        } else if ("menu_queue_from_here".equals(choiceKey)) {
                            int added = 0;
                            // v4.58: iterate display positions through
                            // the mapping, so in queue-only view the
                            // verb reads queue order (already-queued
                            // rows skip, like the full view) instead
                            // of the shelf order underneath it.
                            for (int i = shownPos; i < libDisplayCount(); i++) {
                                Entry de = libEntryAtDisplay(i);
                                if (de == null) continue;
                                String u = de.file.getAbsolutePath();
                                if (u.equals(cur)) continue;
                                if (!q.contains(u)) { q.add(u); added++; }
                            }
                            Toast.makeText(DownloadedActivity.this, added > 0
                                    ? Lang.t(DownloadedActivity.this, "queue_plain_prefix") + added + Lang.t(DownloadedActivity.this, "queue_added_suffix")
                                    : Lang.t(DownloadedActivity.this, "already_in_queue"), Toast.LENGTH_SHORT).show();
                        } else if ("menu_play_from_here".equals(choiceKey)) {
                            // v15.57 (slice 2001): "Play from here" — the row menu's first play verb: queue this file and every shown file below it (the v13.04 range) AND play the anchor now, so a run starts mid-shelf in one tap. The chooser gained the same verb in v15.45 (slice 1942); the library row menu had only queue-from-here (queue, no playback) and the row tap (play one file, no run). The handler mirrors the Talks funnel + the library queue-from-here loop.
                            // v11.12/v11.14 tap-time sounding re-check — the offer gate ran at menu-build time, but the dialog can sit open across a library auto-advance, so this file can BE sounding by tap time. Leave the queue copy untouched on a hit (the shared save tail below is skipped by the return, so nothing is persisted).
                            if (path.equals(cur)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            // v11.65/v13.71 deleted-file guard — a file deleted after the scan must not reach service.play (bound taps only; the unbound pending flush toasts dl_file_gone itself, the row-tap shape).
                            if (service != null && (!t.file.exists() || t.file.length() <= 0)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_file_gone"), Toast.LENGTH_SHORT).show();
                                loadList();
                                return;
                            }
                            // v13.13 tap-time re-resolution — the dialog can sit open across a search/filter rebuild, so the captured shownPos may have moved: rebuild the display path list fresh (the v4.58 mapping, so queue-only view reads queue order) and resolve the anchor by path, never by position. The pure pick skips nulls, already-queued paths and the sounding file.
                            java.util.ArrayList<String> dispPaths01 = new java.util.ArrayList<String>();
                            for (int i01 = 0; i01 < libDisplayCount(); i01++) {
                                Entry de01 = libEntryAtDisplay(i01);
                                dispPaths01.add(de01 == null ? null : de01.file.getAbsolutePath());
                            }
                            java.util.Set<String> queuedPaths01 = new java.util.HashSet<String>(q);
                            java.util.List<Integer> picked01 = DlPlayFromHere.pick(dispPaths01, path, queuedPaths01, cur);
                            int start01 = DlPlayFromHere.anchorIndex(dispPaths01, path);
                            boolean wasQueued01 = queuedPaths01.contains(path);
                            int preAnchorIdx01 = wasQueued01 ? q.indexOf(path) : -1;
                            int added01 = 0;
                            if (start01 < 0) {
                                // Anchor filtered out while the dialog sat open: play it alone, never a stale range (the v13.04 fallback shape, adapted — the library never leaves a directly-played file in the hand queue, the v4.57 rule, so the fallback queues nothing and toasts nothing; the play + glide below is the feedback). The trim below still applies when the anchor was already queued.
                            } else for (Integer dpBox01 : picked01) {
                                int dp01 = dpBox01.intValue();
                                Entry de01 = libEntryAtDisplay(dp01);
                                if (de01 == null) continue;
                                String u01 = de01.file.getAbsolutePath();
                                // The anchor itself is never queued — it plays directly below (the row-tap v4.57 rule: a file that plays directly is not left in the hand queue, or the advance would replay it once it is no longer sounding — takeLibQueueHead skips a sounding file but pops it on a later advance).
                                if (u01.equals(path)) continue;
                                if (q.contains(u01)) continue;
                                q.add(u01);
                                added01++;
                            }
                            // Row-tap trim (v4.57) on the working copy: a queued anchor drops the queue ahead of it INCLUDING itself — the run starts at the anchor, so entries after it are the run's up-next and the newly appended below-anchor files follow them. Measured before the appends above (the appends land at the end, past the trim range). A fresh anchor leaves the old queue untouched (the v4.57 fresh-file rule).
                            if (preAnchorIdx01 >= 0) {
                                for (int ti01 = preAnchorIdx01; ti01 >= 0; ti01--) q.remove(ti01);
                            }
                            // The count toast belongs to the run that was actually queued — the filtered-out fallback queued nothing, so it toasts nothing (the play below is its feedback); a queued anchor with nothing new below still reports already_in_queue, the Talks shape (it WAS queued at tap time; the trim above moved it to playing).
                            if (start01 >= 0) {
                                Toast.makeText(DownloadedActivity.this, added01 > 0
                                        ? Lang.t(DownloadedActivity.this, "queue_plain_prefix") + added01 + Lang.t(DownloadedActivity.this, "queue_added_suffix")
                                        : Lang.t(DownloadedActivity.this, "already_in_queue"), Toast.LENGTH_SHORT).show();
                            }
                            // Play the anchor in place, at its saved spot (the row-tap shape, v1.90) — the shared save tail below persists the run; the glide is the visible feedback that the run starts here. Before the bind, queue the tap like a row tap (pendingDlRestart false — a resume, not a restart, the v1.62 shape) and still fall through to the tail, so the queue persists.
                            if (service == null) {
                                pendingDlPath = path;
                                pendingDlTitle = t.title;
                                pendingDlRestart = false;
                            } else {
                                saveLastLibrary(path, t.title);
                                clearLibTrail13();
                                service.play(path, t.title, savedPosForFile(path));
                                if (adapter != null) adapter.notifyDataSetChanged();
                                glideToDlPath(path);
                            }
                        } else if ("menu_go_sayadaw".equals(choiceKey)) {
                            // v15.46 (slice 1944): go to the
                            // sayadaw's talks — the row menu's
                            // first navigation verb (see the
                            // offer above): re-resolve the
                            // catalog entry fresh at tap time
                            // (the dialog can sit open; one
                            // asset parse, and the offer and
                            // the tap can never disagree),
                            // then open this sayadaw's Talks
                            // list inside the app with Main's
                            // own intent extras (name/group/
                            // url/photo). A failed re-read
                            // toasts no_sayadaw_page — the
                            // "no original-site page link"
                            // words — and opens nothing.
                            String[] cat44 = catalogEntryForSayadaw(shareSayadaw653);
                            if (!GoSayadaw.canGo(cat44)) {
                                android.widget.Toast.makeText(DownloadedActivity.this,
                                        Lang.t(DownloadedActivity.this, "no_sayadaw_page"),
                                        android.widget.Toast.LENGTH_SHORT).show();
                            } else {
                                android.content.Intent gi44 = new android.content.Intent(DownloadedActivity.this, TalksActivity.class);
                                gi44.putExtra("name", shareSayadaw653);
                                gi44.putExtra("group", GoSayadaw.group(cat44));
                                gi44.putExtra("url", GoSayadaw.page(cat44));
                                gi44.putExtra("photo", GoSayadaw.photo(cat44));
                                Fx.tap(DownloadedActivity.this);
                                Fx.go(DownloadedActivity.this, gi44);
                            }
                        } else if ("menu_queue_remove".equals(choiceKey)) {
                            q.remove(path);
                            // v7.85: a menu remove of the HELD file consumes the
                            // armed pick-up/drop move — the drop handler's
                            // stale-arm toast used to be the only cleanup, so
                            // the ✋ mark lingered after the file had already
                            // left the queue. A remove of any other row
                            // leaves the arm alone (the held file is
                            // still queued, so a drop stays meaningful).
                            if (path.equals(moveHeldPath)) {
                                moveHeldPath = null;
                                if (adapter != null) adapter.notifyDataSetChanged();
                            }
                            if (path != null) menuMarkFadePath76 = path;
                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "removed_from_queue"), Toast.LENGTH_SHORT).show();
                        } else if ("dl_menu_share".equals(choiceKey)) {
                            // v6.53: share this one file — the
                            // stripShareText format for this row's
                            // own file (sayadaw when recorded, else
                            // title-only; original dhammadownload.com
                            // link from the dlMap reverse lookup;
                            // dhammadownload.com credit) with the
                            // same chooser title as the chooser and
                            // drawer single shares. No pause guard:
                            // the strip share opens a sheet from
                            // this screen with none (v6.46 note),
                            // and this sheet is the same kind. A
                            // share mutates nothing, so the shared
                            // saveLibQueue + updateTotal tail below
                            // is a no-op rewrite, like v6.35.
                            Intent send653 = new Intent(Intent.ACTION_SEND);
                            send653.setType("text/plain");
                            send653.putExtra(Intent.EXTRA_TEXT,
                                    (shareSayadaw653 != null ? shareSayadaw653 + " — " : "")
                                    + (t.title == null ? "" : t.title)
                                    + "\n" + shareUrl653
                                    + Lang.t(DownloadedActivity.this, "share_source"));
                            // v8.55: share chooser — suppress the background-off pause.
                            suppressDlSharePause = true;
                            startActivity(Intent.createChooser(send653, Lang.t(DownloadedActivity.this, "share_talk")));
                        } else if ("dl_menu_share_minute".equals(choiceKey)) {
                            // v15.59 (slice 2012): share at this minute — the minute-share verb (the 1993 Bookmarks-rail shape on the Downloaded library row): the share text is the chooser shape with the row's own "12:34 · title" rendering in the title slot (BmShare.shareAtMinuteText), so the friend sees exactly which minute matters. The link stays the talk's original link (no minute in the URL — the site serves plain .mp3 links, nothing to deep-link into); the minute lives in the text. Chooser title is share_talk, like the plain share. No tap-time re-check: the minute is the row's own captured spot (rp12, > 5000 by the map's construction); the only writer of a non-playing file's spot is that file's own Room session, which cannot start while the modal menu sits open (the sounding file is excluded at offer time), and a stale minute in shared text is harmless. An older download with no recorded sayadaw shares as " — 12:34 · title" — the pinned 1993 core contract, reused verbatim. No pause guard beyond the v8.55 suppressDlSharePause the text share beside it sets.
                            android.content.Intent send12 = new android.content.Intent(android.content.Intent.ACTION_SEND);
                            send12.setType("text/plain");
                            send12.putExtra(android.content.Intent.EXTRA_TEXT, BmShare.shareAtMinuteText(shareSayadaw653, t.title, shareUrl653, rp12.intValue(), Lang.t(DownloadedActivity.this, "share_source")));
                            // v8.55: share chooser — suppress the background-off pause, like the text share beside it.
                            suppressDlSharePause = true;
                            startActivity(android.content.Intent.createChooser(send12, Lang.t(DownloadedActivity.this, "share_talk")));
                        } else if ("dl_menu_share_file".equals(choiceKey)) {
                            // v15.48 (slice 1954): share this one
                            // DOWNLOADED FILE — the v6.53 share above
                            // sends the talk's text (title + original
                            // dhammadownload.com link + credit); a
                            // listener who wanted the actual .mp3 in
                            // another app (a messenger, a file manager,
                            // another player) had no way to send it —
                            // the file sits in Downloads/Dhamma and a
                            // file:// URI is refused on API 24+. The
                            // file crosses as a TalkFileProvider
                            // content:// URI with a one-shot read
                            // grant, type audio/mpeg, same chooser
                            // title as every other share. The URI is
                            // built through the TalkFileShare core
                            // (name only — the core's canonical-path
                            // gate is what keeps a crafted URI inside
                            // Downloads/Dhamma). The offer gate above
                            // checks the file exists; this branch
                            // re-checks at tap time (a file deleted
                            // between menu and tap) and toasts the
                            // existing talk_no_longer_in_list, never a
                            // guessed URI. A share mutates nothing, so
                            // the shared saveLibQueue + updateTotal tail
                            // below is a no-op rewrite, like v6.35.
                            // v8.55: share chooser — suppress the
                            // background-off pause, like the text
                            // share beside it.
                            java.io.File f54 = t.file;
                            String uri54 = (f54 == null || !f54.exists())
                                    ? null : TalkFileShare.uriStringFor(f54.getName());
                            if (uri54 == null) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "talk_no_longer_in_list"), Toast.LENGTH_SHORT).show();
                            } else {
                                Intent send54 = new Intent(Intent.ACTION_SEND);
                                send54.setType("audio/mpeg");
                                send54.putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse(uri54));
                                send54.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                suppressDlSharePause = true;
                                startActivity(Intent.createChooser(send54, Lang.t(DownloadedActivity.this, "share_talk")));
                            }
                        } else if ("menu_fav_add".equals(choiceKey) || "menu_fav_remove".equals(choiceKey)) {
                            // v7.90: toggle this one file's star by its
                            // dlMap source URL (the v6.53 shareUrl653
                            // final), not by the label built above —
                            // if the set changed between the menu
                            // opening and the tap, the toast still
                            // reports the true new state, like the
                            // chooser's v7.88 handler. libFavFiles
                            // moves in step so the row's ★ mark
                            // rebinds at once via the shared tail
                            // below (saveLibQueue notifies) and the
                            // footer ★ count rebinds with it
                            // (updateTotal); a removal in a ★-only
                            // view re-pours the filter first, like
                            // the v6.43 shown-set un-star, so the row
                            // drops at once instead of lingering
                            // without its ★. Neither the queue nor
                            // the shelf order is mutated.
                            boolean added90 = shareUrl653 != null
                                    && Fx.toggleFavTalk(DownloadedActivity.this, shareUrl653);
                            // v10.24: paused-card star sync, single-file menu leg of v10.02/v10.23 —
                            // the old bound-only check compared just the file path, so it missed
                            // two cases: a Room session sounding this same talk (service track is
                            // the stream URL, not the file path) and an unbound activity (flip
                            // before bind completes). Route through refreshCardIfFlipped1023 with
                            // singleton URL + path sets instead: bound path matches either form,
                            // unbound path sends the no-bind ACTION_REFRESH_NOTIFICATION intent
                            // (liveSession guard, never starts a dead service) gated on prefs fresh
                            // at tap time. Gated on shareUrl653 != null: a null URL flips nothing.
                            // refreshNotification is a no-op with no track, and a rebuild with no
                            // star change paints the identical card. No new UI, no toast change.
                            if (shareUrl653 != null) {
                                java.util.Set<String> flippedUrls1024 = new java.util.HashSet<String>();
                                flippedUrls1024.add(shareUrl653);
                                java.util.Set<String> flippedPaths1024 = new java.util.HashSet<String>();
                                flippedPaths1024.add(t.file.getAbsolutePath());
                                refreshCardIfFlipped1023(flippedUrls1024, flippedPaths1024);
                            }
                            if (added90) libFavFiles.add(t.file.getName());
                            else libFavFiles.remove(t.file.getName());
                            if (!added90 && dlFilterMode == 1) applyDlFilter();
                            if (path != null) { menuMarkFadePath76 = path; menuMarkBurstFav41 = Boolean.valueOf(added90); }
                            // v14.76 (slice 1734): adopt the v7.45 tick
                            // snapshots synchronously — the Talks v10.88
                            // rule, restated for the library (see the
                            // loadList adoption): the toggle just
                            // rewrote favTalks in prefs, so the next
                            // tick would read a changed set and rebind
                            // the rows once more, up to a second after
                            // the melt. Adopting here means the tick
                            // snapshots the new state and sees no
                            // change; the played set is adopted too,
                            // unchanged, exactly like loadList.
                            try {
                                android.content.SharedPreferences pp76 =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> fav76 = pp76.getStringSet("favTalks", null);
                                java.util.Set<String> played76 = pp76.getStringSet("playedTalks", null);
                                dlMarkFav45 = fav76 == null
                                        ? new java.util.HashSet<String>()
                                        : new java.util.HashSet<String>(fav76);
                                dlMarkPlayed45 = played76 == null
                                        ? new java.util.HashSet<String>()
                                        : new java.util.HashSet<String>(played76);
                            } catch (Exception ignored) {}
                            android.widget.Toast.makeText(DownloadedActivity.this,
                                    Lang.t(DownloadedActivity.this, added90 ? "fav_added" : "fav_removed"),
                                    android.widget.Toast.LENGTH_SHORT).show();
                        } else if ("dl_menu_mark_one".equals(choiceKey)) {
                            // v15.47 (slice 1949): mark this one file
                            // listened, by its dlMap source URL (the
                            // v6.53 shareUrl653 final, canonicalised
                            // the v14.85 way — a raw add plants an
                            // http twin the row cache misses on the
                            // next loadList, so the mark would
                            // evaporate on reload). The tap-time
                            // sounding re-check (the v11.12/v11.14
                            // rule): the dialog can sit open across
                            // an auto-advance, so this file can BE
                            // sounding by tap time — it earns its
                            // mark by finishing, never by this verb.
                            // libListenedFiles grows in step so the
                            // row rebinds with its mark at once,
                            // and applyDlFilter re-pours before the
                            // toast, so an unlistened-only view
                            // drops the marked row at once (and the
                            // new-talk dot clears with it — the
                            // 1923 gate needs !rowListened). Neither
                            // the queue, the shelf order nor any
                            // saved resume position is mutated. The
                            // toast is the verb (the 1946 idiom);
                            // an already-marked tap toasts
                            // already_listened, never a false count.
                            if (path.equals(cur)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            DlMark.Result marked49 = null;
                            try {
                                android.content.SharedPreferences sp49 =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> cur49 = sp49.getStringSet("playedTalks", new java.util.HashSet<String>());
                                marked49 = DlMark.mark(cur49, SiteHttp.identityUrl(shareUrl653));
                                sp49.edit().putStringSet("playedTalks", marked49.set).apply();
                            } catch (Exception ignored) {}
                            if (marked49 != null && marked49.changed) libListenedFiles.add(t.file.getName());
                            applyDlFilter();
                            if (path != null) menuMarkFadePath76 = path;
                            // v14.76 (slice 1734): adopt the v7.45 tick
                            // snapshots synchronously — the mark just
                            // rewrote playedTalks in prefs, so the
                            // next tick would read a changed set and
                            // rebind the rows once more, up to a
                            // second after the melt. Adopting here
                            // means the tick snapshots the new state
                            // and sees no change.
                            try {
                                android.content.SharedPreferences pp49 =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> played49 = pp49.getStringSet("playedTalks", null);
                                dlMarkPlayed45 = played49 == null
                                        ? new java.util.HashSet<String>()
                                        : new java.util.HashSet<String>(played49);
                            } catch (Exception ignored) {}
                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, (marked49 != null && marked49.changed) ? "dl_menu_mark_one" : "already_listened"), Toast.LENGTH_SHORT).show();
                        } else if ("dl_menu_unmark_one".equals(choiceKey)) {
                            // v15.47 (slice 1949): un-mark this one
                            // file listened — the mark leg's mirror:
                            // the same shareUrl653 final, the same
                            // tap-time sounding re-check (a sounding
                            // file keeps its mark while it plays),
                            // and the v14.85 both-forms removal, so
                            // a legacy http twin banked by the old
                            // raw verb goes too. libListenedFiles
                            // drops in step so the row rebinds
                            // without its mark at once, and
                            // applyDlFilter re-pours before the
                            // toast, so the row returns to an
                            // unlistened-only view at once. Neither
                            // the queue, the shelf order nor any
                            // saved resume position is mutated. The
                            // toast is the verb (the 1946 idiom); a
                            // not-marked tap toasts
                            // nothing_to_unmark, never a false count.
                            if (path.equals(cur)) {
                                Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "queue_changed"), Toast.LENGTH_SHORT).show();
                                return;
                            }
                            DlMark.Result unmarked49 = null;
                            try {
                                android.content.SharedPreferences sp49 =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> cur49 = sp49.getStringSet("playedTalks", new java.util.HashSet<String>());
                                unmarked49 = DlMark.unmark(cur49, SiteHttp.identityUrl(shareUrl653), shareUrl653);
                                sp49.edit().putStringSet("playedTalks", unmarked49.set).apply();
                            } catch (Exception ignored) {}
                            if (unmarked49 != null && unmarked49.changed) libListenedFiles.remove(t.file.getName());
                            applyDlFilter();
                            if (path != null) menuMarkFadePath76 = path;
                            try {
                                android.content.SharedPreferences pp49 =
                                        getSharedPreferences("dhamma", MODE_PRIVATE);
                                java.util.Set<String> played49 = pp49.getStringSet("playedTalks", null);
                                dlMarkPlayed45 = played49 == null
                                        ? new java.util.HashSet<String>()
                                        : new java.util.HashSet<String>(played49);
                            } catch (Exception ignored) {}
                            Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, (unmarked49 != null && unmarked49.changed) ? "dl_menu_unmark_one" : "nothing_to_unmark"), Toast.LENGTH_SHORT).show();
                        } else if ("pl_add".equals(choiceKey)) {
                            // v15.73 (slice 2097): file this one
                            // downloaded talk in one of the
                            // listener's own lists — the row menu's
                            // playlist verb (addToPlaylistDl below,
                            // the Room's showPlaylistAddDialog
                            // v12.65–v12.80 flow mirrored, not
                            // copied: tap-time re-resolve through
                            // the dlMap reverse lookup, the
                            // dlSayadaw owner, the choose-list +
                            // new-list dialogs). Filing mutates
                            // nothing on this screen, so the shared
                            // saveLibQueue + updateTotal tail below
                            // is a no-op rewrite, like v6.53.
                            // No pause guard (no sheet is left to
                            // return from); the sounding row keeps
                            // it (filing never touches playback).
                            addToPlaylistDl(t);
                        } else if ("dl_menu_copy_link".equals(choiceKey)) {
                            // v6.56: copy this one file's own
                            // original link — shareUrl653 verbatim
                            // (the dlMap reverse lookup, never a
                            // bare title, never a guessed link),
                            // with no title and no credit line,
                            // like the chooser's v6.54 and the
                            // drawer's v6.55 single copies: a
                            // clipboard link pastes cleanly into
                            // a note or another app. No pause
                            // guard (no sheet is left to return
                            // from), and the toast names the file
                            // since Android's own clipboard
                            // notice may not show the content.
                            // A copy mutates nothing, so the
                            // shared saveLibQueue + updateTotal
                            // tail below is a no-op rewrite,
                            // like v6.53.
                            try {
                                android.content.ClipboardManager cm656 =
                                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                if (cm656 != null && shareUrl653 != null)
                                    cm656.setPrimaryClip(android.content.ClipData.newPlainText(
                                            Lang.t(DownloadedActivity.this, "clip_talk"), shareUrl653));
                                Toast.makeText(DownloadedActivity.this,
                                        Lang.t(DownloadedActivity.this, "link_copied_prefix") + t.title,
                                        Toast.LENGTH_SHORT).show();
                            } catch (Exception ignored) {}
                        }
                        java.util.Set<String> addedKeep08 = new java.util.HashSet<String>();
                        for (String p08 : q) if (!preQ08.contains(p08)) addedKeep08.add(p08);
                        saveLibQueue(q, addedKeep08, true);
                        // v4.66: a queue built from this menu used to
                        // leave the footer stale until the next
                        // loadList — the same class v4.65 fixed on
                        // the chooser header — so the footer rebinds
                        // here, with the fresh cache, at once.
                        updateTotal();
                        // v14.76 (slice 1734): melt the row this menu
                        // just marked — the field is set only by the
                        // favourite-toggle, mark-toggle and single-file queue
                        // add/remove branches above, and the helper
                        // consumes it once, so every other verb is a
                        // no-op here. The posted fade runs after the
                        // shared tail's rebind, on the row's new mark.
                        fadeMenuMarkedDlRow();
                    }
                }));
    }

    // v15.73 (slice 2097): the dlMap reverse lookup for the
    // playlist verb — the file's stream URL by its name, with
    // the v8.42 exactly-one-match rule (the menu-open shareUrl653
    // block's shape, as a tap-time helper): one claimant names
    // the URL; zero claimants (never downloaded through the app,
    // or the entry dropped) or two (a dual-claimed file) name
    // nothing, never a guessed link. Returns "" on a miss so
    // DlPlAdd.canOffer refuses the tap, like histStreamUrlFor
    // on History (the 2095 shape).
    private String dlStreamUrlFor(String fileName) {
        if (fileName == null || fileName.length() == 0) return "";
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONObject map =
                    new org.json.JSONObject(sp.getString("dlMap", "{}"));
            java.util.Iterator<String> keys = map.keys();
            String hit = null;
            int matches = 0;
            while (keys.hasNext()) {
                String k = keys.next();
                if (fileName.equals(map.optString(k, ""))) { hit = k; matches++; }
            }
            return matches == 1 ? hit : "";
        } catch (Exception ignored) { return ""; }
    }

    // v15.73 (slice 2097): "Add to playlist" — the row menu's
    // playlist verb (the Room's showPlaylistAddDialog, v12.65–
    // v12.80, on this screen's menu; the Room's dialog has no
    // entry point of its own on this screen — the library menu
    // mirrors its flow, it does not call the dialog):
    // re-resolve the row to its stream URL at tap time
    // (dlStreamUrlFor — the offer and the tap can never
    // disagree), toast talk_no_longer_in_list when the file
    // no longer resolves (the share-file precedent on this
    // screen), take the owner from the download-time record
    // (Prefs.sayadawForTalk, "lib" — the dlSayadaw record the
    // offer reads, so there is no second source to heal from:
    // the v12.78 lesson is satisfied at the source, and no
    // catalog check rides here because the banked name IS the
    // record the other screens heal toward), then offer the
    // listener's lists (Prefs.playlistNames — the seed lists
    // are there from the first read) plus a "new list" row
    // (pl_new, last). A tap files the talk through
    // Prefs.playlistAdd and toasts the v12.80 result
    // (DlPlAdd.toastKey: added / already there / full /
    // could-not-create); the new-list row opens the name
    // dialog. An add mutates no download, queue or resume
    // state; no pause guard (no sheet is left to return
    // from); the sounding row keeps it (filing never touches
    // playback). The filed unit is the TALK, not the file
    // (the 2084 adjudication, extended): the playlist store
    // carries url / sayadaw / title and no minute, so a filed
    // talk plays from its saved spot like every other
    // playlist item — the file's own saved spot stays a
    // library-screen concept.
    private void addToPlaylistDl(final Entry t) {
        if (t == null || t.file == null) return;
        final String streamUrl = dlStreamUrlFor(t.file.getName());
        if (!DlPlAdd.canOffer(streamUrl)) {
            android.widget.Toast.makeText(DownloadedActivity.this,
                    Lang.t(DownloadedActivity.this, "talk_no_longer_in_list"),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String sd97 = Prefs.sayadawForTalk(this, "lib", streamUrl, "");
        final String title97 = t.title != null ? t.title : "";
        final String sdF97 = sd97;
        final java.util.List<String> names97 = Prefs.playlistNames(this);
        final String[] items97 = new String[names97.size() + 1];
        // v16.47 (slice 2787, D2): chooser rows name their consequence -- "\u2713 Morning \u00B7 12": the per-list talk count (always shown, the Playlist lists row's "0 talks" rule) and a \u2713 prefix when this talk is already in that list, so no tap is spent earning the pl_exists toast. Membership is playlistAdd's exact identity test in its exact order (migrate, streamUrlFor, playlistSameTalkPure over playlistItems), so the \u2713 can never disagree with that toast; the tap still files by names97.get(which) -- ordering and toasts unchanged.
        Prefs.migrateLegacyHttpRows66(this);
        final String stream2787 = Prefs.streamUrlFor(this, streamUrl);
        for (int i97 = 0; i97 < names97.size(); i97++) {
            java.util.List<QueueEntry> held2787 = Prefs.playlistItems(this, names97.get(i97));
            boolean in2787 = false;
            for (QueueEntry q2787 : held2787)
                if (Prefs.playlistSameTalkPure(q2787.url, stream2787)) { in2787 = true; break; }
            items97[i97] = ChooserPlAdd.rowLabel2787(names97.get(i97), held2787.size(), in2787);
        }
        items97[names97.size()] = Lang.t(this, "pl_new");
        Fx.answered(new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "pl_choose"))
                .setItems(items97, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        if (DlPlAdd.isNewRow(which, names97.size())) {
                            showNewPlaylistDl(streamUrl, title97, sdF97);
                            return;
                        }
                        int r97 = Prefs.playlistAdd(DownloadedActivity.this,
                                names97.get(which), streamUrl, sdF97, title97);
                        android.widget.Toast.makeText(DownloadedActivity.this,
                                Lang.t(DownloadedActivity.this, DlPlAdd.toastKey(r97)),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    // v15.73 (slice 2097): the "new list" dialog for the
    // playlist verb — the Room's showNewPlaylistDialog
    // (v12.80), on this screen: a name field (pl_name_hint),
    // a Create button (pl_create) and a cancel (btn_no_clear);
    // an empty name re-prompts with the hint toast; the name
    // caps at 40 chars (PLAYLIST_MAX_NAME); create is a
    // no-op for an existing name, so a repeat name just adds
    // to that list; at the 20-list cap a genuinely new name
    // toasts pl_limit (DlPlAdd.limitToastKey), any other
    // create failure pl_no_create — neither falls through to
    // the add (the v12.80 leg). The add toasts the same
    // v12.80 result as the choose dialog.
    private void showNewPlaylistDl(final String url, final String title, final String sd) {
        final android.widget.EditText et97 = new android.widget.EditText(this);
        et97.setHint(Lang.t(this, "pl_name_hint"));
        et97.setSingleLine(true);
        // v16.60 (slice 2912, D3): the name field takes
        // the title's own 24dp dialog inset (the platform
        // custom panel pads nothing, so the bare field
        // touched the dialog edges) and the search
        // fields' font step (14/16/20).
        int f97 = Prefs.fontSize(this);
        et97.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                f97 == 0 ? 14 : (f97 == 1 ? 16 : 20));
        float d97 = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout wrap97 =
                new android.widget.FrameLayout(this);
        wrap97.setPadding((int) (24 * d97), (int) (8 * d97),
                (int) (24 * d97), (int) (4 * d97));
        wrap97.addView(et97);
        Fx.answered(new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "pl_new"))
                .setView(wrap97)
                .setPositiveButton(Lang.t(this, "pl_create"),
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        String name97 = et97.getText().toString().trim();
                        if (name97.length() == 0) {
                            android.widget.Toast.makeText(DownloadedActivity.this,
                                    Lang.t(DownloadedActivity.this, "pl_name_hint"),
                                    android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (name97.length() > 40) name97 = name97.substring(0, 40);
                        boolean created97 = Prefs.playlistCreate(DownloadedActivity.this, name97);
                        java.util.List<String> held97 = Prefs.playlistNames(DownloadedActivity.this);
                        String limit97 = DlPlAdd.limitToastKey(created97,
                                held97.contains(name97), held97.size());
                        if (limit97 != null) {
                            android.widget.Toast.makeText(DownloadedActivity.this,
                                    Lang.t(DownloadedActivity.this, limit97),
                                    android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        int r97 = Prefs.playlistAdd(DownloadedActivity.this, name97, url, sd, title);
                        android.widget.Toast.makeText(DownloadedActivity.this,
                                Lang.t(DownloadedActivity.this, DlPlAdd.toastKey(r97)),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(Lang.t(this, "btn_no_clear"), null));
    }

// v16.08 (slice 2321): the Downloaded row gains its remaining time — the row already names its resume spot (v5.35) and its total length (v13.99, durText99); this appends the time still to go (" · 29:41 left", remaining = total length − resume spot) over the SAME bind, resolved from the caches already in scope (durMs99 from libDurMap, resumeMs from libResumeMap) and formatted by the EXISTING static fmtDlTime (the resume hint's own formatter, mm:ss / h:mm:ss — the 2312 precedent, so no new formatter and no new Lang key); hidden-when-0, an unknown total, a spot at or below 5s, or a remaining <= 0 keeps exactly today's text, never a guessed time, never "· 0:00", never "left" with no number; never the playing row (its live clock overwrites this line while it plays, the hairline's own gate); one paint site (getView's size.setText, beside the total + resume hint); the 2301 footer total, the 2308 Play-new total, the 2312 Continue remaining and the 2319 Play-all total stay untouched.
    private String qTotalRemainSuf2321(long remMs99) {
        if (remMs99 > 0) return " · " + fmtDlTime((int) remMs99) + " left";
        return "";
    }

    // v16.10 (slice 2337): the Downloaded row gains its "% listened" — the row already paints the listened fraction on the gold hairline (v13.97, slice 1092) and names the time left (v16.08 slice 2321); this appends the same fraction as a number (" · 47%") over the SAME bind, computed from the hairline's own hairFrac (clamped 0.03–1, the hairline's own gate: never the playing row, spot > 5s, known total), so the text and the bar can never disagree; hidden-when-0 (no fraction, unknown total, or a spot at or below 5s keeps exactly today's text — never " · 0%"); one paint site (getView's size setText, beside the remaining suffix); the 2321 remaining, the 2301 footer total, the 2308 Play-new total, the 2312 Continue remaining and the 2319 Play-all total stay untouched.
    private String qTotalPctSuf2337(float frac) {
        if (frac > 0f) return " · " + Math.round(frac * 100) + "%";
        return "";
    }

    // v16.55 (slice 2861, D2): the footer Up Next line names
    // the next file's own length -- Room's lines carry it
    // (upNextDurSuf2386, v16.12) after the marks, before the
    // queue totals, but this mirror named title + sayadaw
    // + marks + totals only. Same shape over libDurMap
    // (its two legs fold in at build time, so one get
    // suffices -- the qTotDur2301 idiom), formatted by
    // fmtDlTime, the line's own clock. Hidden when
    // unknown: an unbanked file keeps today's line
    // byte-identical, never "· 0:00".
    private String upNextDurSuf2861(String path) {
        if (path == null) return "";
        Integer d2861 = libDurMap == null ? null : libDurMap.get(path);
        if (d2861 == null || d2861.intValue() <= 0) return "";
        return " · " + fmtDlTime(d2861.intValue());
    }

// v16.09 (slice 2327): the Downloaded footer's Up Next line carries the shown list's remaining time too (" · 2h 15m left") — the same population as the 2301 total (the SHOWN list — libDisplayCount / libEntryAtDisplay), remaining = total − resume spot per entry, summed with the 2301 single-get idiom (libDurMap.get(path), null/<=0 skipped; libResumeMap.get(path), a spot <= 5000ms counts as unstarted and contributes its full duration, the 2320–2323 row rule); unknown duration skipped, a remaining <= 0 contributes 0; hidden unless 0 < remaining < total — when nothing was started the total already says the whole length, and when nothing is left there is nothing to say, never "· 0:00", never "left" with no number; one paint site (the Up Next line's setText, beside qTotSuf2301); the 2301 footer total, the 2308 Play-new total, the 2312 Continue remaining and the 2319 Play-all total stay untouched.
    private String qTotalRemainSuf2327(long remMs27, long totMs27) {
        if (remMs27 > 0 && remMs27 < totMs27) return " · " + qTotalFmtDur2301(remMs27 / 1000) + " left";
        return "";
    }

    private class DlAdapter extends BaseAdapter {
        @Override public int getCount() {
            // v4.58: queue-only self-heal, mirroring the chooser's
            // getCount — any path that emptied the queue drops the
            // view on the next layout/notify instead of leaving an
            // empty list behind.
            healLibQueueOnly();
            return libDisplayCount();
        }
        @Override public Object getItem(int p) { return libEntryAtDisplay(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) {
                v = LayoutInflater.from(DownloadedActivity.this)
                        .inflate(R.layout.row_downloaded, parent, false);
                Fx.press(v); // v2.08: press feedback on library rows
            }
            // v2.92: final row handle for the delete fade-out below —
            // getView's v is reassigned in the null branch, so it
            // cannot be captured by the delete dialog's listener.
            final View rowView = v;
            // v3.48: premium recycled-row squash hygiene, completing
            // the delivered v3.47 fix — Main grid, Talks list and
            // Room drawer all cancel a stale row animator on rebind,
            // but this library adapter never got it: its v3.40
            // branch only clears the pour view Animation, leaving
            // the v2.08 press squash (a ViewPropertyAnimator scale,
            // 0.96 on DOWN, spring-back to 1 over 180ms on UP/CANCEL)
            // untouched. A library row recycled mid-spring-back
            // (finger lifts into a fling inside that 180ms window)
            // used to carry a transient scale onto the new file:
            // the new row appeared slightly squashed or overshooting
            // past 1, then sprang to 1 on content that was never
            // pressed. A rebind now cancels any stale row animator
            // and restores scale 1. This never breaks the squash
            // itself: Fx.press re-arms only on touch events, which
            // arrive after bind, never during it; the entrance pour
            // below is a view Animation this cancel does not touch;
            // the delete fade is an ObjectAnimator on alpha, a
            // different channel this cancel cannot stop, and the
            // dialog blocks input while it runs so no rebind can
            // land mid-fade anyway; the pulse lives on the state
            // icon child, not the row; the delete morph lives on
            // the button child. Visual only; the bind below is
            // untouched.
            v.animate().cancel();
            Fx.cancelPress(v); // v3.90: press squash is an ObjectAnimator now — the cancel above cannot stop it.
            v.setScaleX(1f);
            v.setScaleY(1f);
            // v15.47 (slice 1950): a rebind landing mid-swipe must
            // not snap the dragged card home — the swipe owns its
            // card's translationX until the settle ends, and the
            // settle clears the swipe fields itself. Every other
            // row (including a recycled mid-swipe view rebound to
            // a new file) resets to 0 here, so a stale offset can
            // never leak onto the next file.
            android.view.View swipeCard50 = v.findViewById(R.id.cardInner);
            if (swipeCard50 != null && v != dlSwipeRow50) swipeCard50.setTranslationX(0f);
            // v14.49 (slice 1706): row-alpha hygiene, the Talks chooser v14.47 mirror — the sounding-row fade above runs on the row view itself, so a rebind landing mid-fade (tick percent rebind, return theme-dip swap, user filter/search change) used to cancel the animator and strand the row half-transparent: this getView never touched row alpha (its v3.48 hygiene restores scale only). A rebind now restores alpha 1 with the scale, so a cut-short fade just ends fully visible. The pour (v2.12/v2.57) is a view Animation and the press squash (v2.08/v3.90) is scale-only, so neither reads this property; the listened title dim lives on titleView, untouched; the delete fade is an ObjectAnimator on alpha (a different channel from the ViewPropertyAnimator getView cancels) whose finish already restores 1 before deleting, and a rebind landing inside its 200ms only ever touches a row about to be deleted while the running animator keeps writing its own interpolated alpha each frame, so the fade still ends and the row still deletes.
            v.setAlpha(1f);
            // v4.58: queue-only mapping — a stale queue slot binds
            // nothing rather than crashing on a shelf lookup.
            Entry e = libEntryAtDisplay(pos);
            // v11.73: ...but "binds nothing" returned the recycled view untouched, so a
            // stale slot showed another file's title/size/marks while its delete/menu
            // buttons still captured that other file — the confirm dialog named the file,
            // but the row itself lied. Clear the recycled content and disarm both
            // buttons; the normal bind below re-enables them, and the next tick prune
            // drops the slot.
            if (e == null) {
                android.widget.TextView t73 = v.findViewById(R.id.dlTitle);
                if (t73 != null) t73.setText("");
                android.widget.TextView s73 = v.findViewById(R.id.dlSize);
                if (s73 != null) s73.setText("");
                android.widget.TextView st73 = v.findViewById(R.id.dlState);
                if (st73 != null) st73.setText("");
                android.view.View ph73 = v.findViewById(R.id.dlPhoto);
                if (ph73 != null) ph73.setVisibility(android.view.View.GONE);
                // v17.00 (slice 3177, D5): the photo wrap +
                // EQ badge are row STATE too -- a recycled
                // sounding view rebound to a stale slot
                // must not keep dancing bars on an empty
                // row; the badge clears through the helper
                // so its recorded state follows the paint.
                android.view.View pw73 = v.findViewById(R.id.dlPhotoWrap);
                if (pw73 != null) pw73.setVisibility(android.view.View.GONE);
                Fx.crossfadeEqBadge(v.findViewById(R.id.dlEqBadge), false);
                android.view.View q73 = v.findViewById(R.id.queueMenu);
                if (q73 != null) { q73.setOnClickListener(null); q73.setEnabled(false); }
                android.view.View d73 = v.findViewById(R.id.btnDlDelete);
                if (d73 != null) { d73.setOnClickListener(null); d73.setEnabled(false); }
                // v13.28: the wash + the pour are row STATE, not content — the v11.73
                // clear above left both behind: a recycled held (✋) row rebound to a
                // stale slot kept its gold wash, and a view recycled mid-pour kept its
                // old fade + rise, on an empty row until the next tick prune dropped
                // the slot. Reset both here, exactly like the normal bind below (the
                // v5.78 wash reset, the v3.40 pour hygiene).
                // v13.84 (slice 1076): the card + title alpha are row STATE too — a recycled playing (gold tile) or listened (dimmed) view rebound to a stale slot kept its tile/dim on an empty row until the next tick prune dropped the slot. Reset both here, like the wash + pour above (cachedDlNight: night is declared below, in the normal bind).
                android.view.View card73 = v.findViewById(R.id.cardInner);
                // v15.24 (slice 1787): the clear goes through the same helper — crossfadeCardTile is the card's sole writer now, so the recorded target must follow the paint: a bare setBackgroundResource here would leave the map recording gold while the view shows plain, and the next gold bind would no-op and strand the row plain while sounding.
                if (card73 != null) Fx.crossfadeCardTile(card73, cachedDlNight ? R.drawable.card_bg_night : R.drawable.card_bg);
                // v15.47 (slice 1950): the swipe offset is row
                // STATE too — a recycled mid-swipe view rebound
                // to a stale slot kept its card translated on an
                // empty row until the next tick prune dropped the
                // slot. The live swipe row can never be stale
                // (its entry is on screen), so no guard is needed
                // here, unlike the normal bind above. Labels
                // cleared with the rest of the content.
                if (card73 != null) card73.setTranslationX(0f);
                android.widget.TextView swL73 = v.findViewById(R.id.dlSwipeLeft);
                if (swL73 != null) swL73.setText("");
                android.widget.TextView swR73 = v.findViewById(R.id.dlSwipeRight);
                if (swR73 != null) swR73.setText("");
                // v15.36 (slice 1861): the clear goes through the same helper — crossfadeTitleDim is the title's sole writer now, so the recorded target must follow the paint (see the card clear above, v15.24).
                if (t73 != null) Fx.setTitleDimNow(t73, false);
                // v13.97 (slice 1092): the hairline is row STATE
                // too — a recycled half-heard row rebound to a
                // stale slot kept its gold line on an empty row
                // until the next tick prune dropped the slot.
                android.view.View hair73 = v.findViewById(R.id.hairTrack);
                // v15.25 (slice 1788): the clear goes through the same helper — crossfadeHairline is the track's sole writer now, so the recorded target must follow the paint: a bare setVisibility(GONE) here would leave the map recording shown while the view hides, and the next show bind would no-op and strand the row lineless while half-heard.
                if (hair73 != null) Fx.crossfadeHairline(hair73, false);
                // v16.56 (slice 2874, D5): the held wash clears
                // through the same melt helper, so the recorded
                // target follows the paint and a live melt can
                // never repaint gold over this empty slot.
                Fx.crossfadeHeldWash(v, false);
                v.clearAnimation();
                return v;
            }
            boolean night = cachedDlNight;
            // v5.78: held-row mark + wash for an armed pick-up/
            // drop move — the picked-up file reads ✋ ahead of
            // its ◈ number plus a gold wash below, mirroring
            // the chooser's v5.77 held row, and only while it
            // is still queued: a queue cleared or reordered
            // from another menu drops the mark on the next
            // rebind instead of highlighting a stale row. The
            // wash sits on the row root, so the glass card
            // itself is untouched.
            // v16.56 (slice 2874, D5): the wash melts in/out
            // through Fx.crossfadeHeldWash (the drawer motion
            // since v15.29) instead of snapping; a recycled row
            // melts to its own state, so the wash never leaks
            // onto the next file.
            boolean held = moveHeldPath != null
                    && moveHeldPath.equals(e.file.getAbsolutePath())
                    && libQueueCache.contains(e.file.getAbsolutePath());
            Fx.crossfadeHeldWash(v, held);
            // v13.38: DlAdapter D6 — every view bound in getView is
            // now null-guarded (same M9/F5 class as Main v13.32,
            // Settings v13.34, Talks v13.36, Downloaded onCreate
            // v13.37): a renamed or missing row id leaves its view
            // unbound instead of failing the whole list bind. All
            // seven ids exist in row_downloaded.xml today, so no
            // live behaviour changes; card / photo / queueMenu /
            // delete styling and the stale-slot clear were already
            // guarded and are untouched. The pulse block is guarded
            // at its two branches (a null state with a stale pulse
            // view used to reach state.animate() in the else-if).
            TextView title = v.findViewById(R.id.dlTitle);
            // v4.90: the playing row finally says so in its title
            // — the Talks chooser's v4.89 mirror. The state icon
            // already flipped ▶/⏸ and pulsed (v1.87/v2.25), but
            // the title itself read exactly like every other
            // row, so a listener browsing the shelf could not
            // spot the file the strip is naming without reading
            // the small icon. The sounding file (live lib
            // session, libRowPlayingPath from the preview
            // refresh) now carries "▶ " ahead of its title in
            // header gold; it never also carries a ◈ mark
            // (v4.57 rule, kept — the playing file is never
            // queued). Mark only: tap still re-opens the Room,
            // and a recycled row rebinds both text and colour
            // here so neither leaks. The 1s tick's v1.47
            // track/playing rebind moves the mark at once on
            // auto-advance or strip Next while browsing.
            // v11.15: an ended file is not playing — same v4.29
            // class as the Main grid mark: the shelf row kept its
            // ▶ + gold after an autoplay-off end (the library
            // tick rebinds on the playing flip, so the stale mark
            // re-appeared within a second of the end), and the
            // v11.08 ✓ suppression kept the finished file from
            // showing finished. The queue-preview/upcoming
            // machinery above is untouched: only this row mark
            // (and its ✓ suppression) follows the ended state.
            boolean rowPlaying = !AudioService.liveEnded
                    && libRowPlayingPath != null
                    && e.file.getAbsolutePath().equals(libRowPlayingPath);
            // v13.84 (slice 1076): one listened boolean for the ✓ mark and the dim below, so the two can never disagree about which rows count as listened — the chooser's v13.83 discipline, same gate (played, never the playing row).
            boolean rowListened = !rowPlaying && libListenedFiles.contains(e.file.getName());
            // v5.82: the hand-queue position mark skips the file
            // now playing — the footer (v5.81), strips (v5.80)
            // and card (v5.43) already count waiting files only,
            // but this mark numbered the raw libQueueCache, so a
            // service-restart play still saved in the queue pushed
            // every later mark one too high, and the playing file
            // itself wrongly carried a ◈ mark (the v4.57 comment's
            // "never in the queue" holds for Next/tap trims, not
            // for a restart play). libRowPlayingPath is this
            // bind's own playing identity (the ▶ row), so a
            // normal play (already popped) changes nothing, and
            // the playing row shows no mark in any view;
            // queue-only view keeps the raw number, matching the
            // Room drawer and chooser queue-only rows.
            String libQMark = "";
            int lqpos = libQueueCache.indexOf(e.file.getAbsolutePath());
            if (lqpos >= 0 && !rowPlaying) {
                int shown = lqpos + 1;
                if (!libQueueOnly && libRowPlayingPath != null && libRowPlayingPath.length() > 0) {
                    int playPos = libQueueCache.indexOf(libRowPlayingPath);
                    if (playPos >= 0 && playPos < lqpos) shown--;
                }
                libQMark = "◈" + shown + " ";
            }
            // v4.24: the row title carries the Room drawer's own
            // marks — ★ for a favourite talk, ✓ for a fully
            // listened one — so the offline shelf reads the same
            // way the queue does. Cache-built per load (above), so
            // a rebind costs two set lookups, never JSON or disk.
            // v11.08: the playing row never carries ✓ — the Room
            // drawer and Talks chooser playing rows suppress it
            // (v4.89/v11.07: a sounding talk's live position is
            // on the strip, not a finished mark), but this shelf
            // row kept it, so a replayed finished file read as
            // both playing and finished at once. ★ stays, like
            // both mirrors; the 1s tick already rebinds on a
            // track change, so the mark moves with the ▶.
            // v15.42 (slice 1923): newly-downloaded dot — the
            // 1920 Talks gate in file-identity form: a file
            // that landed since the last Downloaded visit wears
            // a ● before its title until it is started (a saved
            // resume spot in libResumeMap) or finished
            // (rowListened); never on the playing row, whose ▶
            // already owns its emphasis. Title-coloured like
            // every other mark (v14.16 idiom — no colour
            // interpolation, no label fade).
            String newMark42 = (!rowPlaying && !rowListened
                    && libResumeMap.get(e.file.getAbsolutePath()) == null
                    && dlNewFiles != null && dlNewFiles.contains(e.file.getAbsolutePath())) ? "● " : "";
            // v16.56 (slice 2870, D1): the search-match highlight
            // -- the matched query substring inside the title
            // turns gold (Fx.highlightQueryIn, v16.13), as Main
            // results and Talks rows already do; Downloaded was
            // the last search surface whose rows never showed
            // why they matched. Only the title region is
            // spanned: the prefix marks are measured from the
            // same concatenation, so the span can never swallow
            // a mark. Empty dlQuery returns today's text
            // exactly; a recycled row rebinds its spans on
            // every bind. String.valueOf keeps the old
            // null-title rendering ("null").
            // v17.12 (slice 3237, D2): the bookmark count,
            // after the listened tick and before the new
            // dot -- the Talks row order. Per-load cache
            // lookup by filename, hidden when 0.
            Integer bmN3237 = libBmCount3237.get(e.file.getName());
            String bmMark3237 = "";
            // v17.13 (slice 3242, D2): the playlist list
            // count, after the bookmark count and before
            // the new dot -- the Talks row order. Per-load
            // cache lookup by filename, hidden when 0.
            Integer plN3242 = libPlCount3242.get(e.file.getName());
            String plMark3242 = "";
            String prefix2870 = Fx.soundingRowMark(rowPlaying, AudioService.liveTrackError, service != null && service.isBuffering() && !service.isHoldPaused() ? Lang.t(DownloadedActivity.this, "notif_state_buffering") : "", "\u25B6")
                    + (libFavFiles.contains(e.file.getName()) ? "★ " : "")
                    + (rowListened ? "✓ " : "")
                    + bmMark3237
                    + plMark3242
                    + newMark42
                    // v4.57: hand-queue position mark, the Talks
                    // chooser's ◈N (v4.48) mirrored here — the
                    // playing file never shows one (v5.82: the
                    // suppression is explicit now, since a
                    // service-restart play can still sit saved in
                    // the queue even though Next/tap trims it).
                    + (held ? "✋ " : "")
                    + libQMark;
            String title2870 = String.valueOf(e.title);
            if (title != null) title.setText(Fx.highlightQueryIn(prefix2870 + title2870, prefix2870.length(), prefix2870.length() + title2870.length(), dlQuery));
            // v15.30 (slice 1820): the sounding-row title colour melts on the flip instead of snapping — the last snap in the sounding-row transition (card v15.24, hairline v15.25, clock v15.26): the 1s tick rebinds exactly when a track changes, and getView swapped the title colour in one frame (bare setTextColor), so an auto-advance flashed the gold name in or out while the card beside it crossfades. Fx.crossfadeTextColor (v14.34 helper: 250ms ValueAnimator.ofArgb, recorded target, no-op when unchanged) owns the colour from here. The v14.16 settled decision does NOT bar this — its reason was that fading the whole label to ease a 2-char mark would flash the row; here no label is faded, only the text colour is interpolated (alpha stays 1, text unchanged), so the row cannot flash — the same distinction v14.34 drew for the sleep text and v14.62 for the nav tint. The ▶ prefix + title text stay instant; the listened dim (alpha, below) is untouched.
            if (title != null) Fx.crossfadeTextColor(title, rowPlaying
                    ? android.graphics.Color.parseColor("#C9A227")
                    : (night ? android.graphics.Color.parseColor("#FFF6E0")
                    : android.graphics.Color.parseColor("#3B2314")));
            // v13.84 (slice 1076): listened rows sit dimmer — the Room drawer's v4.12 Spotify pattern, now on the library too (the chooser got it in v13.83): a ✓ file's title reads at 0.6 alpha so the next unheard file stands out at a glance. Set on every bind (1.0f otherwise) so a recycled row rebinds its alpha here and a dim can never leak onto the next file; the playing row is never dimmed — its gold tile owns its emphasis.
            // v15.36 (slice 1861): the dim melts through
            // Fx.crossfadeTitleDim instead of snapping (see Fx).
            if (title != null) Fx.crossfadeTitleDim(title, rowListened);
            // v1.99: the row background never followed night mode — the layout pins it to white @color/card, while the title above is set white at night, so night titles were invisible on their own white cards (same class as the v1.98 header fix, which never reached the rows). Same card drawables as the main grid's rows.
            android.view.View card = v.findViewById(R.id.cardInner);
            // v13.84 (slice 1076): the playing row is a raised gold card — the Talks chooser's v13.83 tile, now on the library too. The sounding file used to read only as gold text + ▶, which vanished in a long shelf; now its whole card turns gold (dl_row_playing.xml: drawer gold, library 24dp geometry, theme-independent like the chooser's tile). Set on every bind so a recycled row can never keep a stale gold card; the held-row wash on the row root above is untouched and stacks harmlessly.
            // v15.24 (slice 1787): the sounding card crossfades instead of snapping — the drawer's v14.32 fix, as on the chooser above: the Library 1s tick rebinds on a track change, and getView swapped the gold card in one frame, so an auto-advance flashed the tile while the strip and clock melt beside it. Fx.crossfadeCardTile (v14.31 helper) owns the card from here; the ▶ prefix + title text stay instant per the v14.16 settled decision (its colour melts, v15.30).
            if (card != null) Fx.crossfadeCardTile(card, rowPlaying
                    ? R.drawable.dl_row_playing
                    : (night ? R.drawable.card_bg_night : R.drawable.card_bg));
            // v15.47 (slice 1950): the swipe underlay labels — the
            // words the gold underlay shows as the card travels:
            // queue-next on the left (revealed by a right drag),
            // mark/un-mark on the right (revealed by a left drag,
            // flipping with the row's own listened state, the same
            // cache the check renders from). Painted on every bind
            // so a recycled row can never keep the previous file's
            // verb; the labels are invisible at rest (the opaque
            // card covers them) and the swipe gates at touch time
            // decide whether a drag ever starts.
            android.widget.TextView swLeft50 = v.findViewById(R.id.dlSwipeLeft);
            if (swLeft50 != null) swLeft50.setText(Lang.t(DownloadedActivity.this, "menu_play_next_short"));
            android.widget.TextView swRight50 = v.findViewById(R.id.dlSwipeRight);
            if (swRight50 != null) swRight50.setText(Lang.t(DownloadedActivity.this, DlSwipe.labelKey(DlSwipe.LEFT, rowListened)));
            int f = cachedDlFont;
            if (title != null) title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 14 : (f == 1 ? 16 : 20));
            double mb = e.len / 1048576.0;
            TextView size = v.findViewById(R.id.dlSize);
            // v1.42: the download date beside the size, so the listener
            // can tell new downloads from old ones at a glance.
            // v4.24: the one file carrying a saved position also says
            // where it resumes ("· 12:34 မှ ဆက်") — the tap already
            // resumed from that spot since v1.90, but the row never
            // said so, so a resumed file read exactly like a fresh
            // one. The playing row's live clock overwrites this line
            // while it plays (v3.93) and the rebind restores it after.
            // v5.35: every half-heard file says where it resumes,
            // not just the one global-spot file — the map above
            // is the per-load cache, so this bind reads no prefs
            // and no JSON. The playing row is NOT excluded here
            // (unlike the Talks/Room title marks): this size line
            // IS where a paused file's position shows, and its
            // live clock overwrites the line while it plays, so
            // the hint only ever reads on a stopped row.
            Integer resumeMs =
                    libResumeMap.get(e.file.getAbsolutePath());
            String resumeHint = resumeMs != null
                    ? " · " + fmtDlTime(resumeMs) + Lang.t(DownloadedActivity.this, "dl_resume_suffix") : "";
            // v13.97 (slice 1092): listened-progress hairline —
            // fraction = resume spot / total duration, from the
            // per-load caches only (never prefs per row). Hidden
            // on the playing row (its live position is on the
            // strip; the cached spot is stale while it plays),
            // when the file was never meaningfully heard (no spot
            // or <= 5s), or when no duration was ever stored for
            // it. Same 3% minimum sliver and 1.0 clamp as the
            // chooser, same weight-split paint, reset on every
            // bind (the stale-slot branch above hides it too).
            float hairFrac = 0f;
            if (!rowPlaying && resumeMs != null && resumeMs.intValue() > 5000) {
                Integer durMs = libDurMap.get(e.file.getAbsolutePath());
                if (durMs != null && durMs.intValue() > 0) {
                    hairFrac = Math.min(1f, (float) resumeMs.intValue() / (float) durMs.intValue());
                    if (hairFrac < 0.03f) hairFrac = 0.03f;
                }
            }
            android.view.View hairTrack = v.findViewById(R.id.hairTrack);
            android.view.View hairFill = v.findViewById(R.id.hairFill);
            android.view.View hairSpace = v.findViewById(R.id.hairSpace);
            // v15.25 (slice 1788): the hairline melts in/out instead of popping — the v14.31 card-crossfade fix, now on the gold line: the Library 1s tick rebinds on a track change, and getView swapped the track in one frame (setVisibility), so an auto-advance flashed the line in/out while the strip melts beside it. Fx.crossfadeHairline (250ms, DecelerateInterpolator, recorded shown state, instant seed on a fresh view) owns the track from here; the fill/space weight split below stays an instant layout update (a progress value, not an appearance change), and the ▶/✓ marks + title dim stay instant per the v14.16 settled decision.
            if (hairTrack != null) Fx.crossfadeHairline(hairTrack, hairFrac > 0f);
            if (hairFrac > 0f && hairFill != null && hairSpace != null) {
                hairFill.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, hairFrac));
                hairSpace.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f - hairFrac));
            }
            String rowSd = libSayadawMap.get(e.file.getName());
            // v6.05: shelf-row portrait — same resolution as the
            // library strip (v6.02): the once-per-process catalog
            // map, so this bind reads no JSON and no prefs per row
            // (the v1.57/v2.03 cost class); a not-yet-cached
            // portrait reads as that sayadaw's own gold initial
            // circle until its download lands, exactly like a grid
            // row, and a file with no recorded sayadaw hides the
            // view instead of showing a guessed face. Visibility
            // is reset on every bind so a recycled row never
            // carries the previous file's face onto a file with
            // no sayadaw, and ImageLoader's own tag/fade hygiene
            // covers a row recycled mid-download.
            android.view.View dlPhoto = v.findViewById(R.id.dlPhoto);
            if (dlPhoto != null) {
                if (rowSd == null) {
                    dlPhoto.setVisibility(android.view.View.GONE);
                } else {
                    dlPhoto.setVisibility(android.view.View.VISIBLE);
                    ImageLoader.load(DownloadedActivity.this,
                            AudioService.stripPhotoUrlForSayadaw(
                                    DownloadedActivity.this, rowSd),
                            rowSd, (CircleImageView) dlPhoto);
                }
            }
            // v17.00 (slice 3177, D5): the sounding shelf
            // row's EQ badge -- the Main card (v15.33) and
            // the five list rows (v16.99) dance three gold
            // bars in a dark pill on the photo's
            // bottom-right corner; this shelf showed
            // sounding only as still marks + the pulsing
            // state glyph. Same rowPlaying boolean as
            // mark/title/card (liveEnded-gated); no
            // recorded sayadaw keeps today's layout (wrap
            // GONE, badge unwired-off). Bars dance only
            // while livePlaying and rest on pause -- the
            // tick's curPlaying/curActive detector
            // rebinds on the flip (v1.47/v1.87).
            android.view.View dlPhotoWrap = v.findViewById(R.id.dlPhotoWrap);
            if (dlPhotoWrap != null) dlPhotoWrap.setVisibility(rowSd == null
                    ? android.view.View.GONE : android.view.View.VISIBLE);
            android.view.View dlEqBadge = v.findViewById(R.id.dlEqBadge);
            Fx.crossfadeEqBadge(dlEqBadge, rowPlaying && rowSd != null);
            com.h2h.dhamma.EqBarsView dlEqBars = v.findViewById(R.id.dlEqBars);
            if (dlEqBars != null) dlEqBars.setPlaying(rowPlaying && AudioService.livePlaying);
            // v12.46: the date is the scan-captured e.mod, completing
            // v11.89 — getView used to re-stat() the file on every
            // bind, so a file whose mtime moved with the same length
            // (identical-bytes re-download, or a touch by another
            // app) showed the NEW date in its OLD sort slot while
            // the playing row's tick line (captured mod) showed the
            // old one — the same file read two dates, and the date
            // contradicted the order. The v4.00 signature is
            // name:length only, so an mtime-only change fires no
            // reload; the captured value is the truth until a real
            // (length-changing) reload re-captures it.
            // v13.99 (slice 1094): talk duration in the sub-line —
            // the stored total length (libDurMap, v13.96) between
            // the date and the resume cue, so the shelf reads like
            // a streaming list. Same map as the hairline above but
            // ungated by the resume spot: a never-heard file still
            // has a known length. Hidden when unknown — never
            // guessed. The line is recomposed fresh on every bind,
            // so a recycled row can never keep the previous file's
            // clock; the playing row's tick line overwrites this
            // line while it plays and the next rebind restores it.
            String durText99 = "";
            Integer durMs99 = libDurMap.get(e.file.getAbsolutePath());
            if (durMs99 != null && durMs99.intValue() > 0)
                durText99 = " · " + fmtDlTime(durMs99.intValue());
            // v16.08 (slice 2321): the remaining time — total length minus the resume spot, the hairline's own gate (!rowPlaying, spot > 5s); unknown total / overrun read 0, so the row keeps today's text.
            long remMs99 = 0;
            String pctSuf2337 = "";
            if (!rowPlaying && resumeMs != null && resumeMs.intValue() > 5000
                    && durMs99 != null && durMs99.intValue() > 0) {
                remMs99 = (long) durMs99.intValue() - resumeMs.intValue();
                if (remMs99 < 0) remMs99 = 0;
            }
            // v16.10 (slice 2337): the "% listened" text — the hairline's own fraction as a number, beside the remaining time.
            pctSuf2337 = qTotalPctSuf2337(hairFrac);
            if (size != null) size.setText((rowSd != null ? rowSd + " · " : "")
                    + String.format("%.1f MB · %s", mb,
                    android.text.format.DateFormat.format("dd/MM/yyyy", e.mod)) + durText99 + resumeHint + qTotalRemainSuf2321(remMs99) + pctSuf2337);
            if (size != null) size.setTextColor(night ? android.graphics.Color.parseColor("#C9BBA3")
                    : android.graphics.Color.parseColor("#7A6A58"));
            // v1.96: the size+date line stayed at a fixed 13sp while
            // the row title followed the font size — on ကြီး the
            // date/size read smaller than the title above it.
            if (size != null) size.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 12 : (f == 1 ? 13 : 16));
            TextView state = v.findViewById(R.id.dlState);
            // v1.87: the row icon used to follow isPlaying() only —
            // the same label lie the Room and the notification card
            // fixed in v1.79: a file still buffering read ▶, but
            // tapping it HELD the incoming file paused. A buffering
            // file that will play is active (⏸); only a held one
            // reads ▶, matching the Room button and the card.
            boolean active = service != null
                    && (service.isPlaying()
                            || (service.isBuffering() && !service.isHoldPaused()))
                    && e.file.getAbsolutePath().equals(service.getCurrentUrl());
            // v15.31 (slice 1825): the state icon flips instead of
            // snapping — see flipDlStateGlyph below. The returned flag
            // drives the pulse block: a flip in flight owns the icon's
            // alpha until its rise ends, so the pulse start waits.
            boolean dlStateFlipped25 = state != null
                    && flipDlStateGlyph(state, e.file.getAbsolutePath(), active);
            // v2.01: the state icon sat at a fixed 22sp while the row
            // title (14/16/20) and size line (12/13/16) beside it
            // followed the font size — oversized on သေး, undersized
            // on ကြီး. Same step shape as the rows, one step up.
            if (state != null) state.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    f == 0 ? 18 : (f == 1 ? 22 : 26));
            // v1.99: the state icon kept its layout maroon at night —
            // near-invisible on the dark card above (same row fix).
            // Gold at night, maroon by day, like the main grid's star.
            if (state != null) state.setTextColor(night ? android.graphics.Color.parseColor("#C9A227")
                    : android.graphics.Color.parseColor("#7A2E1F"));
            // v2.25: playing-row pulse — the library's playing row
            // used to flip ▶/⏸ statically while the Room's playing
            // control breathes (v2.07 glow + v2.20 pulse), so the one
            // other surface showing a live playing state felt dead.
            // The ⏸ icon now breathes 1.00→0.55 on a 900ms reverse
            // loop (same language as the Room glow, text-safe: no
            // scale, so the row never shifts). The 1s poll rebinds
            // only on a playing/active change, so a pause or track
            // change reaches this branch and stops the pulse; a
            // recycled view is caught the same way, since its next
            // bind runs here with a different active flag. A rebind
            // of the still-playing row leaves the running pulse
            // alone instead of restarting it mid-breath.
            if (state != null && active) {
                if (dlPulseView != state) {
                    if (dlPulse != null) dlPulse.cancel();
                    // v3.14: premium library pulse-stop fade, mirroring
                    // the Room drawer's v3.13 fade — the old row's ⏸
                    // icon used to snap back to alpha 1 from wherever
                    // it sat mid-breath (as low as 0.55) the moment
                    // the track changed, a visible pop beside the new
                    // row's smooth pulse start. It now fades back to
                    // 1 over 200ms (decelerate, alpha-only, icon
                    // alone, never the row), so the breath hands over
                    // instead of cutting. A quick A->B->A handover
                    // first cancels any fade still running on the new
                    // pulse icon before the pulse starts (below), so
                    // the fade (ending at 1) never fights the pulse
                    // (1->0.55). A fade running on an icon recycled
                    // to another row simply settles to 1 within
                    // 200ms, which is the resting alpha of every
                    // non-playing icon anyway.
                    // v3.19: same ordering fix as the Room
                    // drawer's handover — clear a running
                    // pulse-start settle BEFORE cancelling the
                    // old icon's animator, or the cancelled
                    // settle's end action fires with its guards
                    // still passing and starts an infinite loop
                    // on the stopped icon, which the new icon's
                    // own settle guard (dlPulse != null) then
                    // refuses to replace.
                    dlPulseSettling = false;
                    if (dlPulseView != null) {
                        dlPulseView.animate().cancel();
                        dlPulseView.animate().alpha(1f).setDuration(200)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    }
                    state.animate().cancel();
                    dlPulseView = state;
                    // v15.31 (slice 1825): a flip in flight owns this
                    // icon's alpha until its rise ends — the rise-end
                    // runnable in flipDlStateGlyph (above) starts the
                    // pulse loop there, so the settle / loop start
                    // below must wait: starting the loop now would
                    // write the same alpha property the dip is
                    // animating. The flag marks the pulse as pending,
                    // so a rebind of the still-playing row
                    // (dlPulseView == state) leaves it alone and a
                    // pause during the flip clears it (the stopping
                    // branch below, via the flip method) before the
                    // rise end can start a loop for a paused row.
                    // A flip never fires on the first sighting of a
                    // path (instant set), so the common fresh-play
                    // path below runs exactly as before.
                    if (!dlStateFlipped25) {
                    // v3.18: premium library pulse-start settle,
                    // mirroring the Room drawer's v3.17 settle — a
                    // quick A->B->A file change leaves the
                    // returning icon mid-stop-fade back to 1 (the
                    // v3.14 fade runs 200ms), and the handover
                    // above cancels that fade and used to start
                    // the pulse loop whose first keyframe is
                    // exactly 1f, so the icon snapped from
                    // wherever the fade had reached straight to 1
                    // in one frame. The icon now settles instead:
                    // if it sits below 1 it glides to 1 over 150ms
                    // (decelerate) and the loop starts from the
                    // settle's end action; an icon already at 1
                    // starts its loop at once as before, so the
                    // common path gains no delay. Guards mirroring
                    // v3.17: a rebind of the still-playing row
                    // while settling does nothing (dlPulseView ==
                    // state), a pause during the settle clears
                    // the flag and still fades the icon softly to
                    // 1, a recycled view or a leave clears the
                    // settling flag with the view, and a second
                    // handover mid-settle cancels the old settle
                    // and either settles or starts the new icon
                    // directly with the flag cleared.
                    if (state.getAlpha() < 0.999f) {
                        dlPulseSettling = true;
                        final android.view.View settleIcon = state;
                        state.animate().alpha(1f).setDuration(150)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .withEndAction(new Runnable() {
                                    @Override public void run() {
                                        if (!dlPulseSettling || dlPulseView != settleIcon || dlPulse != null) return;
                                        dlPulseSettling = false;
                                        dlPulse = android.animation.ObjectAnimator.ofFloat(settleIcon, "alpha", 1f, 0.55f);
                                        dlPulse.setDuration(900);
                                        dlPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                                        dlPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                                        dlPulse.start();
                                    }
                                }).start();
                    } else {
                        dlPulseSettling = false;
                        dlPulse = android.animation.ObjectAnimator.ofFloat(state, "alpha", 1f, 0.55f);
                        dlPulse.setDuration(900);
                        dlPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                        dlPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                        dlPulse.start();
                    }
                    } // v15.31 (slice 1825): end of the no-flip pulse start — a flip in flight defers it to the rise end (see the claim above).
                }
            } else if (state != null && dlPulseView == state) {
                if (dlPulse != null) dlPulse.cancel();
                dlPulse = null;
                dlPulseView = null;
                // v3.18: a pause during a pulse-start settle
                // cancels the settle too (same animator
                // channel) and clears its flag, so the
                // settle's end action never starts a loop
                // for a paused row; the fade below still
                // lands the icon softly at 1.
                dlPulseSettling = false;
                // v3.14: same pulse-stop fade as the track change
                // above — pausing mid-breath used to snap the icon
                // to 1 in one rebind while the Room's play glow
                // (v2.07) and wave ripple (v2.76) both settle softly.
                // Runs once: dlPulseView is null after this, so a
                // later rebind never restarts it, and a quick
                // resume cancels it via the handover guard above.
                state.animate().cancel();
                state.animate().alpha(1f).setDuration(200)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
            // v1.99: the per-row delete button kept its default size
            // while every other action button scaled in v1.98 — same
            // 14/16/18 action-button step as the header buttons.
            // v4.57: per-row queue menu button, mirroring the
            // Talks chooser's ⋮ (v4.47) — the library rows could
            // only play, restart or delete a file, never queue
            // one, so offline queue-building meant no queue at
            // all. Not focusable, so row taps keep working; the
            // delete button and the restart long-press are
            // untouched.
            android.widget.Button qmBtn = v.findViewById(R.id.queueMenu);
            if (qmBtn != null) {
                final int qpos = pos;
                qmBtn.setEnabled(true); // v11.73: re-arm after the stale-slot disarm above.
                Fx.press(qmBtn);
                // v11.93: the ⋮ glyph sat at a fixed 20sp while the
                // ▶/⏸ state icon beside it followed the font size
                // (18/22/26) — same glyph step, so it scales with it.
                qmBtn.setTextSize(
                        android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 18 : (f == 1 ? 22 : 26));
                qmBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View view) {
                        Fx.morph(view);
                        showLibQueueMenu(qpos);
                    }
                });
            }
            android.widget.Button delBtn = v.findViewById(R.id.btnDlDelete);
            if (delBtn != null) {
                delBtn.setEnabled(true); // v11.73: re-arm after the stale-slot disarm above.
                delBtn.setTextSize(
                        android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 14 : (f == 1 ? 16 : 18));
                // v2.00: the per-row delete button kept the default
                // light-theme face at night — a light widget on the
                // dark card above, same class as the header buttons
                // themed just above. Same colours as those buttons.
                delBtn.setBackgroundResource(night ? R.drawable.glass_btn_night : R.drawable.glass_btn);
                delBtn.setTextColor(night
                        ? android.graphics.Color.parseColor("#FFF6E0")
                        : android.graphics.Color.parseColor("#3B2314"));
                // v2.11: the per-row delete button sits inside a row
                // that already squashes (v2.08), but a touch on the
                // button itself never reached the row's listener —
                // give the button its own press feedback.
                Fx.press(delBtn);
            }
            // v2.49: filter-change entrance — rows bound past the
            // guard fade + rise in 45ms steps, the library cascade's
            // own language (v2.12). The guard starts at MAX so the
            // first load is untouched, and only a set-changing search
            // keystroke (v2.49), an order-changing sort tap (v2.54),
            // a confirmed single delete (v2.55), a set-changing
            // real return (v2.57) or a set-changing filter tap
            // (v14.24) resets it (see applyDlFilter), so scrolling,
            // rotations, delete-all and unchanged onResume reloads
            // never re-pour.
            if (pos > lastDlAnimPos) {
                lastDlAnimPos = pos;
                // v15.16 (slice 1779): skip the pour for a row the delete is about to glide — its old display position sits above its new one (identity by path: the ListView recycles views by position). The pour's +24dp rise would start the row 24dp BELOW its old top and fight the glide's park-at-old-top, so the glide owns the motion alone; alpha stays 1 (the row was fully visible before, no fade). Rows above the deleted row (oldPos == pos) and brand-new rows (no old position) pour exactly as before.
                boolean delGlide79 = dlDelGlidePos != null
                        && dlDelGlidePos.containsKey(e.file.getAbsolutePath())
                        && dlDelGlidePos.get(e.file.getAbsolutePath()).intValue() > pos;
                // v15.19 (slice 1782): same skip for a row the live-arrival glide owns — its old display position differs from its new one (identity by file path: the ListView recycles views by position). A landing pushes survivors DOWN (oldPos < pos) and a live removal pulls them UP (oldPos > pos); either way the pour's +24dp rise would start the row 24dp off its old top and fight the glide's park-at-old-top, so the glide owns the motion alone; alpha stays 1 (the row was fully visible before, no fade). Rows that did not move (oldPos == pos) and brand-new rows (no old position) pour exactly as before.
                boolean arrGlide82 = dlArrGlidePos != null
                        && dlArrGlidePos.containsKey(e.file.getAbsolutePath())
                        && dlArrGlidePos.get(e.file.getAbsolutePath()).intValue() != pos;
                // v15.21 (slice 1784): same skip for a row the set-change glide owns — its old display position differs from its new one (identity by file path: the ListView recycles views by position). A narrowing change pulls survivors UP (oldPos > pos) and a widening change pushes them DOWN (oldPos < pos); either way the pour's +24dp rise would start the row 24dp off its old top and fight the glide's park-at-old-top, so the glide owns the motion alone; alpha stays 1 (the row was fully visible before, no fade). Rows that did not move (oldPos == pos) and brand-new rows (no old position) pour exactly as before.
                boolean setGlide84 = dlSetGlidePos != null
                        && dlSetGlidePos.containsKey(e.file.getAbsolutePath())
                        && dlSetGlidePos.get(e.file.getAbsolutePath()).intValue() != pos;
                if (!delGlide79 && !arrGlide82 && !setGlide84) {
                    float dy = 24f * v.getResources().getDisplayMetrics().density;
                    android.view.animation.AnimationSet set = new android.view.animation.AnimationSet(true);
                    android.view.animation.AlphaAnimation fa = new android.view.animation.AlphaAnimation(0f, 1f);
                    fa.setDuration(300);
                    android.view.animation.TranslateAnimation ta = new android.view.animation.TranslateAnimation(0f, 0f, dy, 0f);
                    ta.setDuration(300);
                    set.addAnimation(fa); set.addAnimation(ta);
                    set.setStartOffset(Math.min(pos, 10) * 45);
                    set.setInterpolator(new android.view.animation.DecelerateInterpolator());
                    v.startAnimation(set);
                } else {
                    // v15.19 (slice 1782): a view recycled mid-pour keeps its old fade + rise running — clear it so the glide owns the motion alone (clearAnimation touches view Animations only, never the ObjectAnimator translationY glide, and never the v2.08 press squash). This hardens the v15.16 delete-glide skip the same way the chooser's v15.18 skip already does.
                    v.clearAnimation();
                }
            } else {
                // v3.40: same recycled-row pour hygiene as the Main
                // grid and Talks list — a view recycled mid-pour
                // keeps its old fade + rise running when rebound
                // to a position already past the guard, so the new
                // library row pours late on content that never
                // poured. Clear any stale animation here; settled
                // rows and the row's ViewPropertyAnimator effects
                // (press squash, delete fade) are untouched.
                // Visual only.
                v.clearAnimation();
            }
            // v1.19: delete this downloaded file (confirm first; pause if playing)
            if (delBtn != null) delBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    // v3.02: premium single-delete click beat — the
                    // per-row delete opens a confirm dialog like
                    // delete-all, but only delete-all morphed on
                    // dialog-open (v2.41); this one had only the
                    // press squash (v2.11). Same shared morph beat
                    // before the dialog, so the tap reads as
                    // accepted; the confirm path (v2.92 fade-out,
                    // disable, deletion) is untouched.
                    Fx.morph(view);
                    Fx.answered(new android.app.AlertDialog.Builder(DownloadedActivity.this)
                            .setTitle(Lang.t(DownloadedActivity.this, "del_one_title"))
                            .setMessage(e.title + dlFreedSuffix2790(e.len)) // v16.47 (slice 2790, D5): the single-row confirm names the MB this one file frees beside its title (e.len, the row's own size figure; zero stays silent).
                            .setPositiveButton(Lang.t(DownloadedActivity.this, "del_one_btn"), new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface d, int which) {
                                // v2.92: premium single-row delete fade-out —
                                // the confirmed row used to vanish in the
                                // same frame as the dialog close while
                                // the rows below poured in (v2.55), so
                                // the exit moved in a different rhythm
                                // from the entrance. The row now fades
                                // to 0 over 200ms (decelerate, alpha-only)
                                // and only then is the file removed and
                                // the list refreshed, so the pour follows
                                // the fade. The dialog blocks list input
                                // while open, so the captured rowView
                                // still represents this entry; the
                                // delete button is disabled at once so
                                // a second tap cannot double-delete
                                // mid-fade. The finish path runs once
                                // on end OR cancel (a detach mid-fade
                                // must never swallow the deletion), and
                                // restores alpha to 1 before the refresh
                                // so the recycled view never rebinds
                                // faded for another row. A detached row
                                // (rotation during the dialog) deletes
                                // instantly with no animation.
                                view.setEnabled(false);
                                final Runnable doDelete = new Runnable() {
                                    @Override public void run() {
                                    // v1.56: same stale-track fix as delete-all —
                                    // deleting the playing file ends its session.
                                    // v11.73: unbound-window mirror — with no bind (fresh-open window, or
                                    // service death with no rebind until recreation) the sounding file is
                                    // read via soundingLibPath and stopped with the ACTION_STOP intent,
                                    // the strip stop button's unbound verb. Without it the deleted talk
                                    // kept playing on its open file descriptor.
                                    String sounding73 = soundingLibPath();
                                    if (sounding73.length() > 0 && e.file.getAbsolutePath().equals(sounding73)) {
                                        if (service != null) service.stopAndClear();
                                        else {
                                            android.content.Intent stop73 = new android.content.Intent(DownloadedActivity.this, AudioService.class);
                                            stop73.setAction(AudioService.ACTION_STOP);
                                            startService(stop73);
                                        }
                                    }
                                    // v1.63: same for a queued tap — a deleted
                                    // file must never reach the bind handler.
                                    if (pendingDlPath != null && pendingDlPath.equals(e.file.getAbsolutePath())) {
                                        pendingDlPath = null;
                                        pendingDlTitle = null;
                                        pendingDlRestart = false;
                                    }
                                    if (e.file.delete()) {
                                        // v15.16 (slice 1779): capture the old tops + display positions of the visible rows BEFORE the prune + applyDlFilter below rebind the list — the rank-close glide parks each trailing row at its old top and glides it home, and getView skips the pour for a row the delete is about to glide. Identity-keyed by file path (the ListView recycles views by position, so the view showing a path after the rebind is not necessarily the one that showed it before). Captured here, while shownDl / libQueueCache still hold the OLD list (the entries prune + refreshLibQueueCache below run after), so libEntryAtDisplay maps each visible child exactly as laid out. A row above the deleted one keeps oldPos == pos (shift 0, pours as today); a trailing row has oldPos > pos (glides); a row entering from below was never visible (no old top, pours as today).
                                        final java.util.HashMap<String, Integer> tops79 = new java.util.HashMap<String, Integer>();
                                        dlDelGlidePos = new java.util.HashMap<String, Integer>();
                                        if (dlListView != null) {
                                            int first79 = dlListView.getFirstVisiblePosition();
                                            for (int i79 = 0; i79 < dlListView.getChildCount(); i79++) {
                                                android.view.View ch79 = dlListView.getChildAt(i79);
                                                if (ch79 == null) continue;
                                                Entry e79 = libEntryAtDisplay(first79 + i79);
                                                if (e79 == null) continue;
                                                String p79 = e79.file.getAbsolutePath();
                                                tops79.put(p79, Integer.valueOf(ch79.getTop()));
                                                dlDelGlidePos.put(p79, Integer.valueOf(first79 + i79));
                                            }
                                        }
                                        final java.util.HashMap<String, Integer> pos79 = dlDelGlidePos;
                                        // v1.98: drop this file's map
                                        // entry with it (see prune).
                                        java.util.Set<String> one = new java.util.HashSet<String>();
                                        one.add(e.file.getName());
                                        pruneDlMapForFilenames(one);
                                        // v12.53: remove by path, not by
                                        // object — `e` is the Entry the
                                        // row bound when the dialog
                                        // opened, but any loadList() in
                                        // between (onResume on a Home +
                                        // return while the dialog sat
                                        // open, or the 1s tick when a
                                        // download landed) rebuilds
                                        // `entries` with fresh Entry
                                        // objects, and Entry has no
                                        // equals(), so entries.remove(e)
                                        // was an identity remove that
                                        // silently no-opped: the file
                                        // was gone from disk and the
                                        // toast said deleted, yet the
                                        // row stayed listed (footer
                                        // count one too high; deleting
                                        // the last file never showed
                                        // the empty view). The path is
                                        // unique per file in this
                                        // folder, so it names exactly
                                        // this row; a path already
                                        // pruned by a rescan simply
                                        // matches nothing.
                                        String delPath53 = e.file.getAbsolutePath();
                                        for (int ri53 = entries.size() - 1; ri53 >= 0; ri53--)
                                            if (entries.get(ri53).file.getAbsolutePath().equals(delPath53)) entries.remove(ri53);
                                        // v4.58: a single delete goes
                                        // through applyDlFilter, not
                                        // loadList, so prune the hand
                                        // queue here too — otherwise
                                        // the deleted path would sit
                                        // as a stale queue-only slot
                                        // until the next full load.
                                        refreshLibQueueCache();
                                        // v2.59: a single delete that empties
                                        // the library arms the empty-state
                                        // fade; applyDlFilter below shows
                                        // the empty view (the old direct
                                        // show here would have made it
                                        // appear instantly, before the fade
                                        // could run). A non-emptying delete
                                        // leaves the flag clear, as before.
                                        if (entries.isEmpty()) dlEmptyFade = true;
                                        // v2.56: arm the delete flag BEFORE
                                        // updateTotal so the footer total
                                        // fades with the row pour below;
                                        // applyDlFilter consumes it after.
                                        // v12.37: filter first, footer
                                        // second — updateTotal's Up Next
                                        // line reads shownDl, which still
                                        // held the deleted file here, so
                                        // the footer named a deleted file
                                        // as next until a track change.
                                        // The flag is re-armed for the
                                        // footer fade guard after the
                                        // filter consumes it, then
                                        // cleared, like loadList above.
                                        dlDeleteChange = true; // v2.55: delete-change entrance (see applyDlFilter)
                                        applyDlFilter();
                                        // v15.16 (slice 1779): rank-close glide — the posted runnable runs after the layout the notify above scheduled, so each visible child sits at its NEW top; a trailing row (old top above its new top) is parked at its old top and glides home over 250ms via Fx.glideHomeY (the v15.14 box shape, identity-keyed by path so recycling is irrelevant). Rows above the deleted row have shift 0 and are untouched; a row entering from below has no old top and is untouched (it pours via the v2.55 guard). The glide is an ObjectAnimator, so the getView hygiene's animate().cancel() (ViewPropertyAnimator only) can never kill it, and a tick rebind landing mid-glide just rebinds content under the running glide; the glide always ends at translationY 0, so no reset is needed. The field is cleared only if it still holds this delete's map (a later delete arming its own map first must not be cleared by this post).
                                        if (dlListView != null) dlListView.post(new Runnable() {
                                            @Override public void run() {
                                                if (dlListView == null) {
                                                    if (dlDelGlidePos == pos79) dlDelGlidePos = null;
                                                    return;
                                                }
                                                int first79 = dlListView.getFirstVisiblePosition();
                                                for (int i79 = 0; i79 < dlListView.getChildCount(); i79++) {
                                                    android.view.View ch79 = dlListView.getChildAt(i79);
                                                    if (ch79 == null) continue;
                                                    Entry e79 = libEntryAtDisplay(first79 + i79);
                                                    if (e79 == null) continue;
                                                    Integer old79 = tops79.get(e79.file.getAbsolutePath());
                                                    if (old79 == null) continue;
                                                    float shift79 = old79.intValue() - ch79.getTop();
                                                    if (shift79 > 0) Fx.glideHomeY(ch79, shift79, 250);
                                                }
                                                if (dlDelGlidePos == pos79) dlDelGlidePos = null;
                                            }
                                        });
                                        dlDeleteChange = true;
                                        updateTotal();
                                        dlDeleteChange = false;
                                        // v11.89: adopt the directory signature this delete just made —
                                        // a single delete mutates the shelf without loadList, so the tick
                                        // used to see a changed signature and fire a redundant full rescan
                                        // that re-poured the whole list ~2s after every delete. Delete-all
                                        // is immune (it calls loadList, which adopts it there).
                                        dlDirSig = dlDirSignature();
                                        dlDirPendingSig = null;
                                        dlDirPendingTicks = 0;
                                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "dl_deleted_done"), Toast.LENGTH_SHORT).show();
                                    } else {
                                        view.setEnabled(true); // v2.92: failed delete keeps its row usable
                                        Toast.makeText(DownloadedActivity.this, Lang.t(DownloadedActivity.this, "delete_failed"), Toast.LENGTH_SHORT).show();
                                    }
                                    }
                                };
                                if (rowView.getWindowToken() != null) {
                                    android.animation.ObjectAnimator fade =
                                            android.animation.ObjectAnimator.ofFloat(rowView, "alpha", 0f);
                                    fade.setDuration(200);
                                    fade.setInterpolator(new android.view.animation.DecelerateInterpolator());
                                    fade.addListener(new android.animation.AnimatorListenerAdapter() {
                                        boolean done = false;
                                        void finish() {
                                            if (done) return;
                                            done = true;
                                            rowView.setAlpha(1f);
                                            doDelete.run();
                                        }
                                        @Override public void onAnimationEnd(android.animation.Animator a) { finish(); }
                                        @Override public void onAnimationCancel(android.animation.Animator a) { finish(); }
                                    });
                                    fade.start();
                                } else {
                                    doDelete.run();
                                }
                                }
                            })
                            .setNegativeButton(Lang.t(DownloadedActivity.this, "del_btn_no"), null));
                }
            });
            return v;
        }
    }
}
