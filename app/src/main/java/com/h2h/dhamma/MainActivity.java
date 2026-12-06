package com.h2h.dhamma;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    public static class Sayadaw {
        // v16.10 (slice 2339): the Main grid card gains its talk count — the 2335 crawl baked talk_count into every sayadaws.json entry (total 25,591); the field rides the single loadCatalog construction below, and the group line paints " · N talks" when talks > 0, hidden-when-0 (a null page_url entry has talk_count 0 and shows no suffix, never " · 0 talks"); no layout change, no new Lang key, no speed-row touch.
        String name, group, url, photo;
        int talks;
        Sayadaw(String n, String g, String u, String p, int t) { name = n; group = g; url = u; photo = p; talks = t; }
    }

    private List<Sayadaw> all = new ArrayList<Sayadaw>();
    private List<Sayadaw> shown = new ArrayList<Sayadaw>();
    private SayadawAdapter adapter;
    private String query = "";
    // v15.98 (slice 2249): the search-row buttons are gone on his order — the grid is always the full 4-column photo grid, searchable by text only; the filter state lived here.
    // v2.03: restoring the pre-rotation query into the search box
    // fires the watcher, which used to run applyFilter(true) and
    // re-toast a no-match search on every rotation — the v2.02
    // "rotation stays silent" promise never held, because setText
    // goes through the same watcher as a real keystroke. While
    // this flag is up the watcher filters silently, like the
    // onCreate/rotation applyFilter() call already does.
    private boolean restoringSearch = false;
    // v2.02: the query whose no-match toast already fired — a
    // no-match toast must fire once per query, not on every
    // keystroke while the grid stays empty.
    private String lastEmptyToastQuery = null;
    // v2.07: grid entrance guard, same model as the Talks rows —
    // only positions never seen before animate in.
    private int lastGridAnimPos = -1;
    // v15.36 (slice 1853): Main grid rank-close glide state —
    // the chooser (v15.18) / Library (v15.21) shape transposed
    // to the 4-column grid: sayadaw name -> old (left, top) of
    // each visible card, armed by a search/filter set change
    // and cleared by the posted glide runnable; a newer set
    // change re-arms it first (identity guard, the v15.18
    // shape). Null while no glide is armed.
    private java.util.Map<String, int[]> gridSetGlideTops = null;
    // v15.37 (slice 1877): Main grid favourite-burst state — the
    // 1844 Room idiom, now on the home screen: the grid's
    // favourite toggle (whole-card long-press, the only
    // per-sayadaw favourite entry on Main — the cards carry no
    // star) showed only a toast + morph, so the like never moved
    // where the finger was. The burst view is created once,
    // lazily, and rides on the content FrameLayout above the
    // grid — never on the card, so a filter rebind below can
    // never recycle it away mid-pop. Generation guards a
    // re-burst landing mid-flight.
    private android.widget.TextView mainFavBurstView;
    private int mainFavBurstGen = 0;
    // v2.48: snapshot of the last filtered grid, so a search that
    // actually changes the results can re-pour them (below) while
    // a keystroke that changes nothing never replays the cascade.
    private String lastShownKey = "";
    // v15.33 (slice 1835): the empty-search view (see refreshNoResults) — the view itself plus the text key of the last shown line, so the fav-aware text is only re-set when it changes and a steady no-match query never rebinds the line.
    private android.widget.TextView noResultsText;
    private String lastNoResultsKey = null;
    // v16.11 (slice 2353): the global talk search results — today Main search matches sayadaw name + group only (applyFilter), and TalkIndex.search (v15.62) has zero callers; while a query is active and the index returns hits, these hold the hit list and its ListView inside the grid's own FrameLayout (the grid goes GONE, never a new permanent Main rail — Nov 25 cleanup: Main = title + search + grid + strip + nav only). Each hit is a TalkIndex.Entry (talk title + sayadaw name + identity URL); tap jumps to that talk through TalksActivity's existing autoUrl extra, which auto-opens the Room for it after the chooser loads (no new TalksActivity mechanism — autoUrl is the shipped jump-to-talk path). The note line is the TalkIndex.indexedSayadaws honesty note ("indexed N of M"); the sizes follow the font-size setting (the search field's 14/16/20 idiom).
    private android.widget.ListView talkResultsList2353;
    private java.util.List<TalkIndex.Entry> talkHits2353 = new java.util.ArrayList<TalkIndex.Entry>();
    private android.widget.TextView talkNote2353;
    private android.widget.BaseAdapter talkResultsAdapter2353;
    private float talkTitleSp2353 = 16f;
    private float talkSubSp2353 = 13f;
    // v16.47 (slice 2789, D4): the global-search row snapshots -- favourite talks, listened talks and banked durations, copied once per refresh that shows hits (never read per row bind, the v1.59 rule). Membership is by canonical identity URL: TalkIndex stores identity URLs, favTalks/playedTalks hold canonical https after the v13.66 migration, and the duration store writes identity twins at bank time. An unknown duration stays absent -- the sub-line never guesses a length.
    private java.util.Set<String> talkFavSet2789 = new java.util.HashSet<String>();
    private java.util.Set<String> talkPlayedSet2789 = new java.util.HashSet<String>();
    private java.util.Map<String, Integer> talkDurCache2789 = new java.util.HashMap<String, Integer>();
    // v17.01 (slice 3182): the search row's remaining
    // state snapshots -- downloaded hits, resume spots
    // and the sounding identities, copied on the same
    // per-refresh read as the three above (never per
    // row bind). Shapes are the Bookmarks ones verbatim
    // (bmDlSetNow gate, bmPosCacheNow parse,
    // refreshBookmarksPlayingMarks identities), so the
    // search row can never disagree with a list row
    // about the same talk.
    private java.util.Set<String> talkDlSet3182 = new java.util.HashSet<String>();
    private java.util.Map<String, Integer> talkPosCache3182 = new java.util.HashMap<String, Integer>();
    private String talkPlayingUrl3182 = "";
    private String talkPlayingLibUrl3182 = "";
    // v17.03 (slice 3192, D1): the search row's cover
    // snapshot -- sayadaw name to catalog photo, copied
    // on the same per-refresh read as the snapshots
    // above (never a catalog scan per row bind); a name
    // the catalog no longer holds stays absent and the
    // row paints the initials fallback, the sister
    // screens' rule.
    private java.util.Map<String, String> talkPhotoMap3192 = new java.util.HashMap<String, String>();
    // v17.17 (slice 3262, D4): the search row's bookmark/
    // playlist count snapshots -- copied on the same
    // per-refresh read as the snapshots above (never per
    // row bind), identity-keyed like the Talks caches.
    private java.util.Map<String, Integer> talkBmCount3262 = new java.util.HashMap<String, Integer>();
    private java.util.Map<String, Integer> talkPlCount3262 = new java.util.HashMap<String, Integer>();
    private Set<String> favs = new HashSet<String>();
    // v15.98 (slice 2254): the jump button is gone on his order.
    // v15.98 (slice 2253): the recent searches are gone on his order.
    // v15.98 (slice 2252): the shuffle row is gone on his order.
    // v15.98 (slice 2251): the shelf + fav-new row are gone on his order.
    // v15.98 (slice 2250): the five rows between the shelf and the grid are gone on his order.
    private View rootView;
    private TextView titleText;
    private Button themeToggle;
    private EditText searchField;
    private GridView gridView;
    // v16.13 (slice 2400, D4): pull-to-refresh on Main — the one gesture every streaming app has, which this grid never offered (zero pull-refresh widgets in the tree, and none is available: the manual build links android.jar only, no support libraries). A custom at-top drag: the grid follows the finger down with resistance, the gold spinner (activity_main.xml, first child of the grid frame, GONE at rest so it can never peek through the card gaps) is revealed at the top, and releasing past the threshold runs the EXISTING reload — all.clear() + loadCatalog() + applyFilter(false) — never a second fetch path; a reload already in flight is a no-op, not a second reload. Silent pass (allowToast false): no pour reset, no scroll-to-top, no toast, no empty-state change — the query in the field is kept and the shown set is rebuilt from the re-read catalog.
    private android.widget.ProgressBar pullSpinner2400;
    private boolean pullRefreshing2400 = false;
    private boolean pullDragging2400 = false;
    private float pullStartY2400 = 0f;
    private float pullOffset2400 = 0f;
    private int pullThreshold2400 = 0;
    private int pullMax2400 = 0;
    private int pullSlop2400 = 0;
    // v2.03: row-bind cache — getView used to read SharedPreferences
    // (isNight + three size lookups, each a fontSize() call) for
    // every row on every scroll bind. applyThemeAndFont() already
    // runs on create and on return and rebinds, so cache here;
    // defaults are the normal-font values, corrected by that call.
    private boolean cachedNight = false;
    private float cachedNameSize = 11, cachedGroupSize = 10;
    // v3.84: cached UI language for the return dip (see onResume) —
    // null until applyThemeAndFont first runs, so a first onResume
    // can never dip on it.
    private String cachedLang = null;
    // v3.97: Main return-glide anchor — the live session's sayadaw
    // when Main was last left (null until Main has ever paused, so
    // a cold start never glides). Read from Prefs only, never a
    // service bind: Main deliberately never binds (v1.81), and the
    // nav Player button already reads lastName/lastKind this way.
    private String mainReturnAnchorName = null;
    // v3.99: sounding-card pulse state — the running animator + the
    // name view it breathes on, so a recycled view never keeps
    // another sayadaw's breath (same one-pulse model as the library
    // row v2.25 / Room sheet v2.27). v11.78: the sayadaw-name field
    // is gone — it was written, never read; identity is by view.
    private android.animation.ObjectAnimator mainPulse = null;
    private android.view.View mainPulseView = null;
    // v15.32 (slice 1831): the pulse-start settle flag — see
    // startMainPulseOn below (the Room v3.17 shape).
    private boolean mainPulseSettling = false;
    private android.os.Handler mainPulseHandler = new android.os.Handler();
    private Runnable mainPulseTick = null;
    // v11.15: ended state the grid rows were last bound against —
    // the tick never rebinds the grid, so without this the v11.15
    // mark gate above would only correct on a scroll/return
    // rebind while Main sat on top through the end.
    private boolean mainGridEnded = false;
    // v12.38: sounding sayadaw the grid rows were last bound
    // against (null = no mark) — the v11.15 twin for the
    // stop/switch class: the tick rebinds only on the ended
    // flip, so a stop (liveSession false, liveEnded stays
    // false) or a switch to another sayadaw (lastName moves,
    // liveEnded stays false) left the bind-time "▶ " + gold
    // mark stale while Main sat on top — the pulse moved or
    // cleared on the tick, but the mark disagreed with it
    // until a scroll/rebind or return, the exact disagreement
    // the v5.44 comment says cannot happen. Seeded at the
    // applyThemeAndFont rebind below, so a live session on
    // return costs no extra tick rebind; steady ticks never
    // touch it (the sounding name is unchanged).
    private String mainGridSounding = null;
    // v14.05 (slice 1100): failed state the grid rows were last bound
    // against — the v11.15/v12.38 twin for the failure class: a stream
    // failing (same sayadaw, liveTrackError flipped) would otherwise
    // leave the ▶ on the failed card until the next rebind, while the
    // strip already said ⚠.
    private boolean mainGridFailed = false;
    private boolean mainGridBuffering = false;
    // v15.33 (slice 1838): playing state the grid rows were last
    // bound against — the v12.38/v14.05 twin for the play/pause
    // class: a pause or resume while Main sits on top flips
    // livePlaying with no sounding-name / failed / buffering
    // change, so the tick never rebound and the EQ badge's dance
    // would keep dancing through a pause (or rest through a
    // resume) until the next flip. Tracked beside the other
    // tick trackers; steady ticks never touch the grid.
    private boolean mainGridPlaying = false;
    // v16.13 (slice 2401, D5): the title the grid rows were last bound against (null = no card shows one) — the v12.38/v14.05/v15.33 twin for the title class: a talk can change under the same sayadaw (auto-advance), which moves no sounding name / ended / error / buffering / playing flag, so the tick never rebound and the card's title would go stale until the next scroll. Tracked beside the other tick trackers; steady ticks never touch the grid.
    private String mainGridTitle2401 = null;
    // v15.41 (slice 1921): Main-grid new-talk dot — the pageUrls
    // whose card wears a ● before the name: sayadaws with new
    // talks since the last visit that nobody started or
    // finished (TalkListCache new-set, gated by hasUnseenNew).
    // Recomputed by refreshGridNewDots() immediately before
    // every grid rebind, so getView reads it in O(1) and does
    // no prefs work per card (v1.57/v5.69 one-parse rule).
    private java.util.Set<String> gridNewSayadawUrls = new java.util.HashSet<String>();
    // v16.12 (slice 2385, D3): the unseen-new counts the v15.41 dot
    // hides — sayadaw pageUrl -> number of new talks nobody started
    // or finished (the hasUnseenNew gate, counted). Same lifecycle
    // as the dot set: recomputed by refreshGridNewDots() in the
    // same computeNewDotUrls pass, entry present exactly when the
    // dot is present, absent means hidden (0 or unknown — never a
    // guessed count).
    private java.util.Map<String, Integer> gridNewCount2385 = new java.util.HashMap<String, Integer>();
    // v16.11 (slice 2360, C5): Main-grid listened-progress fractions — sayadaw pageUrl -> fraction of its talks listened (0..1, never below the 0.03 sliver, never present when 0 or unknown). Recomputed by refreshGridNewDots() beside the dot set, so getView reads it in O(1) and does no prefs/cache work per card (v1.57/v5.69 one-parse rule). Absent from the map means hidden: an unvisited sayadaw has no cached talk list, so its fraction is unknown — never a guessed bar.
    private java.util.Map<String, Float> gridListenedFrac2360 = new java.util.HashMap<String, Float>();
    // v16.12 (slice 2384, D2): the heard integers the C5 pass counts
    // then discards — sayadaw pageUrl -> talks heard (played ∪
    // resumeKeys>5s, the same gate as the fraction). Same lifecycle
    // as the fraction map: recomputed by refreshGridNewDots(), entry
    // present exactly when the fraction entry is present, absent
    // means hidden (0 or unknown — never a guessed count).
    private java.util.Map<String, Integer> gridHeardCount2384 = new java.util.HashMap<String, Integer>();
    // v16.46 (slice 2778, D3): starred-talk counts for the grid
    // card's group line — sayadaw pageUrl -> talks of his in
    // favTalks (identity-URL membership, the Talks header fc
    // loop's exact test), counted in the same
    // computeGridListenedFrac2360 pass that counts heard. Same
    // lifecycle as the heard map: recomputed by
    // refreshGridNewDots(), absent means hidden (0, unvisited,
    // or unknown — never a guessed count). Text on the existing
    // group line, NOT the banned favStar badge: no new view.
    private java.util.Map<String, Integer> gridStarredCount2778 = new java.util.HashMap<String, Integer>();
    // v16.51 (slice 2824, D3): downloaded-talk counts for the
    // grid card's group line -- sayadaw pageUrl -> talks of his
    // saved offline (dlMap filename present in Downloads/Dhamma,
    // length > 0, not an in-progress job: the Talks header
    // isTalkDownloaded honesty gate), counted in the same
    // computeGridListenedFrac2360 pass that counts heard and
    // starred. Same lifecycle as the starred map: recomputed by
    // refreshGridNewDots(), absent means hidden (0, unvisited,
    // or unknown -- never a guessed count). Text on the
    // existing group line, no new view.
    private java.util.Map<String, Integer> gridDownloadedCount2824 = new java.util.HashMap<String, Integer>();
    // v17.11 (slice 3232, D1): downloading-talk counts for
    // the grid card's group line -- sayadaw pageUrl -> talks
    // of his still downloading (dlMap filename in the
    // in-progress set), counted in the same
    // computeGridListenedFrac2360 pass that counts
    // downloaded. Same lifecycle: recomputed by
    // refreshGridNewDots(), absent means hidden.
    private java.util.Map<String, Integer> gridDownloadingCount3232 = new java.util.HashMap<String, Integer>();
    // v17.11 (slice 3232, D2): queued-talk counts for the
    // grid card's group line -- sayadaw pageUrl -> waiting
    // talks in his saved hand queue (Prefs.savedQueue +
    // waitingQueueCountPure sounding-skip, the Talks header
    // rule), counted in the same pass; the queue store
    // needs no cached talk list, so an unvisited sayadaw
    // with a queue still counts. Absent means hidden.
    private java.util.Map<String, Integer> gridQueueCount3232 = new java.util.HashMap<String, Integer>();
    // v17.12 (slice 3237, D4): bookmark counts for the
    // grid card's group line -- sayadaw pageUrl -> saved
    // marks on his cached talks (Prefs.
    // bookmarkCountsByIdentity summed over the cached
    // list in the same computeGridListenedFrac2360 pass).
    // Same honesty gate as starred/downloaded: an
    // unvisited sayadaw (no cached list) shows nothing.
    // Absent means hidden.
    private java.util.Map<String, Integer> gridBookmarkCount3237 = new java.util.HashMap<String, Integer>();
    // v17.13 (slice 3242, D4): playlist list-counts for the
    // grid card's group line -- sayadaw pageUrl -> list
    // memberships on his cached talks (Prefs.
    // playlistCountsByIdentity summed over the cached list
    // in the same computeGridListenedFrac2360 pass). Same
    // honesty gate as starred/downloaded: an unvisited
    // sayadaw (no cached list) shows nothing. Absent means
    // hidden.
    private java.util.Map<String, Integer> gridPlaylistCount3242 = new java.util.HashMap<String, Integer>();
    // v4.60: is the mini strip currently showing the resume mode
    // (dead session + saved spot) instead of a live session? The
    // strip's toggle and long-press read it, so a resume tap
    // re-opens the Room instead of toggling a dead service, and
    // a resume long-press clears the saved spot instead of
    // stopping a session that no longer exists. Set on every
    // syncNowStrip pass, never anywhere else.
    private boolean resumeStripMode = false;
    // v6.00: the sayadaw whose portrait the mini strip last showed
    // (null = photo hidden). The strip's 1s tick re-syncs text, but
    // the portrait loads once per sayadaw — re-loading every tick
    // would re-queue the ImageLoader waiter on every second.
    private String stripPhotoName = null;
    // v15.98 (slice 2255): the strip ring is gone on his order.
    // v10.08: download-complete listener for the notification card
    // while Main is foreground — Main leg of the v10.06/v10.07
    // live-sync family. Main's own strip re-syncs every second
    // (syncNowStrip's ⏳ count included), so nothing in-app goes
    // stale here; only the shade/lock-screen card does — its
    // ⬇/⏳ mark rebuilds every 15s while playing, never while
    // paused, so a download landing for a PAUSED sounding talk
    // left the card on ⏳ until the next tap. Registered in
    // onResume, unregistered in onPause, Talks v10.07 pattern.
    private android.content.BroadcastReceiver mainDlCompleteReceiver = null;
    private boolean mainDlCompleteRegistered = false;
    private View navBar;
    private View navPlayerItem, navSettingsItem;

    // v10.20: Main prune-drop leg of the v10.06/v10.14/v10.15/v10.16/
    // v10.17/v10.18/v10.19 download-mark sync — Main was the one
    // surface left with a dlQueued-reading strip but NO prune. Its
    // live strip's global " ⏳ N" queries live DownloadManager jobs
    // every tick (v4.27), so it never goes stale; but its resume
    // strip (dead Room session, ↺) calls Fx.stripResumeDownloadMark
    // on every tick, and that helper reads dlQueued raw, so a job
    // that FAILED, was cancelled, or was cleared left its ⏳ on the
    // ↺ strip until some Room/Talks/Library rescan pruned it.
    // Mirrors the Talks v7.77/v10.17 rule, Main-adapted (no talk
    // list): the landed leg is the shared DlLanded definition, and
    // a landed job's DM row is STATUS_SUCCESSFUL, hence not a live
    // row, so its entry drops by the landed leg or the same
    // no-live-job rule.
    // v12.15: the unmapped keep ends here. The v10.20 keep cited
    // "the Talks conservative branch", but Talks abandoned that
    // branch in v11.86 and Room (v11.85) / Library (v12.14)
    // followed: all four enqueue sites record dlMap at-or-before
    // dlQueued (Room recordDownloadFile before addQueuedDownload,
    // Talks recordTalkDownload, Fx stripEnqueueDownload in one
    // edit), so a map-less entry is a legacy remnant or torn
    // write whose job is dead — drop it when none of its filename
    // candidates names a live job, the shared rule. Keeping it
    // left its ⏳ on the resume strip (Fx.stripResumeDownloadMark
    // reads dlQueued raw) until some Room/Talks/Library rescan
    // pruned it, and this screen's own onResume/completion
    // rescans never could. A failed query keeps everything.
    // Returns the dropped URLs (empty when nothing dropped or on
    // any failure); writes back only when something actually dropped.
    private java.util.Set<String> pruneMainQueuedDownloads1020() {
        // v13.68 (audit-1369 F11): dlMap/dlSayadaw/dlQueued read-modify-write - serialize on DlLock.LOCK (see DlLock).
        synchronized (DlLock.LOCK) {
        java.util.Set<String> dropped1020 = new java.util.HashSet<String>();
        try {
            android.content.SharedPreferences sp1020 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONArray arr1020 = new org.json.JSONArray(
                    sp1020.getString("dlQueued", "[]"));
            if (arr1020.length() == 0) return dropped1020;
            java.util.Set<String> queued1020 = new java.util.HashSet<String>();
            for (int i1020 = 0; i1020 < arr1020.length(); i1020++)
                queued1020.add(arr1020.optString(i1020));
            org.json.JSONObject map1020 = new org.json.JSONObject(
                    sp1020.getString("dlMap", "{}"));
            java.util.Set<String> activeSources1020 = new java.util.HashSet<String>();
            java.util.Set<String> activeNames1020 = null;
            try {
                android.app.DownloadManager dm1020 = (android.app.DownloadManager)
                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                // v13.27 (F9): filter in the provider — the status check
                // below stays as a guard.
                android.database.Cursor c1020 = dm1020.query(
                        new android.app.DownloadManager.Query()
                                .setFilterByStatus(android.app.DownloadManager.STATUS_RUNNING
                                        | android.app.DownloadManager.STATUS_PAUSED
                                        | android.app.DownloadManager.STATUS_PENDING));
                activeNames1020 = new java.util.HashSet<String>();
                if (c1020 == null) {
                    // v11.78: a null cursor is a failed query, not an
                    // empty result — fail closed (keep everything),
                    // the v11.76 Talks twin of this prune.
                    activeNames1020 = null;
                } else {
                    try {
                        int uriCol1020 = c1020.getColumnIndex(
                                android.app.DownloadManager.COLUMN_LOCAL_URI);
                        int srcCol1020 = c1020.getColumnIndex(
                                android.app.DownloadManager.COLUMN_URI);
                        int statusCol1020 = c1020.getColumnIndex(
                                android.app.DownloadManager.COLUMN_STATUS);
                        while (c1020.moveToNext()) {
                            int st1020 = statusCol1020 >= 0 ? c1020.getInt(statusCol1020) : -1;
                            if (st1020 >= 0
                                    && st1020 != android.app.DownloadManager.STATUS_RUNNING
                                    && st1020 != android.app.DownloadManager.STATUS_PAUSED
                                    && st1020 != android.app.DownloadManager.STATUS_PENDING) continue;
                            String src1020 = srcCol1020 >= 0 ? c1020.getString(srcCol1020) : null;
                            String uri1020 = uriCol1020 >= 0 ? c1020.getString(uriCol1020) : null;
                            // v13.59 (887 F-NEW-1, F945-3): the DM
                            // source may be the http form of a queued
                            // https URL — check the canonical form
                            // too, or a waiting job is skipped and
                            // its queue entry pruned while live.
                            if (src1020 != null && !queued1020.contains(src1020)
                                    && !queued1020.contains(SiteHttp.identityUrl(src1020))
                                    && (uri1020 == null || !uri1020.contains("Dhamma/"))) continue;
                            if (src1020 == null && uri1020 != null && !uri1020.contains("Dhamma/")) continue;
                            // v13.59 (887 F-NEW-1, F945-3): record
                            // the canonical form, so the source leg
                            // and DlLanded's live-source exclusion
                            // recognise the job under its https key.
                            if (src1020 != null) activeSources1020.add(SiteHttp.identityUrl(src1020));
                            if (uri1020 != null) {
                                // v12.14: decode before the basename (Room v11.81 /
                                // Talks v11.86 port) — a filename carrying a %XX
                                // escape arrives here as %25XX and never matched
                                // the dlMap name, so the prune dropped a live job.
                                String dec1020 = android.net.Uri.decode(uri1020);
                                if (dec1020 == null) dec1020 = uri1020;
                                int slash1020 = dec1020.lastIndexOf('/');
                                activeNames1020.add(slash1020 >= 0 ? dec1020.substring(slash1020 + 1) : dec1020);
                            }
                        }
                    } finally { c1020.close(); }
                }
            } catch (Exception ignored) { activeNames1020 = null; }
            if (activeNames1020 == null) return dropped1020;
            java.util.Iterator<String> it1020 = queued1020.iterator();
            while (it1020.hasNext()) {
                String url1020 = it1020.next();
                // v13.69 (audit-1369 F13): the landed leg is the shared
                // DlLanded definition now - Main had none; a landed
                // file's entry used to drop only by the no-live-job
                // rule below. Same drop, one definition everywhere.
                if (DlLanded.isDownloaded(this, url1020, activeNames1020, activeSources1020)) {
                    it1020.remove(); dropped1020.add(url1020); continue;
                }
                // v14.91 (slice 1749): the prune's live-source leg
                // reads the canonical form — activeSources1020 holds
                // identityUrl(src) (v13.59), but the lookup read the raw
                // queued url, so an http-spelled queued talk missed its
                // live job entirely: a Wi-Fi-waiting job (no destination
                // name yet) then had its hourglass pruned while still
                // live, and a re-tap could double-enqueue. Same
                // provenance as the mapped twins (legacy http dlMap keys,
                // v13.57 fallback, never migrated by v13.66; canonical
                // https keys, v13.59; absolute-http hrefs kept as-is,
                // 1737): one talk, two spellings.
                if (activeSources1020.contains(SiteHttp.identityUrl(url1020))) continue;
                // v14.91 (slice 1749): the prune no-live-job leg reads
                // the mapped name through the shared DlLanded.mappedName
                // (raw, then canonical https, then downgraded http) —
                // the Main twin of mapped1019. A talk downloaded under
                // one scheme and queued under the other missed its mapped
                // name and fell into the map-less branch, which drops the
                // entry when none of its filename candidates names a live
                // job: a live job landing under a hash-suffixed mapped
                // name (no candidate spells it) had its hourglass pruned
                // while still downloading. mappedName returns null when
                // no form matches where optString returned "", so the
                // null folds back to "" here — the length test below and
                // the map-less branch see exactly what the old raw read
                // gave them.
                String mapped1020 = DlLanded.mappedName(map1020, url1020);
                if (mapped1020 == null) mapped1020 = "";
                if (mapped1020.length() > 0) {
                    if (!activeNames1020.contains(mapped1020)) {
                        it1020.remove();
                        dropped1020.add(url1020);
                    }
                } else {
                    // v12.15: map-less branch (Room v11.85 / Talks v11.86 /
                    // Library v12.14 port) — see the header: a queued URL
                    // with no dlMap entry is a legacy remnant whose job is
                    // dead; drop it when none of its filename candidates
                    // names a live job. A live job's candidates always
                    // match (its source URL is guarded above, its
                    // destination basename is one of the candidates),
                    // and a failed query keeps everything (activeNames
                    // null returns before this loop).
                    boolean anyActive15 = false;
                    for (String cand15 : fileNameCandidates15(url1020)) {
                        if (cand15 != null && activeNames1020.contains(cand15)) { anyActive15 = true; break; }
                    }
                    if (!anyActive15) { it1020.remove(); dropped1020.add(url1020); }
                }
            }
            if (!dropped1020.isEmpty()) {
                org.json.JSONArray out1020 = new org.json.JSONArray();
                for (String u1020 : queued1020) out1020.put(u1020);
                sp1020.edit().putString("dlQueued", out1020.toString()).apply();
            }
            return dropped1020;
        } catch (Exception ignored) { return dropped1020; }
        }
    }

    // v12.15: filename candidates for a queued URL (Room fileNameCandidates,
    // v11.85) — the raw basename, the query/fragment-stripped basename, and
    // the percent-decoded basename — used by the map-less prune branch above.
    // v12.16: the enqueue destination form appended last (stripped +
    // ".mp3" when it lacks .mp3) — a wrapper-URL live job lands under
    // that name; see Room fileNameCandidates.
    private static String[] fileNameCandidates15(String url) {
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

    // v10.20: prune + paused-card refresh for Main, the v10.15/
    // v10.17/v10.19 shape — the no-bind refresh intent goes out only
    // when a dropped URL is the sounding talk (room: dropped ==
    // lastUrl; library: dlMap[dropped] file == lastLibPath file, read
    // fresh) and a session is live, so a dead session is never
    // started. The ↺ strip itself needs no intent: it re-syncs on
    // the 1s tick, so the pruned entry's ⏳ clears on the next pass.
    private void pruneMainQueuedAndRefreshCard1020() {
        try {
            java.util.Set<String> dropped1020 = pruneMainQueuedDownloads1020();
            if (dropped1020.isEmpty() || !AudioService.liveSession) return;
            android.content.SharedPreferences rsp1020 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String lastUrl1020 = rsp1020.getString("lastUrl", "");
            String libPath1020 = rsp1020.getString("lastLibPath", "");
            org.json.JSONObject map1020 = new org.json.JSONObject(
                    rsp1020.getString("dlMap", "{}"));
            boolean cardTalk1020 = false;
            for (String d1020 : dropped1020) {
                if (SiteHttp.sameTalk(d1020, lastUrl1020)) { cardTalk1020 = true; break; }
                if (libPath1020.length() > 0) {
                    String fn1020 = map1020.optString(d1020, "");
                    if (fn1020.length() > 0 && fn1020.equals(new java.io.File(libPath1020).getName())) {
                        cardTalk1020 = true; break;
                    }
                }
            }
            if (cardTalk1020) {
                android.content.Intent rsv1020 = new android.content.Intent(MainActivity.this, AudioService.class);
                rsv1020.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                startService(rsv1020);
            }
        } catch (Exception ignored) {}
    }

    private void saveFavs() {
        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                .putStringSet("favs", new HashSet<String>(favs)).apply();
    }

    private void applyThemeAndFont() {
        boolean night = Prefs.isNight(this);
        cachedNight = night;
        cachedNameSize = Prefs.nameSize(this);
        Fx.applySystemBars(this, night); // v13.07: bars follow the theme
        cachedGroupSize = Prefs.groupSize(this);
        cachedLang = Prefs.lang(this); // v3.84: synced with the rest, so the dip's swap re-arms it
        if (rootView != null)
            rootView.setBackgroundResource(night ? R.drawable.bg_gradient_night : R.drawable.bg_gradient_day);
        if (titleText != null) {
            titleText.setTextColor(night ? Color.parseColor("#C9A227") : Color.parseColor("#7A2E1F"));
            // v1.96: the app-name title and nav labels never followed
            // the font-size setting (only the search box did) — a
            // large-text listener got a small header and nav. Title
            // 24/28/34, nav labels 11/12/14; icons stay 22sp so the
            // three nav items still fit side by side.
            int f = Prefs.fontSize(this);
            titleText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 24 : (f == 1 ? 28 : 34));
            float navLbl = f == 0 ? 11 : (f == 1 ? 12 : 14);
            for (int id : new int[]{R.id.navMainLabel, R.id.navPlayerLabel, R.id.navSettingsLabel}) {
                TextView v = findViewById(id);
                if (v != null) v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, navLbl);
            }
        }
        if (themeToggle != null)
            themeToggle.setText(night ? "☀" : "🌙");
        if (searchField != null) {
            // v13.03: real liquid glass — GlassBlur blurs the content behind this surface.
            GlassBlur.attachSearch(searchField, night);
            // v16.61 (slice 2920, D1): Main's night ink answers
            // warm white #FFF6E0, not pure white -- the
            // widget/update gate/Dev Profile already do
            // (v16.59/v16.60), and cold white sat beside the
            // warm cream muted and gold on the dark-brown
            // night surfaces. Same swap at all six Main
            // night-ink sites; day ink #3B2314 untouched.
            searchField.setTextColor(night ? Color.parseColor("#FFF6E0") : Color.parseColor("#3B2314"));
            // v16.59 (slice 2904, D5): the night muted answers
            // warm cream #C9BBA3, matching the Room secondaries
            // (slice 2892) -- the day half was always warm
            // #7A6A58, so neutral grey was the one cold muted.
            // Same swap at all 25 night-muted sites (Main,
            // Talks, Downloaded, Settings, Room).
            searchField.setHintTextColor(night ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58"));
            int f = Prefs.fontSize(this);
            searchField.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, f == 0 ? 14 : (f == 1 ? 16 : 20));
        }
        // v3.76: UI language — nav labels and search hint read from Lang, so a
        // language picked in Settings shows here on return (applyThemeAndFont
        // runs on create and on return). The app-name title stays Burmese: it
        // is the app's name, and sayadaw/group names in the grid are content.
        TextView navMain = findViewById(R.id.navMainLabel);
        if (navMain != null) navMain.setText(Lang.t(this, "nav_home"));
        TextView navPlayer = findViewById(R.id.navPlayerLabel);
        if (navPlayer != null) navPlayer.setText(Lang.t(this, "nav_player"));
        TextView navSettings = findViewById(R.id.navSettingsLabel);
        if (navSettings != null) navSettings.setText(Lang.t(this, "nav_settings"));
        if (searchField != null) searchField.setHint(Lang.t(this, "search_hint"));
        if (navBar != null)
            // v13.03: real liquid glass — GlassBlur blurs the content behind this surface.
            GlassBlur.attach(navBar, night);
        int navText = night ? Color.parseColor("#FFF6E0") : Color.parseColor("#3B2314");
        int gold = Color.parseColor("#C9A227");
        for (int id : new int[]{R.id.navPlayerIcon, R.id.navSettingsIcon}) {
            TextView v = findViewById(id);
            if (v != null) v.setTextColor(navText);
        }
        for (int id : new int[]{R.id.navPlayerLabel, R.id.navSettingsLabel}) {
            TextView v = findViewById(id);
            if (v != null) v.setTextColor(navText);
        }
        TextView mainIcon = findViewById(R.id.navMainIcon);
        TextView mainLabel = findViewById(R.id.navMainLabel);
        if (mainIcon != null) mainIcon.setTextColor(gold);
        if (mainLabel != null) mainLabel.setTextColor(gold);
        syncNavPlayerLiveTintNow(navText, gold); // v14.62: instant stamp on first paint / dip / return —
        // the melt lives on the 1s tick only (syncNavPlayerLiveTint below)
        refreshGridNewDots(); // v15.41 (slice 1921): dots fresh before the rebind below
        if (adapter != null) adapter.notifyDataSetChanged();
        // v12.38: the grid was just rebound with the current
        // marks — seed all six tick trackers here (onResume and
        // the theme-dip swap), so the tick's rebind check
        // below never fires on a return with a live session.
        mainGridEnded = AudioService.liveEnded;
        mainGridSounding = AudioService.liveEnded ? null : soundingSayadawNameVisual();
        mainGridFailed = AudioService.liveTrackError; // v14.05
        mainGridBuffering = AudioService.liveBuffering; // v14.06
        mainGridPlaying = AudioService.livePlaying; // v15.33 (slice 1838)
        mainGridTitle2401 = mainGridSounding == null ? null : AudioService.liveTitle; // v16.13 (slice 2401, D5)
        // v15.98 (slice 2254): the jump button is gone on his order.
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v12.95: returning from the unknown-sources Settings page —
        // if install is now allowed, continue the pending update.
        UpdateChecker.onResume(this);
        // v15.43 (slice 1927): "What's new" — first launch after an
        // update shows the release note once (maybeShowWhatsNew
        // below owns the gate + dialog). Delayed 900ms so it lands
        // after the 240ms entrance and after the update gate has
        // usually resolved; the fire-time guard re-checks the gate,
        // so a blocking update dialog always wins the screen.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() { maybeShowWhatsNew(); }
        }, 900);
        // v1.81: count this screen as on top (see AppForeground).
        AppForeground.activityResumed();
        // v10.49: keep-screen-on was honoured on the Room, the Talks
        // chooser and the library (onCreate + onResume, else-clear)
        // but never here — a talk playing under Main's own
        // mini-player strip could dim the screen mid-listen despite
        // the setting, and a Settings toggle made while Main sat in
        // the back stack changed nothing until recreation. Same
        // live read as the Talks v1.60 onResume block: onResume
        // runs on creation too, so this one site covers fresh open
        // and back-stack return, and the else-clear drops a flag a
        // previous visit set when the setting is now off.
        if (Prefs.keepScreenOn(this))
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pruneMainQueuedAndRefreshCard1020(); // v10.20: Main prune leg
        // v10.33: unconditional return card refresh, Main leg of the v1.74
        // family -- Main never binds (no bindService anywhere in this
        // file), so it has no bound refreshNotification like the Room /
        // library onResume paths, only the gated v10.20 prune-drop leg
        // above. A card-relevant change made while Main sat in the
        // back stack through a path that missed its funnel leg left a
        // PAUSED card stale until the next tap. The no-bind intent is
        // the v10.03 shape, liveSession-guarded, never starts a dead
        // service; the handler stopSelfs when trackless and a rebuild
        // with no change paints the identical card. No new UI, no toast.
        try {
            if (AudioService.liveSession) {
                android.content.Intent rsv1033 = new android.content.Intent(MainActivity.this, AudioService.class);
                rsv1033.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                startService(rsv1033);
            }
        } catch (Exception ignored) {}
        // v1.53: favourites reloaded on return — clearing them in
        // Settings used to leave stale ★ on the grid until restart.
        favs = new HashSet<String>(getSharedPreferences("dhamma", MODE_PRIVATE)
                .getStringSet("favs", new HashSet<String>()));
        // v2.98: premium return theme/font dip — Fx.themeDip's own
        // note says onResume theme applications still swap
        // instantly, and only the explicit toggle dipped (v2.23).
        // Changing Day/Night or the font size in Settings and
        // coming back here used to recolour + resize the whole
        // screen in one frame, while the toggle tap dips. A real
        // change since this screen last applied its theme now
        // dips with the existing Fx.themeDip (140ms down to 0.55,
        // swap at the dip, 260ms rise to exactly alpha 1), so the
        // return lands softly like a toggle tap. Guards: the
        // onCreate pass just set the cache, so the first onResume
        // and rotations never dip (no diff); a return with nothing
        // changed stays instant, so back-stack navigation never
        // dips pointlessly; the favs reload above still runs at
        // once, and the dip's swap is applyThemeAndFont itself,
        // which rebinds the grid — no second call is needed.
        // v3.84: premium return language dip, completing the v2.98
        // return-dip family (theme/font) on the one Settings change
        // it never covered — picking a language in Settings (which
        // dips on its own screen, v3.76) used to swap this screen's
        // nav labels + search hint in one frame on return, while a
        // theme/font change dipped. A real language change since
        // this screen last applied now dips with the existing
        // Fx.themeDip, whose swap is applyThemeAndFont itself, which
        // re-reads the Lang labels. Guards: the onCreate pass runs
        // applyThemeAndFont, so the first onResume never dips (and
        // the null guard covers any path where it did not run yet);
        // a return with nothing changed stays instant; the dip's
        // swap re-syncs cachedLang, so a dipped return never
        // re-dips on the next return.
        boolean themeChanged = Prefs.isNight(this) != cachedNight
                || Prefs.nameSize(this) != cachedNameSize
                || Prefs.groupSize(this) != cachedGroupSize
                || (cachedLang != null && !Prefs.lang(this).equals(cachedLang));
        if (themeChanged && rootView != null) {
            Fx.themeDip(rootView, new Runnable() {
                @Override public void run() { applyThemeAndFont(); }
            });
        } else {
            applyThemeAndFont();
        }
        glideToChangedSayadawOnReturn();
        startMainPulseTick();
        // v10.08: listen for download completions while foreground —
        // card-only hook (Main has no rows to rescan; its strip
        // already ticks every second). On fire, the guarded refresh
        // below rebuilds a paused card whose ⬇/⏳ mark just changed
        // (same class as the v10.02/v10.03/v10.05/v10.06/v10.07
        // paused-card syncs; the Room and Talks legs already do
        // this for their own screens). Any completion fires it
        // (the broadcast is device-wide), but the card send is
        // gated on the finished job being the sounding talk, so
        // unrelated system downloads never re-post the card and
        // never start a dead service (liveSession guard, v10.03
        // shape). The card leg toasts nothing — the card's own
        // mark flipping ⏳→⬇ is the feedback; a FAILED job
        // toasts via the receiver's own fail block (v12.35).
        if (!mainDlCompleteRegistered) {
            if (mainDlCompleteReceiver == null) {
                mainDlCompleteReceiver = new android.content.BroadcastReceiver() {
                    @Override public void onReceive(android.content.Context c, android.content.Intent in) {
                        pruneMainQueuedAndRefreshCard1020(); // v10.20: Main prune leg
                        // v12.35: a FAILED job used to die silently on
                        // this screen — the last receiver without the
                        // failed-download toast (Talks v12.29, Room +
                        // Library v12.30). A queued download that fails
                        // (Wi-Fi wait, then a network drop mid-file)
                        // while Main is foreground lost its ⏳ — the
                        // live strip's global " ⏳ N" drops on the
                        // next 1s tick and the resume strip's ⏳ mark
                        // clears after the prune above — with no file
                        // and no word why, and only one screen's
                        // receiver is registered at a time, so while
                        // Main is on top nobody toasted the failure.
                        // A failure now toasts "download_failed" +
                        // the talk title, the same string shape as
                        // the enqueue catch. Separate try, BEFORE the
                        // card-sync block: that block returns early
                        // on !liveSession, but a download can fail
                        // while nothing plays — the toast must not be
                        // gated on a live session. Gated on the
                        // source URL being a talk this app queued
                        // (dlMap only — no talk list lives on this
                        // screen, the Library v12.30 shape), so an
                        // unrelated system download failing while
                        // this screen is open never toasts here; the
                        // prune above touches dlQueued only, never
                        // dlMap, so the gate still reads true after
                        // it. Title falls back COLUMN_TITLE -> URL.
                        // The broadcast fires once per job, so the
                        // toast fires once. Success toasts nothing —
                        // the strip's ⏳ N drop is the feedback.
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
                                                        // v13.59 (887 F-NEW-1, F945-2): dlMap
                                                        // keys are https — the DM source may
                                                        // be the http form.
                                                        oursFail = mapFail.has(failUrl) || mapFail.has(SiteHttp.identityUrl(failUrl));
                                                    } catch (Exception ignored) {}
                                                    if (oursFail) {
                                                        String failTitle = null;
                                                        int titleColFail = curFail.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE);
                                                        if (titleColFail >= 0) failTitle = curFail.getString(titleColFail);
                                                        if (failTitle == null || failTitle.length() == 0) failTitle = failUrl;
                                                        android.widget.Toast.makeText(MainActivity.this,
                                                                Lang.t(MainActivity.this, "download_failed") + failTitle,
                                                                android.widget.Toast.LENGTH_LONG).show();
                                                    }
                                                }
                                            }
                                        }
                                    } finally { curFail.close(); }
                                }
                            }
                        } catch (Exception ignored) {}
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
                                                    while (keys0.hasNext()) {
                                                        String k = keys0.next();
                                                        if (landed.equals(map0.optString(k, ""))) { srcUrl = k; break; }
                                                    }
                                                }
                                            }
                                        }
                                    } finally { cur.close(); }
                                }
                            }
                            if (srcUrl == null || srcUrl.length() == 0) return;
                            android.content.SharedPreferences rsp =
                                    getSharedPreferences("dhamma", MODE_PRIVATE);
                            // v13.59 (887 F-NEW-1, F945-2): identity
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
                                android.content.Intent rsv = new android.content.Intent(MainActivity.this, AudioService.class);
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
                    registerReceiver(mainDlCompleteReceiver, f, android.content.Context.RECEIVER_NOT_EXPORTED);
                } else {
                    registerReceiver(mainDlCompleteReceiver, f);
                }
                mainDlCompleteRegistered = true;
            } catch (Exception ignored) {}
        }
    }

    // v3.98: Main fresh-open landing on the sounding sayadaw — the
    // mirror of the Talks fresh-open auto-scroll (v3.91) and the
    // library fresh-open glide (v3.95) on the one list surface that
    // never had it. The v3.97 return-glide deliberately never fires
    // on a cold start (its anchor is null until Main has ever
    // paused), so a listener who backed all the way out of the app
    // while a talk played — activities finished, foreground service
    // still sounding — and then relaunched it landed at the top of
    // the grid, with the sounding sayadaw's card possibly screens
    // away, even though the same situation lands on the talk in
    // Talks and on the file in the library. On a fresh creation
    // only, when a live Room session exists, the grid now opens on
    // that sayadaw's card instead. Guards mirroring v3.91/v3.97: a
    // stopped session never lands (liveSession false — the service
    // sets it only while a session is loaded, and clears it on
    // destroy, so a dead process can never land on a stale name);
    // a library session never lands (lastKind must be "room" — the
    // nav Player button already owns that session's return); the
    // match is the sayadaw name itself, so a sayadaw with no card
    // in the shown list simply leaves the grid at the top; a
    // rotation restore never reaches here (its own setSelection
    // above still owns that return, and the v1.55 scroll rule is
    // untouched); a back-stack return never reaches here either
    // (savedInstanceState is null only on a fresh creation, and
    // the v3.97 return-glide still owns returns). setSelection,
    // not a glide, on purpose — the same reasoning as v3.91: the
    // grid was never visible (the v2.07 root launch fade is still
    // fading in, and the v2.07 row cascade pours the visible rows
    // in place around the landed card), so the jump is invisible
    // and the open reads as landing directly on the sounding
    // sayadaw. No new UI element, no mark, Main spec untouched
    // (App Name + search + Day/Night + 4-col grid + bottom nav).
    private void landOnPlayingSayadawOnFreshOpen() {
        if (gridView == null || shown.isEmpty()) return;
        // v10.43: bound-trackless stop — liveSession stays true but the mirror is false, so never land on a stopped talk's card.
        if (!AudioService.liveSession || !AudioService.liveHasTrack) return;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if (!"room".equals(sp.getString("lastKind", ""))) return;
            String cur = sp.getString("lastName", "");
            if (cur.length() == 0) return;
            for (int i = 0; i < shown.size(); i++) {
                if (cur.equals(shown.get(i).name)) {
                    gridView.setSelection(i);
                    break;
                }
            }
        } catch (Exception ignored) {}
    }

    // v15.98 (slice 2254): the jump button + its helpers are gone on his order.
    // v3.97: Main return-glide to a changed sayadaw — the mirror of
    // the Talks return-scroll (v3.94) and the library return-glide
    // (v3.96) on the one list surface that never had it. Main used
    // to sit at its pre-leave browsed position after a listener
    // changed sayadaws in the Room (Next/drawer pick, or a new
    // sayadaw's Talks) and pressed back, with the sounding
    // sayadaw's card possibly screens away in the 4-col grid. On a
    // back-stack return only, when the live Room session's sayadaw
    // differs from the anchor taken when Main was left, the grid
    // now glides (GridView smooth scroll) to that sayadaw's card.
    // Guards mirroring v3.94/v3.96: a stopped session never glides
    // (liveSession false); a library session never glides
    // (lastKind must be "room"); an unchanged sayadaw never glides
    // (the anchor comparison), so Settings/theme/font/language
    // returns and plain Talks browsing leave the browsed position
    // exactly alone; a sayadaw filtered out by the search box has
    // no visible card and never scrolls; an already-visible card
    // never scrolls (visible range re-checked inside the post,
    // after layout and after the return theme-dip rebind); rotation
    // never glides, because onPause re-anchors to the current
    // sayadaw and the v1.55 scroll restore still owns that return.
    // No new UI element, no mark, Main spec untouched (App Name +
    // search + Day/Night + 4-col grid + bottom nav).
    private void glideToChangedSayadawOnReturn() {
        if (gridView == null || shown.isEmpty() || mainReturnAnchorName == null) return;
        // v10.43: bound-trackless stop — liveSession stays true but the mirror is false, so never glide to a stopped talk's card.
        if (!AudioService.liveSession || !AudioService.liveHasTrack) return;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if (!"room".equals(sp.getString("lastKind", ""))) return;
            String cur = sp.getString("lastName", "");
            if (cur.length() == 0 || cur.equals(mainReturnAnchorName)) return;
            int idx = -1;
            for (int i = 0; i < shown.size(); i++) {
                if (cur.equals(shown.get(i).name)) { idx = i; break; }
            }
            if (idx < 0) return;
            final int target = idx;
            gridView.post(new Runnable() {
                @Override public void run() {
                    if (gridView == null) return;
                    int first = gridView.getFirstVisiblePosition();
                    int last = gridView.getLastVisiblePosition();
                    if (target < first || target > last)
                        gridView.smoothScrollToPosition(target);
                }
            });
        } catch (Exception ignored) {}
    }

    // v3.99: sounding-sayadaw card breath — the visible feature this
    // run. Main was the one list surface with no sign of who is
    // sounding: the Talks list marks its playing row, the library
    // breathes on its playing file (v2.25) and the Room sheet
    // breathes on its playing title (v2.27), but the grid that the
    // v3.97/v3.98 glides land on stayed identical for every card,
    // so a listener back on Main could not tell at a glance which
    // sayadaw the sound belongs to. The sounding card's name now
    // breathes 1.00->0.55 on the same 900ms reverse loop the Room
    // sheet and library use, alpha only, so the card never shifts
    // and the portrait is untouched. No new UI element, Main spec
    // untouched (App Name + search + Day/Night + 4-col grid +
    // bottom nav). Semantics mirror v3.97/v3.98 exactly: the
    // sounding sayadaw is the live Room session (liveSession +
    // lastKind "room" + lastName), read from prefs/statics only —
    // Main deliberately never binds (v1.81), and a paused session
    // still counts as live, exactly as the glides treat it, so a
    // pause issued from the notification shade never strands a
    // breath that contradicts the glide state. Only a stopped
    // session clears it — liveSession false, or (v10.42) a
    // bound-trackless stop, where liveSession stays true but
    // the v10.40 liveHasTrack mirror is false. Hygiene, in the
    // library/Room pulse model: the bind arms the breath at once
    // for a sounding card and leaves a running breath alone on a
    // same-sayadaw rebind (star tap), while a view recycled to a
    // different sayadaw drops its breath instantly at alpha 1;
    // the 1s tick (prefs/statics only, no bind) corrects anything
    // the bind cannot see — a session stopped or switched while
    // Main sat on top, or a card that only became visible after
    // layout — and a filtered-out sounding sayadaw simply never
    // breathes. The pulse lives on the name view alone, never the
    // card root, so it cannot fight the v2.08 press squash, the
    // v2.09 star morph or the v2.07 entrance pour, which all live
    // on other views/channels. onPause stops the tick and the
    // breath instantly, so a detached view never keeps breathing.
    private String soundingSayadawName() {
        // v10.42: bound-trackless leg of the live rule (the
        // v10.40 audit's named candidate, confirmed for the
        // sounding helper): liveSession alone stays true when
        // a bound Room/Library activity in the back stack
        // keeps a stopped service alive, with stale prefs.
        // v13.12: this helper feeds ONE routing site — the
        // card-tap-to-Room branch below; the glides inline
        // their own liveSession/liveHasTrack/lastKind checks
        // and never call it (the old two-call-sites claim
        // was stale). The three VISUAL sites (nav glow,
        // card pulse, grid ▶ mark) use the visual twin below
        // instead — a library session must still show on the
        // grid, but must never route a card tap into the Room;
        // its card tap routes to the library instead, via the
        // visual twin (see the card tap). Paused/buffering/
        // ended untouched (play() sets the mirror synchronously).
        if (!AudioService.liveSession || !AudioService.liveHasTrack) return null;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            if (!"room".equals(sp.getString("lastKind", ""))) return null;
            String cur = sp.getString("lastName", "");
            return cur.length() == 0 ? null : cur;
        } catch (Exception ignored) { return null; }
    }

    // v11.94: visual twin of soundingSayadawName (the v11.78
    // audit's deferred item): a library session showed NO
    // ▶ mark, NO pulse and NO nav glow on Main — the Room-
    // only helper returned null for lastKind "lib", so a talk
    // playing from the downloaded library read as silence on
    // the home grid while the mini strip already named it.
    // Same live gate (liveSession + liveHasTrack + !liveEnded, v12.86), then the
    // kind decides the name: "room" reads lastName exactly
    // as the Room helper does, "lib" reads Fx.stripLibSayadaw
    // (the dlSayadaw map written at download time — the same
    // source the strip already shows, null for a pre-v5.45
    // download or an ambiguous file, so an unrecorded file
    // keeps today's unmarked card instead of a guessed name).
    // VISUAL SITES ONLY — nav glow, card pulse, grid ▶ mark.
    // Never the routing sites: a card tap on a library-
    // sounding sayadaw still opens its Talks chooser (the
    // strip deliberately routes lib returns to
    // DownloadedActivity, and the Room's autoUrl re-entry
    // expects a Room talk), and the glides stay Room-only.
    private String soundingSayadawNameVisual() {
        // v12.86: an ended talk is not sounding — gate the helper itself,
        // so the nav glow (:985) and the title glide (:1619) stop treating
        // a finished talk as live; a replay clears liveEnded and it sounds again.
        if (AudioService.liveEnded || !AudioService.liveSession || !AudioService.liveHasTrack) return null;
        try {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String kind = sp.getString("lastKind", "");
            if ("room".equals(kind)) {
                String cur = sp.getString("lastName", "");
                return cur.length() == 0 ? null : cur;
            }
            if ("lib".equals(kind)) return Fx.stripLibSayadaw(this, sp);
            return null;
        } catch (Exception ignored) { return null; }
    }

    // v15.32 (slice 1831): premium breath-stop ease + pulse-start
    // settle — the Room's v3.13/v3.17 pair, restated for the Main
    // grid. stopMainPulse used to cancel the 900ms breath and
    // setAlpha(1f) in one frame, so a talk ending, a session
    // clearing or a sayadaw switch while Main sat on top snapped
    // the sounding card's name from wherever it sat mid-breath
    // (as low as 0.55) straight to full alpha — a visible pop
    // beside the tile crossfade (v14.31) and the name-colour melt
    // (v15.31), which both move on that same beat. The stopped
    // name now glides back to 1 over 200ms (decelerate,
    // alpha-only, on the name alone), so the breath hands over
    // instead of cutting. The start settle below closes the
    // restart half: a loop starting on a name still mid-glide
    // (a quick A->B->A handover) used to snap it to 1 through
    // the loop's own first value. mainPulseSettling guards the
    // settle's end action, so a stop in between never starts a
    // stale loop; the flag is cleared BEFORE any animator cancel
    // (the v3.19 ordering — a cancelled ViewPropertyAnimator
    // still fires its end action). Visual only; the pulse shape
    // (900ms, REVERSE, INFINITE, 1f->0.55f) and every stop/start
    // call site are untouched.
    private void startMainPulseOn(android.view.View v) {
        mainPulseView = v;
        mainPulseSettling = false;
        v.animate().cancel();
        if (v.getAlpha() < 0.999f) {
            mainPulseSettling = true;
            final android.view.View settleView = v;
            v.animate().alpha(1f).setDuration(150)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (!mainPulseSettling || mainPulseView != settleView || mainPulse != null) return;
                            mainPulseSettling = false;
                            mainPulse = android.animation.ObjectAnimator.ofFloat(settleView, "alpha", 1f, 0.55f);
                            mainPulse.setDuration(900);
                            mainPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                            mainPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                            mainPulse.start();
                        }
                    }).start();
        } else {
            mainPulseSettling = false;
            mainPulse = android.animation.ObjectAnimator.ofFloat(v, "alpha", 1f, 0.55f);
            mainPulse.setDuration(900);
            mainPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            mainPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            mainPulse.start();
        }
    }

    private void stopMainPulse() {
        if (mainPulse != null) mainPulse.cancel();
        mainPulse = null;
        mainPulseSettling = false;
        if (mainPulseView != null) {
            android.view.View stopped = mainPulseView;
            stopped.animate().cancel();
            stopped.animate().alpha(1f).setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        mainPulseView = null;
    }

    private void armMainPulseFor(android.view.View nameView, String name) {
        // v4.29: a finished talk is not sounding — the card kept
        // breathing after an autoplay-off end, because the v3.99
        // rule counts a paused session as live. Gate the pulse
        // only (glides still use soundingSayadawName untouched):
        // a replay clears liveEnded and the breath resumes.
        if (AudioService.liveEnded) {
            if (mainPulseView == nameView) stopMainPulse();
            return;
        }
        // v11.94: visual helper — a library session breathes
        // its card too (see soundingSayadawNameVisual).
        String sounding = soundingSayadawNameVisual();
        if (sounding != null && sounding.equals(name)) {
            if (mainPulseView != nameView) {
                stopMainPulse();
                startMainPulseOn(nameView);
            }
        } else if (mainPulseView == nameView) {
            stopMainPulse();
        }
    }

    private void syncMainPulseFromVisibleCards() {
        // v4.29: same finished-talk pulse gate as armMainPulseFor
        // above — the 1s tick stops a breath the bind cannot see
        // ending (a talk finishing while Main sat on top).
        if (AudioService.liveEnded) { stopMainPulse(); return; }
        // v11.94: visual helper — the tick keeps a library
        // session's breath alive, not only a Room one.
        String sounding = soundingSayadawNameVisual();
        if (sounding == null || gridView == null) { stopMainPulse(); return; }
        android.view.View found = null;
        for (int i = 0; i < gridView.getChildCount(); i++) {
            android.view.View child = gridView.getChildAt(i);
            if (child == null) continue;
            android.view.View nv = child.findViewById(R.id.name);
            if (nv instanceof android.widget.TextView) {
                // v11.03: the playing card's name text carried the v5.44
                // "▶ " mark until v15.33 (slice 1838 retired it — the
                // EQ badge owns the sounding mark now), so a plain
                // equals() here never matched the very card the bind
                // had just armed — the first 1s tick then stopped the
                // breath it was meant to keep alive, and the sounding
                // card went still a second after it started pulsing
                // until the next rebind. Strip the mark before
                // comparing, so the tick keeps the pulse the bind
                // armed; the strip stays as a defensive guard for
                // the ⚠ / buffering word that still rides as text.
                String t = ((android.widget.TextView) nv).getText().toString();
                if (t.startsWith("▶ ")) t = t.substring(2);
                if (sounding.equals(t)) { found = nv; break; }
            }
        }
        if (found == null) { stopMainPulse(); return; }
        if (mainPulseView != found) {
            stopMainPulse();
            startMainPulseOn(found);
        }
    }

    // v4.12: the Mp3 Player nav item glows gold while a Room session
    // is live (same live rule as the sounding-card breath: live
    // Room session + lastKind "room" + a saved name), so Main itself
    // says at a glance that something is sounding — the nav used to
    // read identical whether a talk played or not. No new view: the
    // existing icon/label just take the gold the home item already
    // wears. A stopped session (liveSession false) drops it back to
    // the plain nav colour; the 1s tick re-syncs it, so a stop or a
    // switch landing while Main sits on top is corrected within a
    // second instead of waiting for a theme application.
    // v14.62 (slice 1719): the glow used to snap — the 1s tick
    // swapped both text colours in one frame (bare setTextColor)
    // the moment a session started or ended, while everything
    // around the nav already moves on that same beat (the strip
    // slides in v14.14, the shelf pours v14.15, the ring
    // crossfades v14.16, the tile crossfades v14.31, the strip
    // glyph flips v14.20, the strip text fades v14.21, the strip
    // photo crossfades v14.22) — the nav tint was the one
    // un-choreographed element of the arrival. The icon and the
    // label now melt gold<->navText through Fx.crossfadeTextColor
    // (v14.34, 250ms, same rhythm as the sleep line and the
    // shuffle tint): change-only via the helper's recorded target,
    // so the steady 1s tick is a no-op and never restarts the
    // melt, and a rapid start-then-stop inside one melt cancels
    // and melts from the current painted colour. The v14.16
    // settled decision does NOT bar this: no label is faded, only
    // the text colour is interpolated (alpha stays 1, text
    // unchanged), so the nav cannot flash. The icon and the label
    // melt together — one call, one target, same duration — so
    // they never disagree mid-flight. The tick path owns the melt;
    // first paint / theme-dip swap / return stamps instantly
    // through syncNavPlayerLiveTintNow below (the v14.39
    // setTextColorNow pattern), so a rotation restores still and
    // the dip owns the motion. Visual only; the live predicate,
    // the colours and both call sites are untouched.
    private void syncNavPlayerLiveTint(int navText, int gold) {
        // v11.94: visual helper — the nav glows gold for a
        // library session too (see soundingSayadawNameVisual).
        boolean live = soundingSayadawNameVisual() != null;
        TextView ic = findViewById(R.id.navPlayerIcon);
        TextView lb = findViewById(R.id.navPlayerLabel);
        if (ic != null) Fx.crossfadeTextColor(ic, live ? gold : navText);
        if (lb != null) Fx.crossfadeTextColor(lb, live ? gold : navText);
    }

    // v14.62 (slice 1719): the instant writer for the nav Player
    // tint — applyThemeAndFont (create / theme-dip swap / return)
    // must land the glow at once, never melt it: a rotation
    // restores still, the dip owns the motion, and a language
    // change repaints without a colour sweep. Stamps both views
    // at once AND records the target, cancelling any in-flight
    // tick melt first (setTextColorNow removes the map entry
    // BEFORE the cancel, so the cancelled animator's end skips
    // its stale stamp — the v14.42 discipline). The bare
    // setTextColor loop just above still paints navText first;
    // this call is the last writer in applyThemeAndFont, so the
    // recorded target always agrees with the painted colour.
    private void syncNavPlayerLiveTintNow(int navText, int gold) {
        boolean live = soundingSayadawNameVisual() != null;
        TextView ic = findViewById(R.id.navPlayerIcon);
        TextView lb = findViewById(R.id.navPlayerLabel);
        if (ic != null) Fx.setTextColorNow(ic, live ? gold : navText);
        if (lb != null) Fx.setTextColorNow(lb, live ? gold : navText);
    }

    // v6.00: sayadaw portrait on the mini strip — the strip was the
    // last now-playing surface still text-only: Room, drawer, card
    // and grid all show the face, but back on Main a listener saw
    // only title over name, like a pre-artwork mini-player. The
    // portrait is the catalog photo for the session's sayadaw
    // (exact-name match against the already-loaded `all` list, the
    // same source the grid binds from — no new catalog parse, no
    // new read on the 1s tick), shown through ImageLoader.load so
    // a never-cached portrait reads as that sayadaw's own gold
    // initial circle until its download lands, exactly like a grid
    // row. A library session with no recorded sayadaw (pre-v5.45
    // download, libSd null) keeps today's text-only strip, never a
    // guessed face. Called at every strip visibility edge below,
    // so a hidden strip never leaves a stale face behind, and a
    // session switch lands the new face on the same tick.
    private void syncStripPhoto(String name) {
        android.view.View pv = findViewById(R.id.nowStripPhoto);
        if (pv == null) return;
        // v15.98 (slice 2255): the strip ring is gone on his order.
        if (name == null || name.length() == 0) {
            stripPhotoName = null;
            pv.setVisibility(android.view.View.GONE);
            return;
        }
        pv.setVisibility(android.view.View.VISIBLE);
        if (name.equals(stripPhotoName)) return;
        boolean firstPhoto = stripPhotoName == null;
        stripPhotoName = name;
        String url = "";
        try {
            for (Sayadaw s : all)
                if (s.name.equals(name)) { url = s.photo; break; }
        } catch (Exception ignored) {}
        final String photoUrl = url;
        // v14.22 (slice 1676): the photo crossfades on a sayadaw
        // change instead of swapping — see Fx.crossfadeStripPhoto.
        Fx.crossfadeStripPhoto((CircleImageView) pv, photoUrl, firstPhoto, new Runnable() {
            @Override public void run() {
                ImageLoader.load(MainActivity.this, photoUrl, name, (CircleImageView) pv);
            }
        });
    }

    // v15.98 (slice 2255): the strip ring is gone on his order.
    // v4.15: mini now-playing strip above the nav (Spotify-style) —
    // visible only while a session is live, so the minimal main
    // stays minimal when nothing plays. Room sessions show
    // "sayadaw — talk" (same live rule as the nav glow: liveSession
    // + lastKind room + saved name/title); library sessions show
    // the downloaded file's title. Tap the strip to return to the
    // player (same branch as the nav Player item, morphed on the
    // strip itself); ⏯ toggles via the service intent with no bind
    // (Main deliberately never binds, v1.81) and claims no state —
    // the combined glyph never lies about playing vs paused;
    // long-press stops the session outright. The 1s tick re-syncs
    // it, so a stop or switch landing while Main sits on top is
    // corrected within a second, and a GONE strip takes no space.
    // v14.70 (slice 1728): the Main resume strip's title melts on a
    // structural change instead of snapping — the 1s tick re-runs
    // syncNowStrip in resume mode, and the title carries the download
    // mark (stripResumeDownloadMark / the lib branch's inline check),
    // so a download landing while Main sits open flipped its ⏳ to ⬇
    // in one frame on the visible strip; a ★ gained or lost on a
    // favour/clear return flips the same way. The sub line carries no
    // mark (sayadaw + the static saved spot) and the ▶ glyph never
    // changes in resume mode, so the title is the only writer here.
    // Not fadeStripText: that helper is keyed on TALK IDENTITY (the
    // Room URL / library path), so a same-talk text change writes
    // instantly by design (v14.21) — the mark flip is exactly a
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
    private String resumeStripTitle70 = null;
    private void meltResumeStripTitle70(android.widget.TextView tx, String want) {
        if (tx == null || want == null) return;
        Object aObj70 = tx.getTag(R.id.stripTextAnim);
        if (aObj70 instanceof android.animation.Animator) ((android.animation.Animator) aObj70).cancel();
        String prev70 = resumeStripTitle70;
        resumeStripTitle70 = want;
        if (prev70 == null) { tx.setText(want); return; }
        if (prev70.equals(want)) return;
        tx.setText(want);
        if (tx.getVisibility() == android.view.View.VISIBLE && tx.getAlpha() >= 0.999f) Fx.fadeIn(tx, 250);
    }

    private void syncNowStrip() {
        android.view.View strip = findViewById(R.id.nowStrip);
        if (strip == null) return;
        boolean night = cachedNight;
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
        // invisible in day mode on all four strips (night
        // paints warm white #FFF6E0 on the dark glass).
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

        // v4.39: the mini-player was the last now-playing surface
        // ignoring the font-size setting — Room title, Up Next
        // strip, Talks rows and the search box all scale, but the
        // strip pinned its title/sub at 14/12sp in XML, so a
        // large-text listener got a small mini-player. Title uses
        // the Talks-row title step (14/16/20), sub one step below
        // (12/14/16); glyphs stay 22sp like the nav icons, and the
        // 1s tick re-applies it, so a Settings change lands on
        // return without recreating the screen.
        int fs = Prefs.fontSize(this);
        if (tx != null) tx.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fs == 0 ? 14 : (fs == 1 ? 16 : 20));
        if (sb != null) sb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fs == 0 ? 12 : (fs == 1 ? 14 : 16));
        android.content.SharedPreferences sp =
                getSharedPreferences("dhamma", MODE_PRIVATE);
        // v10.40: bound-trackless leg of the live rule (the
        // v10.39 audit's named candidate, confirmed for the
        // no-bind strips): liveSession alone stays true when
        // a bound Room/Library activity in the back stack
        // keeps a stopped service alive (stopSelf cannot
        // destroy a bound service, so onDestroy never runs).
        // A no-bind screen cannot call hasTrack(), so it
        // reads the liveHasTrack mirror instead; a trackless
        // live flag now takes the resume branch below at
        // once (hidden when the stop cleared the spot, a
        // one-tap resume strip when a spot survives), never
        // a dead live strip whose first play tap stopSelfs.
        // Paused/buffering sessions are untouched (play()
        // sets the track synchronously). No new UI.
        if (!AudioService.liveSession || !AudioService.liveHasTrack) {
            // v4.60: continue-listening strip — a dead session used
            // to leave Main with no now-playing strip at all, even
            // though a saved spot (>5s, the same threshold pause()
            // saves by and the Room resumes by) was waiting: after
            // a reboot or a system kill the listener had to find
            // the talk again through the nav Player. When the last
            // session was a Room talk with such a spot, the strip
            // now shows it instead of vanishing — title over
            // sayadaw, with the saved mm:ss and the resume cue —
            // and its tap re-opens the Room, which resumes from
            // that spot (Room's autoUrl + saved-position path).
            // An explicit stop already clears the spot (v1.57),
            // so a stopped talk never shows here; a library
            // session keeps the old behaviour (strip hidden, the
            // library's own row resume untouched). No new view:
            // Next is hidden in this mode (advancing needs a live
            // track) and the progress bar reads empty, since no
            // duration survives a dead session.
            resumeStripMode = false;
            String rKind = sp.getString("lastKind", "");
            String rName = sp.getString("lastName", "");
            String rTitle = sp.getString("lastTitle", "");
            String rPage = sp.getString("lastPage", "");
            String rUrl = sp.getString("lastUrl", "");
            int rPos = sp.getInt("lastPos", 0);
            String rSavedUrl = sp.getString("lastPosUrl", "");
            boolean rMatch = false;
            if (rUrl.length() > 0 && rSavedUrl.length() > 0) {
                if (SiteHttp.sameTalk(rSavedUrl, rUrl)) rMatch = true;
                else {
                    try {
                        org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
                        String fn = map.optString(rUrl, "");
                        // v13.62 (F-1033-B-3): legacy http dlMap key
                        // misses the raw lookup — try the identity form.
                        if (fn.length() == 0) fn = map.optString(SiteHttp.identityUrl(rUrl), "");
                        if (fn.length() > 0 && rSavedUrl.endsWith("/" + fn)) rMatch = true;
                    } catch (Exception ignored) {}
                }
            }
            // v4.63: continue-listening strip for a dead LIBRARY
            // session — the mirror of the v4.60 Room strip: a
            // reboot or system kill used to leave Main with no
            // strip at all after a downloaded file was paused,
            // even though its saved spot (>5s, same threshold)
            // was waiting. Same match rule as the library's own
            // row resume (file path, or its Room URL via the
            // dlMap reverse lookup), same presentation (↺ title
            // over the offline sub line + mm:ss resume cue, ★
            // when it applies, ▶, Next hidden, progress empty).
            // Tap and ▶ open the library with autoPlayPath, so
            // the file resumes from the spot in one tap; the
            // live lib tap below still only glides, because that
            // track is already playing.
            if ("lib".equals(rKind)) {
                String lTitle = sp.getString("lastLibTitle", "");
                String lPath = sp.getString("lastLibPath", "");
                boolean lMatch = false;
                // v14.01 (Settings F1 library half, all four strips):
                // a 0-byte file is not downloaded — the strip used to
                // claim ⬇ for a dead stub. The in-progress exception
                // keeps the v11.58 order (a live job reads ⏳ before
                // any exists/length check, like stripResumeDownloadMark).
                if (lPath.length() > 0 && rPos > 5000 && rSavedUrl.length() > 0
                        && new java.io.File(lPath).isFile()
                        && (new java.io.File(lPath).length() > 0
                            || Fx.stripInProgressDlFilenames(MainActivity.this, sp).contains(new java.io.File(lPath).getName()))) {
                    if (rSavedUrl.equals(lPath)) lMatch = true;
                    else {
                        try {
                            org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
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
                    syncStripPhoto(null);
                    resumeStripTitle70 = null;
                    Fx.hideStrip(strip);
                    return;
                }
                boolean lFav = false;
                try {
                    java.util.Set<String> ft = sp.getStringSet("favTalks", null);
                    if (ft != null) {
                        String fn = new java.io.File(lPath).getName();
                        org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
                        java.util.Iterator<String> keys = map.keys();
                        // v8.49: exactly-one claimant, never the first favourited one —
                        // a dual-claimed file showed ★ when the OTHER talk was favourited
                        // (v8.46 library-strip class, here on the Main/Talks/Settings strips).
                        int nClaim49 = 0;
                        String onlyClaim49 = null;
                        while (keys.hasNext()) {
                            String u = keys.next();
                            if (fn.equals(map.optString(u, ""))) { nClaim49++; onlyClaim49 = u; }
                        }
                        if (nClaim49 == 1 && onlyClaim49 != null && ft.contains(SiteHttp.identityUrl(onlyClaim49))) lFav = true;
                    }
                } catch (Exception ignored) {}
                // v16.03 (slice 2285): the resume strip's listened tick, lib branch — the
                // same exactly-one-claimant resolve as the star above, read against playedTalks
                // instead of favTalks (canonical compare, the 2282 card precedent); a
                // dual-claimed file never earns a tick (the v8.49 rule).
                boolean lListened = false;
                try {
                    java.util.Set<String> pt = sp.getStringSet("playedTalks", null);
                    if (pt != null) {
                        String fn = new java.io.File(lPath).getName();
                        org.json.JSONObject map = new org.json.JSONObject(sp.getString("dlMap", "{}"));
                        java.util.Iterator<String> keys = map.keys();
                        int nClaim49 = 0;
                        String onlyClaim49 = null;
                        while (keys.hasNext()) {
                            String u = keys.next();
                            if (fn.equals(map.optString(u, ""))) { nClaim49++; onlyClaim49 = u; }
                        }
                        if (nClaim49 == 1 && onlyClaim49 != null && pt.contains(SiteHttp.identityUrl(onlyClaim49))) lListened = true;
                    }
                } catch (Exception ignored) {}
                int lSec = rPos / 1000;
                String lTime = Fx.stripResumeTime(lSec);
                // v14.03 (slice 1098): same total + bar as the room branch —
                // legs are the saved URL, the file path, then the dlMap
                // single-claimant stream URL (a file downloaded after the
                // listen has no path-form duration yet).
                int lDur = Fx.stripResumeDuration(MainActivity.this, sp, rSavedUrl, lPath);
                String lClock = Fx.stripClockSuffix(rPos, lDur, Prefs.stripClockRemaining(MainActivity.this));
                String lClockTxt = lClock.length() > 0 ? lClock : " · " + lTime;
                // v16.55 (slice 2863, D4): both resume branches
                // name the mode the live strip names (2825) --
                // Fx.modeSuffix2822 appended after the listened
                // tick, empty at defaults, so a dead-session
                // strip no longer hides a non-default mode.
                // State text only; no strip button returns.
                String want70 = "↺ " + lTitle + (lFav ? " ★" : "") + (Fx.stripInProgressDlFilenames(MainActivity.this, sp).contains(new java.io.File(lPath).getName()) ? " ⏳" : " ⬇") + (lListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(MainActivity.this, sp) + Fx.resumeWaitSuffix2872(MainActivity.this, sp, true) + Fx.modeSuffix2822(MainActivity.this);
                meltResumeStripTitle70(tx, want70);
                // v5.46: a dead library strip names its recorded
                // sayadaw like the live strip since v5.45, in the
                // Room strip's "name · mm:ss မှ ဆက်နားထောင်ရန်"
                // shape; an unrecorded download keeps today's
                // generic line, never a guessed name.
                String libSd = Fx.stripLibSayadaw(MainActivity.this, sp);
                if (sb != null) sb.setText(libSd != null ? libSd + Fx.stripQueuePosSuffix(sp, rKind) + lClockTxt + Lang.t(MainActivity.this, "resume_from") : Lang.t(MainActivity.this, "downloaded_talk") + Fx.stripQueuePosSuffix(sp, rKind) + lClockTxt + Lang.t(MainActivity.this, "resume_from"));
                if (tg != null) tg.setText("▶");
                if (nx != null) Fx.crossfadeStripBtn(nx, false);
                // v7.31: Previous hides with Next in resume mode —
                // stepping back needs a live track exactly like
                // advancing does, and its handler had no resume
                // branch, so a ⏮ tap on a ↺ strip opened the
                // Room/library with ACTION_PREV and played a
                // different talk instead of resuming this one.
                android.view.View pv0 = findViewById(R.id.nowStripPrev);
                if (pv0 != null) Fx.crossfadeStripBtn(pv0, false);
                android.widget.ProgressBar lPb = findViewById(R.id.nowStripProgress);
                if (lPb != null) Fx.stripResumeProgress(lPb, rPos, lDur);
                resumeStripMode = true;
                syncStripPhoto(libSd);
                Fx.showStrip(strip);
                return;
            }
            if (!"room".equals(rKind) || rName.length() == 0 || rTitle.length() == 0
                    || rPage.length() == 0 || rPos <= 5000 || !rMatch) {
                syncStripPhoto(null);
                resumeStripTitle70 = null;
                Fx.hideStrip(strip);
                return;
            }
            boolean rFav = false;
            try {
                java.util.Set<String> ft = sp.getStringSet("favTalks", null);
                if (ft != null) rFav = ft.contains(rUrl);
            } catch (Exception ignored) {}
            // v16.03 (slice 2285): the resume strip's listened tick — the room branch's talk
            // earns the tick after the star/download mark when it is in playedTalks (canonical
            // compare, the 2280 strip order); a not-listened talk reads exactly as today.
            boolean rListened = false;
            try {
                java.util.Set<String> pt = sp.getStringSet("playedTalks", null);
                if (pt != null) rListened = pt.contains(SiteHttp.identityUrl(rUrl));
            } catch (Exception ignored) {}
            int rSec = rPos / 1000;
            String rTime = Fx.stripResumeTime(rSec);
            // v14.03 (slice 1098): the ↺ strip gains its total — the stored
            // duration (v13.96) turns the position-only sub-line into
            // "pos / total" (or "−left" in remaining mode, the live strip's
            // own clock rule) and fills the bar; unknown duration keeps
            // today's exact line and empty bar.
            int rDur = Fx.stripResumeDuration(MainActivity.this, sp, rUrl, null);
            String rClock = Fx.stripClockSuffix(rPos, rDur, Prefs.stripClockRemaining(MainActivity.this));
            String want70 = "↺ " + rTitle + (rFav ? " ★" : "") + Fx.stripResumeDownloadMark(MainActivity.this, sp, rUrl) + (rListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(MainActivity.this, sp) + Fx.resumeWaitSuffix2872(MainActivity.this, sp, false) + Fx.modeSuffix2822(MainActivity.this);
            meltResumeStripTitle70(tx, want70);
            if (sb != null) sb.setText(rName + Fx.stripQueuePosSuffix(sp, rKind) + (rClock.length() > 0 ? rClock : " · " + rTime) + Lang.t(MainActivity.this, "resume_from"));
            if (tg != null) tg.setText("▶");
            if (nx != null) Fx.crossfadeStripBtn(nx, false);
            // v7.31: same Previous hide as the library resume
            // branch above — a ↺ strip never shows ⏮.
            android.view.View pv0 = findViewById(R.id.nowStripPrev);
            if (pv0 != null) Fx.crossfadeStripBtn(pv0, false);
            android.widget.ProgressBar rPb = findViewById(R.id.nowStripProgress);
            if (rPb != null) Fx.stripResumeProgress(rPb, rPos, rDur);
            resumeStripMode = true;
            syncStripPhoto(rName);
            Fx.showStrip(strip);
            return;
        }
        resumeStripMode = false;
        resumeStripTitle70 = null; // v14.70: live branch owns tx via fadeStripText from here
        // v15.26 (slice 1791): the strip Next/Prev buttons melt in/out instead of popping on the resume <-> live mode flip — both buttons ride Fx.crossfadeStripBtn from here (the two resume branches above hide through the same helper); the toggle glyph + title stay instant per v14.16.
        if (nx != null) Fx.crossfadeStripBtn(nx, true);
        // v7.31: Previous returns with Next on a live session
        // (it was never hidden by layout, only left visible
        // through resume mode by the missing sync above).
        android.view.View pv0 = findViewById(R.id.nowStripPrev);
        if (pv0 != null) Fx.crossfadeStripBtn(pv0, true);
        String kind = sp.getString("lastKind", "");
        // v4.30: a real mini-player shows title over artist, not
        // one combined line — the strip's old "name — title"
        // string is split here; the suffix marks below still land
        // on the title line, and the sub line names the sayadaw
        // (Room) or the saved-file source (library).
        // v13.94 (F-920 F-NEW-5): the strip names a stream still loading or
        // already failed — until now both read exactly like a paused talk
        // (▶ + title). Buffering borrows the Room's own word
        // (notif_state_buffering, the drawer-row / status-line prefix); a
        // failure borrows the Settings ⚠ mark. Error wins: the two states
        // are exclusive by construction (isBuffering() requires !trackError)
        // and both flags clear on every new play, so neither sticks to the
        // next talk. Resume mode is untouched (no live track there).
        String statePre94 = AudioService.liveTrackError ? "⚠ "
                : (AudioService.liveBuffering ? Lang.t(MainActivity.this, "notif_state_buffering") + " " : "");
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
                String libSd = Fx.stripLibSayadaw(MainActivity.this, sp);
                subText = libSd != null ? libSd : Lang.t(MainActivity.this, "downloaded_talk");
            }
        }
        if (text == null) { syncStripPhoto(null); Fx.hideStrip(strip); return; }
        // v4.26: the mini strip names a favourite sounding talk -
        // every other now-playing surface (Room line, drawer rows,
        // library rows) carries its star, but the strip back on
        // Main never did. Room sessions check lastUrl against
        // favTalks directly; library sessions reverse the Room's
        // dlMap (URL -> filename, same map the library's own
        // mark cache reads) from lastLibPath. A 1s tick refresh
        // keeps it true after a favour or a clear-favs return.
        boolean stripFav = false;
        try {
            java.util.Set<String> ft = sp.getStringSet("favTalks", null);
            if (ft != null) {
                if ("room".equals(kind)) {
                    stripFav = ft.contains(sp.getString("lastUrl", ""));
                } else if ("lib".equals(kind)) {
                    String lp = sp.getString("lastLibPath", "");
                    if (lp.length() > 0) {
                        String fn = new java.io.File(lp).getName();
                        org.json.JSONObject map =
                                new org.json.JSONObject(sp.getString("dlMap", "{}"));
                        java.util.Iterator<String> keys = map.keys();
                        // v8.49: exactly-one claimant, never the first favourited one —
                        // a dual-claimed file showed ★ when the OTHER talk was favourited
                        // (v8.46 library-strip class, here on the Main/Talks/Settings strips).
                        int nClaim49 = 0;
                        String onlyClaim49 = null;
                        while (keys.hasNext()) {
                            String u = keys.next();
                            if (fn.equals(map.optString(u, ""))) { nClaim49++; onlyClaim49 = u; }
                        }
                        if (nClaim49 == 1 && onlyClaim49 != null && ft.contains(SiteHttp.identityUrl(onlyClaim49))) stripFav = true;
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
            String dlMarkLive = Fx.stripResumeDownloadMark(MainActivity.this, sp, sp.getString("lastUrl", ""));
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
        text += Fx.stripListenedTick(MainActivity.this, sp);
        text += Fx.bookmarkPlaylistSuffix3262(MainActivity.this, sp); // v17.17 (slice 3262, D1): strip bookmark/playlist counts after the tick, before sleep -- the structural melt carries a count flip
        // v4.25: the mini strip names a running sleep timer — a
        // listener back on Main had no bedtime cue at all (the
        // countdown lived only in Settings and, now, the Room).
        // The service's liveSleepActive flag covers armed and
        // pause-suspended timers and clears on cancel, fire and
        // stop, so the mark never outlives the timer; a fired
        // timer clears before the strip's next 1s tick. Suffix,
        // not a new view, and the strip's own tap/long-press
        // behaviour is untouched.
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
                    ? " 😴 " + Lang.t(MainActivity.this, "sleep_end")
                    : " 😴 ⏸ " + Lang.t(MainActivity.this, "sleep_end");
            else if (sr > 0) text += AudioService.livePlaying
                    ? " 😴 " + AudioService.sleepClock(sr)
                    : " 😴 ⏸ " + AudioService.sleepClock(sr);
            else text += " 😴";
        }
        // v4.27: the mini strip names downloads in progress
        // (" ⏳ N") beside ★/😴 — a listener back on Main
        // had no download cue at all (the drawer rows and
        // the library footer are both a screen away).
        // App-scoped (Dhamma destination or a dlMap source
        // URL), refreshed on the strip's own 1s tick.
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
                                // v13.59 (887 F-NEW-1, F945-2/F942-1): dlUrls holds https keys — the DM source may be the http form.
                                || (src != null && dlUrls != null && (dlUrls.contains(src) || dlUrls.contains(SiteHttp.identityUrl(src))))) progN++;
                    }
                } finally { c.close(); }
            }
            if (progN > 0) text += " ⏳ " + progN;
        } catch (Exception ignored) {}
        // v4.67: the mini strip reads the hand queue — the last
        // now-playing surface that did not. The Room drawer header
        // (v4.32), the Talks chooser header (v4.65) and the library
        // footer (v4.66) all carry "· ◈ N", but back on Main a
        // listener saw only ★/😴/⏳ and had no cue that the strip's
        // own Next button would play a hand-queued talk first
        // (Room/library ACTION_NEXT consume the queue head, v4.32
        // / v4.57), not the list-next talk. Room sessions count
        // this sayadaw's saved queue (Prefs.savedQueue, the same
        // store the Room restores from, v4.37); library sessions
        // count saved queue paths that still exist as files, the
        // library's own stale-drop rule, so a deleted file never
        // inflates the count. Suffix only, no new view; the 1s
        // tick re-reads it, so a queue built in the Room, chooser
        // or library lands here within a second of returning to
        // Main. Resume mode is untouched (no live track, Next
        // hidden there), and a zero/empty queue adds nothing.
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
            // v4.77) is untouched; an all-playing queue still
            // toasts empty on open, as today.
            String curUrl = sp.getString("lastUrl", "");
            String curLib = sp.getString("lastLibPath", "");
            int qN = 0;
            if ("room".equals(kind)) {
                String saved = Prefs.savedQueue(MainActivity.this,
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
                String saved = Prefs.savedQueueLib(MainActivity.this);
                if (saved.length() > 0) {
                    for (String line : saved.split("\n"))
                        if (line.trim().length() > 0
                                && new java.io.File(line.trim()).isFile()
                                && !line.trim().equals(curLib)) qN++;
                }
            }
            if (qN > 0) text += " · ◈ " + qN;
        } catch (Exception ignored) {}
        // v4.29: a finished talk used to read on the strip exactly
        // like a paused one (▶ + title) — the strip is the one
        // now-playing surface with no bind, so it reads the
        // service's liveEnded flag on its own 1s tick. A replay
        // or auto-advance clears the flag before the next tick.
        if (AudioService.liveEnded) text += " · " + Lang.t(MainActivity.this, "notif_state_ended");
        // v16.51 (slice 2825, D4): the strip title gains the speed + repeat/shuffle suffix -- Fx.modeSuffix2822, the D1 widget helper with the notification card's v5.40/v5.41 composition (" · 1.5x · 🔂 🔀"), empty at defaults so a default strip reads exactly as before. State text on the existing title, not a button: the banned strip Speed/Repeat/Shuffle buttons stay out, no new view, no new Lang key. Appended after the liveEnded suffix on the strip's own 1s tick, so a mode change shows within a second on all four strips.
        text += Fx.modeSuffix2822(MainActivity.this);
        // v14.21 (slice 1675): the strip title/sub fade on a talk
        // change, keyed on the talk itself (Room URL / library
        // path) — the composed strings tick every second (sleep
        // countdown on the title, live clock on the sub), so the
        // text can never be the key.
        String stripTalkId = "room".equals(kind) ? sp.getString("lastUrl", "") : sp.getString("lastLibPath", "");
        if (tx != null) Fx.fadeStripText(tx, text, stripTalkId);
        // v5.32: live clock on the strip — sayadaw name + elapsed/total.
        android.widget.ProgressBar pb = findViewById(R.id.nowStripProgress);
        // v16.01 (slice 2271): strip queue position — the Room's
        // "N / M" lands after the sayadaw name, before the clock.
        // v16.57 (slice 2883, D4): the strip sub also names the
        // finish-by wall time while playing ("-42:10 - 21:43",
        // speed-adjusted) -- the Room centre, notification card
        // and sleep pickers already do via the 2804 helper; the
        // strips showed the clock only. Self-gating: paused /
        // no-track / unknown length appends nothing.
        if (subText != null) subText += Fx.stripQueuePosSuffix(sp, kind) + Fx.stripClockSuffixForStrip(pb, AudioService.livePositionMs, AudioService.liveDurationMs, Prefs.stripClockRemaining(MainActivity.this)) + Fx.sleepEndOfTalkSuffix2804(MainActivity.this);
        if (sb != null && subText != null) Fx.fadeStripText(sb, subText, stripTalkId);
        // v4.30: the progress bar itself — the service's own 1s
        // tick (livePositionMs/liveDurationMs) feeds it, so the
        // strip shows where the talk is without ever binding.
        // Paused it freezes at the held position; a zero or
        // unknown duration reads empty, never a stale fraction.
        Fx.syncStripProgress(pb); // v7.93: skips while a mini-seek drag is in flight
        // v4.16: the toggle glyph used to be a static ⏯ from the
        // layout — it read the same whether the talk played or
        // sat paused, so it lied half the time. It now follows
        // AudioService.livePlaying (1s tick, no bind, same live
        // rule as the strip itself): ⏸ while sounding, ▶ paused.
        if (tg != null) Fx.flipStripGlyph(tg, AudioService.livePlaying);
        // v6.00: live strip's portrait — Room names lastName, library
        // names its recorded sayadaw (Fx.stripLibSayadaw, null when
        // unrecorded); both resolve through syncStripPhoto's
        // exact-name catalog match, never a guessed face.
        syncStripPhoto("room".equals(kind) ? sp.getString("lastName", "")
                : ("lib".equals(kind) ? Fx.stripLibSayadaw(MainActivity.this, sp) : null));
        // v16.44 (slice 2750, D4): mini-player strip EQ badge — the
        // v15.33 grid-card twin on the strip photo's bottom-right
        // corner: the same bars view dances while the talk sounds
        // and rests low and equal while paused (the twin's 180ms
        // ease-down on pause), and melts in/out through the
        // crossfade helper — GONE unless a live session is showing
        // AND the strip photo is showing (the photo gate reads the
        // photo-name field, the same gate the photo sync already
        // carries, so a text-only strip never wears a stray pill).
        // The two calls ride every 1s tick in the live branch beside
        // the glyph flip above, in the twin's order; the dance call
        // is idempotent, so a tick rebind never restarts the dance,
        // and the crossfade no-ops on the state already showing.
        // The resume branch calls neither — a resume strip has no
        // sounding talk. Display-only: no queue add, no playback
        // call, no strip show/hide change, no glyph change; the
        // crossfade helper owns the badge's visibility, never a
        // direct visibility write here.
        android.view.View stripEqBadge = findViewById(R.id.stripEqBadge);
        com.h2h.dhamma.EqBarsView stripEqBars = stripEqBadge == null ? null : (com.h2h.dhamma.EqBarsView) stripEqBadge.findViewById(R.id.stripEqBars);
        if (stripEqBars != null) stripEqBars.setPlaying(AudioService.livePlaying);
        if (stripEqBadge != null) Fx.crossfadeEqBadge(stripEqBadge, AudioService.liveSession && stripPhotoName != null);
        Fx.showStrip(strip);
    }

    // v15.43 (slice 1927): "What's new" — the once-per-version
    // release note (Spotify / YouTube Music / Apple Music all
    // announce the new version on first launch after an update).
    // The gate is WhatsNew.shouldShow: a stored code exists (not
    // a fresh install — a first install seeds silently, never
    // shows) and is older than the running build. The record lands
    // in the dialog's dismiss listener, so a back-press, the OK
    // button and a rotation all count as shown exactly once per
    // version; a kill before the dialog appears leaves the code
    // unrecorded, so the note still shows on the next launch.
    // The update gate wins the screen: when the blocking update
    // dialog is visible this returns without showing. The 900ms
    // post in onResume lands after the 240ms entrance and after
    // the update check has usually resolved; if the check is still
    // in flight the block dialog simply appears over this one and
    // the note waits for the next launch — the record is written
    // only on dismiss, so nothing is lost.
    private boolean whatsNewShowing = false;

    private void maybeShowWhatsNew() {
        if (isFinishing() || isDestroyed() || whatsNewShowing) return;
        if (UpdateChecker.isBlockVisible()) return;
        int current = UpdateChecker.installedCode(this);
        if (current <= 0) return;
        android.content.SharedPreferences sp = getSharedPreferences("dhamma", MODE_PRIVATE);
        int stored = sp.getInt(WhatsNew.PREF_KEY, 0);
        if (!WhatsNew.shouldShow(stored, current)) {
            if (stored == 0) sp.edit().putInt(WhatsNew.PREF_KEY, current).apply();
            return;
        }
        whatsNewShowing = true;
        final int showCode = current;
        // v16.63 (slice 2943, D5): dialog-answer adoption
        // on Main -- the what's-new dialog is the last
        // AlertDialog in the app; its OK button squashes +
        // tap-blips through Fx.dialogAnswer (see D1 Fx).
        // dialogAnswer takes only the show slot pre-show,
        // so the dismiss listener below keeps its slot.
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(MainActivity.this)
                .setTitle(Lang.t(MainActivity.this, WhatsNew.TITLE_KEY))
                .setMessage(Lang.t(MainActivity.this, WhatsNew.bodyKey(current)))
                .setPositiveButton(Lang.t(MainActivity.this, WhatsNew.OK_KEY), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) { d.dismiss(); }
                })
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                whatsNewShowing = false;
                try {
                    getSharedPreferences("dhamma", MODE_PRIVATE).edit().putInt(WhatsNew.PREF_KEY, showCode).apply();
                } catch (Exception ignored) {}
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
    }

    private void startMainPulseTick() {
        if (mainPulseTick != null) return;
        mainPulseTick = new Runnable() {
            @Override public void run() {
                if (mainPulseTick == null) return;
                try {
                    syncMainPulseFromVisibleCards();
                    syncNavPlayerLiveTint(cachedNight ? android.graphics.Color.parseColor("#FFF6E0")
                            : android.graphics.Color.parseColor("#3B2314"),
                            android.graphics.Color.parseColor("#C9A227"));
                    syncNowStrip(); // v4.15: mini now-playing strip, below
                    // v11.15: rebind the grid exactly when the ended
                    // state flips — a talk ending while Main sits on
                    // top must drop its ▶ mark within a tick, not on
                    // the next scroll; steady ticks never touch it.
                    // v12.38: same rule for the sounding name — a
                    // stop or a sayadaw switch while Main sits on
                    // top moves no ended flag, so the v11.15 check
                    // alone left the ▶ mark stale (pulse moved,
                    // mark did not). The effective sounding name
                    // (null when ended, else the visual helper,
                    // the exact value getView marks against) is
                    // tracked beside it; a change rebinds once,
                    // steady ticks still never touch the grid.
                    String sndNow38 = AudioService.liveEnded ? null : soundingSayadawNameVisual();
                    // v16.13 (slice 2401, D5): the title the sounding card would show — a talk can change under the same sayadaw (auto-advance), which moves no sounding name / ended / error / buffering / playing flag, so without this leg the card's title would go stale until the next scroll; null when nothing sounds, so the hide leg is the same comparison.
                    String titleNow2401 = sndNow38 == null ? null : AudioService.liveTitle;
                    if (AudioService.liveEnded != mainGridEnded
                            || (sndNow38 == null ? mainGridSounding != null
                                    : !sndNow38.equals(mainGridSounding))
                            || AudioService.liveTrackError != mainGridFailed
                            || AudioService.liveBuffering != mainGridBuffering
                            || AudioService.livePlaying != mainGridPlaying
                            || (titleNow2401 == null ? mainGridTitle2401 != null
                                    : !titleNow2401.equals(mainGridTitle2401))) {
                        mainGridEnded = AudioService.liveEnded;
                        mainGridSounding = sndNow38;
                        mainGridFailed = AudioService.liveTrackError;
                        mainGridBuffering = AudioService.liveBuffering;
                        mainGridPlaying = AudioService.livePlaying;
                        mainGridTitle2401 = titleNow2401;
                        // v15.42 (slice 1926): a finished new talk
                        // drops its sayadaw from the dot set, so the
                        // card loses its dot on the rebind below.
                        refreshGridNewDots(); // v15.41 (slice 1921): a finished new talk clears its card dot
                        if (adapter != null) adapter.notifyDataSetChanged();
                        // v17.01 (slice 3182): the search rows
                        // rebind on the same flip -- the
                        // sounding mark/tile/colour move with
                        // the grid card, never stale under an
                        // auto-advance while results sit open;
                        // the refresh re-reads the snapshots
                        // first (the lists' detector shape),
                        // silent pass, visibility untouched.
                        if (talkResultsList2353 != null && !talkHits2353.isEmpty()
                                && talkResultsList2353.getVisibility() == android.view.View.VISIBLE)
                            refreshTalkResults2353(false);
                        // v15.98 (slice 2254): the jump button is gone on his order.
                    }
                } finally {
                    // v11.78: a throw above used to abort the re-post
                    // and freeze the strip/pulse/nav tint for the rest
                    // of the visible session (v11.76 Talks twin) —
                    // the re-post now always runs; the null guard
                    // keeps a tick stopped mid-run from resurrecting.
                    if (mainPulseTick != null) mainPulseHandler.postDelayed(this, 1000);
                }
            }
        };
        mainPulseHandler.post(mainPulseTick);
    }

    private void stopMainPulseTick() {
        if (mainPulseTick != null) {
            mainPulseHandler.removeCallbacks(mainPulseTick);
            mainPulseTick = null;
        }
        stopMainPulse();
    }

    // v1.81: report the leave + schedule the background check — this
    // screen never bound to the service, so without the check a Home
    // press from here kept playing even with background-off (see
    // AppForeground; in-app navigation re-resumes before it fires).
    @Override
    protected void onPause() {
        super.onPause();
        // v3.97: anchor the live session's sayadaw for the return
        // glide — taken here, when Main is actually left, so a
        // rotation's own onPause re-anchors to the current sayadaw
        // and can never fire a glide on its onResume.
        mainReturnAnchorName = getSharedPreferences("dhamma", MODE_PRIVATE)
                .getString("lastName", "");
        // v3.99: never strand the sounding-card breath on a hidden
        // view — the tick stops with the screen, like the library
        // pulse stop on its onPause (v2.25).
        stopMainPulseTick();
        // v15.98 (slice 2255): the strip ring is gone on his order — no breath to stop here.
        // v10.08: stop listening while hidden — onResume re-registers.
        if (mainDlCompleteRegistered && mainDlCompleteReceiver != null) {
            try { unregisterReceiver(mainDlCompleteReceiver); } catch (Exception ignored) {}
            mainDlCompleteRegistered = false;
        }
        // v2.35: never strand the theme toggle mid-spin.
        Fx.cancelSpin(themeToggle);
        AppForeground.activityPaused();
        AppForeground.scheduleBackgroundCheck(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // v13.08: detach the liquid-glass surfaces — the drawable is
        // the view's background and its callback pins the dead view +
        // its destroyed activity in GlassBlur's static map on every
        // rotation (the v13.05 weak view ref did not fix this).
        GlassBlur.detach(searchField);
        GlassBlur.detach(navBar);
        GlassBlur.detach(findViewById(R.id.nowStrip));
        // v13.10 (F5): dismiss the update block so a rotation never
        // leaks its window (WindowLeaked) — the next onCreate re-shows
        // it from the pending update, so nothing is lost.
        UpdateChecker.dismissBlock();
    }

    // v1.48: rotating the phone used to wipe the search text (and the
    // filtered grid with it) — keep the query across recreation.
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("q", searchField != null ? searchField.getText().toString() : query);
        // v13.16: the no-match toast guard used to die on rotation —
        // the query survived but lastEmptyToastQuery reset to null,
        // so deleting a char and retyping the same no-match query
        // toasted again. Save it beside the query.
        outState.putString("lastEmptyToastQuery", lastEmptyToastQuery);
        // v1.55: rotation dropped the grid back to the top (the Talks
        // list got its scroll saved in v1.54, the main grid never did).
        if (gridView != null) outState.putInt("scrollPos", gridView.getFirstVisiblePosition());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !Prefs.notiPermAsked(this)) {
            // v1.72: ask once (see Prefs) — the old code re-prompted
            // on every cold start and every rotation after a decline.
            Prefs.setNotiPermAsked(this, true);
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        setContentView(R.layout.activity_main);
        // v13.09 (widget F3): a force-stop cancels every widget
        // PendingIntent, and the host keeps the dead-intent
        // RemoteViews — the widget buttons stay dead until the
        // next in-app play. Reboot and app update self-heal
        // (APPWIDGET_UPDATE), force-stop is the unique hole. The
        // app icon is the way back in after one, so re-issue the
        // widget's intents on every Main launch: refresh() rebuilds
        // the RemoteViews with fresh PendingIntents, and returns
        // early when no widget is placed.
        DhammaWidgetProvider.refresh(this);
        favs = new HashSet<String>(getSharedPreferences("dhamma", MODE_PRIVATE)
                .getStringSet("favs", new HashSet<String>()));
        rootView = findViewById(R.id.root);
        // v13.32 (M9): the four header views are guarded below —
        // a missing id used to NPE on launch (all four exist
        // today, so this is latent robustness, same class as
        // the v13.30 catalog guards).
        titleText = findViewById(R.id.titleText);
        // v4.12: tap the app name to glide back to the top of the
        // grid (streaming-app tap-to-top, on the existing title —
        // no new view, no new button). A tap with an empty grid is
        // a no-op; the grid itself, search and theme are untouched.
        // v16.68 (slice 2993, D5): the title answers the
        // finger on DOWN too, not only blipping on click --
        // the shared squash themeToggle beside it carries.
        // Fx.press returns false, so the tap, the v4.18
        // long-press glide and the entrance rise (alpha +
        // translationY, no scale) are untouched.
        if (titleText != null) Fx.press(titleText);
        if (titleText != null) titleText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.tap(MainActivity.this);
                // v4.22: a scroll-to-top under an open keyboard
                // revealed nothing — the keyboard kept covering
                // the grid's lower half. Hide it with the scroll.
                hideKeyboard(v);
                if (gridView != null) gridView.smoothScrollToPosition(0);
            }
        });
        // v4.18: long-press the app name glides the grid to the
        // sounding sayadaw's card (tap still goes to the top,
        // v4.12) — the fresh-open landing (v3.98) fires once and
        // the return-glide (v3.97) only on a changed sayadaw, so
        // after browsing away the sounding card was unreachable
        // without hunting, the mirror of the Talks title
        // long-press (v4.15). No live Room session, or a sounding
        // sayadaw filtered out by the search box, toasts instead
        // of scrolling nowhere.
        // v12.22: the visual helper, not the Room-only one — a
        // library session used to toast "no playing sayadaw"
        // while its talk was sounding and its sayadaw's card sat
        // in the grid, the same lib-blindness v11.94 fixed for
        // the ▶ mark / pulse / nav glow. The glide only scrolls
        // the grid (no Room entry, no routing), so the v11.94
        // "routing sites stay Room-only" rule never covered it —
        // the card tap below still uses the Room helper, and the
        // automatic fresh-open / return glides stay Room-only as
        // v11.94 left them (their anchor is lastName-based).
        // Unrecorded lib sayadaw (null) still toasts, as today.
        if (titleText != null) titleText.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                String sounding = soundingSayadawNameVisual();
                if (sounding != null && gridView != null && shown != null) {
                    for (int i = 0; i < shown.size(); i++) {
                        if (sounding.equals(shown.get(i).name)) {
                            Fx.tap(MainActivity.this);
                            gridView.smoothScrollToPosition(i);
                            return true;
                        }
                    }
                }
                Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "no_playing_sayadaw"), Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        themeToggle = findViewById(R.id.themeToggle);
        if (themeToggle != null) themeToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v2.23: theme transition — dip, swap, rise, instead
                // of the instant colour flash the toggle had before.
                // v2.35: the toggle itself spins one full turn with
                // the dip, so the sun/moon visibly flips over.
                Fx.spin(v);
                Prefs.setNight(MainActivity.this, !Prefs.isNight(MainActivity.this));
                Fx.themeDip(rootView, new Runnable() {
                    @Override public void run() { applyThemeAndFont(); }
                });
            }
        });
        // v4.17: theme-toggle long-press matches the theme to the
        // clock (day 06–18, night otherwise) instead of flipping
        // it — a one-gesture "auto" for listeners who never want
        // to think about the toggle. Same spin + dip as the tap;
        // an already-matching theme just blips.
        if (themeToggle != null) themeToggle.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                boolean night = hour < 6 || hour >= 18;
                if (night == Prefs.isNight(MainActivity.this)) { Fx.tap(MainActivity.this); return true; }
                Fx.spin(v);
                Prefs.setNight(MainActivity.this, night);
                Fx.themeDip(rootView, new Runnable() {
                    @Override public void run() { applyThemeAndFont(); }
                });
                Toast.makeText(MainActivity.this, night ? Lang.t(MainActivity.this, "theme_night") : Lang.t(MainActivity.this, "theme_day"), Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        navBar = findViewById(R.id.navBar);
        navPlayerItem = findViewById(R.id.navPlayerItem);
        navSettingsItem = findViewById(R.id.navSettingsItem);
        if (navPlayerItem != null) navPlayerItem.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                android.content.SharedPreferences sp = getSharedPreferences("dhamma", MODE_PRIVATE);
                // v1.93: the newest session may be a downloaded
                // file, not a Room talk — v1.92 fixed the
                // notification tap for that case, but this nav
                // still refused it (lastPage empty) even while the
                // file played. A library session whose file still
                // exists returns to the library; a deleted file (or
                // no session at all) keeps the old refusal instead
                // of opening a stale Room talk.
                if ("lib".equals(sp.getString("lastKind", ""))) {
                    String lp = sp.getString("lastLibPath", "");
                    if (lp.length() > 0 && new java.io.File(lp).isFile()) {
                        Fx.tap(MainActivity.this);
                        // v2.36: nav morph — the nav items squash
                        // under the finger (v2.11 press) but had no
                        // click beat of their own, unlike the star
                        // (v2.28) and the Room list toggle (v2.22);
                        // a successful nav tap now pops with the
                        // shared morph beat. Refusal toasts (no
                        // session yet) do not morph, so a dead tap
                        // never reads as a successful one.
                        Fx.morph(v);
                        // v1.94: land on the file being resumed, not
                        // the top of the library (see jumpPath there).
                        Intent li = new Intent(MainActivity.this, DownloadedActivity.class);
                        li.putExtra("jumpPath", lp);
                        // v8.58: in dead-library resume mode the nav
                        // tap resumes the file from its saved spot
                        // like the strip tap already does (Main
                        // strip, Talks strip, Settings strip and
                        // the library's own strip all pass
                        // autoPlayPath in resume mode) — before
                        // this, only the strip resumed while the
                        // nav merely glided to the row and the
                        // listener had to tap the file again, even
                        // though the ↺ strip was showing. Live
                        // sessions keep the glide-only path: the
                        // field is false then, and the library's
                        // applyAutoPlayOnce glides anyway when the
                        // file is already the sounding track.
                        // v12.59: live recheck, not just the cached
                        // flag — resumeStripMode refreshes on the 1s
                        // tick, so a session dying <1s before this
                        // tap left the flag false and the tap glided
                        // to the library WITHOUT auto-playing (one
                        // extra tap to resume — the same ≤1s stale-
                        // flag class v12.55/v12.57/v12.58 closed on
                        // Talks/Settings/Downloaded). The strip's
                        // own branch test is !liveSession ||
                        // !liveHasTrack, so this can only auto-play
                        // a genuinely dead session, never a live one.
                        if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) li.putExtra("autoPlayPath", lp);
                        Fx.go(MainActivity.this, li);
                        return;
                    }
                    Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                    return;
                }
                String page = sp.getString("lastPage", "");
                if (page.length() == 0) {
                    Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent i = new Intent(MainActivity.this, RoomActivity.class);
                i.putExtra("name", sp.getString("lastName", ""));
                i.putExtra("group", sp.getString("lastGroup", ""));
                i.putExtra("url", page);
                i.putExtra("photo", sp.getString("lastPhoto", ""));
                i.putExtra("autoUrl", sp.getString("lastUrl", ""));
                i.putExtra("autoTitle", sp.getString("lastTitle", ""));
                Fx.tap(MainActivity.this);
                Fx.morph(v); // v2.36: nav morph, same beat as above
                // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): this tap carries no CLEAR_TOP flags, so a Room alive in the stack still gets a second Room exactly as today (plain Fx.go, pre-existing behaviour, untouched); a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent and extras untouched.
                if (RoomActivity.roomInStack()) Fx.go(MainActivity.this, i);
                else Fx.goShared(MainActivity.this, i, findViewById(R.id.nowStripPhoto));
            }
        });
        // v4.16: long-press the Mp3 Player nav item stops the
        // session outright (service intent, no bind — the same
        // stop the mini strip's long-press already does, with a
        // toast here so a nav stop never reads as silent). Tap
        // still returns to the player; nothing else changes.
        // v7.25: in dead-resume mode there is no session to stop
        // — the strip's own long-press deliberately dismisses
        // the saved spot instead of toasting a phantom stop
        // (v4.60), but this nav long-press still sent ACTION_STOP
        // to a trackless service and toasted "တရား ရပ်ထားသည်"
        // while the spot survived untouched. Hand it to the strip
        // like the toggle long-press already does, so the same
        // press dismisses the spot with the dismiss toast; live
        // (incl. paused) sessions keep the stop path below.
        // v12.59: live recheck, not just the cached flag —
        // resumeStripMode refreshes on the 1s tick, so a session
        // dying <1s before this long-press left the flag false
        // and the press ACTION_STOPped a trackless service
        // (phantom "talk_stopped" toast, saved spot NOT dismissed
        // — the same ≤1s stale-flag class v12.55/v12.57/v12.58
        // closed on Talks/Settings/Downloaded). The strip's own
        // branch test is !liveSession || !liveHasTrack, so this
        // can only delegate a genuinely dead session to the strip
        // dismiss, never stop a live one.
        if (navPlayerItem != null) navPlayerItem.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                    android.view.View strip = findViewById(R.id.nowStrip);
                    if (strip != null) return strip.performLongClick();
                    return true;
                }
                Intent svc = new Intent(MainActivity.this, AudioService.class);
                svc.setAction(AudioService.ACTION_STOP);
                startService(svc);
                Fx.tap(MainActivity.this);
                Fx.morph(v);
                Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "talk_stopped"), Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        if (navSettingsItem != null) navSettingsItem.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.tap(MainActivity.this);
                Fx.morph(v); // v2.36: nav morph, same beat as above
                Fx.go(MainActivity.this, new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        // v4.18: long-press the Settings nav item opens the
        // downloaded library directly (tap still opens Settings)
        // — the offline shelf is the one screen with no Main
        // shortcut (Settings' own button, v1.36, was the only
        // route), so reaching downloads took two taps through
        // Settings. No new view, no new button.
        if (navSettingsItem != null) navSettingsItem.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(MainActivity.this);
                Fx.morph(v);
                Fx.go(MainActivity.this, new Intent(MainActivity.this, DownloadedActivity.class));
                return true;
            }
        });
        // v4.17: Home nav tap scrolls the grid to the top — the
        // active-tab tap-to-top streaming convention (the title
        // tap already does this, v4.12, but the Home item itself
        // was dead: v2.11 gave it no press because it was the
        // current screen). Tap stays on Main; no navigation.
        android.view.View navMainItem = findViewById(R.id.navMainItem);
        if (navMainItem != null) {
            Fx.press(navMainItem);
            navMainItem.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    // v4.22: same scroll-to-top keyboard rule as
                    // the title tap — the Home item is the thumb
                    // target for the same gesture, so it hides too.
                    hideKeyboard(v);
                    if (gridView != null) gridView.smoothScrollToPosition(0);
                }
            });
            // v4.18: long-press Home resets the browse view —
            // clears the search query (the watcher's filter
            // re-runs, like a typed edit) and scrolls to the top.
            // Tap alone (v4.17) only scrolls, so a filtered grid
            // stayed filtered; the search box's own long-press
            // (v4.17) clears too, but the Home item is the bigger
            // thumb target for a full reset.
            navMainItem.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    if (searchField != null && searchField.getText().length() > 0) searchField.setText("");
                    if (gridView != null) gridView.smoothScrollToPosition(0);
                    return true;
                }
            });
        }
        // v2.11: press feedback reaches the surfaces v2.08 missed —
        // the Day/Night toggle and the two actionable nav items
        // (navMainItem is the current screen, so it gets none).
        // Visual only; clicks still work (Fx.press returns false).
        if (themeToggle != null) Fx.press(themeToggle);
        if (navPlayerItem != null) Fx.press(navPlayerItem);
        if (navSettingsItem != null) Fx.press(navSettingsItem);
        // v4.15: mini now-playing strip wiring (see syncNowStrip).
        // Tap returns to the player with the nav Player branch
        // (library file still on disk -> library, else the Room
        // talk); ⏯ toggles the service track with no bind; a
        // long-press stops the session outright.
        android.view.View nowStrip = findViewById(R.id.nowStrip);
        if (nowStrip != null) {
            Fx.stripSwipe(nowStrip);
            // v4.73: the strip's progress bar seeks (see Fx.miniSeekBar).
            Fx.miniSeekBar(MainActivity.this, nowStrip);
            // v5.33: tap the strip's sub line (sayadaw + clock) flips
            // the shared clock mode elapsed/total <-> remaining and
            // re-syncs at once (the 1s tick would catch it anyway).
            // The sub view consumes the tap, so it no longer opens
            // the player — the title line still does. Its long-press
            // forwards to the strip, so stop/dismiss is unchanged.
            // v13.12 (M7): resume strips show no clock (they
            // return before the live branch), so the flip is a
            // no-op there — the sub line is only a clock control
            // while a live session is showing.
            android.widget.TextView stripSub = findViewById(R.id.nowStripSub);
            if (stripSub != null) {
                // v16.91 (slice 3132): no Fx.press(stripSub)
                // here -- it clobbered stripSwipe's sub-line
                // fling listener (swipe from the clock line
                // was dead); that listener now carries the
                // press squash itself, flip untouched.
                stripSub.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // v13.12 (M7, sim1324): the flip is a live-mode
                        // affordance only — a resume strip shows no
                        // clock, so a flip there was invisible at tap
                        // time and silently re-timed the next live
                        // session. In resume mode (same live recheck
                        // as the dismiss branch, v12.59) the tap is a
                        // deliberate no-op instead of a silent mutation.
                        if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) return;
                        Prefs.setStripClockRemaining(MainActivity.this, !Prefs.stripClockRemaining(MainActivity.this));
                        Fx.tap(MainActivity.this);
                        Fx.morph(v);
                        syncNowStrip();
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
                            Fx.tap(MainActivity.this);
                            Fx.morph(v);
                            Intent li = new Intent(MainActivity.this, DownloadedActivity.class);
                            li.putExtra("jumpPath", lp);
                            // v4.63: in dead-library resume mode
                            // the tap also auto-plays the file from
                            // its saved spot; a live session never
                            // passes this flag, so it still only
                            // glides to the playing file.
                            // v12.59: live recheck, not just the cached
                            // flag — resumeStripMode refreshes on the
                            // 1s tick, so a session dying <1s before
                            // this tap left the flag false and the tap
                            // glided to the library WITHOUT auto-playing
                            // (one extra tap to resume — the same ≤1s
                            // stale-flag class v12.55/v12.57/v12.58
                            // closed on Talks/Settings/Downloaded).
                            // The strip's own branch test is
                            // !liveSession || !liveHasTrack, so this
                            // can only auto-play a genuinely dead
                            // session, never a live one.
                            if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) li.putExtra("autoPlayPath", lp);
                            Fx.go(MainActivity.this, li);
                            return;
                        }
                        Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(MainActivity.this, RoomActivity.class);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.putExtra("autoUrl", sp.getString("lastUrl", ""));
                    i.putExtra("autoTitle", sp.getString("lastTitle", ""));
                    // v13.72: reuse the Room already in the stack, like Talks'
                    // v11.86 fix — the Main strip tap used to push a SECOND Room
                    // for the same talk on top, and Back then showed the first
                    // Room again instead of Main.
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    // v15.29 (slice 1815): shared-element open — the strip
                    // photo grows into the Room header portrait, but only
                    // when no Room is alive in the stack: with CLEAR_TOP
                    // the tap re-delivers into the existing Room via
                    // onNewIntent, and no transition runs for a
                    // re-delivery, so that path keeps the plain nav fade
                    // (RoomActivity.roomInStack). A fresh Room takes the
                    // shared open; Fx.goShared falls back to Fx.go
                    // itself when the photo is hidden or not laid out.
                    if (RoomActivity.roomInStack()) Fx.go(MainActivity.this, i);
                    else Fx.goShared(MainActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
            nowStrip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    // v4.60: in resume mode there is no session to
                    // stop — stopping would toast a lie. A long-
                    // press instead dismisses the resume spot
                    // (lastPos only; the talk itself is untouched,
                    // so reopening it starts from the beginning)
                    // and the next sync hides the strip.
                    // v12.59: live recheck, not just the cached flag —
                    // resumeStripMode refreshes on the 1s tick, so a
                    // session dying <1s before this long-press left
                    // the flag false and the press ACTION_STOPped a
                    // trackless service (phantom "talk_stopped"
                    // toast, saved spot NOT dismissed — the same ≤1s
                    // stale-flag class v12.55/v12.57/v12.58 closed
                    // on Talks/Settings/Downloaded). The strip's own
                    // branch test is !liveSession || !liveHasTrack,
                    // so this can only dismiss a genuinely dead
                    // session, never stop a live one.
                    if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        // v5.34: dismissing the spot must also drop
                        // this talk's per-talk spot, or the promise
                        // in the comment above ("reopening it starts
                        // from the beginning") would be a lie.
                        String dismissUrl = getSharedPreferences("dhamma", MODE_PRIVATE)
                                .getString("lastPosUrl", "");
                        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                                .putInt("lastPos", 0).putString("lastPosUrl", "").apply();
                        if (dismissUrl.length() > 0) Prefs.talkPosRemoveBoth(MainActivity.this, dismissUrl);
                        Fx.tap(MainActivity.this);
                        Fx.morph(v);
                        Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "resume_cleared"), Toast.LENGTH_SHORT).show();
                        syncNowStrip();
                        return true;
                    }
                    Intent svc = new Intent(MainActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_STOP);
                    startService(svc);
                    // v4.21: the strip stop was tap-only — the same stop
                    // from the nav Player item (v4.16) and the strip's own
                    // toggle (v4.17) both pop + say so, so a strip stop
                    // read as a dead press. Same morph + toast as them.
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "talk_stopped"), Toast.LENGTH_SHORT).show();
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
        if (nowToggle != null) Fx.press(nowToggle);
        if (nowToggle != null) nowToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v4.60: in resume mode there is no live track to
                // toggle (a toggle intent on a trackless service
                // just ends it) — the ▶ button re-opens the Room
                // like the strip tap, which resumes from the spot.
                // v12.59: live recheck, not just the cached flag —
                // resumeStripMode refreshes on the 1s tick, so a
                // session dying <1s before this tap left the flag
                // false and the tap ACTION_TOGGLEd a trackless
                // service (dead tap, tap-twice-to-resume — the
                // same ≤1s stale-flag class v12.55/v12.57/v12.58
                // closed on Talks/Settings/Downloaded). The
                // strip's own branch test is !liveSession ||
                // !liveHasTrack, so this can only resume a
                // genuinely dead session, never toggle a live one.
                if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                    android.view.View strip2 = findViewById(R.id.nowStrip);
                    if (strip2 != null) strip2.performClick();
                    return;
                }
                Intent svc = new Intent(MainActivity.this, AudioService.class);
                svc.setAction(AudioService.ACTION_TOGGLE);
                startService(svc);
                Fx.tap(MainActivity.this);
                Fx.morph(v);
                // v4.22: the toggle plays/pauses in place (no
                // navigation to auto-hide the keyboard), so a
                // search keyboard open from typing stayed up over
                // the grid after the tap. Hide it with the toggle.
                hideKeyboard(v);
            }
        });
        // v4.17: mini-strip toggle long-press stops the session
        // outright with a toast — the strip long-press stop
        // (v4.15) and the nav Player long-press stop (v4.16)
        // with feedback, now on the toggle itself, so the small
        // ⏸/▶ target is not a dead end for stopping. Tap still
        // toggles; the child consumes the long-press, so the
        // strip's own silent stop never double-fires.
        if (nowToggle != null) nowToggle.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                // v4.60: resume mode has no session to stop — hand
                // the long-press to the strip, which dismisses the
                // saved spot instead of toasting a phantom stop.
                // v12.59: live recheck, not just the cached flag —
                // resumeStripMode refreshes on the 1s tick, so a
                // session dying <1s before this long-press left the
                // flag false and the press ACTION_STOPped a
                // trackless service (phantom "talk_stopped" toast,
                // saved spot NOT dismissed — the same ≤1s stale-flag
                // class v12.55/v12.57/v12.58 closed on Talks/
                // Settings/Downloaded). The strip's own branch test
                // is !liveSession || !liveHasTrack, so this can only
                // delegate a genuinely dead session to the strip
                // dismiss, never stop a live one.
                if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                    android.view.View strip2 = findViewById(R.id.nowStrip);
                    if (strip2 != null) return strip2.performLongClick();
                    return true;
                }
                Intent svc = new Intent(MainActivity.this, AudioService.class);
                svc.setAction(AudioService.ACTION_STOP);
                startService(svc);
                Fx.tap(MainActivity.this);
                Fx.morph(v);
                Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "talk_stopped"), Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        // v4.30: the mini-player's Next — the strip's toggle
        // plays/pauses in place, but advancing needs the talk
        // list, which only the Room (or the library) owns. So
        // Next routes exactly like the notification's Next
        // button: library sessions to DownloadedActivity's
        // ACTION_NEXT, Room sessions to RoomActivity's
        // ACTION_NEXT with the same sayadaw extras, which
        // advances from the service's current track (pendingNext
        // covers unbound/unloaded). It lands on the player for
        // the next talk, like tapping the strip itself — never
        // a dead press, and no new service action was needed.
        android.view.View nowNext = findViewById(R.id.nowStripNext);
        if (nowNext != null) {
            Fx.press(nowNext);
            nowNext.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.34: same v7.31 resume-mode guard as Prev —
                    // Prev/Toggle/Forward all resume the ↺ talk in
                    // resume mode, but Next had no guard: a tick-
                    // window ⏭ tap ACTION_NEXT-ed into a Room with
                    // no live track, where handleNext finds no
                    // current talk and stays silent instead of
                    // resuming the saved talk like every other
                    // strip transport button. Now it resumes via
                    // the strip tap, exactly like ⏮/⏩/▶ do.
                    // v12.59: live recheck, not just the cached flag —
                    // resumeStripMode refreshes on the 1s tick, so a
                    // session dying <1s before this tap left the flag
                    // false and the tap still ACTION_NEXT-ed into a
                    // trackless Room (the same ≤1s stale-flag class
                    // v12.55/v12.57/v12.58 closed on Talks/Settings/
                    // Downloaded). The strip's own branch test is
                    // !liveSession || !liveHasTrack, so this can only
                    // resume a genuinely dead session, never advance
                    // a live one.
                    if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    hideKeyboard(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(MainActivity.this, DownloadedActivity.class);
                        li.setAction(DownloadedActivity.ACTION_NEXT);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(MainActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(MainActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_NEXT);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(MainActivity.this, i);
                    else Fx.goShared(MainActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }

        android.view.View nowPrev = findViewById(R.id.nowStripPrev);
        if (nowPrev != null) {
            Fx.press(nowPrev);
            nowPrev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.31: belt-and-braces for the tick window
                    // between a session dying and the next sync
                    // hiding this button — a resume-mode ⏮ tap
                    // resumes the ↺ talk like ▶/⏩ do, instead
                    // of ACTION_PREV-ing into a different talk.
                    // v12.59: live recheck, not just the cached flag —
                    // resumeStripMode refreshes on the 1s tick, so a
                    // session dying <1s before this tap left the flag
                    // false and the tap still ACTION_PREV-ed into a
                    // trackless Room (the same ≤1s stale-flag class
                    // v12.55/v12.57/v12.58 closed on Talks/Settings/
                    // Downloaded). The strip's own branch test is
                    // !liveSession || !liveHasTrack, so this can only
                    // resume a genuinely dead session, never rewind
                    // a live one.
                    if (resumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(MainActivity.this);
                    Fx.morph(v);
                    hideKeyboard(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(MainActivity.this, DownloadedActivity.class);
                        li.setAction(DownloadedActivity.ACTION_PREV);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(MainActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "choose_first"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(MainActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_PREV);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(MainActivity.this, i);
                    else Fx.goShared(MainActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }
        gridView = findViewById(R.id.grid);
        // v16.54 (slice 2851, D2): gold overscroll edge glow
        // on the sayadaw grid (Fx.goldEdge2851).
        Fx.goldEdge2851(gridView);
        // v15.98 (slice 2252): the shuffle row is gone on his order — no view to bind here.
        // v15.98 (slice 2251): the shelf + fav-new row are gone on his order — no views to bind here.
        // v15.98 (slice 2250): the five rows are gone on his order — no views to bind here.
        // v15.98 (slice 2253): the recent searches are gone on his order — no views to bind here.
        noResultsText = findViewById(R.id.noResultsText);
        // v16.11 (slice 2353): bind the talk-results list (see the fields above) — the header view carries the honesty note and must be added BEFORE setAdapter; the adapter rows are built in code (two TextViews, title over sayadaw), so no new row layout; a missing list simply never wires, like the guarded noResultsText bind above.
        talkResultsList2353 = findViewById(R.id.talkResultsList);
        // v16.54 (slice 2851, D2): gold overscroll edge glow
        // on the talk-results list (Fx.goldEdge2851).
        Fx.goldEdge2851(talkResultsList2353);
        if (talkResultsList2353 != null) {
            talkNote2353 = new android.widget.TextView(this);
            int pad2353 = (int) (12 * getResources().getDisplayMetrics().density + 0.5f);
            talkNote2353.setPadding(pad2353, pad2353, pad2353, pad2353 / 2);
            talkResultsList2353.addHeaderView(talkNote2353, null, false);
            talkResultsAdapter2353 = new TalkResultsAdapter2353();
            talkResultsList2353.setAdapter(talkResultsAdapter2353);
            talkResultsList2353.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
                @Override public void onItemClick(android.widget.AdapterView<?> p, android.view.View v, int pos, long id) {
                    int hit2353 = pos - talkResultsList2353.getHeaderViewsCount();
                    if (hit2353 < 0 || hit2353 >= talkHits2353.size()) return;
                    openTalkHit2353(talkHits2353.get(hit2353), v);
                }
            });
        }
        // v15.33 (slice 1835): the empty-search view's first text — refreshNoResults re-sets it on every filter pass, but a first paint before any pass must never show a bare view.
        if (noResultsText != null) noResultsText.setText(Lang.t(this, "sayadaw_not_found"));
        adapter = new SayadawAdapter();
        if (gridView != null) gridView.setAdapter(adapter);
        // v15.98 (slice 2254): the jump button is gone on his order — no view to bind here.
        applyGridMode();
        if (gridView != null) gridView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= shown.size()) return;
                openSayadawCard(shown.get(pos), v);
            }
        });

        // v4.16: long-press a sayadaw card toggles its favourite
        // (the same favs set + saveFavs + rows-only refresh the
        // star tap uses, v1.44) — a whole-card target for older
        // listeners instead of hunting the small star. A tap still
        // opens the chooser (or the Room for the sounding card);
        // returning true consumes the long-press so no tap fires.
        if (gridView != null) gridView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= shown.size()) return false;
                Sayadaw s = shown.get(pos);
                boolean nowFav;
                if (favs.contains(s.name)) { favs.remove(s.name); nowFav = false; }
                else { favs.add(s.name); nowFav = true; }
                saveFavs();
                Fx.tap(MainActivity.this);
                Fx.morph(v);
                Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, nowFav ? "fav_added" : "fav_removed"), Toast.LENGTH_SHORT).show();
                showMainFavBurst(nowFav, v); // v15.37 (slice 1877): the burst is the grid-visible half of the like — the toast alone never moved. Fires before the filter branch below rebinds the grid, so the card's centre is still its own; the burst rides on the content root, so the rebind can never take it with the card.
                // v15.98 (slice 2249): no filter to exit any more — the un-star just rebinds the grid (the burst + fav_removed toast above already say what happened).
                refreshGridNewDots(); adapter.notifyDataSetChanged();
                return true;
            }
        });
        bindPullRefresh2400();
        loadCatalog();

        // v12.45: re-read favs after the catalog load — loadCatalog
        // runs the v11.99 alias migration (Prefs.migrateQueueKeys99),
        // which rewrites the STORED favs set alias -> current name,
        // but the field above was loaded BEFORE it ran, so a renamed
        // favourite stayed under its old spelling in memory while
        // the grid binds the current name, for the whole first
        // session after a rename. A long-press toggle in that
        // session then re-poisoned the stored set via saveFavs.
        // Taking the post-migration values here costs nothing when
        // no alias is stored (the same set comes back), and every
        // later load (onResume, toggles) already reads the field.
        favs = new HashSet<String>(getSharedPreferences("dhamma", MODE_PRIVATE)
                .getStringSet("favs", new HashSet<String>()));

        searchField = findViewById(R.id.search);
        // v16.64 (slice 2949, D1): Main search answers
        // focus -- gold ring eases in while typing
        // (Fx.searchFocusRing, see D1 Fx).
        if (searchField != null)
            Fx.searchFocusRing(searchField);
        // v16.68 (slice 2990, D2): the field answers the
        // finger too, not only focus -- DOWN squash like
        // every other tap target. Press returns false, so
        // focus, cursor, keyboard and the long-press
        // clear below are untouched.
        if (searchField != null) Fx.press(searchField);
        // v1.48: restore the pre-rotation query (see onSaveInstanceState).
        if (savedInstanceState != null) query = savedInstanceState.getString("q", "");
        // v13.16: restore the no-match toast guard with the query (see
        // onSaveInstanceState) — a rotated no-match search stays silent
        // until a genuinely new query is typed.
        if (savedInstanceState != null) lastEmptyToastQuery = savedInstanceState.getString("lastEmptyToastQuery", null);
        // v2.07: a rotated grid must not replay its entrance.
        if (savedInstanceState != null) lastGridAnimPos = Integer.MAX_VALUE;
        if (searchField != null) searchField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString();
                applyFilter(!restoringSearch);
            }
        });
        // v4.17: search long-press clears the query — the clear control beside the field is gone on his order (v15.98, slice 2249), so wiping a typed name is the long-press or letter-by-letter delete again. Empty query just blips; a cleared query re-runs the filter through the watcher above, like a typed edit.
        if (searchField != null) searchField.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(MainActivity.this);
                if (searchField.getText().length() > 0) searchField.setText("");
                return true;
            }
        });
        // v4.20: keyboard Search key dismisses the keyboard — the
        // field never had an editor action, so pressing Search on
        // the keyboard did nothing (and a hardware Enter could drop
        // a newline into the query). The Search key now hides the
        // keyboard; the live filter already ran on every keystroke.
        if (searchField != null) searchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        if (searchField != null) searchField.setSingleLine(true);
        if (searchField != null) searchField.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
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
        if (searchField != null && query.length() > 0) {
            restoringSearch = true;
            searchField.setText(query);
            restoringSearch = false;
        }
        applyFilter();
        // v1.55: restore the pre-rotation grid scroll (see)
        // onSaveInstanceState) — the catalog loads synchronously, so
        // the position is valid right after the filter runs.
        if (savedInstanceState != null) {
            int scrollPos = savedInstanceState.getInt("scrollPos", 0);
            if (gridView != null && scrollPos > 0 && scrollPos < shown.size()) gridView.setSelection(scrollPos);
        } else {
            landOnPlayingSayadawOnFreshOpen();
        }
        applyThemeAndFont();
        // v2.07: launch fade — a cold start fades the main screen in
        // instead of cutting to it; rotations skip it (a restored
        // screen must not replay its entrance).
        if (savedInstanceState == null && rootView != null) {
            rootView.setAlpha(0f);
            rootView.animate().alpha(1f).setDuration(400).setStartDelay(60).start();
        }
        // v2.17: premium header entrance — the app-name title, the
        // Day/Night toggle and the search box used to sit flat while
        // the grid cascaded below them (v2.07), so the screen opened
        // top-dead like the Talks title did before v2.16. On a fresh
        // open only, they now fade + rise in order via the existing
        // Fx.entrance() family, choreographed with the root launch
        // fade above and the grid cascade below. Rotations (saved
        // state) and back-stack returns never replay it, and
        // applyThemeAndFont() touches only colour/size/background,
        // never alpha/translation, so the entrance ends cleanly at
        // full opacity. No view added — only existing header views.
        // v2.18: premium nav entrance — the bottom nav bar was the
        // last Main element still appearing instantly while the
        // header (v2.17) and grid (v2.07) poured in, so the screen
        // closed bottom-dead. It now joins the same entrance call
        // as the fourth step (240ms delay), rising in after the
        // header, on a fresh open only; rotations and back-stack
        // returns never replay it, and its press feedback (v2.11)
        // is untouched.
        if (savedInstanceState == null)
            Fx.entrance(titleText, themeToggle, searchField, navBar);
        // v12.68: Wi-Fi auto-download — schedule the 6-hour
        // unmetered check idempotently on launch (same job id
        // overwrites; a disabled toggle schedules nothing, and a
        // scheduling failure never breaks launch — schedule()
        // catches everything itself).
        AutoDownloadJob.schedule(this);
        // v12.95: in-app updater (3D-app force-update system) — checks
        // GitHub for a newer published release on every launch; a
        // newer release shows the blocking update dialog.
        UpdateChecker.check(this);
    }

    // v15.37 (slice 1877): Main grid favourite burst — a gold ★
    // pops at the long-pressed card when it stars a sayadaw, a
    // warm muted ☆ when it un-stars (the Instagram/Spotify like-burst
    // idiom, the 1844 Room shape transposed to the grid: the
    // action's feedback lands where the finger is, not in a toast
    // at the screen edge). The view is created once, lazily, on
    // the content FrameLayout — never on the card, so the filter
    // rebind the long-press may trigger can never recycle it away
    // mid-pop, and never in the layout XML, so no new id or
    // drawable; the glyphs are the file's own ★/☆ and the gold is
    // the app's 0xFFC9A227. The burst sits at the card's centre
    // (the long-press gives no finger point, and the centre is the
    // card's own middle either way), converted from screen to
    // content coordinates so the status bar never shifts it. Two
    // phases on the file's own rhythm: a 180ms pop (scale 0.5 ->
    // 1.15, DecelerateInterpolator, the morph beat) then a 420ms
    // settle + fade (scale -> 1.0, alpha -> 0). 48sp, not the
    // Room's 72sp — a grid card is a quarter of the screen, and
    // the star must sit inside it, not over its neighbours. The
    // star is centre-clamped to the content root so a card at an
    // edge never clips it half off-screen, and the pivot is the
    // measured centre so the scale never walks the glyph. A
    // re-burst cancels the in-flight animator and restarts from
    // the pop (a second hold replaces the first burst, never
    // stacks a second star on top of it); the generation guards
    // the end actions, so a phase-1 end landing after a newer
    // burst started cannot start a stale fade or hide the new
    // star. The morph (v2.09) owns the card's scale and the burst
    // owns its own view, so the two never fight; the burst is
    // non-clickable and non-focusable, so it can never eat a tap.
    // Visual only — the pref write, the toast, the shelf pour and
    // the filter branch above are untouched, and a missing content
    // root or card skips the burst instead of crashing the
    // favourite.
    private void showMainFavBurst(boolean nowFav, android.view.View card) {
        try {
            android.view.View content = findViewById(android.R.id.content);
            if (content == null || !(content instanceof android.view.ViewGroup) || card == null) return;
            if (mainFavBurstView == null) {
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
                mainFavBurstView = tv;
            }
            final android.widget.TextView tv = mainFavBurstView;
            tv.animate().cancel();
            mainFavBurstGen++;
            final int myGen = mainFavBurstGen;
            // v16.59 (slice 2902, D3): the remove star answers
            // warm muted 0xFFB8A284, not neutral grey -- the
            // add star is app gold and every other muted
            // surface in the app is warm, so the grey burst
            // was the one cold glyph. Same warm tone at all
            // five burst sites (Talks, Downloaded, Room
            // drawer, Room altar); shadow already on each.
            tv.setText(nowFav ? "\u2605" : "\u2606");
            tv.setTextColor(nowFav ? 0xFFC9A227 : 0xFFB8A284);
            tv.setVisibility(View.VISIBLE);
            tv.measure(android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                       android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
            int w = tv.getMeasuredWidth();
            int h = tv.getMeasuredHeight();
            tv.setPivotX(w / 2f);
            tv.setPivotY(h / 2f);
            int[] cardLoc = new int[2];
            int[] contentLoc = new int[2];
            card.getLocationOnScreen(cardLoc);
            content.getLocationOnScreen(contentLoc);
            float cx = (cardLoc[0] - contentLoc[0]) + card.getWidth() / 2f;
            float cy = (cardLoc[1] - contentLoc[1]) + card.getHeight() / 2f;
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
                            if (myGen != mainFavBurstGen) return;
                            tv.animate().scaleX(1f).scaleY(1f).alpha(0f).setDuration(420)
                                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                    .withEndAction(new Runnable() {
                                        @Override public void run() {
                                            if (myGen != mainFavBurstGen) return;
                                            tv.setVisibility(View.GONE);
                                            tv.setAlpha(1f);
                                        }
                                    }).start();
                        }
                    }).start();
        } catch (Exception ignored) {}
    }

    // v12.95: back is swallowed while the update block is up — the
    // update comes first, like the 3D app's blocking screen.
    // v13.00: Back on the Main screen must REALLY exit the app.
    // finish() alone left the foreground service (and the process)
    // alive, so the app never cold-started and the updater never saw
    // a new release. Now Back stops the service, closes every
    // activity, and kills the process. (Home keeps background
    // playback going — only Back exits for real.)
    @Override public void onBackPressed() {
        if (UpdateChecker.isBlockVisible()) return;
        exitAppForReal();
    }

    private void exitAppForReal() {
        try { stopService(new Intent(this, AudioService.class)); } catch (Exception ignored) {}
        finishAffinity();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        }, 200);
    }

    private void loadCatalog() {
        InputStream in = null;
        try {
            // v1.47: read the catalog to the end in a loop — a single
            // read() is not guaranteed to fill the buffer, so a large
            // catalog could silently lose its last sayadaws.
            in = getAssets().open("sayadaws.json");
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) > 0) baos.write(buf, 0, read);
            String json = new String(baos.toByteArray(), "UTF-8");
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                // v13.30 (Catalog F3): a bad row must not hide every
                // sayadaw after it — skip a non-object entry instead
                // of aborting the whole loop out of getJSONObject.
                JSONObject o;
                try { o = arr.getJSONObject(i); } catch (Exception ignored) { continue; }
                // v14.22 (catalog 2nd re-check): an object row with no
                // name would add a blank card to the grid — the other
                // six readers all skip empty names (Prefs maps, photo
                // map, History/Playlist caches; the Room/service
                // lookups match by name, so an empty name never
                // matches), so the grid agrees with them here.
                if (o.optString("name", "").length() == 0) continue;
                String url = o.isNull("page_url") ? "" : o.optString("page_url", "");
                String photo = "";
                if (!o.isNull("photo_url")) photo = o.optString("photo_url", "");
                if (photo.length() == 0 && !o.isNull("photo")) photo = o.optString("photo", "");
                // v16.10 (slice 2339): the 5th arg carries the baked talk_count — 0 when the entry has none (a null page_url).
                all.add(new Sayadaw(o.optString("name", ""), o.optString("group", ""), url, photo, o.optInt("talk_count", 0)));
            }
        } catch (Exception e) {
            Toast.makeText(this, Lang.t(this, "catalog_open_failed") + Fx.errDetail(e), Toast.LENGTH_LONG).show();
        } finally {
            // v1.66: same stream-leak class as the talk loaders —
            // a read dying mid-catalog used to skip the close.
            if (in != null) { try { in.close(); } catch (Exception ignored) {} }
        }
        // v11.99: queue-key migration (B-D6) — once per process
        // (Prefs guards it); running it here migrates favs on
        // launch even when no queue is touched this session.
        Prefs.migrateQueueKeys99(this);
        // v13.66: legacy http-row migration (slice 1052) — once
        // per process (Prefs guards it); running it here migrates
        // the five stores + scalars on launch even when none is
        // touched this session.
        Prefs.migrateLegacyHttpRows66(this);
    }

    private void applyFilter() { applyFilter(false); }
    // v13.74 (slice 1065): grid-tap routing extracted verbatim into
    // this helper so the favourites-shelf chips share it: no-link
    // refusal, sounding card -> Room, library session ->
    // Downloaded, else the Talks chooser. Both taps on the same
    // sayadaw can now never disagree. One addition: the long-press
    // handler's bounds guard (a tap with a stale position returns
    // instead of crashing the grid bind).
    private void openSayadawCard(Sayadaw s, android.view.View v) {
        if (s.url == null || s.url.length() == 0 || "null".equals(s.url)) {
            Toast.makeText(MainActivity.this, Lang.t(MainActivity.this, "no_sayadaw_page"), Toast.LENGTH_LONG).show();
            return;
        }
        // v4.15: tapping the sounding sayadaw's own card
        // goes straight to the Room (streaming "tap
        // now-playing goes to the player") instead of the
        // Talks chooser — every other card still opens its
        // chooser. The Room's own re-entry rule (v1.56)
        // keeps the playing talk put instead of restarting
        // it, so this is a return, never a replay.
        String sounding = soundingSayadawName();
        if (sounding != null && sounding.equals(s.name)) {
            android.content.SharedPreferences sp =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            Intent i = new Intent(MainActivity.this, RoomActivity.class);
            i.putExtra("name", s.name);
            i.putExtra("group", s.group);
            i.putExtra("url", s.url);
            i.putExtra("photo", s.photo == null ? "" : s.photo);
            i.putExtra("autoUrl", sp.getString("lastUrl", ""));
            i.putExtra("autoTitle", sp.getString("lastTitle", ""));
            Fx.morph(v);
            Fx.tap(MainActivity.this);
            // v15.30 (slice 1817): the sounding card's photo grows
            // into the Room header portrait — the third shared pair,
            // and the most-tapped one (returning to the player is
            // the grid's commonest Room open). Slice 1816 rejected
            // this share under the STATIC name, rightly: the strip
            // already owns "roomSayadawPhoto" in this window, so a
            // second view with that name would leave the framework
            // mapping the wrong photo. The per-tap unique name is a
            // distinct pair that never collides with the strip's,
            // and the Room takes the same name from the extra in
            // onCreate. Plain Fx.go for the fallback cases stays
            // inside goSharedNamed (hidden / unlaid-out photo).
            String sharedRoomName = Fx.sharedPhotoNameFor(Fx.SHARED_PHOTO_NAME, s.name);
            i.putExtra(Fx.SHARED_PHOTO_NAME_EXTRA, sharedRoomName);
            Fx.goSharedNamed(MainActivity.this, i, v.findViewById(R.id.photo), sharedRoomName);
            return;
        }
        // v13.12 (M5, sim1324): a library session sounds too —
        // the card breathes and shows the EQ badge for it (v15.33,
        // slice 1838 — the "▶ " prefix retired), so tapping it
        // must return to the library, not the Talks chooser.
        // The visual twin is the same name the grid's ▶ mark
        // and pulse use, so the tap can never disagree with
        // what the card shows; the Room branch above already
        // returned for a room session. Same jumpPath glide as
        // the strip tap — a live session glides only, never
        // auto-plays. A file gone from disk falls through to
        // the chooser below, which is still useful.
        android.content.SharedPreferences spLib =
                getSharedPreferences("dhamma", MODE_PRIVATE);
        if ("lib".equals(spLib.getString("lastKind", ""))
                && AudioService.liveSession && AudioService.liveHasTrack
                && !AudioService.liveEnded) {
            String soundingVisual = soundingSayadawNameVisual();
            if (soundingVisual != null && soundingVisual.equals(s.name)) {
                String lp = spLib.getString("lastLibPath", "");
                if (lp.length() > 0 && new java.io.File(lp).isFile()) {
                    Fx.morph(v);
                    Fx.tap(MainActivity.this);
                    Intent li = new Intent(MainActivity.this, DownloadedActivity.class);
                    li.putExtra("jumpPath", lp);
                    Fx.go(MainActivity.this, li);
                    return;
                }
            }
        }
        Intent i = new Intent(MainActivity.this, TalksActivity.class);
        i.putExtra("name", s.name);
        i.putExtra("group", s.group);
        i.putExtra("url", s.url);
        i.putExtra("photo", s.photo == null ? "" : s.photo);
        // v2.39: grid-card click beat — the card squashed under
        // the finger (v2.08 press) but a tap landing on it had
        // no beat of its own, unlike nav (v2.36), Settings
        // choices (v2.37) and Talks rows (v2.38), so the app's
        // entry action — opening a sayadaw's talks — felt
        // flatter than every other tap. It now pops with the
        // shared Fx.morph beat (v2.09) before Fx.go's
        // navigation: the press squash's UP spring-back is
        // replaced by the morph exactly as on nav, and the
        // beat reads through the transition because Main stays
        // in the back stack while it fades out (nav_out 250ms)
        // under the Talks fade-in (300ms). The no-link refusal
        // path returns before it, so a dead tap never reads
        // as a successful one.
        Fx.morph(v);
        Fx.tap(MainActivity.this);
        // v15.30 (slice 1816, unique name in slice 1817):
        // shared-element open — the grid photo grows into the
        // Talks header portrait (the second shared pair after the
        // strip->Room open, slice 1815). The card and the chooser
        // load the SAME portrait through ImageLoader (s.photo
        // travels in the intent), so the framework snapshot hands
        // over to the chooser's real view with no pop. No gating
        // here, unlike the strip taps: TalksActivity is not
        // singleTop and this intent carries no flags, so every grid
        // tap is a fresh chooser — never a re-delivery with no
        // transition to animate. The library branch above returns
        // before this and keeps plain Fx.go (Downloaded has no
        // sayadaw portrait header to land on). The name is per-tap
        // unique (slice 1817): the XML name is shared by every
        // grid row, so sharing under it would fly the last row's
        // photo, not the tapped card's — the chooser takes this
        // name from the extra in onCreate. Fx.goSharedNamed falls
        // back to Fx.go itself when the photo is hidden or not
        // laid out (a tap mid-rebind), so the chooser still opens.
        String sharedTalksName = Fx.sharedPhotoNameFor(Fx.SHARED_TALKS_PHOTO_NAME, s.name);
        i.putExtra(Fx.SHARED_PHOTO_NAME_EXTRA, sharedTalksName);
        Fx.goSharedNamed(MainActivity.this, i, v.findViewById(R.id.photo), sharedTalksName);
    }

    // v15.44 (slice 1936): the grid's shape for the current mode
    // v15.98 (slice 2249): columns + spacings from the pure core for the one grid shape, then a rebind — the grid is always photo cards now.
    private void applyGridMode() {
        if (gridView != null) {
            gridView.setNumColumns(GridViewMode.columns(false));
            float density36 = getResources().getDisplayMetrics().density;
            gridView.setHorizontalSpacing((int) (GridViewMode.hSpacingDp(false) * density36 + 0.5f));
            gridView.setVerticalSpacing((int) (GridViewMode.vSpacingDp(false) * density36 + 0.5f));
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    // v15.98 (slice 2251): the shelf + fav-new row are gone on his order.
    // v15.98 (slice 2253): the recent searches + their helpers are gone on his order.
    // v15.98 (slice 2250): the five rows are gone on his order — their methods lived here.
    // v15.98 (slice 2252): the shuffle row + its helpers are gone on his order.
    private void hideKeyboard(android.view.View v) {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    // v15.33 (slice 1835): the empty-search view — a search matching no sayadaw used to leave a blank grid with only a transient toast (slice 1830); every streaming app names the empty state in place. The view fades in 250ms (the app's settled Fx.fadeIn) when a gesture-driven filter pass empties the grid, and fades out 200ms (the v14.33 sleep-line rhythm) when results return; silent passes (rotation / restore) land instantly, the v1.53 rule. Shown only for a real typed query over a loaded catalogue (the key arrives from applyFilter; null hides) — a still-loading or failed catalogue never reads "not found". The text is re-set only when the key changes, so a steady no-match query never rebinds the line; a mid-fadeOut re-show flows back on from its current alpha (Fx.fadeIn is restart-safe, v3.52, and its gen bump stands the fade-out's end action down, so it can never strand the view GONE), and a silent pass on a mid-fadeOut view parks it at full alpha instead.
    // v16.11 (slice 2353): the talk-results rows — title over sayadaw name, built in code (no new row layout); sizes follow the font-size setting, colours follow the night theme (the grid bind's own #C9BBA3 / #7A6A58 muted pair for the sub-line, WHITE / #3B2314 for the title). Rows are recycled through a two-TextView holder on the row's tag; sizes are re-applied on every bind, so a font-size change on return repaints recycled rows too.
    // v17.03 (slice 3192, D4/D5): the search row's
    // remaining + percent suffixes -- the Favourites
    // shapes verbatim (qTotalRemainSuf2314 /
    // favPctSuf2360, Playlist plRemainSuf3187 /
    // plPctSuf3187): "30:00 left - " and "47% - ",
    // each hidden-when-0, trailing separator only so
    // the row reads "resume - left - % - title" with
    // no doubled separator.
    private String hitRemainSuf3192(long remMs3192) {
        if (remMs3192 > 0) return FavTalkRail.fmtTime((int) remMs3192) + " left \u00B7 ";
        return "";
    }
    private String hitPctSuf3192(float frac3192) {
        if (frac3192 > 0f) return Math.round(frac3192 * 100) + "% \u00B7 ";
        return "";
    }

    private class TalkResultsAdapter2353 extends android.widget.BaseAdapter {
        @Override public int getCount() { return talkHits2353.size(); }
        @Override public Object getItem(int p) { return talkHits2353.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public android.view.View getView(int pos, android.view.View v, android.view.ViewGroup parent) {
            Object[] holder2353;
            if (v == null) {
                android.widget.LinearLayout row2353 = new android.widget.LinearLayout(MainActivity.this);
                row2353.setOrientation(android.widget.LinearLayout.VERTICAL);
                int pad2353 = (int) (12 * getResources().getDisplayMetrics().density + 0.5f);
                row2353.setPadding(pad2353, pad2353 / 2, pad2353, pad2353 / 2);
                // v17.03 (slice 3192, D1): the hit's cover
                // -- every sister row is photo-led (44dp
                // circle, v15.84) and Spotify search leads
                // with cover art; this row was bare text
                // beside them. The cover is the hit's
                // sayadaw (the per-refresh talkPhotoMap3192
                // snapshot, bound below); an uncatalogued
                // sayadaw loads "" and ImageLoader paints
                // the initials fallback. The wrap takes
                // the sister rows' exact size + 8dp margin.
                // v17.03 (slice 3192, D2): the sounding
                // hit's EQ badge on the cover -- the
                // sister rows' badge verbatim (v16.99:
                // eq_badge_bg pill, 3dp padding,
                // EqBarsView 20x18dp bottom|end, 2dp
                // margin), driven below by the same
                // hitPlaying boolean as mark/title/tile;
                // dances only while livePlaying, rests
                // paused. Recycled rows rebind both.
                float d3192 = getResources().getDisplayMetrics().density;
                android.widget.LinearLayout topRow3192 = new android.widget.LinearLayout(MainActivity.this);
                topRow3192.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                topRow3192.setGravity(android.view.Gravity.CENTER_VERTICAL);
                CircleImageView cover3192 = new CircleImageView(MainActivity.this);
                int coverPx3192 = (int) (44 * d3192);
                cover3192.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                android.widget.FrameLayout coverWrap3192 = new android.widget.FrameLayout(MainActivity.this);
                android.widget.LinearLayout.LayoutParams coverLp3192 =
                        new android.widget.LinearLayout.LayoutParams(coverPx3192, coverPx3192);
                coverLp3192.setMargins(0, 0, (int) (8 * d3192), 0);
                coverWrap3192.setLayoutParams(coverLp3192);
                coverWrap3192.addView(cover3192, new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
                android.widget.FrameLayout eqBadge3192 = new android.widget.FrameLayout(MainActivity.this);
                eqBadge3192.setBackgroundResource(R.drawable.eq_badge_bg);
                int eqPad3192 = (int) (3 * d3192);
                eqBadge3192.setPadding(eqPad3192, eqPad3192, eqPad3192, eqPad3192);
                EqBarsView eqBars3192 = new EqBarsView(MainActivity.this);
                eqBadge3192.addView(eqBars3192, new android.widget.FrameLayout.LayoutParams(
                        (int) (20 * d3192), (int) (18 * d3192)));
                android.widget.FrameLayout.LayoutParams eqBadgeLp3192 =
                        new android.widget.FrameLayout.LayoutParams(
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                                android.view.Gravity.BOTTOM | android.view.Gravity.END);
                eqBadgeLp3192.setMargins(0, 0, (int) (2 * d3192), (int) (2 * d3192));
                coverWrap3192.addView(eqBadge3192, eqBadgeLp3192);
                topRow3192.addView(coverWrap3192);
                android.widget.LinearLayout col3192 = new android.widget.LinearLayout(MainActivity.this);
                col3192.setOrientation(android.widget.LinearLayout.VERTICAL);
                android.widget.TextView title2353 = new android.widget.TextView(MainActivity.this);
                col3192.addView(title2353);
                android.widget.TextView sub2353 = new android.widget.TextView(MainActivity.this);
                col3192.addView(sub2353);
                topRow3192.addView(col3192, new android.widget.LinearLayout.LayoutParams(
                        0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                row2353.addView(topRow3192);
                // v17.01 (slice 3182, D5): the partly-heard
                // hit's listened-progress hairline -- the
                // Talks-row line (v13.97) under this row
                // too: 3dp, 4dp below the sub-line,
                // faint-gold track with solid-gold fill
                // split by weight (the Bookmarks v15.90
                // shape). Built once with the row;
                // recycled rows rebind fraction +
                // visibility on every bind below
                // (Fx.crossfadeHairline owns show/hide),
                // GONE until a fraction is set.
                android.widget.LinearLayout hairTrack3182 = new android.widget.LinearLayout(MainActivity.this);
                hairTrack3182.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                hairTrack3182.setBackgroundColor(android.graphics.Color.parseColor("#33C9A227"));
                hairTrack3182.setWeightSum(1f);
                android.widget.LinearLayout.LayoutParams hairParams3182 =
                        new android.widget.LinearLayout.LayoutParams(
                                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                                (int) (3 * getResources().getDisplayMetrics().density + 0.5f));
                hairParams3182.topMargin = (int) (4 * getResources().getDisplayMetrics().density + 0.5f);
                hairTrack3182.setLayoutParams(hairParams3182);
                android.view.View hairFill3182 = new android.view.View(MainActivity.this);
                hairFill3182.setBackgroundColor(android.graphics.Color.parseColor("#C9A227"));
                hairFill3182.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0f));
                android.view.View hairSpace3182 = new android.view.View(MainActivity.this);
                hairSpace3182.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f));
                hairTrack3182.addView(hairFill3182);
                hairTrack3182.addView(hairSpace3182);
                hairTrack3182.setVisibility(android.view.View.GONE);
                row2353.addView(hairTrack3182);
                holder2353 = new Object[]{title2353, sub2353, cover3192, eqBadge3192, eqBars3192};
                row2353.setTag(holder2353);
                // v16.69 (slice 3002, D3): the result row
                // answers the finger on DOWN like the grid
                // cards and Talks rows -- it morphs on
                // click but sat dead through the press.
                // Fx.press returns false: the item click
                // and list scroll are untouched.
                Fx.press(row2353);
                v = row2353;
            } else {
                holder2353 = (Object[]) ((android.widget.LinearLayout) v).getTag();
            }
            // v16.69 (slice 3002, D3): recycle hygiene, the
            // sibling-row idiom -- a row rebound mid-spring
            // or mid-morph never carries a stale squash onto
            // the next hit; press re-arms only on touch.
            v.animate().cancel();
            Fx.cancelPress(v);
            v.setScaleX(1f);
            v.setScaleY(1f);
            TalkIndex.Entry hit2353 = talkHits2353.get(pos);
            // v16.47 (slice 2789, D4): the row names what the listener already knows about this talk -- \u2605 for a favourite, \u2713 for listened-to-the-end (the settled mark order, read from the per-refresh snapshots by canonical identity URL), and the banked length after the sayadaw when one is known. Highlight spans cover only the title/sayadaw regions: the mark prefix offsets the title span, the duration suffix sits after the sayadaw span, so neither can swallow a mark or a clock.
            String hitId2789 = hit2353.url == null ? "" : SiteHttp.identityUrl(hit2353.url);
            if (hitId2789 == null) hitId2789 = hit2353.url;
            // v17.01 (slice 3182, D1): the sounding hit
            // says so -- every sibling row prefixes the
            // sounding talk and golds its title (Talks
            // v4.89, lists v15.64, drawer, grid card);
            // this row showed a sounding talk exactly
            // like a silent one. Same identities as the
            // lists (room lastUrl, library
            // exactly-one-claimant resolve, snapshots in
            // refreshTalkResults2353), liveEnded-gated;
            // the mark names failed/buffering through
            // Fx.soundingRowMark and the title colour
            // melts below. A favourite golds too (the
            // Bookmarks rule); the tick lifts while
            // sounding (v11.08 -- its live position is
            // on the strip, not a finished mark).
            boolean hitPlaying3182 = !AudioService.liveEnded
                    && ((talkPlayingUrl3182.length() > 0 && SiteHttp.sameTalk(hit2353.url, talkPlayingUrl3182))
                            || (talkPlayingLibUrl3182.length() > 0 && SiteHttp.sameTalk(hit2353.url, talkPlayingLibUrl3182)));
            boolean hitFav3182 = talkFavSet2789.contains(hitId2789);
            boolean hitPlayed3182 = !hitPlaying3182 && talkPlayedSet2789.contains(hitId2789);
            // v17.01 (slice 3182, D2): the downloaded hit
            // badges -- the chooser/library/list order
            // (play, star, badge, tick), so a hit already
            // on the phone reads offline at a glance.
            // The set is the refresh snapshot (dlMap +
            // the v13.66 length gate, parsed once per
            // refresh, never per row); the badge alone
            // never golds the row.
            // v17.17 (slice 3262, D4): the hit names its
            // bookmark/playlist counts after the tick --
            // the Talks-row order, from the per-refresh
            // snapshots by identity, hidden when 0.
            Integer hitBm3262 = talkBmCount3262.get(hitId2789);
            Integer hitPl3262 = talkPlCount3262.get(hitId2789);
            String mark2789 = Fx.soundingRowMark(hitPlaying3182, AudioService.liveTrackError, AudioService.liveBuffering ? Lang.t(MainActivity.this, "notif_state_buffering") : "", "\u25B6")
                    + (hitFav3182 ? "\u2605 " : "")
                    + (talkDlSet3182.contains(hitId2789) ? "\u2B07 " : "")
                    + (hitPlayed3182 ? "\u2713 " : "")
                    + (hitBm3262 != null && hitBm3262.intValue() > 0 ? "🔖" + hitBm3262.intValue() + " " : "")
                    + (hitPl3262 != null && hitPl3262.intValue() > 0 ? "📋" + hitPl3262.intValue() + " " : "");
            String title2789 = hit2353.title == null ? "" : hit2353.title;
            // v17.03 (slice 3192, D1/D2): bind the cover
            // + EQ badge on every bind (recycled rows
            // can never leak another sayadaw's photo or
            // a stale dance); the badge rides the same
            // hitPlaying boolean as mark/title/tile,
            // dances only while livePlaying.
            String coverSd3192 = hit2353.sayadaw == null ? "" : hit2353.sayadaw;
            String coverPhoto3192 = talkPhotoMap3192.get(coverSd3192);
            ImageLoader.load(MainActivity.this,
                    coverPhoto3192 == null ? "" : coverPhoto3192, coverSd3192,
                    (CircleImageView) holder2353[2]);
            ((EqBarsView) holder2353[4]).setPlaying(hitPlaying3182 && AudioService.livePlaying);
            Fx.crossfadeEqBadge((android.view.View) holder2353[3], hitPlaying3182);
            // v17.03 (slice 3192, D3/D4/D5): the
            // partly-heard hit names where it resumes,
            // how much is left and the percent heard --
            // Favourites/History/Playlist rows read
            // "resume - 30:00 left - 47% - title"; this
            // row showed only the hairline, so the spot
            // needed opening the talk. Same >5s gate
            // as the sisters' resume segment; the
            // percent rides the hairline's own fraction
            // (RailHair, never the sounding row), so
            // text and bar can never disagree; unknown
            // duration keeps exactly today's text. One
            // pos/dur read feeds segment, sub-line
            // clock and hairline below.
            Integer dur2789 = talkDurCache2789.get(hitId2789);
            if ((dur2789 == null || dur2789.intValue() <= 0) && hit2353.url != null)
                dur2789 = talkDurCache2789.get(hit2353.url);
            Integer pos3182 = talkPosCache3182.get(hitId2789);
            if ((pos3182 == null || pos3182.intValue() <= 5000) && hit2353.url != null) {
                Integer q3182 = talkPosCache3182.get(hit2353.url);
                if (q3182 != null) pos3182 = q3182;
            }
            int hitPos3192 = pos3182 == null ? 0 : pos3182.intValue();
            int hitDur3192 = dur2789 == null ? 0 : dur2789.intValue();
            float hairFrac3182 = hitPlaying3182 ? 0f
                    : RailHair.fraction(hitPos3192, hitDur3192);
            String hitResume3192 = hitPos3192 > 5000
                    ? "\u21BA " + FavTalkRail.fmtTime(hitPos3192) + " \u00B7 "
                    + hitRemainSuf3192(hitDur3192 > hitPos3192 ? hitDur3192 - hitPos3192 : 0)
                    + hitPctSuf3192(hairFrac3182) : "";
            ((android.widget.TextView) holder2353[0]).setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, talkTitleSp2353);
            ((android.widget.TextView) holder2353[0]).setText(Fx.highlightQueryIn(mark2789 + hitResume3192 + title2789, mark2789.length() + hitResume3192.length(), mark2789.length() + hitResume3192.length() + title2789.length(), query)); // v16.13 (slice 2399, D3): the matched query substring turns gold in the result title (the same helper as the Talks rows; the sayadaw sub-line below matches the same way).
            // v17.01 (slice 3182, D1): the title colour
            // melts gold/plain through
            // Fx.crossfadeTextColor (the grid card
            // v15.31 / drawer v15.30 shape -- colour
            // only, alpha stays 1, so the row cannot
            // flash; recycled rows make the melt real
            // on a sounding flip under the tick rebind).
            Fx.crossfadeTextColor((android.widget.TextView) holder2353[0], (hitPlaying3182 || hitFav3182)
                    ? android.graphics.Color.parseColor("#C9A227")
                    : (cachedNight ? android.graphics.Color.parseColor("#FFF6E0")
                            : android.graphics.Color.parseColor("#3B2314")));
            // v17.01 (slice 3182, D3): the finished hit's
            // title recedes -- Talks (v13.83), Downloaded
            // (v13.84), the drawer (v4.12) and the lists
            // (v17.00) dim a listened title to 0.6 alpha
            // so the next unheard talk stands out; this
            // row ticked the hit at full strength. Same
            // played boolean as the tick (already
            // !playing-gated, so the sounding row never
            // dims under its gold tile).
            Fx.crossfadeTitleDim((android.widget.TextView) holder2353[0], hitPlayed3182);
            // v17.03 (slice 3192, D3): dur2789 read once above.
            String sayadaw2789 = hit2353.sayadaw == null ? "" : hit2353.sayadaw;
            String sub2789 = sayadaw2789 + (dur2789 != null && dur2789.intValue() > 0
                    ? (sayadaw2789.length() > 0 ? " \u00B7 " : "") + Fx.fmtTime(dur2789.intValue()) : "");
            ((android.widget.TextView) holder2353[1]).setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, talkSubSp2353);
            ((android.widget.TextView) holder2353[1]).setText(Fx.highlightQueryIn(sub2789, 0, sayadaw2789.length(), query)); // v16.13 (slice 2399, D3): the match inside the sayadaw name highlights too — TalkIndex.search matches title AND sayadaw, so a query naming the sayadaw must read as a match on the sub-line as well.
            ((android.widget.TextView) holder2353[1]).setTextColor(cachedNight ? android.graphics.Color.parseColor("#C9BBA3") : android.graphics.Color.parseColor("#7A6A58"));
            // v17.01 (slice 3182, D4): the sounding hit's
            // gold tile -- Talks (v13.83), Downloaded
            // (v13.84), the drawer (v12.92), the grid
            // card (v13.86) and the five lists (v16.98)
            // turn the whole sounding row/card gold;
            // this row stayed plain under its mark.
            // Same hitPlaying boolean as mark/colour,
            // plain set on every bind (the v16.98 shape
            // -- a recycled row rebinds its background,
            // so the tile can never leak onto the next
            // hit; non-sounding rows keep exactly
            // today's plain background).
            v.setBackgroundResource(hitPlaying3182 ? R.drawable.talks_row_playing : 0);
            // v17.01 (slice 3182, D5): the hairline
            // fraction -- resume spot over banked length
            // (RailHair, the Talks-row rule verbatim: 0
            // when never meaningfully heard, spot at or
            // below 5s, or no duration banked; clamped
            // to 1, never below a 3% sliver). The spot
            // falls through to the hit's own URL form
            // at or below 5s (the bmRowPosMs rule).
            // Never the sounding row (its live position
            // is on the strip, the 1092 gate).
            // v17.03 (slice 3192, D3): pos/fraction read
            // once above; the hairline is now child 1
            // (top row + hairline).
            android.widget.LinearLayout hairTrackB3182 =
                    (android.widget.LinearLayout) ((android.widget.LinearLayout) v).getChildAt(1);
            hairTrackB3182.getChildAt(0).setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT, hairFrac3182));
            hairTrackB3182.getChildAt(1).setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f - hairFrac3182));
            Fx.crossfadeHairline(hairTrackB3182, hairFrac3182 > 0f);
            return v;
        }
    }

    // v16.11 (slice 2353): show the talk results while a query is active and the index returns hits — the grid goes GONE and the list fades in (the refreshNoResults fade idiom); with no hits the list fades out and the grid returns, exactly as today. The header note is the "indexed N of M" honesty line (TalkIndex.indexedSayadaws vs the catalog size); it only ever paints while hits exist, so N is never 0 here. Sizes follow the font-size setting (the search field's 14/16/20 idiom).
    private void refreshTalkResults2353(boolean animate) {
        if (talkResultsList2353 == null) return;
        int f2353 = Prefs.fontSize(this);
        talkTitleSp2353 = f2353 == 0 ? 14f : (f2353 == 1 ? 16f : 20f);
        talkSubSp2353 = f2353 == 0 ? 12f : (f2353 == 1 ? 13f : 16f);
        boolean show2353 = !talkHits2353.isEmpty();
        if (show2353) {
            // v16.47 (slice 2789, D4): refresh the row snapshots before the rebind -- one copy/parse per refresh that shows hits, never per row. Migration first (the v13.66 rule) so a pre-migration http row still marks its https twin; a failed read clears all three snapshots rather than painting a stale or mixed state.
            try {
                Prefs.migrateLegacyHttpRows66(this);
                android.content.SharedPreferences sp2789 = getSharedPreferences("dhamma", MODE_PRIVATE);
                java.util.Set<String> fav2789 = sp2789.getStringSet("favTalks", null);
                talkFavSet2789 = fav2789 == null ? new java.util.HashSet<String>()
                        : new java.util.HashSet<String>(fav2789);
                java.util.Set<String> played2789 = sp2789.getStringSet("playedTalks", null);
                talkPlayedSet2789 = played2789 == null ? new java.util.HashSet<String>()
                        : new java.util.HashSet<String>(played2789);
                talkDurCache2789 = Prefs.talkDurMap(this);
                // v17.17 (slice 3262, D4): count snapshots
                // ride the same refresh.
                talkBmCount3262 = Prefs.bookmarkCountsByIdentity(this);
                talkPlCount3262 = Prefs.playlistCountsByIdentity(this);
                // v17.03 (slice 3192, D1): cover snapshot
                // rides the same refresh -- name to photo
                // from the catalog already in memory.
                talkPhotoMap3192 = new java.util.HashMap<String, String>();
                for (Sayadaw s3192 : all) {
                    if (s3192 != null && s3192.name != null
                            && s3192.photo != null && s3192.photo.length() > 0)
                        talkPhotoMap3192.put(s3192.name, s3192.photo);
                }
                // v17.01 (slice 3182): the remaining
                // snapshots ride the same refresh --
                // downloaded hits (dlMap parsed once,
                // the v13.66 length gate per hit, the
                // bmDlSetNow shape), resume spots (the
                // talkPosMap one-parse, identity-keyed,
                // first line wins, bmPosCacheNow
                // verbatim) and the sounding identities
                // (refreshBookmarksPlayingMarks
                // verbatim). Each leg fails closed to
                // empty on its own; the catch below
                // clears all six, never a stale mix.
                talkDlSet3182 = new java.util.HashSet<String>();
                try {
                    org.json.JSONObject map3182 = new org.json.JSONObject(sp2789.getString("dlMap", "{}"));
                    java.io.File dir3182 = new java.io.File(android.os.Environment
                            .getExternalStoragePublicDirectory(
                                    android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma");
                    for (TalkIndex.Entry hit3182 : talkHits2353) {
                        if (hit3182 == null || hit3182.url == null) continue;
                        String id3182 = SiteHttp.identityUrl(hit3182.url);
                        if (id3182 == null) continue;
                        String mapped3182 = map3182.optString(id3182, "");
                        boolean dl3182 = false;
                        if (mapped3182.length() > 0) {
                            java.io.File f3182 = new java.io.File(dir3182, mapped3182);
                            dl3182 = f3182.isFile() && f3182.length() > 0;
                        }
                        if (!dl3182) {
                            String base3182 = hit3182.url.substring(hit3182.url.lastIndexOf('/') + 1);
                            int q3182 = base3182.indexOf('?');
                            if (q3182 >= 0) base3182 = base3182.substring(0, q3182);
                            int h3182 = base3182.indexOf('#');
                            if (h3182 >= 0) base3182 = base3182.substring(0, h3182);
                            if (base3182.length() > 0) {
                                java.io.File f3182 = new java.io.File(dir3182, base3182);
                                dl3182 = f3182.isFile() && f3182.length() > 0;
                            }
                        }
                        if (dl3182) talkDlSet3182.add(id3182);
                    }
                } catch (Exception ignored3182) { talkDlSet3182 = new java.util.HashSet<String>(); }
                talkPosCache3182 = new java.util.HashMap<String, Integer>();
                try {
                    String raw3182 = sp2789.getString("talkPosMap", "");
                    if (raw3182 != null && raw3182.length() > 0) {
                        for (String line3182 : raw3182.split("\n")) {
                            int t3182 = line3182.indexOf('\t');
                            if (t3182 <= 0) continue;
                            String id3182 = SiteHttp.identityUrl(line3182.substring(0, t3182));
                            if (id3182 == null || talkPosCache3182.containsKey(id3182)) continue;
                            try {
                                int pos3182 = Integer.parseInt(line3182.substring(t3182 + 1));
                                if (pos3182 > 0) talkPosCache3182.put(id3182, Integer.valueOf(pos3182));
                            } catch (Exception ignored3182) {}
                        }
                    }
                } catch (Exception ignored3182) { talkPosCache3182 = new java.util.HashMap<String, Integer>(); }
                talkPlayingUrl3182 = "";
                talkPlayingLibUrl3182 = "";
                try {
                    if (AudioService.liveSession && AudioService.liveHasTrack
                            && "room".equals(sp2789.getString("lastKind", "")))
                        talkPlayingUrl3182 = sp2789.getString("lastUrl", "");
                    if (AudioService.liveSession && AudioService.liveHasTrack
                            && "lib".equals(sp2789.getString("lastKind", ""))) {
                        String libPath3182 = sp2789.getString("lastLibPath", "");
                        if (libPath3182.length() > 0) {
                            String base3182 = libPath3182.substring(libPath3182.lastIndexOf('/') + 1);
                            org.json.JSONObject map3182 = new org.json.JSONObject(sp2789.getString("dlMap", "{}"));
                            java.util.Iterator<String> keys3182 = map3182.keys();
                            String hit3182 = null;
                            int matches3182 = 0;
                            while (keys3182.hasNext()) {
                                String k3182 = keys3182.next();
                                if (base3182.equals(map3182.optString(k3182, ""))) { hit3182 = k3182; matches3182++; }
                            }
                            if (matches3182 == 1) talkPlayingLibUrl3182 = hit3182;
                        }
                    }
                } catch (Exception ignored3182) {
                    talkPlayingUrl3182 = "";
                    talkPlayingLibUrl3182 = "";
                }
            } catch (Exception ignored2789) {
                talkFavSet2789 = new java.util.HashSet<String>();
                talkPlayedSet2789 = new java.util.HashSet<String>();
                talkDurCache2789 = new java.util.HashMap<String, Integer>();
                talkDlSet3182 = new java.util.HashSet<String>();
                talkPosCache3182 = new java.util.HashMap<String, Integer>();
                talkPlayingUrl3182 = "";
                talkPlayingLibUrl3182 = "";
                talkPhotoMap3192 = new java.util.HashMap<String, String>();
                talkBmCount3262 = new java.util.HashMap<String, Integer>(); // v17.17 (slice 3262, D4)
                talkPlCount3262 = new java.util.HashMap<String, Integer>();
            }
        }
        if (talkNote2353 != null) {
            int indexed2353 = TalkIndex.indexedSayadaws(Prefs.talkIndexRaw(this)).size();
            talkNote2353.setText(String.format(Lang.t(this, "talk_search_indexed"), indexed2353, all.size()));
            talkNote2353.setTextColor(cachedNight ? android.graphics.Color.parseColor("#C9BBA3") : android.graphics.Color.parseColor("#7A6A58"));
            talkNote2353.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, talkSubSp2353);
        }
        if (talkResultsAdapter2353 != null) talkResultsAdapter2353.notifyDataSetChanged();
        if (show2353) {
            if (talkResultsList2353.getVisibility() != android.view.View.VISIBLE) {
                talkResultsList2353.setVisibility(android.view.View.VISIBLE);
                if (animate) Fx.fadeIn(talkResultsList2353, 250);
                else talkResultsList2353.setAlpha(1f);
            }
            // v16.65 (slice 2959, D1): the grid melts out
            // under the results instead of snapping GONE --
            // the list already fades in (250ms) in this
            // same FrameLayout, so the swap was half a
            // crossfade: results dissolving in over a grid
            // that vanished in one frame. fadeOut is
            // gen-guarded and restores alpha 1 at GONE;
            // a mid-fade grid re-aims from its current
            // alpha, and a silent pass (rotation/restore)
            // still lands instantly with alpha reset.
            if (gridView != null
                    && gridView.getVisibility()
                            == android.view.View.VISIBLE) {
                if (animate) Fx.fadeOut(gridView, 200);
                else {
                    Fx.cancelFade(gridView);
                    gridView.setVisibility(
                            android.view.View.GONE);
                    gridView.setAlpha(1f);
                }
            }
        } else {
            if (talkResultsList2353.getVisibility() == android.view.View.VISIBLE) {
                if (animate) Fx.fadeOut(talkResultsList2353, 200);
                else {
                    talkResultsList2353.animate().cancel();
                    talkResultsList2353.setVisibility(android.view.View.GONE);
                    talkResultsList2353.setAlpha(1f);
                }
            }
            // v16.65 (slice 2959, D1): clearing the query
            // melts the grid back in beneath the fading
            // results (250ms, the list fadeIn mirror)
            // instead of popping it in one frame. Only a
            // returning grid fades -- was-GONE, or caught
            // mid-fade-out (alpha < 1, re-aimed upward
            // from where it is); a settled visible grid
            // is untouched, so per-keystroke passes never
            // restart the melt. Silent passes land at
            // once with alpha reset, as before.
            if (gridView != null) {
                boolean gridBack2959 = gridView.getVisibility()
                        != android.view.View.VISIBLE
                        || gridView.getAlpha() < 0.999f;
                gridView.setVisibility(
                        android.view.View.VISIBLE);
                if (animate && gridBack2959)
                    Fx.fadeIn(gridView, 250);
                else if (!animate) {
                    Fx.cancelFade(gridView);
                    gridView.setAlpha(1f);
                }
            }
        }
    }

    // v16.11 (slice 2353): a result tap jumps to that talk — the sayadaw is found in the catalog by the index's stored name (the same name Main sent the chooser), and TalksActivity's existing autoUrl extra auto-opens the Room for the talk once the chooser loads (the shipped jump-to-talk path: Room/notification re-opens use it too); a name the catalog no longer holds toasts the chooser's own "no longer in the list" line instead of opening a dead chooser. The chooser itself is never shown first — the tap plays the found talk, the streaming-standard search behaviour.
    private void openTalkHit2353(TalkIndex.Entry hit2353, android.view.View v) {
        if (hit2353 == null) return;
        Sayadaw target2353 = null;
        for (Sayadaw s : all) {
            if (s != null && s.name != null && s.name.equals(hit2353.sayadaw)) { target2353 = s; break; }
        }
        if (target2353 == null || target2353.url == null || target2353.url.length() == 0) {
            android.widget.Toast.makeText(this, Lang.t(this, "talk_no_longer_in_list"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.content.Intent i = new android.content.Intent(MainActivity.this, TalksActivity.class);
        i.putExtra("name", target2353.name);
        i.putExtra("group", target2353.group);
        i.putExtra("url", target2353.url);
        i.putExtra("photo", target2353.photo == null ? "" : target2353.photo);
        i.putExtra("autoUrl", hit2353.url);
        Fx.morph(v);
        Fx.tap(MainActivity.this);
        Fx.go(MainActivity.this, i);
    }

    private void refreshNoResults(boolean animate, String key) {
        if (noResultsText == null) return;
        if (key != null) {
            if (!key.equals(lastNoResultsKey)) {
                noResultsText.setText(Lang.t(this, key));
                lastNoResultsKey = key;
            }
            if (noResultsText.getVisibility() != android.view.View.VISIBLE) {
                noResultsText.setVisibility(android.view.View.VISIBLE);
                if (animate) Fx.fadeIn(noResultsText, 250);
                else noResultsText.setAlpha(1f);
            } else if (animate && noResultsText.getAlpha() < 0.999f) {
                Fx.fadeIn(noResultsText, 250);
            } else if (!animate) {
                noResultsText.animate().cancel();
                noResultsText.setAlpha(1f);
            }
        } else {
            lastNoResultsKey = null;
            if (noResultsText.getVisibility() == android.view.View.VISIBLE) {
                if (animate) Fx.fadeOut(noResultsText, 200);
                else {
                    noResultsText.animate().cancel();
                    noResultsText.setVisibility(android.view.View.GONE);
                    noResultsText.setAlpha(1f);
                }
            }
        }
    }

    // v15.36 (slice 1853): capture the visible cards' old
    // (left, top) BEFORE the filter below rebuilds shown —
    // identity by sayadaw name (the adapter's item key, like
    // favs / the shelf); display position = firstVisible +
    // child index, read against the OLD shown list, so the map
    // keys the layout exactly as it stands.
    private java.util.Map<String, int[]> captureGridSetGlide() {
        java.util.Map<String, int[]> tops = new java.util.HashMap<String, int[]>();
        if (gridView == null) return tops;
        int first = gridView.getFirstVisiblePosition();
        for (int i = 0; i < gridView.getChildCount(); i++) {
            android.view.View ch = gridView.getChildAt(i);
            if (ch == null) continue;
            int pos = first + i;
            if (pos < 0 || pos >= shown.size()) continue;
            Sayadaw sd = shown.get(pos);
            if (sd == null || sd.name == null) continue;
            tops.put(sd.name, new int[]{ch.getLeft(), ch.getTop()});
        }
        return tops;
    }

    // v15.36 (slice 1853): the posted glide — runs after the
    // layout the notify + setSelection below scheduled, so each
    // visible child sits at its NEW slot; a surviving card
    // whose old slot differs is parked at its old slot and
    // glides home 250ms (Fx.glideHome for X, Fx.glideHomeY for
    // Y — the v15.18 chooser shape, 2D: a grid move can change
    // column AND row). The park is additive (the helpers add
    // the shift to the current translation), so a second
    // keystroke landing mid-glide re-parks from where the card
    // visually is and never snaps. A newer set change arming
    // its own map first makes this post stand down without
    // gliding (its own post owns the glide now); rows that did
    // not move and brand-new rows pour exactly as before.
    private void postGridSetGlide(final java.util.Map<String, int[]> tops) {
        if (gridView == null || tops == null || tops.isEmpty()) return;
        gridSetGlideTops = tops;
        final java.util.Map<String, int[]> mine = tops;
        gridView.post(new Runnable() {
            @Override public void run() {
                if (gridView == null || gridSetGlideTops != mine) return;
                int first = gridView.getFirstVisiblePosition();
                for (int i = 0; i < gridView.getChildCount(); i++) {
                    android.view.View ch = gridView.getChildAt(i);
                    if (ch == null) continue;
                    int pos = first + i;
                    if (pos < 0 || pos >= shown.size()) continue;
                    Sayadaw sd = shown.get(pos);
                    if (sd == null || sd.name == null) continue;
                    int[] old = mine.get(sd.name);
                    if (old == null) continue;
                    float shiftX = old[0] - ch.getLeft();
                    float shiftY = old[1] - ch.getTop();
                    if (shiftX != 0) Fx.glideHome(ch, shiftX, 250);
                    if (shiftY != 0) Fx.glideHomeY(ch, shiftY, 250);
                }
                if (gridSetGlideTops == mine) gridSetGlideTops = null;
            }
        });
    }

    private void applyFilter(boolean allowToast) {
        // v15.36 (slice 1853): capture BEFORE shown.clear() below —
        // the posted glide after the notify parks each moved
        // survivor at its old slot (see captureGridSetGlide).
        final java.util.Map<String, int[]> gridTops = captureGridSetGlide();
        shown.clear();
        // v1.90: NFC-normalise both sides — Myanmar stacking/keystroke
        // variants that look identical but differ in code-point order
        // used to miss, so the same name typed two ways gave
        // different results. Normalising already-normal text is a
        // no-op, so existing matches never move.
        // v10.71: digit-fold both sides (Fx.foldDigits) — a sayadaw
        // group or name numbered in Myanmar digits now matches a
        // Latin-digit keystroke and vice versa, like the talk and
        // library searches below; digit-free names match as before.
        // v10.72: flat match strips all whitespace (Fx.stripWhitespace),
        // not just the plain space — a non-breaking space in a name
        // or a pasted query used to survive the flat strip and miss.
        String q = Fx.foldDigits(java.text.Normalizer.normalize(query.trim(),
                java.text.Normalizer.Form.NFC).toLowerCase());
        // v1.47: space-insensitive match too — typing a name without its
        // spaces (or with extra ones) still finds the sayadaw.
        String qFlat = Fx.stripWhitespace(q);
        // v13.61: the Zawgyi reading of the query — same NFC +
        // digit-fold normalisation as q, tried in addition to the
        // original, never instead of it (mirrors Fx.titleMatches):
        // v13.60 wired Zawgyi search into Talks only, so a
        // Zawgyi-typed sayadaw name still found nothing here on
        // Main. A Unicode query can never lose a match it used to
        // find — conversion only ADDS the Zawgyi reading.
        String qz = Fx.foldDigits(java.text.Normalizer.normalize(Fx.zawgyiToUnicode(query.trim()),
                java.text.Normalizer.Form.NFC).toLowerCase());
        String qzFlat = Fx.stripWhitespace(qz);
        for (Sayadaw s : all) {
            if (q.length() > 0) {
                String n = Fx.foldDigits(java.text.Normalizer.normalize(s.name,
                        java.text.Normalizer.Form.NFC).toLowerCase());
                String g = s.group == null ? "" : Fx.foldDigits(java.text.Normalizer.normalize(s.group,
                        java.text.Normalizer.Form.NFC).toLowerCase());
                if (n.indexOf(q) < 0 && n.indexOf(qz) < 0
                        && g.indexOf(q) < 0 && g.indexOf(qz) < 0
                        && Fx.stripWhitespace(n).indexOf(qFlat) < 0
                        && Fx.stripWhitespace(n).indexOf(qzFlat) < 0
                        && Fx.stripWhitespace(g).indexOf(qFlat) < 0
                        && Fx.stripWhitespace(g).indexOf(qzFlat) < 0) continue;
            }
            shown.add(s);
        }
        // v2.48: premium filter-change entrance — the first grid load
        // pours in (v2.07), but every search after it used to snap
        // the new results in instantly, because lastGridAnimPos
        // stays high once the first load has animated. A real
        // keystroke (allowToast is only true for one — onCreate,
        // rotation and restore all filter silently) that actually
        // changes the shown set now resets the guard, so the new
        // results pour in with the same v2.07 fade + grow. A
        // keystroke that leaves the set unchanged (same size and
        // same leading names) never resets it, so fast typing does
        // not flicker; rotations keep their MAX guard because
        // their applyFilter call is silent, and star taps never
        // reach applyFilter at all, so the rows-only refresh
        // (v1.44) still never re-pours. Visual only.
        // v4.21: a keystroke that changes the shown set also returns the
        // grid to the top — typing while scrolled down used to leave the
        // narrowed results wherever the old scroll position clamped them,
        // so the first matches could sit above the viewport. Only a real
        // keystroke (allowToast) that actually changes the set scrolls;
        // rotations, restores and star taps never reach here
        // with allowToast, so their scroll positions stay put (v1.44).
        boolean setChanged = false;
        if (allowToast) {
            // v11.69: the key covers EVERY shown name, not just the
            // first three -- a query replacement that swaps a tail
            // item while keeping the size and the first three names
            // ({A,B,C,D,E} -> {A,B,C,D,F}) used to read as
            // "unchanged", so the narrowed grid never re-poured and
            // never scrolled to the top, leaving the first matches
            // above the viewport (the v4.21 bug, still reachable
            // via clear + retype). Joining at most the 100 catalog
            // names per keystroke costs nothing; an actually
            // unchanged set still never resets or scrolls.
            StringBuilder kb = new StringBuilder();
            kb.append(shown.size());
            for (int i = 0; i < shown.size(); i++) kb.append('|').append(shown.get(i).name);
            String key = kb.toString();
            if (!key.equals(lastShownKey)) {
                lastGridAnimPos = -1;
                lastShownKey = key;
                setChanged = true;
            }
        }
        refreshGridNewDots(); // v15.41 (slice 1921): dots fresh for the rebuilt shown set
        adapter.notifyDataSetChanged();
        // v15.36 (slice 1853): arm the rank-close glide on a real
        // set change (the same gesture-only rule as the pour
        // reset above) — silent passes never arm it.
        if (setChanged) postGridSetGlide(gridTops);
        // v15.98 (slice 2254): the jump button is gone on his order.
        if (allowToast && setChanged && gridView != null && gridView.getFirstVisiblePosition() > 0)
            gridView.setSelection(0);
        // v2.02: a search matching no sayadaw used to leave a
        // blank grid with no word at all — the listener could not
        // tell "still loading" from "nothing matches". Say so, once
        // per query (typing on does not re-toast), and only from a
        // real keystroke — the onCreate/rotation applyFilter stays
        // silent so a rotated no-match search does not nag again.
        // v15.33 (slice 1835): the empty-search text key, computed once per filter pass and shared: the toast keeps its once-per-query guard below, and refreshNoResults takes the same key on every pass. A null key means no empty state (empty query, non-empty results, or an unloaded/failed catalogue — a still-loading grid never reads "not found").
        // v16.11 (slice 2353): the global talk search — TalkIndex.search over the stored index (Prefs.talkIndexRaw, merged by the Talks chooser load + AutoDownloadJob), Fx.titleMatches rule, blank query matches nothing; the decode runs once per filter pass, so a keystroke re-reads the store (the index is capped at 30,000 entries inside TalkIndex.merge). Hits are shown by refreshTalkResults2353 below; with no hits the grid behaves exactly as today.
        talkHits2353 = q.length() > 0 ? TalkIndex.search(Prefs.talkIndexRaw(this), query) : new java.util.ArrayList<TalkIndex.Entry>();
        String noResultsKey = null;
        if (q.length() > 0 && shown.isEmpty() && talkHits2353.isEmpty() && !all.isEmpty()) {
            noResultsKey = "sayadaw_not_found";
        }
        if (allowToast && q.length() > 0 && shown.isEmpty()
                && talkHits2353.isEmpty() && !q.equals(lastEmptyToastQuery)) {
            lastEmptyToastQuery = q;
            Toast.makeText(this, Lang.t(this, noResultsKey == null ? "sayadaw_not_found" : noResultsKey),
                    Toast.LENGTH_SHORT).show();
        } else if (!shown.isEmpty() || !talkHits2353.isEmpty()) {
            lastEmptyToastQuery = null;
        }
        // v15.33 (slice 1835): the empty-search view follows every filter pass — it fades in on a gesture-driven pass (keystroke) and lands instantly on silent passes (rotation / restore, the v1.53 rule).
        refreshNoResults(allowToast, noResultsKey);
        refreshTalkResults2353(allowToast);
    }

    // v15.41 (slice 1921): recompute the Main-grid dot set — one
    // pass over the shown sayadaws per rebind cycle. playedTalks
    // is loaded once and the talk-position blob is parsed once
    // (Prefs.talkPosKeysOver, the v5.69 shape); only the small
    // per-sayadaw new-set is read per card. A sayadaw with no
    // link (null/empty url) never dots. Called immediately
    // before every adapter.notifyDataSetChanged() below, so the
    // dots are fresh at every rebind: on return from Talks
    // (the visit that stored the set), on a sounding flip
    // (a finished new talk clears its card), on a filter
    // rebuild and on the fav-toggle rebind.
    // Edge (documented): a talk started ONLY from the library
    // holds its spot under the downloaded-path form (v5.59),
    // which the grid cannot know without a per-bind filesystem
    // scan — the v1.57 jank class bars exactly that — so such
    // a talk keeps its card dot until finished or the next
    // Talks load replaces the set. Streaming-started talks
    // clear on the next rebind.
    // v15.42 (slice 1926): the dot-set pass, lifted out of
    // refreshGridNewDots below so every rebind site shares the
    // same pass over the shown list. Same body, same cost per
    // call — one prefs read per sayadaw in the passed list,
    // never per row.
    private java.util.Set<String> computeNewDotUrls(java.util.List<Sayadaw> list) {
        java.util.Set<String> dots = new java.util.HashSet<String>();
        gridNewCount2385.clear();
        try {
            java.util.Set<String> played = getSharedPreferences("dhamma", MODE_PRIVATE)
                    .getStringSet("playedTalks", null);
            java.util.Set<String> resumeKeys = Prefs.talkPosKeysOver(this, 5000);
            if (list != null) {
                for (Sayadaw s : list) {
                    if (s == null || s.url == null || s.url.length() == 0) continue;
                    java.util.Set<String> news = TalkListCache.loadNewSet(this, s.url);
                    // v16.12 (slice 2385, D3): count the unseen-new the dot gate tests — the hasUnseenNew membership test, counted instead of short-circuited, so count > 0 <=> dot present and the number can never disagree with its own dot. (The Talks sheet's PlayNewPick gate additionally excludes the sounding talk — the grid count deliberately follows the DOT gate, not the sheet's, so card number and card dot always agree.)
                    int newCount2385 = 0;
                    for (String id2385 : news) {
                        if (id2385 == null) continue;
                        if (played != null && played.contains(id2385)) continue;
                        if (resumeKeys != null && resumeKeys.contains(id2385)) continue;
                        newCount2385++;
                    }
                    if (newCount2385 > 0) {
                        dots.add(s.url);
                        gridNewCount2385.put(s.url, Integer.valueOf(newCount2385));
                    }
                }
            }
        } catch (Exception ignored) {}
        return dots;
    }

    private void refreshGridNewDots() {
        gridNewSayadawUrls = computeNewDotUrls(shown);
        gridListenedFrac2360 = computeGridListenedFrac2360(shown);
    }

    // v16.13 (slice 2400, D4): pull-to-refresh — see the fields above.
    private void bindPullRefresh2400() {
        pullSpinner2400 = findViewById(R.id.pullRefreshSpinner2400);
        float density = getResources().getDisplayMetrics().density;
        pullThreshold2400 = (int) (120 * density + 0.5f);
        pullMax2400 = (int) (200 * density + 0.5f);
        pullSlop2400 = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        if (gridView == null) return;
        gridView.setOnTouchListener(new android.view.View.OnTouchListener() {
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent ev) {
                if (pullRefreshing2400) return false;
                if (gridView == null || gridView.getVisibility() != android.view.View.VISIBLE) return false;
                int action = ev.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    gridView.animate().cancel(); // a glide home still running must not fight the drag
                    Fx.cancelFade(pullSpinner2400); // v16.65 (slice 2962, D4): nor may its spinner fade -- the drag owns the alpha again
                    pullStartY2400 = ev.getY();
                    pullDragging2400 = false;
                    pullOffset2400 = 0f;
                    return false;
                }
                if (action == android.view.MotionEvent.ACTION_MOVE) {
                    float dy = ev.getY() - pullStartY2400;
                    if (!pullDragging2400) {
                        int slop = pullSlop2400;
                        if (dy > slop && gridAtTop2400()) {
                            pullDragging2400 = true;
                        } else {
                            return false;
                        }
                    }
                    float offset = (dy - pullSlop2400) * 0.5f;
                    if (offset < 0f) offset = 0f;
                    if (offset > pullMax2400) offset = pullMax2400;
                    pullOffset2400 = offset;
                    gridView.setTranslationY(offset);
                    if (pullSpinner2400 != null) {
                        // v16.65 (slice 2962, D4): a spinner fade
                        // from the last glide home must not fight
                        // the drag alpha set here (its end action
                        // would GONE the spinner mid-pull).
                        Fx.cancelFade(pullSpinner2400);
                        pullSpinner2400.setVisibility(android.view.View.VISIBLE);
                        pullSpinner2400.setAlpha(Math.min(1f, offset / (float) pullThreshold2400));
                    }
                    return true;
                }
                if (action == android.view.MotionEvent.ACTION_UP) {
                    if (pullDragging2400) {
                        pullDragging2400 = false;
                        boolean fire = pullOffset2400 >= pullThreshold2400;
                        pullOffset2400 = 0f;
                        if (fire) {
                            pullRefreshing2400 = true;
                            if (pullSpinner2400 != null) pullSpinner2400.setAlpha(1f);
                            all.clear(); // loadCatalog only ever appends — a second load without this doubles the grid
                            loadCatalog();
                            applyFilter(false);
                            // v16.65 (slice 2962, D4): the spinner
                            // fades out alongside the 250ms glide
                            // home instead of sitting at full alpha
                            // then snapping GONE at its end
                            // (Fx.fadeOut owns the GONE + alpha
                            // restore now).
                            Fx.fadeOut(pullSpinner2400, 250);
                            gridView.animate().translationY(0f).setDuration(250)
                                    .withEndAction(new Runnable() {
                                        @Override public void run() {
                                            pullRefreshing2400 = false;
                                        }
                                    }).start();
                        } else {
                            // v16.65 (slice 2962, D4): spinner
                            // fades with the 200ms glide home
                            // (Fx.fadeOut owns GONE + alpha).
                            Fx.fadeOut(pullSpinner2400, 200);
                            gridView.animate().translationY(0f).setDuration(200).start();
                        }
                        return true;
                    }
                    return false;
                }
                if (action == android.view.MotionEvent.ACTION_CANCEL) {
                    if (pullDragging2400) {
                        pullDragging2400 = false;
                        pullOffset2400 = 0f;
                        // v16.65 (slice 2962, D4): spinner fades
                        // with the 200ms glide home (Fx.fadeOut
                        // owns GONE + alpha restore).
                        Fx.fadeOut(pullSpinner2400, 200);
                        gridView.animate().translationY(0f).setDuration(200).start();
                        return true;
                    }
                    return false;
                }
                return false;
            }
        });
    }

    // v16.13 (slice 2400, D4): at-top for the pull — first row fully in view (or an empty grid, which has no first child and is always at its top).
    private boolean gridAtTop2400() {
        if (gridView == null) return false;
        if (gridView.getFirstVisiblePosition() != 0) return false;
        android.view.View first = gridView.getChildAt(0);
        return first == null || first.getTop() >= 0;
    }

    // v16.11 (slice 2360, C5): the Main-grid listened-progress pass — one pass over the shown sayadaws per rebind cycle, the computeNewDotUrls shape: playedTalks loaded once and the talk-position blob parsed once (Prefs.talkPosKeysOver, the v5.69 shape), one cache load per sayadaw, then plain membership per cached talk. Fraction = listened talks / baked Sayadaw.talks (the 2339 count the card already shows), clamped to 1, never below the RailHair 0.03 sliver, hidden-when-0 (no map entry). A cached talk counts as listened when its identity URL is in playedTalks (finished — AudioService.markPlayedForCurrent banks the canonical identity only on natural completion, so a partly-heard talk is NOT there) OR in the resume-keys set (saved spot over 5s, i.e. started — the leg that catches the partly-heard talk; hasUnseenNew's played ∪ resumeKeys gate, verbatim). Identity-compared both legs: playedTalks holds canonical https (every writer banks SiteHttp.identityUrl, v13.66 migrates legacy http rows) and the resume keys carry both the raw and the identity form (v13.65), so plain membership on the identity URL is exact. A sayadaw with no cached list (unvisited) or talks <= 0 gets no entry — fraction unknown, bar hidden, never guessed.
    private java.util.Map<String, Float> computeGridListenedFrac2360(java.util.List<Sayadaw> list) {
        java.util.Map<String, Float> out = new java.util.HashMap<String, Float>();
        gridHeardCount2384.clear();
        gridStarredCount2778.clear();
        gridDownloadedCount2824.clear();
        gridDownloadingCount3232.clear(); // v17.11 (slice 3232, D1)
        gridQueueCount3232.clear(); // v17.11 (slice 3232, D2)
        gridBookmarkCount3237.clear(); // v17.12 (slice 3237, D4)
        gridPlaylistCount3242.clear(); // v17.13 (slice 3242, D4)
        try {
            java.util.Set<String> played = getSharedPreferences("dhamma", MODE_PRIVATE)
                    .getStringSet("playedTalks", null);
            java.util.Set<String> resumeKeys = Prefs.talkPosKeysOver(this, 5000);
            java.util.Set<String> fav2778 = getSharedPreferences("dhamma", MODE_PRIVATE).getStringSet("favTalks", null);
            // v16.51 (slice 2824, D3): dlMap parsed once for the
            // whole pass (never per card); a dlMap failure leaves
            // the downloaded counts hidden, heard/starred intact.
            org.json.JSONObject dlMap2824 = null;
            java.util.Set<String> inProg2824 = java.util.Collections.emptySet();
            try {
                android.content.SharedPreferences sp2824 = getSharedPreferences("dhamma", MODE_PRIVATE);
                dlMap2824 = new org.json.JSONObject(sp2824.getString("dlMap", "{}"));
                inProg2824 = Fx.stripInProgressDlFilenames(this, sp2824);
            } catch (Exception ignored) {}
            // v17.12 (slice 3237, D4): identity bookmark
            // counts parsed once for the whole pass (the
            // Settings-total dedup), summed per sayadaw
            // over his cached talks below.
            java.util.Map<String, Integer> bmById3237 = Prefs.bookmarkCountsByIdentity(this);
            // v17.13 (slice 3242, D4): identity playlist
            // list-counts parsed once for the whole pass,
            // summed per sayadaw over his cached talks
            // below.
            java.util.Map<String, Integer> plById3242 = Prefs.playlistCountsByIdentity(this);
            java.io.File dlDir2824 = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma");
            // v17.11 (slice 3232, D2): the sounding identity
            // for the queue count's waiting-only skip, read
            // once for the whole pass.
            String qLastName3232 = "";
            String qLastUrl3232 = "";
            try {
                android.content.SharedPreferences qsp3232 = getSharedPreferences("dhamma", MODE_PRIVATE);
                qLastName3232 = qsp3232.getString("lastName", "");
                qLastUrl3232 = qsp3232.getString("lastUrl", "");
            } catch (Exception ignored) {}
            if (list != null) {
                for (Sayadaw s : list) {
                    if (s == null || s.url == null || s.url.length() == 0 || s.talks <= 0) continue;
                    // v17.11 (slice 3232, D2): his waiting queue
                    // -- counted before the cached-list gate,
                    // the saved queue needs no talk list.
                    try {
                        int qn3232 = Prefs.waitingQueueCountPure(
                                Prefs.savedQueue(this, s.name),
                                s.name != null && s.name.equals(qLastName3232) ? qLastUrl3232 : "");
                        if (qn3232 > 0) gridQueueCount3232.put(s.url, Integer.valueOf(qn3232));
                    } catch (Exception ignored) {}
                    java.util.List<String[]> cached = TalkListCache.load(this, s.url);
                    if (cached == null || cached.isEmpty()) continue;
                    int heard = 0;
                    int starred2778 = 0;
                    int downloaded2824 = 0;
                    int downloading3232 = 0; // v17.11 (slice 3232, D1)
                    int bookmarks3237 = 0; // v17.12 (slice 3237, D4)
                    int playlists3242 = 0; // v17.13 (slice 3242, D4)
                    for (String[] p : cached) {
                        if (p == null || p.length < 2 || p[1] == null) continue;
                        String id = SiteHttp.identityUrl(p[1]);
                        if (id == null) id = p[1];
                        if ((played != null && played.contains(id))
                                || (resumeKeys != null && resumeKeys.contains(id))) heard++;
                        if (fav2778 != null && fav2778.contains(id)) starred2778++;
                        String fn2824 = dlMap2824 == null ? "" : dlMap2824.optString(id, "");
                        if (fn2824.length() == 0 && dlMap2824 != null) fn2824 = dlMap2824.optString(p[1], "");
                        if (fn2824.length() > 0 && !inProg2824.contains(fn2824)) {
                            java.io.File f2824 = new java.io.File(dlDir2824, fn2824);
                            if (f2824.exists() && f2824.length() > 0) downloaded2824++;
                        }
                        // v17.11 (slice 3232, D1): the same
                        // filename in the in-progress set is a
                        // downloading talk of this sayadaw --
                        // the downloaded branch above already
                        // excludes it, so the two counts can
                        // never double-name one talk.
                        if (fn2824.length() > 0 && inProg2824.contains(fn2824)) downloading3232++;
                        // v17.12 (slice 3237, D4): this talk's
                        // saved marks join his card count.
                        Integer bmN3237 = bmById3237.get(id);
                        if (bmN3237 != null) bookmarks3237 += bmN3237.intValue();
                        // v17.13 (slice 3242, D4): this talk's
                        // list memberships join his card count.
                        Integer plN3242 = plById3242.get(id);
                        if (plN3242 != null) playlists3242 += plN3242.intValue();
                    }
                    if (starred2778 > 0) gridStarredCount2778.put(s.url, Integer.valueOf(starred2778));
                    if (downloaded2824 > 0) gridDownloadedCount2824.put(s.url, Integer.valueOf(downloaded2824));
                    if (downloading3232 > 0) gridDownloadingCount3232.put(s.url, Integer.valueOf(downloading3232)); // v17.11 (slice 3232, D1)
                    if (bookmarks3237 > 0) gridBookmarkCount3237.put(s.url, Integer.valueOf(bookmarks3237)); // v17.12 (slice 3237, D4)
                    if (playlists3242 > 0) gridPlaylistCount3242.put(s.url, Integer.valueOf(playlists3242)); // v17.13 (slice 3242, D4)
                    float f = (float) heard / (float) s.talks;
                    if (f > 1f) f = 1f;
                    if (f <= 0f) continue;
                    if (f < RailHair.MIN_SLIVER) f = RailHair.MIN_SLIVER;
                    out.put(s.url, Float.valueOf(f));
                    gridHeardCount2384.put(s.url, Integer.valueOf(heard));
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private class SayadawAdapter extends BaseAdapter {
        // v15.98 (slice 2249): one row layout — photo cards only.
        @Override public int getViewTypeCount() { return GridViewMode.TYPE_COUNT; }
        @Override public int getItemViewType(int pos) { return GridViewMode.viewType(false); }
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int p) { return shown.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int pos, View v, ViewGroup parent) {
            if (v == null) {
                v = LayoutInflater.from(MainActivity.this).inflate(
                        R.layout.row_sayadaw_h, parent, false);
                Fx.press(v); // v2.08: press feedback on grid cards
            }
            // v3.47: premium recycled-card squash hygiene, the one
            // channel the delivered v3.40 pour hygiene explicitly
            // left untouched. The v2.08 press squash is a
            // ViewPropertyAnimator scale (0.96 on DOWN, spring-back
            // to 1 over 180ms on UP/CANCEL), a different mechanism
            // from the entrance view Animation v3.40 clears — so a
            // card recycled mid-spring-back (finger lifts into a
            // fling inside that 180ms window) used to carry a
            // transient scale onto the new sayadaw: the new card
            // appeared slightly squashed or overshooting past 1,
            // then sprang to 1 on content that was never pressed,
            // the same recycled-animation class v3.40/v3.45 fixed
            // on the pour/row channels. A rebind now cancels any
            // stale card animator and restores scale 1. This never
            // breaks the squash itself: Fx.press re-arms only on
            // touch events, which arrive after bind, never during
            // it, and the entrance pour below is a view Animation
            // this cancel does not touch; the star morph lives on
            // the star child, not the card. Visual only; the bind
            // below (photo, names, star) is untouched.
            v.animate().cancel();
            Fx.cancelPress(v); // v3.90: press squash is an ObjectAnimator now — the cancel above cannot stop it.
            v.setScaleX(1f);
            v.setScaleY(1f);
            final Sayadaw s = shown.get(pos);
            boolean night = cachedNight;
            ImageLoader.load(MainActivity.this, s.photo, s.name, (CircleImageView) v.findViewById(R.id.photo));
            // v13.85 (Main L3, M9/F5 row sweep — main-talks-recheck-1355): the card views
            // were dereferenced bare, like the onCreate sites v13.37 closed — a renamed
            // or missing row id NPEd the whole grid bind. Same shape as Downloaded
            // v13.38 / Room v13.43: each use is null-guarded, so a missing id leaves its
            // view unbound instead of failing the bind. Both ids exist in
            // row_sayadaw_h.xml today, so no live behaviour changes; the photo view is
            // already safe (ImageLoader.load null-guards its target).
            TextView nameView = v.findViewById(R.id.name);
            // v5.44: explicit now-playing mark on the grid card — the
            // sounding sayadaw already breathes (armMainPulseFor
            // below), but a pulse alone never names the state: a
            // listener glancing at the home grid could not tell
            // which card is playing without watching for motion,
            // while the Talks chooser marks its playing row outright
            // (▶ + gold). The card now does the same: ▶ ahead of
            // the name in gold, reusing soundingSayadawNameVisual
            // so the mark and the pulse can never disagree, and
            // both branches rebind here on every bind so a
            // recycled card can never carry the mark onto another
            // sayadaw.
            // A paused mid-talk session still counts (liveSession
            // counts paused as live, v3.99); a dead session marks
            // nothing, like the pulse. A library session marks its
            // sayadaw too (v11.94 — the visual helper reads the
            // recorded dlSayadaw name); a pre-v5.45 download with
            // no recorded sayadaw marks nothing, never a guess.
            // v11.15: an ended talk is not sounding — the v4.29
            // pulse gate stopped the breath after an autoplay-off
            // end, but this v5.44 mark never got the same gate, so
            // the ended sayadaw's card kept its ▶ + gold on every
            // rebind while the strip already said ended and the
            // pulse stood still. Same gate as the pulse (navigation
            // — glides, card tap to Room — still uses
            // soundingSayadawName untouched, like v4.29).
            String soundingVisual = soundingSayadawNameVisual();
            boolean gridPlaying = !AudioService.liveEnded
                    && soundingVisual != null
                    && soundingVisual.equals(s.name);
            // v13.86 (slice 1078): sounding-sayadaw gold card — the row language, finally on the Main grid: the sounding card's background becomes the gold tile (main_card_playing.xml, the chooser tile's body: gold gradient + 2dp rim, 24dp radius like card_bg, theme-independent), so the sounding sayadaw reads in a still screenshot, not only while the name breathes. The same gridPlaying boolean drives the ▶ text and the gold name above, so tile, mark and name colour can never disagree; a paused session still tiles (liveSession counts paused as live, v3.99), a library session tiles its recorded sayadaw (v11.94), an ended talk never tiles (the liveEnded gate, v5.44/v11.15). Set on every bind, so a recycled card rebinds its background and the tile can never leak onto another sayadaw; the v12.38 tick already rebinds the grid exactly when the sounding name changes, so the tile stays fresh while Main sits on top. The press squash (scale-only), entrance pour (alpha+scale), star morph (star child) and breath (name view) all live on other views/channels — the tile is the card root's background alone. Not the banned favStar badge: no new view, no ★, background only.
            // v14.31 (slice 1686): sounding-card gold tile crossfade
            // — the tile used to snap on/off here (setBackgroundResource)
            // whenever the 1s tick rebind fired on a sounding flip; now
            // it melts over 250ms via Fx.crossfadeCardTile (same model
            // as the v14.16 rings), seeded instantly on a fresh view so
            // scroll recycles never melt in from transparent. The ▶
            // text + name text below stay instant (their colour
            // melts, v15.31 — the v14.16 settled decision bars
            // fading the label, never interpolating its colour).
            Fx.crossfadeCardTile(v, gridPlaying ? R.drawable.main_card_playing : (night ? R.drawable.card_bg_night : R.drawable.card_bg));
            // v15.33 (slice 1838): the EQ badge below owns the sounding mark now — the "▶ " text prefix retires on this card (the chooser/drawer rows keep theirs: there the bars replace the number slot, not the ▶). The ⚠ / buffering word still ride as text: the badge cannot say failed or loading.
            String gridMark = Fx.soundingRowMark(gridPlaying, AudioService.liveTrackError, AudioService.liveBuffering ? Lang.t(MainActivity.this, "notif_state_buffering") : "", "\u25B6");
            if (gridPlaying && !AudioService.liveTrackError && !AudioService.liveBuffering) gridMark = "";
            // v15.41 (slice 1921): Main-grid new-talk dot — the
            // card wears a ● before the name while its sayadaw
            // has new talks nobody started or finished (the
            // Talks dot, one screen up). Title-coloured like
            // every other text mark (v14.16 idiom); rebound on
            // every bind, so a recycled card can never carry
            // the dot onto another sayadaw.
            // v16.12 (slice 2385, D3): the new-talk count the ● hid — "● 3 new " before the name, the number the dot never said. Count from gridNewCount2385, the same computeNewDotUrls pass that owns the dot (one loadNewSet load per sayadaw, count > 0 <=> dot present). The dot-only fallback keeps today's ● if the count entry is ever missing; hidden when 0/unknown (no map entry). The name view is maxLines=2 + ellipsize=end, so the longer prefix rides safely at large text sizes — the name ellipsizes, the count never wraps off. No new view, no layout change, no new Lang key (" new" rides the card's existing English number words, like "· 59 talks" and "12 heard"). Set on every bind, so a recycled card rebinds its prefix and a count can never leak onto another sayadaw.
            Integer newCount2385 = gridNewCount2385.get(s.url);
            String newDot = (newCount2385 != null && newCount2385.intValue() > 0)
                    ? "● " + newCount2385.intValue() + " new "
                    : (gridNewSayadawUrls.contains(s.url) ? "● " : "");
            // v16.97 (slice 3162, D5): the search-match highlight
            // on the grid card -- Main search filters this grid by
            // sayadaw name/group, but the matched name never
            // turned gold (the talk results below already do,
            // v16.13). Only the name region is spanned: gridMark
            // + newDot are measured from the same concatenation,
            // so the span can never swallow a mark. Empty query
            // returns today's text exactly; a recycled card
            // rebinds its spans on every bind.
            String gridPrefix3162 = gridMark + newDot;
            String gridName3162 = String.valueOf(s.name);
            if (nameView != null) nameView.setText(Fx.highlightQueryIn(gridPrefix3162 + gridName3162, gridPrefix3162.length(), gridPrefix3162.length() + gridName3162.length(), query));
            // v15.31 (slice 1822): the card name colour melts
            // gold<->plain through Fx.crossfadeTextColor (250ms,
            // v14.34 helper) instead of snapping — the last snap
            // in the sounding-card transition: the tile already
            // melts (v14.31) and the name breathes (alpha-only
            // pulse), but the colour swapped in one frame on the
            // v12.38 tick rebind while the tile melted beside it.
            // Only the colour interpolates (alpha stays 1, the ▶
            // prefix + name text above stay instant), so the
            // v14.16 settled decision does NOT bar this — its
            // reason was fading the whole label to ease a 2-char
            // mark; same distinction v14.34 drew for the sleep
            // text, v14.62 for the nav tint, v15.30 for the row
            // title colour, v15.31 for the shelf chip name. The
            // group line below stays bare: theme paint, not
            // sounding state.
            if (nameView != null) Fx.crossfadeTextColor(nameView, gridPlaying ? Color.parseColor("#C9A227")
                    : (night ? Color.parseColor("#FFF6E0") : Color.parseColor("#3B2314")));
            if (nameView != null) nameView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, GridViewMode.nameSizeSp(false, cachedNameSize));
            if (nameView != null) armMainPulseFor(nameView, s.name);
            // v15.33 (slice 1838): live EQ badge on the sounding card's photo — the last now-playing surface with a static mark: the chooser rows dance their bars (v15.29/15.30), the drawer rows dance theirs, the Library row pulses (v2.25) and the Room breathes (v3.99), but the grid card only ever wore a static "▶ " prefix + gold name. The badge is the same EqBarsView (gold, 3 bars, 180ms ramp in, 180ms ease-down on pause — v15.32) in a dark pill on the photo's bottom-right corner, like the playing indicator on album art: it dances while the talk sounds, rests low and equal while paused, and melts in/out with the sounding flip through Fx.crossfadeEqBadge (the v15.25 crossfadeEqSlot record pattern, single view — no number to swap here). setPlaying is idempotent, so a tick rebind of the same sounding card never restarts the dance; the badge owns only its own alpha/visibility, so the entrance pour (alpha+scale on the card), the press squash (scale on the card root) and the tile crossfade (background) never fight it. A recycled card rebinds its badge on every bind, so the badge can never leak onto another sayadaw.
            android.view.View eqBadge = v.findViewById(R.id.eqBadge);
            com.h2h.dhamma.EqBarsView eqBars = eqBadge == null ? null : (com.h2h.dhamma.EqBarsView) eqBadge.findViewById(R.id.eqBars);
            if (eqBars != null) eqBars.setPlaying(gridPlaying && AudioService.livePlaying);
            if (eqBadge != null) Fx.crossfadeEqBadge(eqBadge, gridPlaying);
            // v16.13 (slice 2401, D5): the sounding card names its talk — the strip below names it, the card never did. The title rides AudioService.liveTitle (the static mirror, set in play() beside liveUrl/currentTitle and cleared on stop, read with no bind like the other live* statics; room AND lib sessions both go through play(), so both kinds name their talk — NOT the prefs lastTitle/lastLibTitle, which persist as "last" after a stop while liveTitle nulls). Shown only while gridPlaying (the same boolean as the tile, the mark and the EQ badge, so the four can never disagree); a failed or buffering talk still shows its title (the card still marks the sayadaw, the strip shows the title with its mark too) and a paused session still shows it (liveSession counts paused as live). Change-only text (the heardCount2384 idiom); visibility set on every bind, so a recycled card rebinds its line and a title can never leak onto another sayadaw. The 1s tick rebinds on a title change (mainGridTitle2401), so an auto-advance under the same sayadaw renames the card within a tick.
            // v16.66 (slice 2971, D3): the card's two sub-lines
            // melt like the tile/name/EQ/hairline beside them
            // instead of snapping VISIBLE/GONE. Identity-
            // guarded: each line's tag carries the sayadaw it
            // last bound, so a same-sayadaw rebind melts via
            // Fx.crossfadeStripBtn while a recycled card
            // rebound to another sayadaw seeds instantly via
            // Fx.seedStripBtn -- a title/count can never fade
            // across sayadaws. Text writes stay instant and
            // land before the melt.
            String cardId2971 = (s.url != null && s.url.length() > 0) ? s.url : s.name;
            android.widget.TextView playingTitle2401 = v.findViewById(R.id.playingTitle2401);
            if (playingTitle2401 != null) {
                String title2401 = (gridPlaying && AudioService.liveTitle != null && AudioService.liveTitle.length() > 0)
                        ? AudioService.liveTitle : null;
                if (title2401 != null
                        && !title2401.equals(playingTitle2401.getText().toString()))
                    playingTitle2401.setText(title2401);
                if (cardId2971 != null && cardId2971.equals(playingTitle2401.getTag())) {
                    Fx.crossfadeStripBtn(playingTitle2401, title2401 != null);
                } else {
                    playingTitle2401.setTag(cardId2971);
                    Fx.seedStripBtn(playingTitle2401, title2401 != null);
                }
            }
            String g = s.group == null ? "" : s.group;
            // v1.92: the tap guard below already refuses a literal
            // "null" page_url, but this suffix missed it — such a
            // sayadaw showed no "no link yet" note and the tap then
            // refused with no visible reason. Same condition both places.
            if (s.url == null || s.url.length() == 0 || "null".equals(s.url)) g += Lang.t(MainActivity.this, "sayadaw_no_link_suffix");
            TextView groupView = v.findViewById(R.id.group);
            // v16.10 (slice 2339): the group line gains the talk count — " · 59 talks" when talks > 0, else exactly today's text.
            // v16.46 (slice 2778, D3): the group line gains the starred-talk count — " · ★ 5" appended after the talk total when he has starred talks of this sayadaw, hidden when 0/unvisited (no map entry). Count from gridStarredCount2778, banked by the heard pass in refreshGridNewDots, so a star toggled in Talks shows on return to Main; set on every bind, so a recycled card rebinds its line and a count can never leak onto another sayadaw. Text only, no new view — not the banned favStar badge. No new Lang key (glyph + number, the header/footer idiom).
            Integer starredCount2778 = gridStarredCount2778.get(s.url);
            // v16.51 (slice 2824, D3): the group line gains the downloaded-talk count -- " · ⬇ N" appended after the starred count when he has talks of this sayadaw saved offline, hidden when 0/unvisited (no map entry). Count from gridDownloadedCount2824, banked by the heard pass in refreshGridNewDots with the Talks header file-exists honesty gate, so a download landing while Main sits open shows on the next rebind; set on every bind, so a recycled card rebinds its line and a count can never leak onto another sayadaw. Text only, no new view, no new Lang key (glyph + number, the ★ idiom).
            Integer downloadedCount2824 = gridDownloadedCount2824.get(s.url);
            // v17.11 (slice 3232, D1+D2): the group line gains
            // the downloading count after downloaded and the
            // waiting-queue count after that -- the Talks
            // header order; hidden when 0/unvisited (no map
            // entry), set on every bind so a recycled card
            // can never leak a count onto another sayadaw.
            // Text only, no new view, no new Lang key.
            Integer downloadingCount3232 = gridDownloadingCount3232.get(s.url);
            Integer queueCount3232 = gridQueueCount3232.get(s.url);
            Integer bookmarkCount3237 = gridBookmarkCount3237.get(s.url); // v17.12 (slice 3237, D4)
            Integer playlistCount3242 = gridPlaylistCount3242.get(s.url); // v17.13 (slice 3242, D4)
            if (groupView != null) groupView.setText(g + (s.talks > 0 ? " · " + s.talks + " talks" : "") + (starredCount2778 != null && starredCount2778.intValue() > 0 ? " · ★ " + starredCount2778.intValue() : "") + (downloadedCount2824 != null && downloadedCount2824.intValue() > 0 ? " · ⬇ " + downloadedCount2824.intValue() : "") + (downloadingCount3232 != null && downloadingCount3232.intValue() > 0 ? " · ⏳ " + downloadingCount3232.intValue() : "") + (queueCount3232 != null && queueCount3232.intValue() > 0 ? " · ◈ " + queueCount3232.intValue() : "") + (bookmarkCount3237 != null && bookmarkCount3237.intValue() > 0 ? " · 🔖 " + bookmarkCount3237.intValue() : "") + (playlistCount3242 != null && playlistCount3242.intValue() > 0 ? " · 📋 " + playlistCount3242.intValue() : "")); // v17.13 (slice 3242, D4)
            if (groupView != null) groupView.setTextColor(night ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58"));
            if (groupView != null) groupView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, GridViewMode.groupSizeSp(false, cachedGroupSize));
            // v16.11 (slice 2360, C5): the card's listened-progress hairline — the Favourites :743-761 shape: the track (faint gold, XML) holds a solid-gold fill + space split by weight from gridListenedFrac2360, the O(1) map refreshGridNewDots recomputed beside the dot set (no prefs/cache work per card, v1.57/v5.69). Set on every bind, so a recycled card rebinds its weights and its visibility and a bar can never leak onto another sayadaw: fraction present and > 0 shows the track with fill weight = fraction, space weight = 1 - fraction; absent (unvisited sayadaw, fraction unknown) or 0 hides it (GONE). Direct visibility, not a crossfade — the tick rebinds this card on every sounding flip and a melt would replay there. Grid + list modes share this one row layout, so both gain the bar.
            Float frac2360 = gridListenedFrac2360.get(s.url);
            float f2360 = frac2360 == null ? 0f : frac2360.floatValue();
            android.view.View progTrack2360 = v.findViewById(R.id.progTrack);
            android.view.View progFill2360 = v.findViewById(R.id.progFill);
            android.view.View progSpace2360 = v.findViewById(R.id.progSpace);
            // v16.56 (slice 2871, D2): the hairline melts in/out
            // instead of popping -- the v15.25/v15.26 card fix,
            // now on the Main grid card, the last hairline still
            // swapped in one frame while Talks, Downloaded and
            // the Room drawer melt theirs. This supersedes the
            // v16.11 direct-visibility choice above: its fear
            // was a melt replaying on every tick rebind, but
            // Fx.crossfadeHairline records the shown state, so
            // a same-state rebind is a no-op and a fresh
            // (recycled) card seeds instantly -- only a real
            // heard/unheard flip melts, over 250ms. The
            // fill/space weight split below stays an instant
            // layout update (a progress value, not an
            // appearance change).
            if (progTrack2360 != null) Fx.crossfadeHairline(progTrack2360, f2360 > 0f);
            if (progFill2360 != null) progFill2360.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, f2360));
            if (progSpace2360 != null) progSpace2360.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 1f - f2360));
            // v16.12 (slice 2384, D2): the heard count the C5 bar hides — "12 heard" under the hairline, same gate as the bar (fraction present and > 0, so the count map entry exists); the group line above already carries the total ("· 59 talks"), so the two lines read as "heard X of Y". Change-only text (the tick rebinds this card on every sounding flip); set on every bind, so a recycled card rebinds its text and visibility and a count can never leak onto another sayadaw. Colour follows the group line (night #C9BBA3 / day #7A6A58), size stays the XML 9sp sub-caption.
            TextView heardCount2384 = v.findViewById(R.id.heardCount);
            Integer heard2384 = gridHeardCount2384.get(s.url);
            if (heardCount2384 != null) {
                if (heard2384 != null && heard2384.intValue() > 0 && f2360 > 0f) {
                    // v16.52 (slice 2833, D2): the heard line names
                    // its percent -- "12 heard · 20%", the number
                    // behind the hairline, as Talks/Downloaded rows
                    // have named theirs since v16.10. From heard /
                    // talks, NOT the sliver-clamped f2360 (which
                    // would claim 3% for 1 of 500); clamped 1..100
                    // so heard > 0 never reads 0% and a cache longer
                    // than the baked count never reads over 100%.
                    // No new Lang key.
                    String heardWant2384 = heard2384.intValue() + " heard"
                            + (s.talks > 0 ? " · " + Math.max(1, Math.min(100,
                                    Math.round(100f * heard2384.intValue() / s.talks))) + "%" : "");
                    if (!heardWant2384.equals(heardCount2384.getText().toString()))
                        heardCount2384.setText(heardWant2384);
                    heardCount2384.setTextColor(night ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58"));
                }
                // v16.66 (slice 2971, D3): heard line melts on
                // the same identity guard as the title line.
                boolean showHeard2971 = heard2384 != null
                        && heard2384.intValue() > 0 && f2360 > 0f;
                if (cardId2971 != null && cardId2971.equals(heardCount2384.getTag())) {
                    Fx.crossfadeStripBtn(heardCount2384, showHeard2971);
                } else {
                    heardCount2384.setTag(cardId2971);
                    Fx.seedStripBtn(heardCount2384, showHeard2971);
                }
            }
            // v2.07: staggered grid entrance — portraits fade + grow
            // in one after another, cascading across the grid.
            if (pos > lastGridAnimPos) {
                lastGridAnimPos = pos;
                android.view.animation.AnimationSet set = new android.view.animation.AnimationSet(true);
                android.view.animation.AlphaAnimation fa = new android.view.animation.AlphaAnimation(0f, 1f);
                fa.setDuration(280);
                android.view.animation.ScaleAnimation sa = new android.view.animation.ScaleAnimation(0.94f, 1f, 0.94f, 1f,
                        android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f,
                        android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f);
                sa.setDuration(280);
                set.addAnimation(fa); set.addAnimation(sa);
                set.setStartOffset(Math.min(pos, 12) * 35);
                set.setInterpolator(new android.view.animation.DecelerateInterpolator());
                v.startAnimation(set);
            } else {
                // v3.40: premium recycled-row pour hygiene — the
                // entrance above is a view Animation, and a view
                // recycled mid-pour (fast scroll-back inside the
                // entrance window, or a filter re-pour) keeps its
                // old animation running when rebound to a position
                // already past the guard, so the new card fades +
                // grows late on content that never poured. A row
                // that gets no new pour now clears any stale one;
                // settled rows are untouched (clearAnimation is a
                // no-op with nothing running) and the v2.08 press
                // squash uses ViewPropertyAnimator, a different
                // mechanism this never disturbs. Visual only.
                v.clearAnimation();
            }
            return v;
        }
    }
}
