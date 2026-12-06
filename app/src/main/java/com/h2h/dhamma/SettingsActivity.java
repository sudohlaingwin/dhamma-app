package com.h2h.dhamma;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

public class SettingsActivity extends Activity {

    private View root;
    // v3.71: return-dip cache, mirroring Main/Talks/Room/Library —
    // refresh() itself keeps these in step (see its tail), so the
    // onResume diff below always compares against what this screen
    // last actually drew, not against onCreate alone.
    private boolean cachedStNight = false;
    private int cachedStFont = 1;
    private TextView titleText;
    private android.view.View rowFont, rowLanguage;
    private android.widget.TextView fontValue, langValue;
    // v15.44 (slice 1935): the altar-picker row (label + value
    // + chevron, like language) — its value names the chosen
    // photo, or the random word while none is fixed.
    private android.view.View rowAltar;
    private android.widget.TextView altarValue;
    // v16.50 (slice 2815, D3): the altar row's mini thumbnail --
    // the fixed shrine photo itself beside its name (the
    // picker's cached downsample, slice 2798); gone while
    // random, since no single photo is chosen then.
    private android.widget.ImageView altarRowThumb;
    // v15.46 (slice 1947): the auto-download scope row (label +
    // value + chevron, like altar) — its value shows how many
    // star favourites the job may check.
    private android.view.View rowAdChoose;
    private android.widget.TextView adChooseValue;
    // v16.71 (slice 3023, D4): the backup row's
    // counted value -- how many list entries a
    // tap would copy, shown before tapping.
    private android.widget.TextView backupValue;
    // v16.70 (slice 3014, D5): first-paint gate for the
    // scope value melt -- false until refresh() has
    // drawn it once, so the layout's empty value snaps
    // to its counted form on create instead of dipping.
    private boolean adChoosePainted3014 = false;
    // v16.71 (slice 3021, D2): first-paint bits for
    // the font/lang/altar/backup value melts
    // (1/2/4/8; backup bit 8 is slice 3023, D4) -- a
    // bit stays clear until refresh() has drawn that
    // value once, so the layout's empty value snaps
    // to its word on create instead of dipping.
    private int valuesPainted3021 = 0;
    // v16.71 (slice 3022, D3): the altar thumb's shown
    // photo (-2 = never painted, -1 = gone/random)
    // and its melt generation -- refresh() repaints
    // on every choice tap, so the writer below is
    // change-only and a superseded dip can never
    // swap a stale photo in.
    private int altarThumbShown3022 = -2;
    private int altarThumbGen3022 = 0;
    // v16.72 (slice 3032, D3): the widget check's shown
    // state (-2 = never painted, 0 = gone, 1 = shown)
    // -- refresh() repaints on every choice tap, so the
    // writer below is change-only and a steady screen
    // never touches the check's alpha.
    private int widgetCheckShown3032 = -2;
    // v15.51 (slice 1970): the "add widget to Home screen" row — its
    // label names the widget (the v12.67 home-screen player); the row
    // hides while pinning is impossible (see the wiring below).
    private android.view.View rowWidget;
    // v16.50 (slice 2814, D2): the widget row's value -- a gold
    // check shown only while the widget actually sits on the
    // home screen (refresh() reads the placed ids); gone
    // otherwise, so the row reads exactly as before.
    private android.widget.TextView widgetValue;
    // v12.94 (his order 2026-11-06 ~22:46 +07: Settings rebuilt to the
    // worldwide streaming-app standard): the on/off toggles are Switch
    // views now (Switch extends Button, so the field type only narrows);
    // Repeat/Sleep are value TextViews inside tap rows, their handlers
    // moved to the row containers below. Every pref + gesture stays.
    private android.widget.Switch btnNoti, btnAutoplay, btnShuffle, btnBackground, btnKeepScreen, btnThemeAuto, btnFx, btnDataSaver, btnAutoDl;
    private android.widget.TextView btnRepeat, btnSleep;
    // v4.12: live sleep countdown — the sleep button used to show
    // only the setting ("30 မိနစ်") while a timer ran, so a listener
    // could not tell how long was left without leaving Settings for
    // the Room. While this screen is on top it now binds (flag 0,
    // like syncLiveService — never starts a stopped service) and
    // re-reads the running timer every 5s. Bound flag guards the
    // unbind: a never-connected bind is never unbound.
    private AudioService sleepWatchService = null;
    private android.content.ServiceConnection sleepWatchConn = null;
    private boolean sleepWatchBound = false;
    // v11.72: a bind is outstanding from bindService's true return
    // until onServiceConnected fires -- stopSleepWatch must unbind
    // a merely-pending bind too (see startSleepWatch below), or a
    // fast open-and-back leaks the connection and pins the service.
    private boolean sleepWatchBindPending = false;
    // v11.88: pending one-shot live-sync binds (syncLiveService below) — a bind whose
    // onServiceConnected never fires (service dies between bind and connect) used to
    // stay registered with no reference left to unbind it. Tracked here and swept in
    // onDestroy; the normal path unbinds + removes itself in the callback, so the
    // sweep is a no-op there.
    private java.util.Set<android.content.ServiceConnection> syncLiveConns88 =
            new java.util.HashSet<android.content.ServiceConnection>();
    private android.os.Handler sleepWatchHandler = new android.os.Handler();
    private Runnable sleepWatchTick = null;
    // v4.41: mini-player strip tick — Settings was the last screen
    // without a live strip (Main v4.30, Talks v4.31, library v4.40).
    // Own 1s handler, not the 5s sleep watch: progress and the
    // play/pause glyph must move like the other strips do.
    private android.os.Handler stripHandler = new android.os.Handler();
    private Runnable stripTick = null;
    // v4.64: dead-session resume mode for the Settings strip —
    // the mirror of Main's v4.60/v4.63 flag. True only while the
    // strip shows a saved spot with no live session, so the tap,
    // toggle and long-press below route to resume/dismiss
    // instead of toggling or stopping a trackless service.
    private boolean settingsResumeStripMode = false;
    // v6.03: Settings strip portrait guard — the v6.00/v6.01/v6.02
    // change-only guard, so the 1s tick never re-loads a face.
    private String settingsStripPhotoName = null;
    private boolean lastSettingsStripPhotoRing = false;
    // v15.35 (slice 1849): sounding strip ring breath state —
    // the fields the helpers below own. settingsStripPhotoRingBreath
    // is the running loop (null when still);
    // settingsStripPhotoRingBreathBg is the background drawable
    // it writes (the photo is a child of the ring frame, so the
    // breath animates the drawable's alpha, never the view's —
    // the portrait stays solid);
    // settingsStripPhotoRingBreathPending marks a delayed start
    // still waiting out the 250ms crossfade;
    // settingsStripPhotoRingBreathGen vetoes a stale delayed start
    // after a state flip or an onPause cancel.
    private android.animation.ValueAnimator settingsStripPhotoRingBreath = null;
    private android.graphics.drawable.Drawable settingsStripPhotoRingBreathBg = null;
    private boolean settingsStripPhotoRingBreathPending = false;
    private int settingsStripPhotoRingBreathGen = 0;
    // v10.10: download-complete listener for the paused shade card
    // (Main v10.08 pattern) — registered in onResume, unregistered
    // in onPause; Settings has no rows, its strip + button counts
    // already tick every second, so this is card-only.
    private android.content.BroadcastReceiver settingsDlCompleteReceiver = null;
    private boolean settingsDlCompleteRegistered = false;
    // v10.47: which single-choice picker is open ("font"/"lang"/"sleep", null = none).
    // Settings never had onSaveInstanceState, so rotating with a picker open
    // destroyed the dialog and the pick was lost (the screen itself rebuilds
    // from prefs, so only the open picker vanished). The field is saved below
    // and the picker re-shown after rotation; a pick or Close dismiss clears
    // it via the dialog's dismiss listener, so a rotated-back screen never
    // re-shows a picker the user already closed. Confirm dialogs (clears,
    // reset) are deliberately NOT restored: re-showing a destructive confirm
    // after rotation would surprise, and losing one costs only a re-tap.
    private String openPicker = null;
    // v11.88: last blocked-channel value the noti button + note were drawn with, and
    // whether refresh() has drawn them yet — the 1s tick's refreshBlockedChannelMark88
    // compares against these so it rewrites only on a real change (see below).
    private String lastBlockedChan88 = null;
    private boolean blockedChanKnown88 = false;
    // v14.67 (slice 1724): whether refreshAutoDlNote79() has drawn
    // the auto-download note once yet — the first fill on create /
    // rotation just appears, never melts on top of the entrance
    // (the blockedChanKnown88 first-read adoption above); a check
    // landing after that melts, 250ms via Fx.fadeIn.
    private boolean autoDlNoteKnown67 = false;
    // v14.68 (slice 1725): whether refreshDataSaverButton54() has
    // drawn the data-saver network note once yet — the first fill
    // on create / rotation just appears, never melts on top of the
    // entrance (the autoDlNoteKnown67 first-read adoption above);
    // a network flip after that melts, 250ms via Fx.fadeIn, and a
    // connection loss fades the note out 200ms via Fx.fadeOut.
    private boolean dataSaverNoteKnown68 = false;
    // v15.38 (slice 1902): whether refreshDownloadedButton53() has
    // drawn the downloaded-size note once yet — the first fill on
    // create / rotation just appears, never fades in on top of the
    // entrance (the dataSaverNoteKnown68 first-read adoption above);
    // a first download landing after that fades the note in, 250ms
    // via Fx.fadeIn, and the last file leaving fades it out, 200ms
    // via Fx.fadeOut.
    private boolean sizeNoteKnown66 = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        root = findViewById(R.id.root);
        // v16.54 (slice 2851, D2): gold overscroll edge glow
        // on the settings scroll (Fx.goldEdge2851) -- the
        // ScrollView carries no id in the layout, only its
        // child content does, so reach it via the parent.
        View settingsContent2851 = findViewById(R.id.content);
        if (settingsContent2851 != null
                && settingsContent2851.getParent() instanceof View)
            Fx.goldEdge2851((View) settingsContent2851.getParent());
        titleText = findViewById(R.id.titleText);
        // v3.80: RESTORED — the v3.77 Theme/Speed removal cut too wide and deleted
        // these shared assignments, leaving every field below null, so the very
        // first setOnClickListener in onCreate threw NullPointerException and
        // Settings exited at once. These lines must stay even though the Theme
        // and Speed cards themselves are gone.
        rowFont = findViewById(R.id.rowFont);
        fontValue = findViewById(R.id.fontValue);
        rowLanguage = findViewById(R.id.rowLanguage);
        langValue = findViewById(R.id.langValue);
        rowAltar = findViewById(R.id.rowAltar);
        altarValue = findViewById(R.id.altarValue);
        altarRowThumb = findViewById(R.id.altarRowThumb);
        // v16.50 (slice 2815, D3): rounded corners on the row
        // thumbnail (the developer-profile clipToOutline idiom,
        // 8dp radius at this size).
        if (altarRowThumb != null) {
            final int altarRadius2815 = (int) (8 * getResources().getDisplayMetrics().density + 0.5f);
            altarRowThumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(android.view.View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), altarRadius2815);
                }
            });
            altarRowThumb.setClipToOutline(true);
        }
        rowAdChoose = findViewById(R.id.rowAdChoose);
        adChooseValue = findViewById(R.id.adChooseValue);
        backupValue = findViewById(R.id.backupValue); // v16.71 (slice 3023, D4)
        rowWidget = findViewById(R.id.rowWidget);
        widgetValue = findViewById(R.id.widgetValue);
        btnNoti = findViewById(R.id.btnNoti);
        btnAutoplay = findViewById(R.id.btnAutoplay);
        btnRepeat = findViewById(R.id.btnRepeat);
        btnShuffle = findViewById(R.id.btnShuffle);
        btnBackground = findViewById(R.id.btnBackground);
        btnKeepScreen = findViewById(R.id.btnKeepScreen);
        btnThemeAuto = findViewById(R.id.btnThemeAuto);
        btnSleep = findViewById(R.id.btnSleep);
        btnFx = findViewById(R.id.btnFx);
        btnDataSaver = findViewById(R.id.btnDataSaver);
        btnAutoDl = findViewById(R.id.btnAutoDl);
        // v2.85: premium font-size transition — the theme buttons
        // dip the screen while swapping (v2.23), but a font-size
        // tap reflowed every row instantly: all text jumped to its
        // new size in one frame while the tapped button alone
        // morphed. A real size change now dips with the same
        // Fx.themeDip (140ms down to 0.55, swap at the dip, 260ms
        // rise to exactly alpha 1), so the reflow lands softly
        // like a theme swap; re-tapping the already-selected size
        // still refreshes instantly with no pointless dip, same
        // guard as the theme buttons. The morph beat is untouched
        // (scale channel, beside the dip's alpha channel), and
        // the pref is set before the dip so the swap reads it.
        // v9.11 (user order 2026-11-02 ~21:12 +07): font size is ONE row
        // (label + current value + ›) — tap opens the 3-choice dialog below
        // (same single-choice shape as the sleep picker), instead of 3 inline
        // buttons. Long-press still resets to Normal (v4.19 gesture, moved).
        // v16.74 (slice 3049, D1): Settings appearance/value
        // rows answered only on click (Fx.morph dip) -- the
        // finger landed dead on DOWN, unlike every strip and
        // list-screen button. Fx.press wires the shared DOWN
        // squash (0.96/110ms) / UP spring (180ms overshoot);
        // it returns false, so morph and the dialog verbs
        // are untouched. No row here carries a touch
        // listener, so nothing is clobbered.
        if (rowFont != null) Fx.press(rowFont);
        if (rowFont != null) rowFont.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Fx.morph(v); showFontDialog(); }
        });
        if (rowFont != null) rowFont.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                if (Prefs.fontSize(SettingsActivity.this) != 1) {
                    Prefs.setFontSize(SettingsActivity.this, 1);
                    Fx.morph(v);
                    Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                }
                return true;
            }
        });
        // v9.11: language is ONE row (label + current language + ›) — the
        // 12 inline buttons were the clutter he named. Tap opens a
        // single-choice dialog with the 12 native names (Lang.NAMES),
        // current checked — the Facebook pattern. Long-press still resets
        // to Burmese (v4.21 gesture, moved from the buttons).
        if (rowLanguage != null) Fx.press(rowLanguage);
        if (rowLanguage != null) rowLanguage.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Fx.morph(v); showLangDialog(); }
        });
        // v15.44 (slice 1935): the altar row — tap opens the
        // six-photo picker; long-press resets to random (the
        // v9.11/v4.19 gesture family: font resets to Normal,
        // language to Burmese, altar to random). The reset
        // leaves the auto-change toggle as the user set it.
        if (rowAltar != null) Fx.press(rowAltar);
        if (rowAltar != null) rowAltar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Fx.morph(v); showAltarDialog(); }
        });
        if (rowAltar != null) rowAltar.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                int o35 = Prefs.altarPhoto(SettingsActivity.this);
                if (o35 < 0) { Fx.tap(SettingsActivity.this); return true; }
                Prefs.setAltarPhoto(SettingsActivity.this, -1);
                Fx.morph(v);
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                return true;
            }
        });
        // v15.51 (slice 1970): the "add widget to Home screen" row — one tap asks the launcher to pin the Dhamma widget (Play/Pause/Next + current talk, v12.67) to the home screen, so the listener never has to hunt the widget picker. The row is the Settings twin of the 1945 shortcut pin in shape only — different object (a live AppWidget, not a ShortcutManager shortcut), different API (AppWidgetManager.requestPinAppWidget, not requestPinShortcut), different surface (Settings Appearance, not the Talks info sheet). The row hides while pinning is impossible (API < 26, or a launcher that does not support pinned widgets — the 1945 gate idiom); the tap re-checks the gate fresh and the system pin dialog is the feedback, so no toast — a failed pin toasts open_failed, the shipped generic failure word.
        boolean widgetPin70 = WidgetPin.canPin(android.os.Build.VERSION.SDK_INT, android.os.Build.VERSION.SDK_INT >= 26 && android.appwidget.AppWidgetManager.getInstance(SettingsActivity.this) != null && android.appwidget.AppWidgetManager.getInstance(SettingsActivity.this).isRequestPinAppWidgetSupported());
        if (rowWidget != null) rowWidget.setVisibility(widgetPin70 ? android.view.View.VISIBLE : android.view.View.GONE);
        if (rowWidget != null) Fx.press(rowWidget);
        if (rowWidget != null) rowWidget.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                try {
                    android.appwidget.AppWidgetManager awm70 = android.appwidget.AppWidgetManager.getInstance(SettingsActivity.this);
                    boolean supported70 = android.os.Build.VERSION.SDK_INT >= 26 && awm70 != null && awm70.isRequestPinAppWidgetSupported();
                    if (!WidgetPin.canPin(android.os.Build.VERSION.SDK_INT, supported70)) {
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    awm70.requestPinAppWidget(new android.content.ComponentName(SettingsActivity.this, DhammaWidgetProvider.class), null, null);
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        // v15.46 (slice 1947): the auto-download scope row — tap
        // opens the multi-choice picker; long-press resets the
        // scope to all favourites (the font/lang/altar reset
        // family: font resets to Normal, language to Burmese,
        // altar to random, scope to all). The reset leaves the
        // toggle as the user set it.
        if (rowAdChoose != null) Fx.press(rowAdChoose);
        if (rowAdChoose != null) rowAdChoose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Fx.morph(v); showAutoDlScopeDialog47(); }
        });
        if (rowAdChoose != null) rowAdChoose.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (Prefs.autoDlChosen(SettingsActivity.this) == null) { Fx.tap(SettingsActivity.this); return true; }
                Prefs.setAutoDlChosen(SettingsActivity.this, null);
                Fx.morph(v);
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                return true;
            }
        });
        if (rowLanguage != null) rowLanguage.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                String o = Prefs.lang(SettingsActivity.this);
                if ("my".equals(o)) { Fx.tap(SettingsActivity.this); return true; }
                Prefs.setLang(SettingsActivity.this, "my");
                Fx.morph(v);
                // v10.00: same live-sync gap as the dialog pick above -- the
                // long-press reset also left a playing card in the old language.
                syncLiveService();
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                return true;
            }
        });
        // v15.39 (slice 1903, his order 2026-11-21: speed row REMOVED — keep/remove decision = REMOVE; the row returns only on his order. Playback still honours the stored defaultSpeed; Fx.speedLabel stays for the card suffix).
        // v13.34 (Settings F5): every toggle/button listener below is
        // null-guarded like rowFont/rowLanguage above — a toggle id
        // missing from the layout used to throw at the first
        // setOnClickListener and Settings exited at once (v3.80
        // precedent), and refresh() below dereferences the same
        // fields, so the guards live at both sites. A missing
        // toggle is simply inert; the rest of the screen still opens.
        // v16.74 (slice 3049, D2): playback/notification
        // toggles get the same DOWN squash as D1 -- press
        // returns false, so the toggle, morph and themeDip
        // verbs are untouched.
        if (btnNoti != null) Fx.press(btnNoti);
        if (btnNoti != null) btnNoti.setOnClickListener(new View.OnClickListener() {
            // v2.88: premium notification-toggle transition —
            // mirroring the v2.85 font-size / v2.86 default-speed /
            // v2.87 sleep-timer dips. A notification tap used to
            // flip its label (ဖွင့် ✓ <-> ပိတ်) in one frame while
            // only the tapped button morphed. It now dips with the
            // existing Fx.themeDip (140ms down to 0.55, swap at the
            // dip, 260ms rise to exactly alpha 1), so the new label
            // lands softly like a theme/font/speed/sleep swap. The
            // morph beat is untouched, the pref is set before the
            // dip so the swap reads it, and syncLiveService() still
            // runs at once (it only reads prefs).
            @Override public void onClick(View v) { Prefs.setNotiEnabled(SettingsActivity.this, !Prefs.notiEnabled(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } }); syncLiveService(); }
        });
        // v4.17: notification-toggle long-press opens the app's
        // system notification settings — the in-app toggle only
        // silences the card, it cannot re-grant a permission the
        // listener denied in the system prompt, and that page was
        // reachable only through system Settings. Tap still flips
        // the in-app toggle; a failed deep link toasts instead of
        // crashing (pre-26 falls back to the app-details page).
        // v10.86: when the live channel itself is blocked
        // (blockedChannelId() below), the deep link goes straight
        // to THAT channel's page instead of the app-level page —
        // the app-level page shows Allow ON while the channel
        // stays blocked, which is exactly why the reported "no
        // notification at all" survived every earlier check. The
        // channel page is where the block actually lives, so one
        // long-press lands the listener on the switch that fixes
        // it. Unblocked phones keep the v4.17 app-level page.
        // v12.27: the channel page only when the app-level switch
        // itself is ON — with the app off (appNotiBlocked), the
        // channel toggle cannot help, so the long-press goes to
        // the app-level page instead, where the fix actually
        // lives. The mark + note already name the app-level
        // block in that case (notiBlockedState), so the target
        // and the text can never disagree.
        if (btnNoti != null) btnNoti.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                Fx.morph(v);
                try {
                    Intent i;
                    String blocked = blockedChannelId();
                    if (blocked != null && !appNotiBlocked()) {
                        i = new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
                        i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                        i.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, blocked);
                    } else if (android.os.Build.VERSION.SDK_INT >= 26) {
                        i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    } else {
                        i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(android.net.Uri.parse("package:" + getPackageName()));
                    }
                    startActivity(i);
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "settings_open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        if (btnAutoplay != null) Fx.press(btnAutoplay);
        if (btnAutoplay != null) btnAutoplay.setOnClickListener(new View.OnClickListener() {
            // v2.89: same themeDip as the FX/data-saver toggles —
            // the autoplay label used to flip in one frame while
            // only the button morphed. Pref set before the dip;
            // no other behaviour changed (motion only).
            @Override public void onClick(View v) { Prefs.setAutoplay(SettingsActivity.this, !Prefs.autoplay(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });  }
        });
        // v4.19: long-press the autoplay toggle flips it AND says
        // what it means in plain words — the button label itself
        // only ever reads ဖွင့်/ပိတ်, so an older listener could
        // never tell from the screen whether a finished talk
        // would continue or stop. Tap still flips silently.
        if (btnAutoplay != null) btnAutoplay.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                boolean on = !Prefs.autoplay(SettingsActivity.this);
                Prefs.setAutoplay(SettingsActivity.this, on);
                Fx.morph(v);
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                android.widget.Toast.makeText(SettingsActivity.this,
                        on ? Lang.t(SettingsActivity.this, "autoplay_next_on")
                           : Lang.t(SettingsActivity.this, "autoplay_next_off"),
                        android.widget.Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        // v5.12: repeat + shuffle controls — the v5.11 Room stack removal
        // orphaned both prefs (no screen could change them; the Room only
        // loads them in onCreate). They live here now, in the playback
        // card, on the same tap pattern as autoplay: pref set before
        // the dip, refresh() re-reads the label. Repeat cycles
        // ပိတ် → အားလုံး → တစ်ပုဒ်ထဲ (Prefs 0/1/2, default 1);
        // shuffle is a plain on/off toggle (default off). No service
        // call: both modes are Room-local, and the Room reloads them
        // on return (see RoomActivity.syncLiveSettings).
        // v10.01: the v5.12 "no service call" note above is stale since
        // v5.41 put the repeat/shuffle glyphs on the notification card:
        // the card reads both prefs at rebuild time, and rebuilds run
        // every 15s only while playing, so a PAUSED talk's card kept
        // the old glyphs after a Settings flip until the next tap —
        // the same class as the v10.00 language fix. Both toggles now
        // syncLiveService() (bind flag 0 never starts a stopped
        // service; syncSettingsFromPrefs leaves an unchanged sleep
        // pref alone, so nothing else moves).
        android.view.View rowRepeat = findViewById(R.id.rowRepeat);
        if (rowRepeat != null) Fx.press(rowRepeat);
        if (rowRepeat != null) rowRepeat.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setRepeatMode(SettingsActivity.this, (Prefs.repeatMode(SettingsActivity.this) + 1) % 3); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } }); syncLiveService(); }
        });
        if (btnShuffle != null) Fx.press(btnShuffle);
        if (btnShuffle != null) btnShuffle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setShuffleOn(SettingsActivity.this, !Prefs.shuffleOn(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } }); syncLiveService(); }
        });
        if (btnBackground != null) Fx.press(btnBackground);
        if (btnBackground != null) btnBackground.setOnClickListener(new View.OnClickListener() {
            // v2.89: same dip — the background-playback label used
            // to flip in one frame while only the button morphed.
            // Pref set before the dip; no other behaviour changed.
            @Override public void onClick(View v) { Prefs.setBackgroundEnabled(SettingsActivity.this, !Prefs.backgroundEnabled(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });  }
        });
        // v4.18: long-press the background-playback toggle opens
        // the system's battery-optimization settings — the mirror
        // of the notification toggle's system-settings long-press
        // (v4.17). Background playback is the feature phone
        // makers kill first under battery optimization, and the
        // in-app toggle cannot exempt the app; that page was
        // reachable only through system Settings. Tap still flips
        // the toggle; a failed deep link toasts instead of
        // crashing.
        if (btnBackground != null) btnBackground.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                Fx.morph(v);
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "settings_open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        // v1.30: keep the screen on while listening (talks + Room screens
        // read this flag when they open)
        // v16.74 (slice 3049, D3): display/data toggles get
        // the same DOWN squash as D1 -- press returns false,
        // so the toggle, morph and themeDip verbs are
        // untouched.
        if (btnKeepScreen != null) Fx.press(btnKeepScreen);
        if (btnKeepScreen != null) btnKeepScreen.setOnClickListener(new View.OnClickListener() {
            // v2.89: same dip — the keep-screen-on label used to
            // flip in one frame while only the button morphed.
            // Pref set before the dip; no other behaviour changed.
            @Override public void onClick(View v) { Prefs.setKeepScreenOn(SettingsActivity.this, !Prefs.keepScreenOn(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });  }
        });
        // v4.18: long-press the keep-screen-on toggle opens the
        // system's display settings — the mirror of the
        // notification toggle's system-settings long-press
        // (v4.17). Keep-screen-on only holds the screen while
        // listening; the system screen-timeout itself lives on
        // that page, and it was reachable only through system
        // Settings. Tap still flips the toggle; a failed deep
        // link toasts instead of crashing.
        if (btnKeepScreen != null) btnKeepScreen.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                Fx.morph(v);
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS));
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "settings_open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        // v1.40: freeze the Room's opening shrine photo instead of
        // switching it on every talk change (v1.39 behaviour is on).
        if (btnThemeAuto != null) Fx.press(btnThemeAuto);
        if (btnThemeAuto != null) btnThemeAuto.setOnClickListener(new View.OnClickListener() {
            // v2.89: same dip — the shrine-photo-auto-change label
            // used to flip in one frame while only the button
            // morphed. Pref set before the dip; no other behaviour
            // changed. With this, every label-flipping Settings
            // toggle now dips — the series started at v2.85 is
            // complete (theme, font, speed, sleep, notification,
            // FX, data saver, autoplay, background, keep-screen,
            // shrine-photo-auto).
            @Override public void onClick(View v) { Prefs.setAutoTheme(SettingsActivity.this, !Prefs.autoTheme(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });  }
        });
        // v4.19: long-press the shrine-photo-auto toggle flips it
        // AND says what it means in plain words, the autoplay
        // long-press's mirror above — the label only ever reads
        // ဖွင့်/ပိတ်, never whether the altar photo changes with
        // each talk. With this, every Settings toggle now has a
        // long-press (system pages v4.17/4.18, sleep-cancel v4.15,
        // FX preview v4.17, these two consequence toasts v4.19).
        if (btnThemeAuto != null) btnThemeAuto.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                boolean on = !Prefs.autoTheme(SettingsActivity.this);
                Prefs.setAutoTheme(SettingsActivity.this, on);
                Fx.morph(v);
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                android.widget.Toast.makeText(SettingsActivity.this,
                        on ? Lang.t(SettingsActivity.this, "shrine_auto_on")
                           : Lang.t(SettingsActivity.this, "shrine_auto_off"),
                        android.widget.Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        // v4.14: RESTORED — the sleep, FX and data-saver buttons
        // showed live values but had no tap handler at all, so the
        // sleep timer was un-settable (its pref could only ever be
        // 0 unless reset-all touched it) and FX / data saver could
        // never be flipped from this screen. Same morph + themeDip
        // + refresh pattern as every toggle above; no card returns
        // (the removed Theme/Speed cards stay gone) and no new view.
        // Sleep opens a preset picker (the timer itself still only
        // arms on a playing talk, per the Room/library sync); FX and
        // data saver flip in place, data saver re-reading its live
        // network note on the next refresh.
        android.view.View rowSleep = findViewById(R.id.rowSleep);
        if (rowSleep != null) Fx.press(rowSleep);
        if (rowSleep != null) rowSleep.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                showSleepDialog();
            }
        });
        // v4.15: long-press the sleep button cancels the timer at
        // once (tap still opens the preset picker, v4.14) — one
        // gesture instead of picker + ပိတ်. Same refresh path as
        // the picker, so the live countdown (v4.12) clears with it
        // and a running timer is cancelled via syncLiveService,
        // exactly as turning the timer off already did (v1.56).
        if (rowSleep != null) rowSleep.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Prefs.setSleepMinutes(SettingsActivity.this, 0);
                Fx.morph(v);
                Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                syncLiveService();
                Fx.cancelEndOfTalkSleep(SettingsActivity.this); // v4.82
                return true;
            }
        });
        if (btnFx != null) Fx.press(btnFx);
        if (btnFx != null) btnFx.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setFxEnabled(SettingsActivity.this, !Prefs.fxEnabled(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } }); }
        });
        // v4.17: FX-toggle long-press previews the sounds — the
        // toggle's own tap blip is gated by the toggle itself, so
        // previewing with FX off used to mean previewing silence.
        // Fx.preview plays the blip + bell regardless of the
        // toggle, with no pref change; tap still flips FX on/off.
        if (btnFx != null) btnFx.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.morph(v);
                Fx.preview(SettingsActivity.this);
                return true;
            }
        });
        if (btnDataSaver != null) Fx.press(btnDataSaver);
        if (btnDataSaver != null) btnDataSaver.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setDataSaver(SettingsActivity.this, !Prefs.dataSaver(SettingsActivity.this)); Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } }); }
        });
        // v12.68: Wi-Fi auto-download toggle — the data-saver
        // shape (flip + morph + dip + refresh). Flipping ON
        // schedules the 6h job AND a one-off seed check within a
        // minute; flipping OFF cancels both jobs at once, so no
        // background check can ever run while the toggle reads
        // off. The status line under the button (refresh below)
        // says when the last check ran and how many new talks it
        // downloaded.
        if (btnAutoDl != null) Fx.press(btnAutoDl);
        if (btnAutoDl != null) btnAutoDl.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !Prefs.autoDlEnabled(SettingsActivity.this);
                Prefs.setAutoDlEnabled(SettingsActivity.this, on);
                if (on) AutoDownloadJob.scheduleSoon(SettingsActivity.this);
                else AutoDownloadJob.cancel(SettingsActivity.this);
                Fx.morph(v); Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
            }
        });
        // v13.80 (slice 1072): Wi-Fi auto-download "check now" — the
        // toggle's only checks were the 6h periodic job and the
        // toggle-ON seed, so a listener who just starred a sayadaw
        // waited up to 6h unless they flipped the switch off and on
        // again. The action line under the note (visible only while
        // the toggle is ON, see refresh) runs the same one-off seed
        // the toggle-ON path uses, within ~1 minute; the 1s tick
        // repaints the note when the check lands, so the result
        // shows without leaving the screen. Off Wi-Fi the seed waits
        // for unmetered (its own guard no-ops a deadline firing)
        // and the toast says so in the listener's language; on
        // Wi-Fi the toast names the check. The toggle-off guard is
        // defensive — the view is hidden while off — and the job
        // itself re-checks the toggle before fetching.
        android.widget.TextView adCheckNow = findViewById(R.id.autoDlCheckNow);
        // v16.74 (slice 3049, D4): data/about rows get the
        // same DOWN squash as D1 -- press returns false, so
        // morph and every row verb are untouched.
        if (adCheckNow != null) Fx.press(adCheckNow);
        if (adCheckNow != null) adCheckNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!Prefs.autoDlEnabled(SettingsActivity.this)) return;
                Fx.tap(SettingsActivity.this);
                Fx.morph(v);
                AutoDownloadJob.scheduleSoon(SettingsActivity.this);
                android.widget.Toast.makeText(SettingsActivity.this,
                        Lang.t(SettingsActivity.this,
                                Fx.stripIsWifi(SettingsActivity.this) ? "ad_checking" : "dl_room_wifi_queued"),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        // v4.18: long-press the data-saver toggle opens the
        // system's data-usage settings — the mirror of the
        // notification toggle's system-settings long-press
        // (v4.17). Data saver gates the app's own streaming, but
        // the system data-saver and per-app usage live on that
        // page, reachable otherwise only through system Settings.
        // Tap still flips the toggle; a failed deep link (the
        // action needs newer system versions) toasts instead of
        // crashing.
        if (btnDataSaver != null) btnDataSaver.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                Fx.morph(v);
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_DATA_USAGE_SETTINGS));
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "settings_open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        // v12.94: one row for all three clears (see showClearDataDialog).
        android.view.View rowClearData = findViewById(R.id.rowClearData);
        if (rowClearData != null) Fx.press(rowClearData);
        if (rowClearData != null) rowClearData.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Fx.morph(v); showClearDataDialog(); }
        });
        // v15.48 (slice 1957): Data -> "Back up my lists" row — the
        // export twin of the clear-data row above: one tap copies the
        // listener's own lists out through the share sheet as one JSON
        // text (ListBackup.build — favourite sayadaws, favourite talks,
        // listened talks, recent searches, sorted, so the text is
        // stable), so they can be saved to Drive / notes / mail before
        // clearing or on a new phone. Nothing is uploaded anywhere;
        // the text leaves only through the chooser the listener picks.
        // An empty set of lists refuses with the backup_nothing word
        // instead of sharing an empty backup; the chooser title is the
        // row's own label, and a missing share target toasts the
        // existing open_failed word, like the share-app row (1948).
        // No new screen, no new dialog — import is the open follow-on.
        android.view.View rowBackup = findViewById(R.id.rowBackup);
        if (rowBackup != null) Fx.press(rowBackup);
        if (rowBackup != null) rowBackup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                android.content.SharedPreferences pp57 = getSharedPreferences("dhamma", MODE_PRIVATE);
                java.util.Set<String> favs57 = pp57.getStringSet("favs", null);
                java.util.Set<String> favTalks57 = pp57.getStringSet("favTalks", null);
                java.util.Set<String> played57 = pp57.getStringSet("playedTalks", null);
                java.util.List<String> recents57 = Prefs.recentSearches(SettingsActivity.this);
                if (ListBackup.isEmpty(favs57, favTalks57, played57, recents57)) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "backup_nothing"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent send57 = new Intent(Intent.ACTION_SEND);
                send57.setType("text/plain");
                send57.putExtra(Intent.EXTRA_TEXT, ListBackup.build(favs57, favTalks57, played57, recents57));
                try { startActivity(Intent.createChooser(send57, Lang.t(SettingsActivity.this, "data_backup_lists"))); }
                catch (Exception e) { android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show(); }
            }
        });
        // v15.49 (slice 1959): Data -> "Restore my lists" row — the
        // import twin of the backup row above: one tap reads the
        // clipboard, and when it holds a backup text (the one-line
        // JSON ListBackup.build writes) merges those lists back
        // into the phone — favourite sayadaws, favourite talks,
        // listened talks, recent searches — so a list copied out
        // before clearing, or saved to Drive / notes / mail, comes
        // back on this phone or a new one. Nothing is uploaded
        // anywhere; the text is read only from the clipboard the
        // listener filled, in the foreground, on their own tap.
        // The merge is a union (existing lists keep everything
        // they hold); searches append after the phone's own,
        // deduped and capped at 5 by RecentSearches.save. An empty
        // clipboard or an empty backup refuses with the
        // restore_nothing word; clipboard text that is not a backup
        // refuses with the restore_bad word; a good backup toasts
        // restore_done. No new screen, no new dialog.
        android.view.View rowRestore = findViewById(R.id.rowRestore);
        if (rowRestore != null) Fx.press(rowRestore);
        if (rowRestore != null) rowRestore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                android.content.ClipboardManager cm59 = (android.content.ClipboardManager) getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                android.content.ClipData clip59 = cm59 == null ? null : cm59.getPrimaryClip();
                CharSequence clipText59 = null;
                if (clip59 != null && clip59.getItemCount() > 0) {
                    android.content.ClipData.Item item59 = clip59.getItemAt(0);
                    clipText59 = item59.getText();
                    if (clipText59 == null) clipText59 = item59.coerceToText(SettingsActivity.this);
                }
                if (clipText59 == null || clipText59.toString().trim().length() == 0) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "restore_nothing"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                ListRestore.Parsed parsed59 = ListRestore.parse(clipText59.toString());
                if (parsed59 == null) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "restore_bad"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if (ListRestore.isEmpty(parsed59)) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "restore_nothing"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                android.content.SharedPreferences pp59 = getSharedPreferences("dhamma", MODE_PRIVATE);
                java.util.Set<String> favs59 = new java.util.HashSet<String>();
                java.util.Set<String> cur59 = pp59.getStringSet("favs", null);
                if (cur59 != null) favs59.addAll(cur59);
                favs59.addAll(parsed59.favs);
                java.util.Set<String> favTalks59 = new java.util.HashSet<String>();
                cur59 = pp59.getStringSet("favTalks", null);
                if (cur59 != null) favTalks59.addAll(cur59);
                favTalks59.addAll(parsed59.favTalks);
                java.util.Set<String> played59 = new java.util.HashSet<String>();
                cur59 = pp59.getStringSet("playedTalks", null);
                if (cur59 != null) played59.addAll(cur59);
                played59.addAll(parsed59.played);
                android.content.SharedPreferences.Editor ed59 = pp59.edit();
                ed59.putStringSet("favs", favs59);
                ed59.putStringSet("favTalks", favTalks59);
                ed59.putStringSet("playedTalks", played59);
                ed59.apply();
                java.util.List<String> merged59 = new java.util.ArrayList<String>(Prefs.recentSearches(SettingsActivity.this));
                for (String q59 : parsed59.searches) if (!merged59.contains(q59)) merged59.add(q59);
                Prefs.setRecentSearches(SettingsActivity.this, merged59);
                android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "restore_done"), android.widget.Toast.LENGTH_SHORT).show();
                refreshStatsSection2292(); // v16.15 (slice 2428, D3): the restore can grow playedTalks — the Heard row repaints at once instead of waiting for a return
                refreshBackupCount3023(); // v16.71 (slice 3023, D4): the restore can grow every list — the backup count melts up in place instead of waiting for a return refresh
            }
        });
        // v1.36: the downloaded library lost its main-screen button in the
        // v1.25 minimal-main redesign, so it opens from Settings now
        android.view.View rowDownloaded = findViewById(R.id.rowDownloaded);
        if (rowDownloaded != null) Fx.press(rowDownloaded);
        if (rowDownloaded != null) rowDownloaded.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v3.02: premium nav click beat — the Main nav items
                // morph before Fx.go (v2.36), but this Settings
                // navigation button went straight to Fx.go, so its
                // tap read only as the press squash. It now pops
                // with the shared morph beat first; the beat reads
                // through the transition because Settings stays in
                // the back stack while it fades out.
                Fx.morph(v);
                Fx.go(SettingsActivity.this, new Intent(SettingsActivity.this, DownloadedActivity.class));
            }
        });
        // v4.16: long-press the downloaded-library button jumps
        // straight to the playing file (jumpPath, the same extra
        // Main's Player nav already uses) when a library session
        // is live and its file still exists; otherwise it opens
        // the library plain, exactly like a tap. Tap unchanged.
        if (rowDownloaded != null) rowDownloaded.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.morph(v);
                android.content.SharedPreferences sp =
                        getSharedPreferences("dhamma", MODE_PRIVATE);
                Intent li = new Intent(SettingsActivity.this, DownloadedActivity.class);
                if ("lib".equals(sp.getString("lastKind", ""))) {
                    String lp = sp.getString("lastLibPath", "");
                    if (lp.length() > 0 && new java.io.File(lp).isFile()) li.putExtra("jumpPath", lp);
                }
                Fx.go(SettingsActivity.this, li);
                return true;
            }
        });
        // v1.36: reset every setting to its default in one tap (history,
        // favourites, listened marks and downloads are untouched)
        android.view.View btnResetAll = findViewById(R.id.btnResetAll);
        if (btnResetAll != null) Fx.press(btnResetAll);
        if (btnResetAll != null) btnResetAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // v3.02: same dialog-open morph as the clear buttons
                // above. (v2.91's "no morph" was about the dialog's
                // own confirm button, not this opener — the opener
                // is a Settings button, and delete-all's opener
                // morphs under v2.41.)
                Fx.morph(v);
                // v16.50 (slice 2816, D4): the confirm names how many
                // settings sit off their defaults -- a counting
                // twin of the positive button's changed chain below
                // (same 23 conditions, same readers), so the number
                // is exactly what confirming resets. Zero keeps the
                // plain message. The label reuses the settings
                // key and the digits ride statsNum2292, formatted
                // by the clear confirms' own clearCounts2796.
                // No new Lang key.
                String storedChan2816 = getSharedPreferences("dhamma", MODE_PRIVATE).getString("notiChannelId", "playback_media");
                int changed2816 = (Prefs.isNight(SettingsActivity.this) ? 1 : 0)
                        + (Prefs.fontSize(SettingsActivity.this) != 1 ? 1 : 0)
                        + (Prefs.defaultSpeed(SettingsActivity.this) != 1.0f ? 1 : 0)
                        + (!Prefs.notiEnabled(SettingsActivity.this) ? 1 : 0)
                        + (!Prefs.autoplay(SettingsActivity.this) ? 1 : 0)
                        + (Prefs.repeatMode(SettingsActivity.this) != 1 ? 1 : 0)
                        + (Prefs.shuffleOn(SettingsActivity.this) ? 1 : 0)
                        + (!Prefs.backgroundEnabled(SettingsActivity.this) ? 1 : 0)
                        + (Prefs.keepScreenOn(SettingsActivity.this) ? 1 : 0)
                        + (!Prefs.autoTheme(SettingsActivity.this) ? 1 : 0)
                        + (Prefs.dlSortMode(SettingsActivity.this) != 0 ? 1 : 0)
                        + (Prefs.bmSortMode(SettingsActivity.this) != 0 ? 1 : 0)
                        + (Prefs.newSortMode(SettingsActivity.this) != 0 ? 1 : 0)
                        + (Prefs.favSortMode(SettingsActivity.this) != 0 ? 1 : 0)
                        + (Prefs.hsSortMode(SettingsActivity.this) != 0 ? 1 : 0)
                        + (Prefs.sleepMinutes(SettingsActivity.this) != 0 ? 1 : 0)
                        + (!Prefs.fxEnabled(SettingsActivity.this) ? 1 : 0)
                        + (!Prefs.dataSaver(SettingsActivity.this) ? 1 : 0)
                        + (!Prefs.autoDlEnabled(SettingsActivity.this) ? 1 : 0)
                        + (Prefs.notiPermAsked(SettingsActivity.this) ? 1 : 0)
                        + (!"my".equals(Prefs.lang(SettingsActivity.this)) ? 1 : 0)
                        + (Prefs.stripClockRemaining(SettingsActivity.this) ? 1 : 0)
                        + ((storedChan2816 != null && !"playback_media".equals(storedChan2816)) ? 1 : 0);
                // v16.63 (slice 2939, D1): dialog buttons answer
                // the finger -- Fx.answered wires the press
                // squash + tap blip onto every button this
                // builder sets (see Fx.dialogAnswer); the five
                // chain dialogs here and the six pickers below
                // all adopt it, list rows stay platform rows.
                Fx.answered(new android.app.AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(Lang.t(SettingsActivity.this, "dlg_reset_title"))
                        .setMessage(Lang.t(SettingsActivity.this, "dlg_reset_msg")
                                + clearCounts2796(changed2816 > 0
                                        ? Lang.t(SettingsActivity.this, "settings") + " " + statsNum2292(changed2816) : ""))
                        .setPositiveButton(Lang.t(SettingsActivity.this, "btn_reset"), new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int which) {
                                // v2.91: premium reset-all transition — every
                                // individual Settings toggle now dips (v2.85-
                                // v2.89), but confirming reset-all called
                                // refresh() instantly, so all labels (theme,
                                // font, speed, every toggle) snapped to
                                // their defaults in one frame. A real
                                // reset now dips with the same Fx.themeDip
                                // (140ms down to 0.55, refresh at the dip,
                                // 260ms rise to exactly alpha 1), so the
                                // whole screen lands softly like a single
                                // toggle swap. Guarded like theme/font:
                                // when every pref is already at its
                                // default, refresh() stays instant with
                                // no pointless dip. Prefs are set before
                                // the dip so refresh reads them, and
                                // syncLiveService() still runs at once
                                // (it only reads prefs). Motion only;
                                // the confirm dialog and toast are
                                // unchanged, and no morph is added —
                                // the tap landed on a dialog button,
                                // not a Settings button.
                                // v11.88: the notiChannelId removal below is a change too — when a
                                // fallback id is the ONLY non-default state, changed stayed false
                                // and the screen refreshed instantly instead of dipping (the
                                // removal itself still happened; only the transition was skipped).
                                // A stored original id is no change (the default reads the same).
                                String storedChan88 = getSharedPreferences("dhamma", MODE_PRIVATE).getString("notiChannelId", "playback_media");
                                boolean changed = Prefs.isNight(SettingsActivity.this)
                                        || Prefs.fontSize(SettingsActivity.this) != 1
                                        || Prefs.defaultSpeed(SettingsActivity.this) != 1.0f
                                        || !Prefs.notiEnabled(SettingsActivity.this)
                                        || !Prefs.autoplay(SettingsActivity.this)
                                        || Prefs.repeatMode(SettingsActivity.this) != 1
                                        || Prefs.shuffleOn(SettingsActivity.this)
                                        || !Prefs.backgroundEnabled(SettingsActivity.this)
                                        || Prefs.keepScreenOn(SettingsActivity.this)
                                        || !Prefs.autoTheme(SettingsActivity.this)
                                        || Prefs.dlSortMode(SettingsActivity.this) != 0
                                        || Prefs.bmSortMode(SettingsActivity.this) != 0
                                        || Prefs.newSortMode(SettingsActivity.this) != 0
                                        || Prefs.favSortMode(SettingsActivity.this) != 0
                                        || Prefs.hsSortMode(SettingsActivity.this) != 0
                                        || Prefs.sleepMinutes(SettingsActivity.this) != 0
                                        || !Prefs.fxEnabled(SettingsActivity.this)
                                        || !Prefs.dataSaver(SettingsActivity.this)
                                        || !Prefs.autoDlEnabled(SettingsActivity.this)
                                        || Prefs.notiPermAsked(SettingsActivity.this)
                                        || !"my".equals(Prefs.lang(SettingsActivity.this))
                                        || Prefs.stripClockRemaining(SettingsActivity.this)
                                        || (storedChan88 != null && !"playback_media".equals(storedChan88));
                                Prefs.setNight(SettingsActivity.this, false);
                                Prefs.setFontSize(SettingsActivity.this, 1);
                                Prefs.setDefaultSpeed(SettingsActivity.this, 1.0f);
                                Prefs.setNotiEnabled(SettingsActivity.this, true);
                                Prefs.setAutoplay(SettingsActivity.this, true);
                                // v5.12: same left-behind class — the new repeat/
                                // shuffle prefs must reset to their defaults too.
                                Prefs.setRepeatMode(SettingsActivity.this, 1);
                                Prefs.setShuffleOn(SettingsActivity.this, false);
                                Prefs.setBackgroundEnabled(SettingsActivity.this, true);
                                Prefs.setKeepScreenOn(SettingsActivity.this, false);
                                Prefs.setAutoTheme(SettingsActivity.this, true);
                                // v1.83: the v1.44 sort flags are gone
                                // (dead since the v1.25 minimal main),
                                // so reset-all no longer touches them.
                                // v1.48: the same class of miss — the
                                // downloaded-library sort (v1.47) and the
                                // sleep default (v1.48) were left behind.
                                Prefs.setDlSortMode(SettingsActivity.this, 0);
                                // v15.65 (slice 2051): same left-behind class — the
                                // Bookmarks sort (v15.65) must reset to most-recent
                                // first too, or "reset all" lies about it.
                                Prefs.setBmSortMode(SettingsActivity.this, 0);
                                // v15.66 (slice 2057): same left-behind class — the
                                // New talks sort (v15.66) must reset to most-recent
                                // first too, or "reset all" lies about it.
                                Prefs.setNewSortMode(SettingsActivity.this, 0);
                                // v15.66 (slice 2056): same left-behind class — the
                                // Favourites sort (v15.66) must reset to most-recent
                                // first too, or "reset all" lies about it.
                                Prefs.setFavSortMode(SettingsActivity.this, 0);
                                Prefs.setSleepMinutes(SettingsActivity.this, 0);
                                // v1.53: and the FX toggle (v1.52) — reset
                                // used to leave sounds/vibration off- or
                                // on-state behind, so "reset all" lied.
                                Prefs.setFxEnabled(SettingsActivity.this, true);
                                // v1.59: same left-behind class — the
                                // v1.58 data-saver toggle was never reset,
                                // so "reset all" left it off-state behind.
                                Prefs.setDataSaver(SettingsActivity.this, true);
                                // v12.68: same left-behind class — the
                                // v12.68 auto-download toggle was never
                                // reset, so "reset all" left it off-state
                                // behind; restoring the ON default also
                                // re-schedules the job (the toggle-on
                                // path schedules, reset must do the same).
                                Prefs.setAutoDlEnabled(SettingsActivity.this, true);
                                AutoDownloadJob.schedule(SettingsActivity.this);
                                // v1.86: and the one-time notification
                                // prompt (v1.72) — an explicit reset-all
                                // should restore default behaviour, so
                                // a previously declined prompt is asked
                                // once more instead of never again.
                                Prefs.setNotiPermAsked(SettingsActivity.this, false);
                                // v4.20: same left-behind class — the v3.76 language
                                // choice was never reset, so "reset all" left a
                                // non-Burmese UI behind while claiming defaults.
                                Prefs.setLang(SettingsActivity.this, "my");
                                // v5.33: same left-behind class — the
                                // strip clock mode must return to
                                // elapsed/total on reset-all, not stay
                                // on remaining while claiming defaults.
                                Prefs.setStripClockRemaining(SettingsActivity.this, false);
                                // v11.83: same left-behind class — the
                                // notification channel migration
                                // (AudioService.resolveChannelId) only
                                // migrates when the stored id is the
                                // original channel, so a reset that
                                // leaves a fallback id behind keeps
                                // posting to the fallback forever, and
                                // a later block of the fallback can
                                // never migrate again. Removing it
                                // restores the original channel; if
                                // that channel is still blocked the
                                // migration re-runs and lands on the
                                // fallback again by itself.
                                getSharedPreferences("dhamma", android.content.Context.MODE_PRIVATE)
                                        .edit().remove("notiChannelId").apply();
                                if (changed) Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                                else refresh();
                                syncLiveService();
                                // v11.44: reset-all is an EXPLICIT cancel of the
                                // armed "stop at end of talk" one-shot, like the
                                // sleep long-press (v4.15) — not a routine sync.
                                // syncSettingsFromPrefs only cancels a one-shot
                                // when the minute pref changed since it was armed
                                // (v4.82/v11.05), and the minute pref is reset to
                                // 0 here: a one-shot armed while the pref was
                                // already 0 (the default, so the common case)
                                // survived reset-all and still stopped the talk
                                // at its end, while a running minute timer was
                                // cancelled by the same reset. The explicit
                                // cancel intent clears it regardless of the pref
                                // (guarded to live sessions only, like the
                                // sleep long-press; a stopped session has
                                // nothing armed).
                                Fx.cancelEndOfTalkSleep(SettingsActivity.this);
                                android.widget.Toast.makeText(SettingsActivity.this,
                                        Lang.t(SettingsActivity.this, "toast_reset"), android.widget.Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton(Lang.t(SettingsActivity.this, "btn_no_reset"), null));
            }
        });
        // v3.78: About — Team + Policy (user order 2026-10-30 ~22:35 +07). Team names
        // the developer exactly as he spelled it (Htay Hlaing Win); Policy states
        // the talk source (dhammadownload.com, direct play, never rehosted) and
        // that rights belong to the original sayadaws/site. v13.56: the Team row
        // (now labelled Developer Profile) opens the photo pop-up instead of the
        // plain text dialog; Policy stays a plain info dialog (one Close button).
        android.view.View rowTeam = findViewById(R.id.rowTeam);
        if (rowTeam != null) Fx.press(rowTeam);
        if (rowTeam != null) rowTeam.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                showDeveloperProfileDialog();
            }
        });
        android.view.View rowPolicy = findViewById(R.id.rowPolicy);
        if (rowPolicy != null) Fx.press(rowPolicy);
        if (rowPolicy != null) rowPolicy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                Fx.answered(new android.app.AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(Lang.t(SettingsActivity.this, "policy_title"))
                        .setMessage(Lang.t(SettingsActivity.this, "policy_msg"))
                        .setPositiveButton(Lang.t(SettingsActivity.this, "dlg_close"), null));
            }
        });
        // v13.79 (slice 1071): About → "Check for updates" row — a
        // manual update check for the listener who does not want to
        // wait for the next cold start / resume. UpdateChecker
        // .checkManual always answers (block / up-to-date toast /
        // fail toast); the row itself never shows a state, so no
        // refresh() leg is needed for it beyond its label.
        android.view.View rowCheckUpdate = findViewById(R.id.rowCheckUpdate);
        if (rowCheckUpdate != null) Fx.press(rowCheckUpdate);
        if (rowCheckUpdate != null) rowCheckUpdate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                UpdateChecker.checkManual(SettingsActivity.this);
            }
        });
        // v15.47 (slice 1948): About → "Share this app" row — one
        // tap shares the app's public home (the GitHub repo, where
        // the in-app updater reads releases) through the system
        // share sheet, so the listener can hand the app to a friend.
        // Same shape as the check-updates row above (Fx.morph on
        // tap); the chooser title is the row's own label, and the
        // display name is the manifest label — never a hardcoded
        // string, so a renamed app still shares its own name.
        android.view.View rowShareApp = findViewById(R.id.rowShareApp);
        if (rowShareApp != null) Fx.press(rowShareApp);
        if (rowShareApp != null) rowShareApp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                String appName48 = "";
                try { appName48 = String.valueOf(getApplicationInfo().loadLabel(getPackageManager())); } catch (Exception e) { appName48 = ""; }
                Intent send48 = new Intent(Intent.ACTION_SEND);
                send48.setType("text/plain");
                send48.putExtra(Intent.EXTRA_TEXT, ShareApp.shareText(appName48));
                try { startActivity(Intent.createChooser(send48, Lang.t(SettingsActivity.this, "about_share_app"))); }
                catch (Exception e) { android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show(); }
            }
        });
        // v4.19: long-press the dhammadownload.com credit line opens
        // the catalogue source itself in the browser — the credit
        // was display-only, and the retry-page long-presses (Talks
        // v4.18, Room v4.19) already proved the pattern: a source
        // line the listener can actually visit. Tap on the line
        // does nothing, as before; no page, or no browser, toasts.
        View aboutSrc = findViewById(R.id.aboutSrc);
        if (aboutSrc != null) aboutSrc.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                Fx.tap(SettingsActivity.this);
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://www.dhammadownload.com/audioinmyanmar.htm")));
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });
        // v4.41: mini-player strip wiring — same routes as Main's
        // strip (v4.15/v4.30): tap returns to the player (library
        // file still on disk -> library, else the Room talk), the
        // toggle pauses/resumes with no bind, Next routes like
        // Main's, long-press stops the session outright. The
        // strip's own 1s tick (below) keeps it live; refresh()
        // never touches it, so a Settings choice tap cannot
        // clobber the strip's colours or glyph.
        android.view.View settingsStrip = findViewById(R.id.nowStrip);
        if (settingsStrip != null) {
            Fx.stripSwipe(settingsStrip);
            // v4.73: the strip's progress bar seeks (see Fx.miniSeekBar).
            Fx.miniSeekBar(SettingsActivity.this, settingsStrip);
            // v5.33: tap the strip's sub line (sayadaw + clock) flips
            // the shared clock mode elapsed/total <-> remaining and
            // re-syncs at once (the 1s tick would catch it anyway).
            // The sub view consumes the tap, so it no longer opens
            // the player — the title line still does. Its long-press
            // forwards to the strip, so stop/dismiss is unchanged.
            // Resume strips show no clock (they return before the
            // live branch), so a flip there is invisible until the
            // next live session, which then shows the chosen mode.
            // v13.83 (Settings F1): the flip is a no-op there — the sub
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
                        // v13.83 (Settings F1, sim1413): the flip is a live-mode
                        // affordance only — a resume strip shows no
                        // clock, so a flip there was invisible at tap
                        // time and silently re-timed the next live
                        // session. In resume mode (same live recheck
                        // as the dismiss branch, v12.58) the tap is a
                        // deliberate no-op instead of a silent mutation.
                        // Mirror of Main's v13.12 M7 guard.
                        if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) return;
                        Prefs.setStripClockRemaining(SettingsActivity.this, !Prefs.stripClockRemaining(SettingsActivity.this));
                        Fx.tap(SettingsActivity.this);
                        Fx.morph(v);
                        syncSettingsStrip();
                    }
                });
                stripSub.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { return settingsStrip.performLongClick(); }
                });
            }
            settingsStrip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        String lp = sp.getString("lastLibPath", "");
                        if (lp.length() > 0 && new java.io.File(lp).isFile()) {
                            Fx.tap(SettingsActivity.this);
                            Fx.morph(v);
                            Intent li = new Intent(SettingsActivity.this, DownloadedActivity.class);
                            li.putExtra("jumpPath", lp);
                            // v4.64: in dead-library resume mode
                            // the tap also auto-plays the file from
                            // its saved spot (Main v4.63 mechanism);
                            // a live session never passes this flag.
                            // v12.58: live recheck, not just the cached flag — settingsResumeStripMode
                            // refreshes on the 1s tick, so a session dying <1s before this tap left
                            // the flag false and the tap glided to the library without auto-playing
                            // the saved spot (one extra tap to resume). The strip's own branch test
                            // is !liveSession || !liveHasTrack, so re-checking the same statics here
                            // can only route a genuinely dead session to resume, never a live one.
                            // (Talks v12.57 fixed the same site; Settings/Downloaded mirrors are the
                            // cross-screen sweep that run named.)
                            if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) li.putExtra("autoPlayPath", lp);
                            Fx.go(SettingsActivity.this, li);
                            return;
                        }
                        // v11.88: a recorded path whose file is gone is not "choose a talk
                        // first" — the listener chose one; the file was deleted. Land in
                        // the library (the Downloaded button's long-press already falls
                        // through this way) instead of stranding them on a wrong toast.
                        // An empty path still means nothing was ever chosen, so it keeps
                        // the choose_first toast below.
                        if (lp.length() > 0) {
                            Fx.tap(SettingsActivity.this);
                            Fx.morph(v);
                            Fx.go(SettingsActivity.this, new Intent(SettingsActivity.this, DownloadedActivity.class));
                            return;
                        }
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "choose_first"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "choose_first"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, RoomActivity.class);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.putExtra("autoUrl", sp.getString("lastUrl", ""));
                    i.putExtra("autoTitle", sp.getString("lastTitle", ""));
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                    // v15.29 (slice 1815): shared-element open — the strip
                    // photo grows into the Room header portrait. This tap
                    // carries no CLEAR_TOP flags, so it always creates a
                    // fresh Room and always takes the shared open;
                    // Fx.goShared falls back to Fx.go itself when the
                    // photo is hidden or not laid out.
                    Fx.goShared(SettingsActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
            settingsStrip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    // v4.64: in resume mode there is no session to
                    // stop — a long-press dismisses the saved spot
                    // instead (Main v4.60 mirror: lastPos only, the
                    // talk itself untouched, next sync hides it).
                    // v12.58: same live recheck as the transport buttons (v11.90) — the cached
                    // flag can lag a just-died session by up to one 1s tick, and a stale-false
                    // flag here ACTION_STOPs a trackless service (phantom "talk_stopped" toast,
                    // saved spot NOT dismissed) instead of dismissing it. (Talks v12.57 fixed
                    // the same site; Settings/Downloaded mirrors are the cross-screen sweep.)
                    if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        // v5.34: same as Main's dismiss — the
                        // per-talk spot goes with the global one.
                        String dismissUrl = getSharedPreferences("dhamma", MODE_PRIVATE)
                                .getString("lastPosUrl", "");
                        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                                .putInt("lastPos", 0).putString("lastPosUrl", "").apply();
                        if (dismissUrl.length() > 0) Prefs.talkPosRemoveBoth(SettingsActivity.this, dismissUrl);
                        Fx.tap(SettingsActivity.this);
                        Fx.morph(v);
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "hist_cleared"), android.widget.Toast.LENGTH_SHORT).show();
                        syncSettingsStrip();
                        return true;
                    }
                    Intent svc = new Intent(SettingsActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_STOP);
                    startService(svc);
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "talk_stopped"), android.widget.Toast.LENGTH_SHORT).show();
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
        android.view.View settingsStripToggle = findViewById(R.id.nowStripToggle);
        if (settingsStripToggle != null) {
            Fx.press(settingsStripToggle);
            settingsStripToggle.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v4.64: in resume mode there is no live track
                    // to toggle — the ▶ button re-opens the player
                    // like the strip tap (Main v4.60 mirror).
                    // v11.90: same live recheck Next/Prev got in v11.88 — the cached flag can
                    // lag a just-died session by up to one 1s tick, and a stale-false flag
                    // here ACTION_TOGGLEs a trackless service (dead tap, tap-twice-to-resume,
                    // the exact bug Downloaded v11.89 fixed for its Toggle).
                    if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    Intent svc = new Intent(SettingsActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_TOGGLE);
                    startService(svc);
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                }
            });
            settingsStripToggle.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    // v4.64: resume mode has no session to stop —
                    // hand the long-press to the strip, which
                    // dismisses the saved spot (Main v4.60 mirror).
                    // v11.90: same live recheck as the click above — a stale-false flag here
                    // ACTION_STOPs a trackless service instead of dismissing the saved spot.
                    if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) return strip2.performLongClick();
                        return true;
                    }
                    Intent svc = new Intent(SettingsActivity.this, AudioService.class);
                    svc.setAction(AudioService.ACTION_STOP);
                    startService(svc);
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "talk_stopped"), android.widget.Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        }
        android.view.View settingsStripNext = findViewById(R.id.nowStripNext);
        if (settingsStripNext != null) {
            Fx.press(settingsStripNext);
            settingsStripNext.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.36: belt-and-braces for the tick window
                    // between a session dying and the next sync
                    // hiding this button — a resume-mode ⏭ tap
                    // resumes the ↺ talk like ▶/⏩ do (Toggle/
                    // Forward already guard this way), instead of
                    // ACTION_NEXT-ing into a trackless Room /
                    // library action with no live file. Main and
                    // Talks got this guard in v7.34, the library
                    // in v7.35; Settings was the last strip
                    // without it.
                    // v11.88: live recheck, not just the cached flag — settingsResumeStripMode
                    // refreshes on the 1s tick, so a session dying <1s before this tap left
                    // the flag false and the tap fell through to ACTION_NEXT into a trackless
                    // Room, which opens the list with nothing playing instead of resuming
                    // the ↺ talk. The strip's own branch test is !liveSession ||
                    // !liveHasTrack, so re-checking the same statics here can only route a
                    // genuinely dead session to resume, never a live one.
                    if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(SettingsActivity.this, DownloadedActivity.class);
                        li.setAction(DownloadedActivity.ACTION_NEXT);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(SettingsActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "choose_first"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_NEXT);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(SettingsActivity.this, i);
                    else Fx.goShared(SettingsActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }
android.view.View settingsStripPrev = findViewById(R.id.nowStripPrev);
        if (settingsStripPrev != null) {
            Fx.press(settingsStripPrev);
            settingsStripPrev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // v7.36: same resume guard as Next above and
                    // as Main's ⏮ guard in v7.31 — a resume-mode
                    // ⏮ tap resumes the ↺ talk like ▶/⏩ do,
                    // instead of ACTION_PREV-ing into a different
                    // talk. Unlike Next, Prev was never even
                    // hidden by sync in resume mode (see below),
                    // so this guard is the live defence, not just
                    // a tick-window one.
                    // v11.88: same live recheck as Next above — the cached flag can lag a
                    // just-died session by up to one 1s tick, and a stale-false flag here
                    // ACTION_PREVs into a trackless Room instead of resuming the ↺ talk.
                    if (settingsResumeStripMode || !AudioService.liveSession || !AudioService.liveHasTrack) {
                        android.view.View strip2 = findViewById(R.id.nowStrip);
                        if (strip2 != null) strip2.performClick();
                        return;
                    }
                    android.content.SharedPreferences sp =
                            getSharedPreferences("dhamma", MODE_PRIVATE);
                    Fx.tap(SettingsActivity.this);
                    Fx.morph(v);
                    if ("lib".equals(sp.getString("lastKind", ""))) {
                        Intent li = new Intent(SettingsActivity.this, DownloadedActivity.class);
                        li.setAction(DownloadedActivity.ACTION_PREV);
                        li.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        Fx.go(SettingsActivity.this, li);
                        return;
                    }
                    String page = sp.getString("lastPage", "");
                    if (page.length() == 0) {
                        android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "choose_first"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, RoomActivity.class);
                    i.setAction(RoomActivity.ACTION_PREV);
                    i.putExtra("name", sp.getString("lastName", ""));
                    i.putExtra("group", sp.getString("lastGroup", ""));
                    i.putExtra("url", page);
                    i.putExtra("photo", sp.getString("lastPhoto", ""));
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    // v15.31 (slice 1823): shared-element open — the strip photo grows into the Room header portrait (v15.29, slice 1815), like the strip tap on this screen: this control used to slide plain while the strip tap beside it grew. Only when no Room is alive in the stack (RoomActivity.roomInStack): with CLEAR_TOP the tap re-delivers into the existing Room via onNewIntent and no transition runs, so that path keeps the plain nav fade; a fresh Room takes the shared open. Fx.goShared falls back to Fx.go itself when the photo is hidden or not laid out. Intent, flags, action and extras untouched.
                    if (RoomActivity.roomInStack()) Fx.go(SettingsActivity.this, i);
                    else Fx.goShared(SettingsActivity.this, i, findViewById(R.id.nowStripPhoto));
                }
            });
        }
        // v2.11: press feedback on every Settings button — this
        // screen was the one surface v2.08's press pass never
        // reached. Visual only; clicks still work (Fx.press
        // returns false), and refresh() restyles colours only.
        // v16.62 (slice 2930, D1): three rows wired after the
        // v2.11 list never joined it -- the auto-download
        // scope row, Check for updates and Share this app
        // rippled and morphed like their neighbours yet never
        // squashed under the finger. They join the same list;
        // the DOWN squash / UP spring-back is the beat every
        // other Settings row already answers with.
        for (int id : new int[]{
                R.id.rowFont, R.id.rowLanguage, R.id.rowAltar,
                R.id.btnNoti, R.id.btnAutoplay, R.id.rowRepeat, R.id.btnShuffle, R.id.btnBackground,
                R.id.btnKeepScreen, R.id.btnThemeAuto, R.id.rowSleep,
                R.id.btnFx, R.id.btnDataSaver, R.id.btnAutoDl, R.id.autoDlCheckNow,
                R.id.rowDownloaded, R.id.rowClearData, R.id.rowBackup, R.id.rowRestore, R.id.btnResetAll, R.id.rowTeam, R.id.rowPolicy, R.id.rowWidget,
                R.id.rowAdChoose, R.id.rowCheckUpdate, R.id.rowShareApp}) {
            View b = findViewById(id);
            if (b != null) Fx.press(b);
        }
        refresh();
        // v2.14: entrance cascade — Settings was the last screen
        // with no entrance motion (Main grid since v2.07, Talks
        // rows since v2.07, Room sheet since v2.10, library rows
        // since v2.12). Its sections now pour in with the same
        // Fx.staggerChildren 45ms-step fade + rise, on a fresh
        // open only: rotations (saved state) and back-stack
        // returns (onResume refreshes, never re-cascades) stay
        // still, and the post() inside staggerChildren runs after
        // the layout pass so off-screen sections simply finish
        // before they are ever scrolled into view. Visual only.
        if (savedInstanceState == null) {
            android.view.ViewGroup content =
                    findViewById(R.id.content);
            if (content != null) Fx.staggerChildren(content);
        }
        // v10.47: re-show the picker that was open before rotation, posted
        // so it lands after the layout pass (a dialog shown straight from
        // onCreate can attach before the window is ready). A null or
        // unknown value re-shows nothing; the dismiss listener clears the
        // field, so a second rotation re-shows it again, never twice.
        if (savedInstanceState != null) {
            final String restored = savedInstanceState.getString("openPicker", null);
            if ("font".equals(restored) || "lang".equals(restored) || "sleep".equals(restored) || "clearData".equals(restored) || "altar".equals(restored) || "autoDl".equals(restored)) {
                openPicker = restored;
                if (root != null) root.post(new Runnable() {
                    @Override public void run() {
                        if ("font".equals(openPicker)) showFontDialog();
                        else if ("lang".equals(openPicker)) showLangDialog();
                        else if ("altar".equals(openPicker)) showAltarDialog();
                        else if ("sleep".equals(openPicker)) showSleepDialog();
                        else if ("clearData".equals(openPicker)) showClearDataDialog();
                        else if ("autoDl".equals(openPicker)) showAutoDlScopeDialog47();
                    }
                });
            }
        }
    }

    // v13.56: Developer Profile pop-up (his order 2026-11-10 ~20:18 +07).
    // His photo is the card background (center-cropped), his name below it,
    // and the Facebook link is the real "f" icon only — no text link. Tapping
    // the icon opens his Facebook profile (share link) in the browser or the
    // Facebook app; no browser toasts open_failed. Rounded corners via
    // clipToOutline on the root; the window itself is transparent.
    private void showDeveloperProfileDialog() {
        final android.app.Dialog dlg = new android.app.Dialog(SettingsActivity.this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dlg.setContentView(R.layout.dialog_dev_profile);
        dlg.setCancelable(true);
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        android.view.View root = dlg.findViewById(R.id.devProfileRoot);
        if (root != null) {
            final int radiusPx = (int) (24 * getResources().getDisplayMetrics().density + 0.5f);
            root.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(android.view.View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
                }
            });
            root.setClipToOutline(true);
        }
        android.view.View fb = dlg.findViewById(R.id.devProfileFb);
        // v16.66 (slice 2972, D4): the FB icon answers the
        // finger on DOWN like the close x beside it (press
        // since v15.27) -- it was morph-only, dead until the
        // click. Returns false; morph and verb untouched.
        if (fb != null) Fx.press(fb);
        if (fb != null) fb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Fx.morph(v);
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://www.facebook.com/share/1ExQj88xmi/")));
                } catch (Exception e) {
                    android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "open_failed"), android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        android.view.View close = dlg.findViewById(R.id.devProfileClose);
        // v15.27 (slice 1796): the x had no press state at all — a bare 44dp TextView with no background drawable (so no platform pressed state), no morph and no tap: the finger landed on a dead glyph and the dialog just vanished. Fx.press wires the shared DOWN-squash (0.96 over 110ms) / UP-spring-back (180ms, overshoot) onto it, so the x squashes under the finger like every other tappable control; the touch listener returns false, so the click still fires and dismisses. Fx.morph would be dead here — it fires on click, and the dialog is dismissed by that same click before the dip/spring could read. The FB icon's morph and the row's morph are untouched.
        // v15.28 (slice 1807): the pour-out — the 1799 entrance's
        // matched exit. The card pours in over 280ms but used to
        // vanish in one frame on the ✕ tap, so the open/close pair
        // read as unfinished; the 1799 "dismiss stays instant" line
        // was the 1796 scope (a morph on the ✕ would be dead — the
        // dialog dies on the same click), not a ban on an exit
        // animation: the ✕ press still reads under the finger
        // (Fx.press above) and the dismiss is only deferred ~200ms
        // while the card melts out (alpha 1 -> 0, scale 1 -> 0.96,
        // DecelerateInterpolator — the entrance in reverse, a touch
        // quicker so the tap still feels immediate). The guard makes
        // a second ✕ tap mid-pour a no-op; the end action dismisses
        // only while still showing (BACK / outside-touch can beat
        // it — the framework dismiss is instant there, as on every
        // AlertDialog, and the guarded end is then a no-op), and
        // the cancel path dismisses the same way, so a rotation
        // mid-pour never strands the dialog. A fresh Dialog is
        // built on every open, so no stale state survives a re-open.
        final boolean[] dismissPouring07 = new boolean[]{false};
        final Runnable dismissDlg07 = new Runnable() {
            @Override public void run() {
                try { if (dlg.isShowing()) dlg.dismiss(); } catch (Exception ignored) {}
            }
        };
        if (close != null) {
            Fx.press(close);
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (dismissPouring07[0]) return;
                    dismissPouring07[0] = true;
                    if (root != null) {
                        root.animate().cancel();
                        root.animate().setListener(null);
                        root.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(200)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .setListener(new android.animation.AnimatorListenerAdapter() {
                                    @Override public void onAnimationEnd(android.animation.Animator a) { dismissDlg07.run(); }
                                    @Override public void onAnimationCancel(android.animation.Animator a) { dismissDlg07.run(); }
                                }).start();
                    } else {
                        dismissDlg07.run();
                    }
                }
            });
        }
        dlg.show();
        // v15.27 (slice 1799): premium Developer Profile entrance
        // pour — the pop-up is the app's only custom Dialog (the
        // rest are AlertDialog.Builder; UpdateChecker's is a
        // fullscreen blocking gate, not a showcase card) and it
        // used to appear in one frame: no window animation was set
        // anywhere then (no setWindowAnimations call, no theme
        // override). v15.29 (slice 1811) gave the AlertDialogs
        // their entrance through the theme (DhammaAlertDialog in
        // styles.xml), but this is a plain Dialog, so it still
        // pours with its own animator below, exactly as before.
        // The photo card just landed while its own x already
        // presses (v15.27 piece 2/5) and its FB icon already
        // morphs. The card now
        // pours in with the app's own entrance rhythm (280ms, the
        // v2.07 grid-entrance duration): alpha 0 -> 1 and scale
        // 0.96 -> 1, DecelerateInterpolator, ending at exactly
        // alpha 1 / scale 1. A fresh Dialog is built on every open,
        // so the root is always fresh — no stale-animator guard is
        // needed, and a re-open pours from 0 again. Dismiss stays
        // instant (the 1796 decision: the dialog dies on the same
        // click), the x press and FB morph are untouched, and the
        // clipToOutline round-rect survives (scale is a transform;
        // the outline is computed from width/height). Visual only.
        if (root != null) {
            root.setAlpha(0f);
            root.setScaleX(0.96f);
            root.setScaleY(0.96f);
            root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    // v16.48 (slice 2796, D1): the live counts a clear
    // confirmation is about to remove, as their own line under
    // the existing message ("\u2605 sayadaw 3 \u00B7 \u2605 Favourite talks 5") --
    // every clear confirm named only the kind of data, never how
    // much of it there is, so clearing meant guessing whether
    // three talks or three hundred were about to go. Each part
    // counts exactly the population its clear removes (the
    // public Prefs readers, no new tracking); a zero part stays
    // silent and all-zero keeps exactly the plain message.
    // Labels reuse existing Lang keys; digits ride the stats
    // section's statsNum2292. No new Lang key.
    private String clearCounts2796(String... parts2796) {
        StringBuilder sb2796 = new StringBuilder();
        for (String p2796 : parts2796) {
            if (p2796 == null || p2796.length() == 0) continue;
            sb2796.append(sb2796.length() == 0 ? "\n" : " \u00B7 ").append(p2796);
        }
        return sb2796.toString();
    }

    // v1.30: clear favourite sayadaws + favourite talks in one tap
    // (history, listened marks and downloads are untouched). v12.94:
    // reached from the single "clear data" row's chooser, not its own button.
    private void showClearFavsDialog() {
        // v16.48 (slice 2796, D1): the confirm names how many
        // favourite sayadaws and starred talks it removes --
        // favNames/statsStarredCount read the same favs/favTalks
        // sets the positive button removes below.
        int favSay2796 = Prefs.favNames(this).size();
        int favTalk2796 = Prefs.statsStarredCount(this);
Fx.answered(new android.app.AlertDialog.Builder(SettingsActivity.this)
                .setTitle(Lang.t(SettingsActivity.this, "dlg_favs_title"))
                .setMessage(Lang.t(SettingsActivity.this, "dlg_favs_msg") + clearCounts2796(
                        favSay2796 > 0 ? "\u2605 " + Lang.t(this, "ad_sayadaws") + " " + statsNum2292(favSay2796) : "",
                        favTalk2796 > 0 ? Lang.t(this, "hs_fav_talks") + " " + statsNum2292(favTalk2796) : ""))
                .setPositiveButton(Lang.t(SettingsActivity.this, "btn_clear"), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                                .remove("favs").remove("favTalks").apply();
                        android.widget.Toast.makeText(SettingsActivity.this,
                                Lang.t(SettingsActivity.this, "toast_favs"), android.widget.Toast.LENGTH_SHORT).show();
                        // v10.11: live-sync family, Settings clear-favourites leg of v10.02 — this is the only site that clears favTalks, and it never synced the live service, so a PAUSED sounding talk that had been favourited kept its ★ on the notification card until the next tap (rebuilds run every 15s only while playing, never while paused; the card reads favTalks at rebuild time). Reset-all already syncs but never clears favs, so it never covered this. syncLiveService binds with flag 0, never starts a stopped service, and a rebuild with no star change paints the identical card.
                        syncLiveService();
                    }
                })
                .setNegativeButton(Lang.t(SettingsActivity.this, "btn_no_clear"), null));
    }

    // v1.19: clear play history + resume bar (downloads untouched).
    // v12.94: reached from the "clear data" chooser.
    private void showClearHistoryDialog() {
        // v16.48 (slice 2796, D1): the confirm names the
        // recently-listened rows and the total listening time it
        // removes -- statsRecent/statsTotal read the
        // listenStats66 store doClearHistory removes in the same
        // editor as the history/resume keys (v14.04), formatted
        // by the stats section's own statsFmtDur2292.
        int histRecent2796 = Prefs.statsRecent(this).size();
        long histTotal2796 = Prefs.statsTotal(this);
Fx.answered(new android.app.AlertDialog.Builder(SettingsActivity.this)
                .setTitle(Lang.t(SettingsActivity.this, "dlg_hist_title"))
                .setMessage(Lang.t(SettingsActivity.this, "dlg_hist_msg") + clearCounts2796(
                        histRecent2796 > 0 ? Lang.t(this, "hs_recent") + " " + statsNum2292(histRecent2796) : "",
                        histTotal2796 > 0 ? Lang.t(this, "hs_total_label") + " " + statsFmtDur2292(histTotal2796) : ""))
                .setPositiveButton(Lang.t(SettingsActivity.this, "btn_clear"), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        clearHistoryWithLiveGuard();
                    }
                })
                .setNegativeButton(Lang.t(SettingsActivity.this, "btn_no_clear"), null));
    }

    // v1.28: clear only the listened ✓ marks on talk rows (history,
    // favourites and downloads are untouched). v12.94: chooser-reached.
    private void showClearPlayedDialog() {
        // v16.48 (slice 2796, D1): the confirm names how many
        // listened marks it removes -- statsPlayedCount reads
        // the same playedTalks set the positive button removes.
        int played2796 = Prefs.statsPlayedCount(this);
Fx.answered(new android.app.AlertDialog.Builder(SettingsActivity.this)
                .setTitle(Lang.t(SettingsActivity.this, "dlg_played_title"))
                .setMessage(Lang.t(SettingsActivity.this, "dlg_played_msg") + clearCounts2796(
                        played2796 > 0 ? "\u2713 " + statsNum2292(played2796) : ""))
                .setPositiveButton(Lang.t(SettingsActivity.this, "btn_clear"), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        getSharedPreferences("dhamma", MODE_PRIVATE).edit()
                                .remove("playedTalks").apply();
                        android.widget.Toast.makeText(SettingsActivity.this,
                                Lang.t(SettingsActivity.this, "toast_played"), android.widget.Toast.LENGTH_SHORT).show();
                        refreshStatsSection2292(); // v16.15 (slice 2428, D3): the clear wipes playedTalks — without this the new Heard row would keep the pre-clear count until the next return (the :3343 history-clear precedent)
                    }
                })
                .setNegativeButton(Lang.t(SettingsActivity.this, "btn_no_clear"), null));
    }

    // v12.94: one "clear data" row replaces the three clear buttons —
    // a chooser names the three clears, each opening its own confirm
    // dialog above (same titles, messages, toasts and clears as before).
    private void showClearDataDialog() {
        // v16.50 (slice 2813, D1): chooser rows name how much each
        // clear removes -- the confirms gained their counts in
        // v16.48 (2796) but the chooser stayed plain, so the user
        // picked blind. Same count sources as the confirms
        // (their own readers below), statsNum2292 numerals;
        // a zero count
        // keeps the plain label. No new Lang key.
        int fav2813 = Prefs.favNames(this).size() + Prefs.statsStarredCount(this);
        int hist2813 = Prefs.statsRecent(this).size();
        int played2813 = Prefs.statsPlayedCount(this);
        final String[] items = {
                Lang.t(this, "clear_favs") + (fav2813 > 0 ? " \u00B7 \u2605 " + statsNum2292(fav2813) : ""),
                Lang.t(this, "clear_history") + (hist2813 > 0 ? " \u00B7 " + statsNum2292(hist2813) : ""),
                Lang.t(this, "clear_played") + (played2813 > 0 ? " \u00B7 \u2713 " + statsNum2292(played2813) : "")};
        // v13.16: record the open chooser like font/lang/sleep, so a
        // rotation re-shows it instead of losing it (see the onCreate
        // restore); the dismiss listener clears it, so a dismissed
        // chooser never re-shows.
        openPicker = "clearData";
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "clear_data"))
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 0) showClearFavsDialog();
                        else if (which == 1) showClearHistoryDialog();
                        else showClearPlayedDialog();
                    }
                })
                .setNegativeButton(Lang.t(this, "btn_no_clear"), null)
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("clearData".equals(openPicker)) openPicker = null;
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
    }

    // v10.47: extracted verbatim from the btnSleep click listener so a
    // rotation-restored picker can re-open it (see onCreate restore); the
    // listener below now just morphs + calls this. No behaviour change.
    private void showSleepDialog() {
        final String off = Lang.t(SettingsActivity.this, "off");
        final String min = Lang.t(SettingsActivity.this, "sleep_min");
        // v8.57: 5 minutes restored, mirroring the strip picker —
        // the v1.56 cycle had it, the v4.14 picker dropped it, so
        // no current UI could pick 5 minutes, and a stored
        // 5-minute pref read as "off" checked here while still
        // arming on sync. Same picker, one more item; the
        // checked loop below already walks vals.
        final int[] vals = {0, 5, 15, 30, 60};
        // v4.82: one-shot "stop at end of talk" as the last
        // item, mirroring the strip picker — it arms the
        // live service without touching the minute pref.
        final String endLabel = Lang.t(SettingsActivity.this, "sleep_end");
        // v16.47 (slice 2786, D1): preset labels gain the end clock while a talk plays ("15 min · 23:45") -- the Fx.stripSleepPick twin, same livePlaying gate (a paused/no-session pick has no honest wall clock); off/end-of-talk keep their plain labels.
        final String[] items = new String[vals.length + 1];
        items[0] = off;
        for (int i2786 = 1; i2786 < vals.length; i2786++)
            items[i2786] = vals[i2786] + " " + min + (AudioService.livePlaying ? Fx.sleepEndClockSuffix2786(vals[i2786] * 60000L) : "");
        items[vals.length] = endLabel + Fx.sleepEndOfTalkSuffix2804(this); // v16.49 (slice 2804, D1): the end-of-talk row names its end clock while a talk plays -- the Fx.stripSleepPick twin; plain otherwise
        int cur = Prefs.sleepMinutes(SettingsActivity.this);
        int checked = AudioService.liveSleepEndOfTalk ? items.length - 1 : 0;
        if (!AudioService.liveSleepEndOfTalk)
            for (int i = 0; i < vals.length; i++) if (vals[i] == cur) checked = i;
        openPicker = "sleep";
        android.app.AlertDialog sleepDlg = new android.app.AlertDialog.Builder(SettingsActivity.this)
                .setTitle(Lang.t(SettingsActivity.this, "sleep"))
                .setSingleChoiceItems(items, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        if (which == items.length - 1) {
                            // v10.43: bound-trackless stop — liveSession stays true but the mirror is false, so a trackless pick toasts sleep_end_need instead of claiming an armed one-shot the handler drops.
                            if (AudioService.liveSession && AudioService.liveHasTrack) {
                                android.content.Intent i = new android.content.Intent(SettingsActivity.this, AudioService.class);
                                i.setAction(AudioService.ACTION_SLEEP_END);
                                startService(i);
                                android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "sleep") + ": " + endLabel, android.widget.Toast.LENGTH_SHORT).show();
                            } else {
                                android.widget.Toast.makeText(SettingsActivity.this, Lang.t(SettingsActivity.this, "sleep_end_need"), android.widget.Toast.LENGTH_SHORT).show();
                            }
                            Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                            return;
                        }
                        Prefs.setSleepMinutes(SettingsActivity.this, vals[which]);
                        Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                        // v8.56: an explicit pick, not a routine sync — the
                        // pick intent applies the minutes directly and
                        // clears an armed one-shot even when the pick
                        // equals the pref it was armed with, where
                        // syncLiveService's routine guard would leave
                        // the one-shot armed (see AudioService).
                        Fx.applySleepPick(SettingsActivity.this, vals[which]);
                    }
                })
                .setNegativeButton(Lang.t(SettingsActivity.this, "dlg_close"), null)
                .create();
        sleepDlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("sleep".equals(openPicker)) openPicker = null;
            }
        });
        Fx.dialogAnswer(sleepDlg);
        sleepDlg.show();
    }

    // v9.11: pickers for the single-row font/language rows — the same
    // AlertDialog single-choice shape as the sleep picker, so the whole
    // screen follows one pattern: one row, picker on tap. No new view,
    // no new string: items come from Lang.
    private void showFontDialog() {
        final String[] items = {Lang.t(this, "font_small"), Lang.t(this, "font_normal"), Lang.t(this, "font_large")};
        // v11.88: clamp the stored size to the 3-item list — Prefs.fontSize has no range
        // check and every other consumer treats an out-of-range value as large via its
        // ternary, but this checked index goes straight to the dialog; a corrupt stored
        // value outside 0–2 would hand it an out-of-range position. Valid prefs read
        // exactly as before.
        int checked = Math.max(0, Math.min(2, Prefs.fontSize(this)));
        openPicker = "font";
        // v16.48 (slice 2797, D2): each row previews its choice
        // at the size that choice actually gives talk/title
        // text (14/16/20sp, the strip-title mapping in
        // refresh()), so the picker shows the real thing
        // instead of three same-size labels -- the Spotify/
        // Apple Music text-size pattern. Checked state and
        // pick behaviour unchanged; no new Lang key.
        final float[] fontSp2797 = {14f, 16f, 20f};
        android.widget.ArrayAdapter<String> fontAdapter2797 =
                new android.widget.ArrayAdapter<String>(this,
                        android.R.layout.simple_list_item_single_choice, items) {
                    @Override public android.view.View getView(int pos2797,
                            android.view.View convert2797, android.view.ViewGroup parent2797) {
                        android.view.View row2797 = super.getView(pos2797, convert2797, parent2797);
                        ((android.widget.TextView) row2797).setTextSize(
                                android.util.TypedValue.COMPLEX_UNIT_SP, fontSp2797[pos2797]);
                        return row2797;
                    }
                };
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "font_label"))
                .setSingleChoiceItems(fontAdapter2797, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        int o = Prefs.fontSize(SettingsActivity.this);
                        Prefs.setFontSize(SettingsActivity.this, which);
                        if (o != which) Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                        else refresh();
                    }
                })
                .setNegativeButton(Lang.t(this, "dlg_close"), null)
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("font".equals(openPicker)) openPicker = null;
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
    }

    private void showLangDialog() {
        final String[] items = new String[Lang.NAMES.length]; for (int i = 0; i < items.length; i++) items[i] = Lang.NAMES[i] + " · " + Lang.tAt(i, "nav_settings"); // v16.49 (slice 2806, D3): each row previews its own language via the existing nav_settings word
        int checked = Lang.index(this);
        openPicker = "lang";
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "lang_label"))
                .setSingleChoiceItems(items, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        String o = Prefs.lang(SettingsActivity.this);
                        Prefs.setLang(SettingsActivity.this, Lang.LANGS[which]);
                        // v10.00: a language pick never synced the live service, so a
                        // talk already playing kept its notification card in the OLD
                        // language (state/action/queue/sleep labels are built from Lang
                        // at refresh time) until the next play/pause tap or a Room /
                        // Library return (the only onResume paths that refresh it);
                        // Main/Talks returns never refresh it. The noti toggle, sleep
                        // and reset-all all call syncLiveService() at once for exactly
                        // this class of change -- the language pick is the outlier.
                        // Syncing here (bind flag 0: fails silently when nothing is
                        // playing) rebuilds the card in the new language at once, on
                        // every return path. No new string, no new UI.
                        if (!o.equals(Lang.LANGS[which])) syncLiveService();
                        if (!o.equals(Lang.LANGS[which])) Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                        else refresh();
                    }
                })
                .setNegativeButton(Lang.t(this, "dlg_close"), null)
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("lang".equals(openPicker)) openPicker = null;
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
    }

    // v16.48 (slice 2798, D3): altar-picker thumbnails. The six
    // asset paths mirror RoomView.THEME_FILES in the same order
    // (that array stays private to RoomView; this picker is its
    // only other reader, and a row past the array's end fails
    // soft to the plain label). Decoded bitmaps are cached
    // process-wide -- bitmaps only, never a Context -- so
    // reopening the picker never re-decodes; a failed decode is
    // remembered too, so a broken asset is not retried per bind.
    private static final String[] altarFiles2798 = {
            "room/altar_ai.jpg", "room/altar_t1.jpg", "room/altar_t2.jpg",
            "room/altar_t3.jpg", "room/altar_t4.jpg", "room/altar_t5.jpg" };
    private static final android.graphics.Bitmap[] altarThumbs2798 =
            new android.graphics.Bitmap[RoomView.PHOTO_COUNT];
    private static final boolean[] altarThumbTried2798 =
            new boolean[RoomView.PHOTO_COUNT];

    // v16.48 (slice 2798, D3): one altar photo downsampled for
    // the picker row (decode width at least 192px = the 48dp
    // thumb on xxxhdpi, never the full 1120/1280px asset) and
    // centre-cropped to the row's 3:4, so the fixed thumb bounds
    // can never stretch it. The assets are portrait (1:2 and
    // 2:3); a 3:4 centre crop keeps the Buddha's head and the
    // lamp flames in frame. Any failure returns null and the
    // row keeps its plain label -- picking never blocks on art.
    private android.graphics.Bitmap altarThumb2798(int photo2798) {
        if (photo2798 < 0 || photo2798 >= altarFiles2798.length
                || photo2798 >= altarThumbs2798.length) return null;
        if (altarThumbTried2798[photo2798]) return altarThumbs2798[photo2798];
        altarThumbTried2798[photo2798] = true;
        android.graphics.Bitmap bmp2798 = null;
        try {
            android.graphics.BitmapFactory.Options bounds2798 =
                    new android.graphics.BitmapFactory.Options();
            bounds2798.inJustDecodeBounds = true;
            java.io.InputStream in2798 = getAssets().open(altarFiles2798[photo2798]);
            try {
                android.graphics.BitmapFactory.decodeStream(in2798, null, bounds2798);
            } finally {
                in2798.close();
            }
            int sample2798 = 1;
            while (bounds2798.outWidth / (sample2798 * 2) >= 192) sample2798 *= 2;
            android.graphics.BitmapFactory.Options opts2798 =
                    new android.graphics.BitmapFactory.Options();
            opts2798.inSampleSize = sample2798;
            opts2798.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            in2798 = getAssets().open(altarFiles2798[photo2798]);
            try {
                bmp2798 = android.graphics.BitmapFactory.decodeStream(in2798, null, opts2798);
            } finally {
                in2798.close();
            }
            if (bmp2798 != null) {
                int w2798 = bmp2798.getWidth();
                int h2798 = bmp2798.getHeight();
                int cropW2798 = Math.min(w2798, h2798 * 3 / 4);
                int cropH2798 = Math.min(h2798, w2798 * 4 / 3);
                if (cropW2798 > 0 && cropH2798 > 0
                        && (cropW2798 != w2798 || cropH2798 != h2798)) {
                    android.graphics.Bitmap cropped2798 =
                            android.graphics.Bitmap.createBitmap(bmp2798,
                                    (w2798 - cropW2798) / 2, (h2798 - cropH2798) / 2,
                                    cropW2798, cropH2798);
                    if (cropped2798 != bmp2798) {
                        bmp2798.recycle();
                        bmp2798 = cropped2798;
                    }
                }
            }
        } catch (Exception ignored2798) {
            if (bmp2798 != null) bmp2798.recycle();
            bmp2798 = null;
        }
        altarThumbs2798[photo2798] = bmp2798;
        return bmp2798;
    }

    // v15.44 (slice 1935): "Choose your altar" — the Room's shrine
    // photo was a fresh random roll on every open and every talk
    // change (v12.91), so a listener who loved one altar could
    // never keep it. This picker names the six shipped photos
    // with RoomView's own theme names (AltarPick.PHOTO_THEMES,
    // visually matched to the assets this slice) plus the random
    // option; a fixed pick opens with that photo and holds it
    // across talk changes (RoomActivity pickTheme + open path),
    // and turns the per-talk auto-change off so its toggle tells
    // the truth. The six names are content (Burmese in every
    // language, like sayadaw names — Lang.java header); the row
    // label + random option read from Lang (altar_photo /
    // altar_random, both verified substrings of auto_theme /
    // shuffle). Rotation re-shows through openPicker "altar",
    // like "lang".
    private void showAltarDialog() {
        String[] names35 = new String[RoomView.THEMES.length];
        for (int i = 0; i < names35.length; i++) names35[i] = RoomView.THEMES[i].name;
        final String[] items35 = new String[1 + RoomView.PHOTO_COUNT];
        items35[0] = Lang.t(this, "altar_random");
        for (int p = 0; p < RoomView.PHOTO_COUNT; p++) {
            String n35 = AltarPick.nameForPhoto(names35, p);
            items35[p + 1] = n35 == null ? "" : n35;
        }
        final int checked35 = AltarPick.choiceForFixed(Prefs.altarPhoto(this));
        openPicker = "altar";
        // v16.48 (slice 2798, D3): each photo row carries a real
        // 48x64dp thumbnail of the altar it picks, so choosing a
        // shrine photo shows the shrine -- the Spotify/Apple
        // Music artwork-row pattern -- instead of six names to
        // guess from. The stock single-choice row keeps the
        // checked mark; the thumb rides as its start compound
        // drawable. The random row (and any row whose art failed
        // to decode) gets a transparent thumb of the same size,
        // so every label starts at the same x and a recycled row
        // can never show another photo's art. Checked state and
        // pick behaviour unchanged; no new Lang key.
        android.widget.ArrayAdapter<String> altarAdapter2798 =
                new android.widget.ArrayAdapter<String>(this,
                        android.R.layout.simple_list_item_single_choice, items35) {
                    @Override public android.view.View getView(int pos2798,
                            android.view.View convert2798, android.view.ViewGroup parent2798) {
                        android.view.View row2798 = super.getView(pos2798, convert2798, parent2798);
                        float den2798 = getContext().getResources().getDisplayMetrics().density;
                        android.graphics.drawable.Drawable thumb2798 = null;
                        if (pos2798 >= 1) {
                            android.graphics.Bitmap bmp2798 = altarThumb2798(pos2798 - 1);
                            if (bmp2798 != null) {
                                thumb2798 = new android.graphics.drawable.BitmapDrawable(
                                        getContext().getResources(), bmp2798);
                            }
                        }
                        if (thumb2798 == null) {
                            thumb2798 = new android.graphics.drawable.ColorDrawable(
                                    android.graphics.Color.TRANSPARENT);
                        }
                        thumb2798.setBounds(0, 0, (int) (48 * den2798 + 0.5f),
                                (int) (64 * den2798 + 0.5f));
                        android.widget.TextView label2798 = (android.widget.TextView) row2798;
                        label2798.setCompoundDrawables(thumb2798, null, null, null);
                        label2798.setCompoundDrawablePadding((int) (12 * den2798 + 0.5f));
                        return row2798;
                    }
                };
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "altar_photo"))
                .setSingleChoiceItems(altarAdapter2798, checked35, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        int old35 = Prefs.altarPhoto(SettingsActivity.this);
                        int fixed35 = AltarPick.photoForChoice(which);
                        Prefs.setAltarPhoto(SettingsActivity.this, fixed35);
                        if (AltarPick.isFixed(fixed35)) Prefs.setAutoTheme(SettingsActivity.this, false);
                        if (old35 != fixed35) Fx.themeDip(root, new Runnable() { @Override public void run() { refresh(); } });
                        else refresh();
                    }
                })
                .setNegativeButton(Lang.t(this, "dlg_close"), null)
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("altar".equals(openPicker)) openPicker = null;
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
    }

    // v15.44 (slice 1935): the chosen photo's theme name for the
    // picker row's value (null when no photo is fixed or the
    // mapping cannot name it — the row then shows the random word).
    private String altarPhotoName35() {
        int fixed35 = Prefs.altarPhoto(this);
        if (!AltarPick.isFixed(fixed35)) return null;
        String[] names35 = new String[RoomView.THEMES.length];
        for (int i = 0; i < names35.length; i++) names35[i] = RoomView.THEMES[i].name;
        return AltarPick.nameForPhoto(names35, fixed35);
    }

    // v15.46 (slice 1947): the auto-download scope picker — a
    // multi-choice dialog of the star favourites, current scope
    // checked (all of them while nothing is chosen). Each tap
    // saves at once (the altar dialog's apply-on-tap idiom — no
    // OK button, Close only), so there is never an unsaved state
    // for rotation to lose; the value line repaints on dismiss.
    // A favourite added after choosing joins only when checked
    // here; a favourite removed since choosing is simply not
    // listed. No favourites at all refuses with the existing
    // no_fav_sayadaw word. Rotation re-shows through openPicker
    // "autoDl", like "altar".
    private void showAutoDlScopeDialog47() {
        java.util.Set<String> favs47 = Prefs.favNames(this);
        if (favs47 == null || favs47.isEmpty()) {
            android.widget.Toast.makeText(this, Lang.t(this, "no_fav_sayadaw"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final java.util.List<String> names47 = new java.util.ArrayList<String>(favs47);
        java.util.Collections.sort(names47);
        final java.util.Set<String> chosen47 = new java.util.HashSet<String>(AutoDlScope.scope(favs47, Prefs.autoDlChosen(this)));
        boolean[] checked47 = new boolean[names47.size()];
        for (int i47 = 0; i47 < names47.size(); i47++) checked47[i47] = chosen47.contains(names47.get(i47));
        final String[] items47 = names47.toArray(new String[0]);
        openPicker = "autoDl";
        // v16.49 (slice 2807, D4): each scope row carries the
        // sayadaw's portrait, so choosing whose new talks may
        // auto-download shows the faces, not just names to
        // read -- the altar picker's artwork-row pattern on
        // the last plain sayadaw picker. Portraits resolve
        // once here, never per bind: catalog URL from the
        // once-per-process map, bitmap cache-only (memory or
        // disk, never a download from a dialog), gold initial
        // circle on a cache miss, so every label starts at
        // the same x and a recycled row is rebound with its
        // own face. Builder has no adapter multi-choice
        // overload, so the plain call below establishes the
        // checked state + tap listener and this adapter is
        // swapped onto the dialog's own ListView right after
        // show() (checked state reapplied there). The stock
        // multiple-choice row keeps the checked mark;
        // save-on-tap and Close are unchanged. No new key.
        final android.graphics.Bitmap[] portraits2807 =
                new android.graphics.Bitmap[names47.size()];
        for (int i2807 = 0; i2807 < names47.size(); i2807++) {
            String name2807 = names47.get(i2807);
            String url2807 = AudioService.stripPhotoUrlForSayadaw(this, name2807);
            android.graphics.Bitmap bmp2807 = ImageLoader.cached(this, url2807);
            portraits2807[i2807] = bmp2807 != null ? bmp2807
                    : ImageLoader.placeholder(name2807);
        }
        android.widget.ArrayAdapter<String> autoDlAdapter2807 =
                new android.widget.ArrayAdapter<String>(this,
                        android.R.layout.simple_list_item_multiple_choice, items47) {
                    @Override public android.view.View getView(int pos2807,
                            android.view.View convert2807, android.view.ViewGroup parent2807) {
                        android.view.View row2807 = super.getView(pos2807, convert2807, parent2807);
                        float den2807 = getContext().getResources().getDisplayMetrics().density;
                        android.graphics.drawable.BitmapDrawable portrait2807 =
                                new android.graphics.drawable.BitmapDrawable(
                                        getContext().getResources(), portraits2807[pos2807]);
                        int size2807 = (int) (44 * den2807 + 0.5f);
                        portrait2807.setBounds(0, 0, size2807, size2807);
                        android.widget.TextView label2807 = (android.widget.TextView) row2807;
                        label2807.setCompoundDrawables(portrait2807, null, null, null);
                        label2807.setCompoundDrawablePadding((int) (12 * den2807 + 0.5f));
                        return row2807;
                    }
                };
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(Lang.t(this, "ad_choose"))
                .setMultiChoiceItems(items47, checked47, new android.content.DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which, boolean isChecked) {
                        String name47 = names47.get(which);
                        if (isChecked) chosen47.add(name47); else chosen47.remove(name47);
                        Prefs.setAutoDlChosen(SettingsActivity.this, AutoDlScope.saveValue(new java.util.HashSet<String>(names47), chosen47));
                    }
                })
                .setNegativeButton(Lang.t(this, "dlg_close"), null)
                .create();
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if ("autoDl".equals(openPicker)) openPicker = null;
                refresh();
            }
        });
        Fx.dialogAnswer(dlg);
        dlg.show();
        // v16.49 (slice 2807, D4): swap the portrait adapter
        // onto the dialog's own list before the first frame
        // draws; setAdapter clears the checked choices, so
        // reapply them from checked47. The multi-choice tap
        // listener and choice mode stay the dialog's own.
        android.widget.ListView autoDlList2807 = dlg.getListView();
        if (autoDlList2807 != null) {
            autoDlList2807.setAdapter(autoDlAdapter2807);
            for (int i2807 = 0; i2807 < checked47.length; i2807++) {
                autoDlList2807.setItemChecked(i2807, checked47[i2807]);
            }
        }
    }

    // v1.81: count this screen as on top / schedule the background
    // check (see AppForeground) — a Home press from Settings used to
    // keep playing even with background-playback-off, and a Settings
    // visit must not look like "left the app" to another screen's
    // check while it sits on top.
    // v10.21: Settings prune-drop leg of the v10.06/v10.14/v10.15/v10.16/
    // v10.17/v10.18/v10.19/v10.20 download-mark sync — Settings was
    // the one surface left with a dlQueued-reading strip but NO
    // prune. Its live strip's global " ⏳ N" queries live
    // DownloadManager jobs every tick (v5.68), so it never goes
    // stale; but its resume strip (dead Room session, ↺, room
    // branch) calls Fx.stripResumeDownloadMark on every 1s tick,
    // and that helper reads dlQueued raw, so a job that FAILED,
    // was cancelled, or was cleared left its ⏳ on the ↺ strip
    // until some Room/Talks/Library/Main rescan pruned it.
    // Mirrors the Main v10.20 rule, Settings-adapted (no talk
    // list): the landed leg is the shared DlLanded definition, and
    // a landed job's DM row is STATUS_SUCCESSFUL, hence not a live
    // row, so its entry drops by the landed leg or the same
    // no-live-job rule.
    // v12.15: the unmapped keep ends here. The v10.21 keep cited
    // "the Talks conservative branch", but Talks abandoned that
    // branch in v11.86 and Room (v11.85) / Library (v12.14) /
    // Main (v12.15) followed: all four enqueue sites record
    // dlMap at-or-before dlQueued (Room recordDownloadFile
    // before addQueuedDownload, Talks recordTalkDownload, Fx
    // stripEnqueueDownload in one edit), so a map-less entry is
    // a legacy remnant or torn write whose job is dead — drop it
    // when none of its filename candidates names a live job, the
    // shared rule. Keeping it left its ⏳ on the resume strip
    // (Fx.stripResumeDownloadMark reads dlQueued raw) until some
    // Room/Talks/Library/Main rescan pruned it, and this
    // screen's own onResume/completion rescans never could. A
    // failed query keeps everything.
    // Returns the dropped URLs (empty when nothing dropped or on
    // any failure); writes back only when something actually dropped.
    private java.util.Set<String> pruneSettingsQueuedDownloads1021() {
        // v13.68 (audit-1369 F11): dlMap/dlSayadaw/dlQueued read-modify-write - serialize on DlLock.LOCK (see DlLock).
        synchronized (DlLock.LOCK) {
        java.util.Set<String> dropped1021 = new java.util.HashSet<String>();
        try {
            android.content.SharedPreferences sp1021 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            org.json.JSONArray arr1021 = new org.json.JSONArray(
                    sp1021.getString("dlQueued", "[]"));
            if (arr1021.length() == 0) return dropped1021;
            java.util.Set<String> queued1021 = new java.util.HashSet<String>();
            for (int i1021 = 0; i1021 < arr1021.length(); i1021++)
                queued1021.add(arr1021.optString(i1021));
            org.json.JSONObject map1021 = new org.json.JSONObject(
                    sp1021.getString("dlMap", "{}"));
            java.util.Set<String> activeSources1021 = new java.util.HashSet<String>();
            java.util.Set<String> activeNames1021 = null;
            try {
                android.app.DownloadManager dm1021 = (android.app.DownloadManager)
                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                android.database.Cursor c1021 = dm1021.query(
                        new android.app.DownloadManager.Query());
                // v12.14: the set is created only after a non-null cursor is
                // confirmed (Talks v11.76 / Main v11.78 port) — a null cursor
                // used to leave an empty non-null set, so the drop loop below
                // wiped every live queued entry as "not active", although the
                // comment above promises a failed query keeps everything.
                if (c1021 != null) {
                    activeNames1021 = new java.util.HashSet<String>();
                    try {
                        int uriCol1021 = c1021.getColumnIndex(
                                android.app.DownloadManager.COLUMN_LOCAL_URI);
                        int srcCol1021 = c1021.getColumnIndex(
                                android.app.DownloadManager.COLUMN_URI);
                        int statusCol1021 = c1021.getColumnIndex(
                                android.app.DownloadManager.COLUMN_STATUS);
                        while (c1021.moveToNext()) {
                            int st1021 = statusCol1021 >= 0 ? c1021.getInt(statusCol1021) : -1;
                            if (st1021 >= 0
                                    && st1021 != android.app.DownloadManager.STATUS_RUNNING
                                    && st1021 != android.app.DownloadManager.STATUS_PAUSED
                                    && st1021 != android.app.DownloadManager.STATUS_PENDING) continue;
                            String src1021 = srcCol1021 >= 0 ? c1021.getString(srcCol1021) : null;
                            String uri1021 = uriCol1021 >= 0 ? c1021.getString(uriCol1021) : null;
                            // v13.59 (887 #5/F945-3): the DM source
                            // may be the http form of a queued https URL.
                            if (src1021 != null && !queued1021.contains(src1021)
                                    && !queued1021.contains(SiteHttp.identityUrl(src1021))
                                    && (uri1021 == null || !uri1021.contains("Dhamma/"))) continue;
                            if (src1021 == null && uri1021 != null && !uri1021.contains("Dhamma/")) continue;
                            if (src1021 != null) activeSources1021.add(SiteHttp.identityUrl(src1021));
                            if (uri1021 != null) {
                                // v12.14: decode before the basename (Room v11.81 /
                                // Talks v11.86 port) — a filename carrying a %XX
                                // escape arrives here as %25XX and never matched
                                // the dlMap name, so the prune dropped a live job.
                                String dec1021 = android.net.Uri.decode(uri1021);
                                if (dec1021 == null) dec1021 = uri1021;
                                int slash1021 = dec1021.lastIndexOf('/');
                                activeNames1021.add(slash1021 >= 0 ? dec1021.substring(slash1021 + 1) : dec1021);
                            }
                        }
                    } finally { c1021.close(); }
                }
            } catch (Exception ignored) { activeNames1021 = null; }
            if (activeNames1021 == null) return dropped1021;
            java.util.Iterator<String> it1021 = queued1021.iterator();
            while (it1021.hasNext()) {
                String url1021 = it1021.next();
                // v13.69 (audit-1369 F13): the landed leg is the shared
                // DlLanded definition now - Settings had none; a landed
                // file's entry used to drop only by the no-live-job
                // rule below. Same drop, one definition everywhere.
                if (DlLanded.isDownloaded(this, url1021, activeNames1021, activeSources1021)) {
                    it1021.remove(); dropped1021.add(url1021); continue;
                }
                // v14.91 (slice 1749): the prune's live-source leg
                // reads the canonical form — activeSources1021 holds
                // identityUrl(src) (v13.59), but the lookup read the raw
                // queued url, so an http-spelled queued talk missed its
                // live job entirely: a Wi-Fi-waiting job (no destination
                // name yet) then had its hourglass pruned while still
                // live, and a re-tap could double-enqueue. Same
                // provenance as the mapped twins (legacy http dlMap keys,
                // v13.57 fallback, never migrated by v13.66; canonical
                // https keys, v13.59; absolute-http hrefs kept as-is,
                // 1737): one talk, two spellings.
                if (activeSources1021.contains(SiteHttp.identityUrl(url1021))) continue;
                // v14.91 (slice 1749): the prune no-live-job leg reads
                // the mapped name through the shared DlLanded.mappedName
                // (raw, then canonical https, then downgraded http) —
                // the Settings twin of mapped1019. A talk downloaded under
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
                String mapped1021 = DlLanded.mappedName(map1021, url1021);
                if (mapped1021 == null) mapped1021 = "";
                if (mapped1021.length() > 0) {
                    if (!activeNames1021.contains(mapped1021)) {
                        it1021.remove();
                        dropped1021.add(url1021);
                    }
                } else {
                    // v12.15: map-less branch (Room v11.85 / Talks v11.86 /
                    // Library v12.14 / Main v12.15 port) — see the header:
                    // a queued URL with no dlMap entry is a legacy remnant
                    // whose job is dead; drop it when none of its filename
                    // candidates names a live job. A live job's candidates
                    // always match (its source URL is guarded above, its
                    // destination basename is one of the candidates), and
                    // a failed query keeps everything (activeNames null
                    // returns before this loop).
                    boolean anyActive15 = false;
                    for (String cand15 : fileNameCandidates15(url1021)) {
                        if (cand15 != null && activeNames1021.contains(cand15)) { anyActive15 = true; break; }
                    }
                    if (!anyActive15) { it1021.remove(); dropped1021.add(url1021); }
                }
            }
            if (!dropped1021.isEmpty()) {
                org.json.JSONArray out1021 = new org.json.JSONArray();
                for (String u1021 : queued1021) out1021.put(u1021);
                sp1021.edit().putString("dlQueued", out1021.toString()).apply();
            }
            return dropped1021;
        } catch (Exception ignored) { return dropped1021; }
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

    // v10.21: prune + paused-card refresh for Settings, the v10.15/
    // v10.17/v10.19/v10.20 shape — the no-bind refresh intent goes
    // out only when a dropped URL is the sounding talk (room:
    // dropped == lastUrl; library: dlMap[dropped] file ==
    // lastLibPath file, read fresh) and a session is live, so a
    // dead session is never started. The ↺ strip itself needs no
    // intent: it re-syncs on the 1s tick, so the pruned entry's ⏳
    // clears on the next pass.
    private void pruneSettingsQueuedAndRefreshCard1021() {
        try {
            java.util.Set<String> dropped1021 = pruneSettingsQueuedDownloads1021();
            if (dropped1021.isEmpty() || !AudioService.liveSession) return;
            android.content.SharedPreferences rsp1021 =
                    getSharedPreferences("dhamma", MODE_PRIVATE);
            String lastUrl1021 = rsp1021.getString("lastUrl", "");
            String libPath1021 = rsp1021.getString("lastLibPath", "");
            org.json.JSONObject map1021 = new org.json.JSONObject(
                    rsp1021.getString("dlMap", "{}"));
            boolean cardTalk1021 = false;
            for (String d1021 : dropped1021) {
                if (SiteHttp.sameTalk(d1021, lastUrl1021)) { cardTalk1021 = true; break; }
                if (libPath1021.length() > 0) {
                    String fn1021 = map1021.optString(d1021, "");
                    // v13.62 (F-1001-B-01): legacy http dlMap key
                    // misses the raw lookup — try the identity form.
                    if (fn1021.length() == 0) fn1021 = map1021.optString(SiteHttp.identityUrl(d1021), "");
                    if (fn1021.length() > 0 && fn1021.equals(new java.io.File(libPath1021).getName())) {
                        cardTalk1021 = true; break;
                    }
                }
            }
            if (cardTalk1021) {
                android.content.Intent rsv1021 = new android.content.Intent(SettingsActivity.this, AudioService.class);
                rsv1021.setAction(AudioService.ACTION_REFRESH_NOTIFICATION);
                startService(rsv1021);
            }
        } catch (Exception ignored) {}
    }

    // v10.47: save the open picker (see the openPicker field note).
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("openPicker", openPicker);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppForeground.activityResumed();
        pruneSettingsQueuedAndRefreshCard1021(); // v10.21: Settings prune leg
        // v1.86: choices and colours were only drawn in onCreate, so
        // returning to a Settings screen that sat in the back stack
        // showed stale values (same class as the library's v1.60
        // theme fix) — re-sync on every return.
        // v3.71: premium Settings return theme/font dip, completing
        // the return-dip family (Main v2.98, Talks v2.99, Room
        // v3.00, library v3.01) on the fifth and last screen — a
        // theme/font change landing while Settings sits in the back
        // stack used to recolour + resize the whole screen in one
        // frame on return, while every other screen dips. A real
        // change since refresh() last drew now dips with the
        // existing Fx.themeDip (140ms down to 0.55, swap at the
        // dip, 260ms rise to exactly alpha 1). Guards: refresh()
        // itself syncs the cache (see its tail), so the onCreate
        // pass, every choice tap and every dip swap all leave the
        // cache at the drawn values — the first onResume and
        // rotations never dip (no diff), and a return with nothing
        // changed stays instant, so back-stack navigation never
        // dips pointlessly and a tap made in Settings itself never
        // re-dips on the next return; the dip's swap is refresh()
        // itself, no second call; the dip lives on the root while
        // the fresh-open cascade (v2.14) lives on the content
        // children, so the two never fight. Visual only.
        boolean stThemeChanged = Prefs.isNight(this) != cachedStNight
                || Prefs.fontSize(this) != cachedStFont;
        if (stThemeChanged && root != null) {
            Fx.themeDip(root, new Runnable() {
                @Override public void run() { refresh(); }
            });
        } else {
            refresh();
        }
        startSleepWatch(); // v4.12, below
        startSettingsStripTick(); // v4.41, below
        // v10.10: listen for download completions while foreground —
        // card-only hook completing the live-sync family on the
        // fifth and last screen (Room v10.06, Talks v10.07, Main
        // v10.08, library v10.09). Settings has no rows to rescan
        // and its strip download count + Downloaded button counts
        // already follow the 1s tick (v5.68/v7.53), so nothing in-app
        // goes stale — only the shade/lock-screen card does, its
        // mark rebuilding every 15s while playing, never while
        // paused, so a download landing for a PAUSED sounding talk
        // left the card on its old mark until the next tap. Any
        // completion fires it (the broadcast is device-wide), but
        // the card send is gated on the finished job being the
        // sounding talk, so unrelated system downloads never
        // re-post the card and never start a dead service
        // (liveSession guard, v10.03 shape). The card leg toasts
        // nothing — the card's own mark flipping is the feedback;
        // a FAILED job toasts via the receiver's own fail block
        // (v12.36).
        if (!settingsDlCompleteRegistered) {
            if (settingsDlCompleteReceiver == null) {
                settingsDlCompleteReceiver = new android.content.BroadcastReceiver() {
                    @Override public void onReceive(android.content.Context c, android.content.Intent in) {
                        pruneSettingsQueuedAndRefreshCard1021(); // v10.21: Settings prune leg
                        // v12.36: a FAILED job used to die silently on
                        // this screen — the last receiver without the
                        // failed-download toast (Talks v12.29, Room +
                        // Library v12.30, Main v12.35; the v12.35 note
                        // called Main the last one, but this fifth
                        // receiver was missed). A queued download that
                        // fails (Wi-Fi wait, then a network drop
                        // mid-file) while Settings is foreground lost
                        // its ⏳ — the strip's global " ⏳ N" drops on
                        // the next 1s tick, the resume strip's ⏳ mark
                        // clears after the prune above, and the
                        // Downloaded button's "· ⏳ M" drops on the
                        // next tick — with no file and no word why,
                        // and only one screen's receiver is registered
                        // at a time, so while Settings is on top
                        // nobody toasted the failure. A failure now
                        // toasts "download_failed" + the talk title,
                        // the same string shape as the enqueue catch.
                        // Separate try, BEFORE the card-sync block:
                        // that block returns early on !liveSession,
                        // but a download can fail while nothing plays
                        // — the toast must not be gated on a live
                        // session. Gated on the source URL being a
                        // talk this app queued (dlMap only — no talk
                        // list lives on this screen, the Main v12.35
                        // shape), so an unrelated system download
                        // failing while this screen is open never
                        // toasts here; the prune above touches
                        // dlQueued only, never dlMap, so the gate
                        // still reads true after it. Title falls back
                        // COLUMN_TITLE -> URL. The broadcast fires
                        // once per job, so the toast fires once.
                        // Success toasts nothing — the strip's ⏳ N
                        // drop is the feedback.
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
                                                        android.widget.Toast.makeText(SettingsActivity.this,
                                                                Lang.t(SettingsActivity.this, "download_failed") + failTitle,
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
                            // v13.64 (F-1001-B-02): srcUrl is the DM
                            // transport form while lastUrl may be either
                            // scheme — compare by identity (B-01 sibling).
                            boolean cardTalk = SiteHttp.sameTalk(srcUrl, rsp.getString("lastUrl", ""));
                            if (!cardTalk) {
                                String libPath = rsp.getString("lastLibPath", "");
                                if (libPath.length() > 0) {
                                    org.json.JSONObject mapDone = new org.json.JSONObject(rsp.getString("dlMap", "{}"));
                                    String fn = mapDone.optString(srcUrl, "");
                                    if (fn.length() == 0) fn = mapDone.optString(SiteHttp.identityUrl(srcUrl), "");
                                    cardTalk = fn.length() > 0 && fn.equals(new java.io.File(libPath).getName());
                                }
                            }
                            if (cardTalk) {
                                android.content.Intent rsv = new android.content.Intent(SettingsActivity.this, AudioService.class);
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
                    registerReceiver(settingsDlCompleteReceiver, f, android.content.Context.RECEIVER_NOT_EXPORTED);
                } else {
                    registerReceiver(settingsDlCompleteReceiver, f);
                }
                settingsDlCompleteRegistered = true;
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopSettingsStripTick(); // v4.41, below
        // v15.35 (slice 1849): same for the strip ring breath —
        // a hidden view must not keep animating, and an infinite
        // animator would pin the dead activity past a rotation.
        // The restarted tick re-arms it on return (the
        // unconditional arm after the ring change block in
        // syncSettingsStripPhoto). Every destroy path passes
        // through onPause, so no separate onDestroy finish is
        // needed.
        stopSettingsStripPhotoRingBreath();
        // v10.10: stop listening while hidden — onResume re-registers.
        if (settingsDlCompleteRegistered && settingsDlCompleteReceiver != null) {
            try { unregisterReceiver(settingsDlCompleteReceiver); } catch (Exception ignored) {}
            settingsDlCompleteRegistered = false;
        }
        stopSleepWatch(); // v4.12, below
        AppForeground.activityPaused();
        AppForeground.scheduleBackgroundCheck(this);
    }

    // v11.88: sweep any one-shot live-sync bind whose onServiceConnected never fired
    // (syncLiveConns88, see syncLiveService) — a double unbind against a callback
    // that already unbound itself throws and is swallowed here, so the sweep can
    // never crash a destroy.
    @Override
    protected void onDestroy() {
        try {
            for (android.content.ServiceConnection c88
                    : new java.util.ArrayList<android.content.ServiceConnection>(syncLiveConns88)) {
                try { unbindService(c88); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        syncLiveConns88.clear();
        // v13.08: detach the liquid-glass surface — the drawable is
        // the view's background and its callback pins the dead view +
        // its destroyed activity in GlassBlur's static map on every
        // rotation (the v13.05 weak view ref did not fix this).
        GlassBlur.detach(findViewById(R.id.nowStrip));
        super.onDestroy();
    }

    // v4.41: Settings mini-player sync + tick — the same strip
    // Main (v4.30), Talks (v4.31) and the library (v4.40) carry,
    // read from prefs + the service's live statics with no bind,
    // so it stays correct while the user changes settings
    // mid-talk. Title-over-sub split, ★ favourite mark, 😴 sleep
    // mark, finished mark, live progress and the live play/pause
    // glyph; font steps match the other strips (v4.39). The ⏳
    // download-count scan was deliberately left out until
    // v5.68, like the Talks strip (v4.31): Settings already
    // shows download state on its own Downloaded button and
    // footer — but the strip is what the eye lands on first
    // while tuning settings mid-talk, so it now carries the
    // count like Main (v4.27), Talks and the library (v5.67).
    // v6.03: sayadaw portrait on the Settings strip — Main's v6.00,
    // Talks' v6.01 and the library's v6.02 mirror, completing
    // portrait parity across all four mini-player surfaces. The
    // Settings strip was the last text-only one: a listener tuning
    // sleep or data saver mid-talk saw only title over name.
    // Resolves through AudioService's once-per-process catalog map
    // (Settings holds no catalog list, like Talks/library), shown
    // through ImageLoader.load so a never-cached portrait reads as
    // that sayadaw's own gold initial circle until its download
    // lands, exactly like a grid row. A library session with no
    // recorded sayadaw keeps today's text-only strip, never a
    // guessed face. Called at every strip visibility edge below,
    // so a hidden strip never leaves a stale face behind, and a
    // session switch lands the new face on the same tick.
    private void syncSettingsStripPhoto(String name) {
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
        if (ringing != lastSettingsStripPhotoRing) {
            lastSettingsStripPhotoRing = ringing;
            // v15.35 (slice 1849): the breath owns the outgoing
            // background's alpha — cancel it before the
            // background is replaced, or its animator would
            // keep writing to a detached drawable and the
            // restore below would land on the wrong drawable.
            // A no-op when no breath runs (first gold, fresh
            // instance); the restore puts the old drawable back
            // to full alpha for any later reuse.
            stopSettingsStripPhotoRingBreath();
            if (ring != null) {
                // v14.16 (slice 1670): the ring crossfades in/out
                // instead of snapping — see Fx.crossfadeRing.
                Fx.crossfadeRing(ring, ringing ? R.drawable.shelf_ring_playing : 0);
            }
        }
        // v15.35 (slice 1849): arm the breath on a gold ring,
        // stop it anywhere else — the change block above fires
        // only on a state flip, so this unconditional arm is
        // the re-arm after an onPause cancel (a hidden view must
        // not keep animating, and an infinite animator would
        // pin the dead activity): onResume restarts the 1s tick,
        // which re-runs syncSettingsStripPhoto on every tick
        // while the ring state never moved. A running breath or
        // a pending start is a no-op. The strip ring has no
        // failed (red) state — gold while sounding, nothing
        // otherwise — so the arm condition is the ringing
        // predicate alone.
        if (ringing) armSettingsStripPhotoRingBreath();
        else stopSettingsStripPhotoRingBreath();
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
            settingsStripPhotoName = null;
            if (ring != null) ring.setVisibility(android.view.View.GONE);
            else pv.setVisibility(android.view.View.GONE);
            return;
        }
        if (ring != null) ring.setVisibility(android.view.View.VISIBLE);
        else pv.setVisibility(android.view.View.VISIBLE);
        if (name.equals(settingsStripPhotoName)) return;
        boolean firstPhoto = settingsStripPhotoName == null;
        settingsStripPhotoName = name;
        String url = AudioService.stripPhotoUrlForSayadaw(SettingsActivity.this, name);
        // v14.22 (slice 1676): the photo crossfades on a sayadaw
        // change instead of swapping — see Fx.crossfadeStripPhoto.
        Fx.crossfadeStripPhoto((CircleImageView) pv, url, firstPhoto, new Runnable() {
            @Override public void run() {
                ImageLoader.load(SettingsActivity.this, url, name, (CircleImageView) pv);
            }
        });
    }

    // v15.35 (slice 1849): sounding strip ring breath — the
    // twin of the Main strip ring breath (v15.35, slice 1847)
    // and the Talks strip ring breath (v15.35, slice 1848): the
    // Settings strip is the surface a listener stares at while
    // changing a setting mid-talk, and its gold ring only ever
    // crossfaded in and sat still while its talk played. The
    // ring now breathes 1.00->0.55 on a 900ms reverse loop, the
    // Library rhythm, while the session sounds — visible the
    // moment the user looks at the strip while browsing
    // Settings. The photo is a child of the ring frame, so the
    // loop writes the background drawable's alpha, never the
    // view's: crossfadeRing paints with a TransitionDrawable
    // and never touches the view alpha, so the two never fight.
    // The start waits 260ms (the crossfade is 250ms) so the
    // breath never dims a fade-in, and the loop drops itself
    // the moment the background is replaced. The strip ring has
    // no failed (red) state — gold while sounding, nothing
    // otherwise — so the breath condition is the ringing
    // predicate alone.
    private void armSettingsStripPhotoRingBreath() {
        if (settingsStripPhotoRingBreath != null || settingsStripPhotoRingBreathPending) return;
        final android.view.View ring = findViewById(R.id.nowStripPhotoRing);
        if (ring == null) return;
        settingsStripPhotoRingBreathPending = true;
        final int myGen = settingsStripPhotoRingBreathGen;
        ring.postDelayed(new Runnable() {
            @Override public void run() {
                settingsStripPhotoRingBreathPending = false;
                if (myGen != settingsStripPhotoRingBreathGen) return;
                if (!lastSettingsStripPhotoRing) return;
                android.graphics.drawable.Drawable bg = ring.getBackground();
                if (bg == null) return;
                settingsStripPhotoRingBreathBg = bg;
                android.animation.ValueAnimator breath = android.animation.ValueAnimator.ofInt(255, 140);
                breath.setDuration(900);
                breath.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                breath.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                breath.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        android.graphics.drawable.Drawable cur = settingsStripPhotoRingBreathBg;
                        if (cur == null || ring.getBackground() != cur) {
                            // Background replaced (a crossfade) —
                            // drop the loop; the arm re-starts it
                            // on the new background if the ring
                            // is still gold. No gen bump: no
                            // delayed start can exist while a
                            // loop runs (the arm returns early).
                            settingsStripPhotoRingBreath = null;
                            settingsStripPhotoRingBreathBg = null;
                            a.cancel();
                            return;
                        }
                        cur.setAlpha(((Integer) a.getAnimatedValue()).intValue());
                    }
                });
                settingsStripPhotoRingBreath = breath;
                breath.start();
            }
        }, 260);
    }

    private void stopSettingsStripPhotoRingBreath() {
        if (settingsStripPhotoRingBreath == null && !settingsStripPhotoRingBreathPending) return;
        settingsStripPhotoRingBreathGen++;
        settingsStripPhotoRingBreathPending = false;
        if (settingsStripPhotoRingBreath != null) settingsStripPhotoRingBreath.cancel();
        settingsStripPhotoRingBreath = null;
        if (settingsStripPhotoRingBreathBg != null) {
            // v15.37 (slice 1882): ease out, never snap — the
            // ring glides back to opaque over 200ms (Fx
            // easeRingAlphaToOpaque), which always lands
            // before any re-arm's 260ms delayed start.
            android.graphics.drawable.Drawable stoppedBg = settingsStripPhotoRingBreathBg;
            settingsStripPhotoRingBreathBg = null;
            Fx.easeRingAlphaToOpaque(stoppedBg);
        }
    }

    // v14.73 (slice 1731): the Settings resume strip's title melts on a
    // structural change instead of snapping — the 1s stripTick re-runs
    // syncSettingsStrip in resume mode, and the title carries the download
    // mark (the lib branch's inline in-progress check, the room branch
    // via Fx.stripResumeDownloadMark), so a download landing while
    // Settings sits open flipped its ⏳ to ⬇ in one frame on the visible
    // strip; a ★ gained or lost on a favour/clear return flips the same
    // way. The sub line carries no mark (sayadaw + the static saved spot)
    // and the ▶ glyph never changes in resume mode, so the title is the
    // only writer here. Not fadeStripText: that helper is keyed on TALK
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
    // Last reachable strip in this family (Main v14.70, Talks
    // v14.71, Downloaded v14.72); History/Playlist stay bare —
    // dormant screens, no entry point, so a melt there would be
    // invisible and fails the premium-only bar.
    private String resumeStripTitle73 = null;
    private void meltResumeStripTitle73(android.widget.TextView tx, String want) {
        if (tx == null || want == null) return;
        Object aObj73 = tx.getTag(R.id.stripTextAnim);
        if (aObj73 instanceof android.animation.Animator) ((android.animation.Animator) aObj73).cancel();
        String prev73 = resumeStripTitle73;
        resumeStripTitle73 = want;
        if (prev73 == null) { tx.setText(want); return; }
        if (prev73.equals(want)) return;
        tx.setText(want);
        if (tx.getVisibility() == android.view.View.VISIBLE && tx.getAlpha() >= 0.999f) Fx.fadeIn(tx, 250);
    }

    private void syncSettingsStrip() {
        android.view.View strip = findViewById(R.id.nowStrip);
        if (strip == null) return;
        boolean night = Prefs.isNight(this);
        // v16.61 (slice 2923, D4): Settings' night ink answers
        // warm white #FFF6E0, not pure white -- Main/Talks/
        // Downloaded went warm in D1-D3, and cold white sat
        // beside the warm cream muted and gold on the
        // dark-brown night surfaces. Same swap at the refresh
        // ink below; day ink #3B2314 untouched.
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
            // v4.64: continue-listening strip for a dead session —
            // Settings was the last mini-player surface without
            // one (Main v4.60/v4.63, Talks v4.61, library v4.62):
            // after a reboot or system kill it showed no strip at
            // all even though a saved spot (>5s, the same
            // threshold pause() saves by) was waiting. Same
            // validation, presentation and guards as Main's
            // strips, verbatim: Room kind needs name/title/page
            // plus a lastPosUrl match (direct, or the file name
            // via dlMap); library kind needs an existing file
            // plus a path match (direct, or the Room URL via the
            // dlMap reverse lookup). An explicit stop already
            // clears the spot (v1.57), so a stopped talk never
            // shows here. No new view: Next hidden (advancing
            // needs a live track), progress empty (no duration
            // survives a dead session). Tap routes: Room via the
            // existing autoUrl path, library via autoPlayPath
            // (v4.63 mechanism, added to the tap above).
            settingsResumeStripMode = false;
            String rKind = sp.getString("lastKind", "");
            int rPos = sp.getInt("lastPos", 0);
            String rSavedUrl = sp.getString("lastPosUrl", "");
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
                            || Fx.stripInProgressDlFilenames(SettingsActivity.this, sp).contains(new java.io.File(lPath).getName()))) {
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
                    syncSettingsStripPhoto(null);
                    resumeStripTitle73 = null;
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
                        // v14.82 (slice 1740): the Settings twin of the
                        // Room v14.78 / Talks v14.79 / Downloaded v14.80 /
                        // AudioService v14.81 fix — the dlMap key may still
                        // be a legacy http URL (a pre-v13.67 download; the
                        // v13.66 migration does NOT migrate dlMap keys)
                        // while favTalks holds canonical https, so the raw
                        // read dropped the resume strip's ★ for a
                        // favourited offline talk. Compare the canonical
                        // form.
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
                int lDur = Fx.stripResumeDuration(SettingsActivity.this, sp, rSavedUrl, lPath);
                String lClock = Fx.stripClockSuffix(rPos, lDur, Prefs.stripClockRemaining(SettingsActivity.this));
                String lClockTxt = lClock.length() > 0 ? lClock : " · " + lTime;
                // v8.52: Main's v7.94 resume mark, mirrored — the proven file is offline, like Main's lib branch.
                // v16.55 (slice 2863, D4): both resume branches
                // name the mode the live strip names (2825) --
                // Fx.modeSuffix2822 appended after the listened
                // tick, empty at defaults, so a dead-session
                // strip no longer hides a non-default mode.
                // State text only; no strip button returns.
                String want73 = "↺ " + lTitle + (lFav ? " ★" : "") + (Fx.stripInProgressDlFilenames(SettingsActivity.this, sp).contains(new java.io.File(lPath).getName()) ? " ⏳" : " ⬇") + (lListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(SettingsActivity.this, sp) + Fx.resumeWaitSuffix2872(SettingsActivity.this, sp, true) + Fx.modeSuffix2822(SettingsActivity.this);
                meltResumeStripTitle73(tx, want73);
                // v5.46: a dead library strip names its recorded
                // sayadaw like the live strip since v5.45, in the
                // Room strip's "name · mm:ss မှ ဆက်နားထောင်ရန်"
                // shape; an unrecorded download keeps today's
                // generic line, never a guessed name.
                String libSd = Fx.stripLibSayadaw(SettingsActivity.this, sp);
                if (sb != null) sb.setText(libSd != null ? libSd + Fx.stripQueuePosSuffix(sp, rKind) + lClockTxt + Lang.t(SettingsActivity.this, "resume_from") : Lang.t(SettingsActivity.this, "downloaded_talk") + Fx.stripQueuePosSuffix(sp, rKind) + lClockTxt + Lang.t(SettingsActivity.this, "resume_from"));
                if (tg != null) tg.setText("▶");
                if (nx != null) Fx.crossfadeStripBtn(nx, false);
                // v7.36: Previous hides with Next in resume mode —
                // stepping back needs a live track exactly like
                // advancing does (Main v7.31, library v7.35).
                // Settings was the last strip whose sync never
                // hid ⏮, so a ↺ strip here openly showed it.
                android.view.View pvPrev0 = findViewById(R.id.nowStripPrev);
                if (pvPrev0 != null) Fx.crossfadeStripBtn(pvPrev0, false);
                android.widget.ProgressBar lPb = findViewById(R.id.nowStripProgress);
                if (lPb != null) Fx.stripResumeProgress(lPb, rPos, lDur);
                settingsResumeStripMode = true;
                syncSettingsStripPhoto(libSd);
                Fx.showStrip(strip);
                return;
            }
            String rName = sp.getString("lastName", "");
            String rTitle = sp.getString("lastTitle", "");
            String rPage = sp.getString("lastPage", "");
            String rUrl = sp.getString("lastUrl", "");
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
            if (!"room".equals(rKind) || rName.length() == 0 || rTitle.length() == 0
                    || rPage.length() == 0 || rPos <= 5000 || !rMatch) {
                syncSettingsStripPhoto(null);
                resumeStripTitle73 = null;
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
            int rDur = Fx.stripResumeDuration(SettingsActivity.this, sp, rUrl, null);
            String rClock = Fx.stripClockSuffix(rPos, rDur, Prefs.stripClockRemaining(SettingsActivity.this));
            // v8.52: Main's v7.94 resume download mark, mirrored — a ↺ strip here never said whether resuming streams or plays offline.
            String want73 = "↺ " + rTitle + (rFav ? " ★" : "") + Fx.stripResumeDownloadMark(SettingsActivity.this, sp, rUrl) + (rListened ? " ✓" : "") + Fx.bookmarkPlaylistSuffix3262(SettingsActivity.this, sp) + Fx.resumeWaitSuffix2872(SettingsActivity.this, sp, false) + Fx.modeSuffix2822(SettingsActivity.this);
            meltResumeStripTitle73(tx, want73);
            if (sb != null) sb.setText(rName + Fx.stripQueuePosSuffix(sp, rKind) + (rClock.length() > 0 ? rClock : " · " + rTime) + Lang.t(SettingsActivity.this, "resume_from"));
            if (tg != null) tg.setText("▶");
            if (nx != null) Fx.crossfadeStripBtn(nx, false);
            // v7.36: same Previous hide as the library resume
            // branch above — a ↺ strip never shows ⏮.
            android.view.View pvPrev0 = findViewById(R.id.nowStripPrev);
            if (pvPrev0 != null) Fx.crossfadeStripBtn(pvPrev0, false);
            android.widget.ProgressBar rPb = findViewById(R.id.nowStripProgress);
            if (rPb != null) Fx.stripResumeProgress(rPb, rPos, rDur);
            settingsResumeStripMode = true;
            syncSettingsStripPhoto(rName);
            Fx.showStrip(strip);
            return;
        }
        settingsResumeStripMode = false;
        resumeStripTitle73 = null; // v14.73: live branch owns tx via fadeStripText from here
        // v15.26 (slice 1792): the strip Next/Prev buttons melt in/out instead of popping on the resume <-> live mode flip — both buttons ride Fx.crossfadeStripBtn from here (the two resume branches above hide through the same helper); the toggle glyph + title stay instant per v14.16. Settings is the last reachable strip to melt: Main (v14.70) / Talks (v14.71) / Library (v14.72) melt their titles and the Main/Talks/Library transport pair melts since slice 1791 — the Settings pair still swapped in one frame on the 1s tick sync, while the ↺ title melts in beside them (v14.73).
        if (nx != null) Fx.crossfadeStripBtn(nx, true);
        // v7.36: Previous returns with Next on a live session
        // (Main v7.31, library v7.35 mirrors).
        android.view.View pvPrev0 = findViewById(R.id.nowStripPrev);
        if (pvPrev0 != null) Fx.crossfadeStripBtn(pvPrev0, true);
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
                : (AudioService.liveBuffering ? Lang.t(SettingsActivity.this, "notif_state_buffering") + " " : "");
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
                String libSd = Fx.stripLibSayadaw(SettingsActivity.this, sp);
                subText = libSd != null ? libSd : Lang.t(SettingsActivity.this, "downloaded_talk");
            }
        }
        if (text == null) { syncSettingsStripPhoto(null); Fx.hideStrip(strip); return; }
        try {
            java.util.Set<String> ft = sp.getStringSet("favTalks", null);
            if (ft != null) {
                boolean stripFav = false;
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
                        // v14.82 (slice 1740): the Settings twin of the
                        // Room v14.78 / Talks v14.79 / Downloaded v14.80 /
                        // AudioService v14.81 fix — the dlMap key may still
                        // be a legacy http URL (a pre-v13.67 download; the
                        // v13.66 migration does NOT migrate dlMap keys)
                        // while favTalks holds canonical https, so the raw
                        // read dropped the live strip's ★ for a
                        // favourited offline talk. Compare the canonical
                        // form.
                        if (nClaim49 == 1 && onlyClaim49 != null && ft.contains(SiteHttp.identityUrl(onlyClaim49))) stripFav = true;
                    }
                }
                if (stripFav) text += " ★";
            }
        } catch (Exception ignored) {}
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
            String dlMarkLive = Fx.stripResumeDownloadMark(SettingsActivity.this, sp, sp.getString("lastUrl", ""));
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
        text += Fx.stripListenedTick(SettingsActivity.this, sp);
        text += Fx.bookmarkPlaylistSuffix3262(SettingsActivity.this, sp); // v17.17 (slice 3262, D1): strip bookmark/playlist counts after the tick, before sleep -- the structural melt carries a count flip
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
                    ? " 😴 " + Lang.t(SettingsActivity.this, "sleep_end")
                    : " 😴 ⏸ " + Lang.t(SettingsActivity.this, "sleep_end");
            else if (sr > 0) text += AudioService.livePlaying
                    ? " 😴 " + AudioService.sleepClock(sr)
                    : " 😴 ⏸ " + AudioService.sleepClock(sr);
            else text += " 😴";
        }
        // v5.68: the Settings strip names downloads in progress
        // (" ⏳ N") — the mirror of Main's v4.27 strip suffix and
        // the Talks/library v5.67 mirrors, completing strip
        // parity: Settings was the last strip without it. A
        // listener tuning settings mid-talk saw only ★/😴/◈
        // here while a download ran, even though the Downloaded
        // button and footer below already count ⏳ — the strip
        // is what the eye lands on first, and it is the surface
        // with the Next button, so the pending cue belongs on
        // it too. Same app-scoped rule as Main (Dhamma
        // destination or a dlMap source URL), same order
        // (★/😴/⏳/◈), same 1s tick refresh; zero adds nothing,
        // resume mode returns above, no new view. Suffix only.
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
        // v4.68: the Settings strip reads the hand queue — the
        // mirror of Main's v4.67 strip suffix, completing strip
        // parity (Main v4.67, Talks + library this run). Same
        // counting rule as Main, so every strip agrees: Room
        // sessions count this sayadaw's saved queue
        // (Prefs.savedQueue, the store the Room restores from),
        // library sessions count saved queue paths that still
        // exist as files. Suffix only, no new view; the 1s tick
        // re-reads it. Resume mode is untouched (it returns
        // above, Next hidden there); zero/empty adds nothing.
        try {
            // v5.80: the strip's ◈ count skips the talk now playing —
            // the plain card's v5.43 waiting count already does, but
            // the strips counted the raw saved queue, so a playing
            // talk still saved (a service-restart play that never
            // passed the Room/library pop) read as one waiting on
            // every strip and zero on the card. Room skips lastUrl,
            // library skips lastLibPath — prefs the strip already
            // reads, so no new read and no tick cost. The ◈
            // suffix's visibility rule (saved queue non-empty,
            // v4.77) is untouched; an all-playing queue still
            // toasts empty on open, as today.
            String curUrl = sp.getString("lastUrl", "");
            String curLib = sp.getString("lastLibPath", "");
            int qN = 0;
            if ("room".equals(kind)) {
                String saved = Prefs.savedQueue(SettingsActivity.this,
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
                String saved = Prefs.savedQueueLib(SettingsActivity.this);
                if (saved.length() > 0) {
                    for (String line : saved.split("\n"))
                        if (line.trim().length() > 0
                                && new java.io.File(line.trim()).isFile()
                                && !line.trim().equals(curLib)) qN++;
                }
            }
            if (qN > 0) text += " · ◈ " + qN;
        } catch (Exception ignored) {}
        if (AudioService.liveEnded) text += " · " + Lang.t(SettingsActivity.this, "notif_state_ended");
        // v16.51 (slice 2825, D4): the strip title gains the speed + repeat/shuffle suffix -- Fx.modeSuffix2822, the D1 widget helper with the notification card's v5.40/v5.41 composition (" · 1.5x · 🔂 🔀"), empty at defaults so a default strip reads exactly as before. State text on the existing title, not a button: the banned strip Speed/Repeat/Shuffle buttons stay out, no new view, no new Lang key. Appended after the liveEnded suffix on the strip's own 1s tick, so a mode change shows within a second on all four strips.
        text += Fx.modeSuffix2822(SettingsActivity.this);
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
        if (subText != null) subText += Fx.stripQueuePosSuffix(sp, kind) + Fx.stripClockSuffixForStrip(pb, AudioService.livePositionMs, AudioService.liveDurationMs, Prefs.stripClockRemaining(SettingsActivity.this)) + Fx.sleepEndOfTalkSuffix2804(SettingsActivity.this);
        if (sb != null && subText != null) Fx.fadeStripText(sb, subText, stripTalkId);
        Fx.syncStripProgress(pb); // v7.93: skips while a mini-seek drag is in flight
        if (tg != null) Fx.flipStripGlyph(tg, AudioService.livePlaying);
        // v6.03: live strip's portrait — Room names lastName, library
        // names its recorded sayadaw (Fx.stripLibSayadaw, null when
        // unrecorded); both resolve through syncSettingsStripPhoto's
        // catalog-map lookup, never a guessed face.
        syncSettingsStripPhoto("room".equals(kind) ? sp.getString("lastName", "")
                : ("lib".equals(kind) ? Fx.stripLibSayadaw(SettingsActivity.this, sp) : null));
        Fx.showStrip(strip);
    }

    private void startSettingsStripTick() {
        stopSettingsStripTick();
        stripTick = new Runnable() {
            @Override public void run() {
                if (stripTick == null) return;
                // v14.03: re-post in finally — a throw inside syncSettingsStrip
                // (or the button refreshes below) used to kill the 1s tick
                // outright, freezing strip title/clock/progress/glyph plus
                // the download/data-saver/blocked marks until the next
                // onPause/onResume cycle. Main got the same guard in v11.78
                // and Talks in v11.76; Settings was the last strip without
                // it (the 2026-11-06 strip audit's Slice B claimed all four
                // ticks shared the guard — true only for Main + Talks).
                // The null guard keeps a tick stopped mid-run from
                // resurrecting, Main's shape.
                try {
                    syncSettingsStrip();
                    refreshDownloadedButton53(true); // v7.53: button counts follow the strip tick; v14.94: the tick owns the label melt
                    refreshDataSaverButton54(); // v7.54: network note follows the strip tick
                    refreshAutoDlNote79(); // v13.80: check-now result lands on the note live
                    refreshBlockedChannelMark88(); // v11.88: ⚠ mark follows the strip tick
                } finally {
                    if (stripTick != null) stripHandler.postDelayed(this, 1000);
                }
            }
        };
        stripHandler.post(stripTick);
    }

    private void stopSettingsStripTick() {
        if (stripTick != null) {
            stripHandler.removeCallbacks(stripTick);
            stripTick = null;
        }
    }

    // v4.12: live sleep countdown (see fields above). The tick only
    // ever rewrites the existing sleep button's text: a running
    // timer reads "အိပ်ချိန်: 30 မိနစ် · −12:34", a set-but-idle
    // timer falls back to refresh()'s plain text (read fresh from
    // Prefs, so a choice tap made here is never overwritten with a
    // stale value). A 5s tick, not 1s — a countdown to the second
    // would rewrite the button five times as often for no benefit,
    // and the Room's own clock already ticks finely. No new view,
    // no new setting, and the Theme/Speed cards stay gone.
    private void startSleepWatch() {
        stopSleepWatch();
        try {
            sleepWatchConn = new android.content.ServiceConnection() {
                @Override public void onServiceConnected(android.content.ComponentName n,
                        android.os.IBinder b) {
                    try { sleepWatchService = ((AudioService.LocalBinder) b).getService(); }
                    catch (Exception ignored) { sleepWatchService = null; }
                    sleepWatchBound = true;
                    sleepWatchBindPending = false;
                    updateSleepCountdown();
                }
                @Override public void onServiceDisconnected(android.content.ComponentName n) {
                    sleepWatchService = null;
                    sleepWatchBound = false;
                    sleepWatchBindPending = false;
                }
            };
            sleepWatchBindPending = bindService(new Intent(this, AudioService.class), sleepWatchConn, 0);
        } catch (Exception ignored) {}
        sleepWatchTick = new Runnable() {
            @Override public void run() {
                if (sleepWatchTick == null) return;
                updateSleepCountdown();
                sleepWatchHandler.postDelayed(this, 5000);
            }
        };
        sleepWatchHandler.postDelayed(sleepWatchTick, 5000);
    }

    private void stopSleepWatch() {
        if (sleepWatchTick != null) {
            sleepWatchHandler.removeCallbacks(sleepWatchTick);
            sleepWatchTick = null;
        }
        // v11.72: bound OR pending -- unbinding a not-yet-connected
        // connection is legal and cancels its delivery, so a bind
        // still in flight at onPause can never complete onto this
        // dead activity and leak (see the field note above).
        if ((sleepWatchBound || sleepWatchBindPending) && sleepWatchConn != null) {
            try { unbindService(sleepWatchConn); } catch (Exception ignored) {}
        }
        sleepWatchBound = false;
        sleepWatchBindPending = false;
        sleepWatchService = null;
        sleepWatchConn = null;
    }

    // v14.65 (slice 1722): the sleep value's structural skeleton —
    // the live countdown clock is stripped, the armed / suspended
    // marker kept, so a pure seconds tick reads equal and only a
    // real state change arms the melt: timer armed, fired, paused
    // (suspended), resumed, end-of-talk armed, minutes re-picked.
    // Same idiom as the drawer header (v14.58) and the library
    // footer (v14.59): the clock itself (" · −M:SS" / " · −⏸ M:SS")
    // is live text and never melts, the marker is the structure.
    // Null-safe, returns "".
    private static String stripSleepValueLive65(String s) {
        if (s == null) return "";
        String t = s.replaceAll(" · −⏸ [0-9:]+$", " · −⏸");
        t = t.replaceAll(" · −[0-9:]+( · [0-9]{2}:[0-9]{2})?$", " · −"); // v16.47 (slice 2786, D1): strip the end clock with the countdown, so a minute boundary is a pure tick and never melts the value
        return t.replaceAll(" · [0-9]{2}:[0-9]{2}$", ""); // v16.52 (slice 2832, D1): the end-of-talk finish-by clock is live text too -- strip it so its minute flip is a pure tick, never a melt (the 2786 rule)
    }

    private void updateSleepCountdown() {
        try {
            if (btnSleep == null) return;
            long susp = sleepWatchService != null ? sleepWatchService.getSleepSuspendedMs() : 0;
            long rem = sleepWatchService != null ? sleepWatchService.getSleepRemainingMs() : 0;
            int sl = Prefs.sleepMinutes(this);
            String want;
            // v4.82: the one-shot has no countdown to show — the
            // button names it instead of the minute pref.
            if (sleepWatchService != null && sleepWatchService.isSleepEndOfTalk()) {
                // v16.52 (slice 2832, D1): the armed one-shot names
                // its finish-by clock -- the pickers' end-of-talk
                // rows have since v16.49 and the Room clock since
                // v16.51, but this value stayed plain. The helper
                // self-gates (paused / no-track -> ""), so a
                // suspended one-shot keeps the plain label. No new
                // Lang key.
                want = Lang.t(this, "sleep_end") + Fx.sleepEndOfTalkSuffix2804(this);
            } else if (rem > 0 && sl > 0) {
                // v11.88: same clock as the strip (AudioService.sleepClock) — the manual
                // M:SS format read "60:00" at the instant a 60-minute timer was armed
                // while the strip read "1:00:00" for the same timer (H:MM:SS at ≥3600s).
                want = sl + Lang.t(this, "sleep_min")
                        + " · −" + AudioService.sleepClock(rem) + Fx.sleepEndClockSuffix2786(rem); // v16.47 (slice 2786, D1): the armed timer names its end clock beside the countdown; running branch only -- the suspended remainder below has no honest wall time
            } else if (susp > 0 && sl > 0) {
                // v13.49 (F1): while the talk is paused the timer is suspended,
                // not running — getSleepRemainingMs() reads 0 and the button used
                // to drop to the plain setting while the strip on this same screen
                // and the Room kept showing the frozen remainder. Same guard as
                // the Room (susp > 0 && sl > 0) so a remainder orphaned by a
                // turned-off setting never shows as live; same clock shape, with
                // the strip's pause prefix marking it paused.
                want = sl + Lang.t(this, "sleep_min")
                        + " · −⏸ " + AudioService.sleepClock(susp);
            } else {
                want = sl == 0 ? Lang.t(this, "off") : sl + Lang.t(this, "sleep_min");
            }
            // v14.65 (slice 1722): melt the value on a structural
            // change only — the 5s tick rewrites the countdown every
            // pass, so a raw setText snapped "−24:59" -> "−24:54"
            // in plain sight; the stripped skeletons compare equal
            // across a pure tick, so the text still swaps instantly
            // there (the Room line's v14.34 rhythm, the v14.58 /
            // v14.59 missed-melt rule), and only an armed / fired /
            // suspended / end-of-talk / re-picked change melts, 250ms
            // via Fx.fadeIn. Gated on visible + settled: a melt in
            // flight from the previous tick is never restarted from 0
            // (Fx.fadeIn flows from the current alpha, v3.52, but a
            // second structural change inside 250ms is near-impossible
            // on a 5s tick — a skipped melt is a missed melt, never a
            // shimmer). The pick path's refresh() (~line 3125) stays
            // untouched: it runs inside Fx.themeDip, which owns that
            // moment's motion. Visual only; branches, guards and the
            // clock shape are untouched.
            String cur = btnSleep.getText() == null ? "" : btnSleep.getText().toString();
            boolean settled = btnSleep.getAlpha() >= 0.999f;
            btnSleep.setText(want);
            if (!want.equals(cur) && btnSleep.getVisibility() == android.view.View.VISIBLE
                    && settled && !stripSleepValueLive65(want).equals(stripSleepValueLive65(cur)))
                Fx.fadeIn(btnSleep, 250);
        } catch (Exception ignored) {}
    }

    // v1.94: system Back faded nowhere on this screen either — the
    // on-screen Back button has faded since v1.77, but the system
    // Back cut with no transition. Same soft fade as Talks/Room.
    @Override
    public void onBackPressed() {
        super.onBackPressed();
        overridePendingTransition(R.anim.nav_in, R.anim.nav_out);
    }

    // v1.91: push a Settings change to a talk already playing in
    // the background at once (speed, sleep, notification card) —
    // it used to wait for a Room/Library return. bindService with
    // flag 0 never starts the service: it fails at once when
    // nothing is playing, and only then is there nothing to sync.
    // v11.88: the connection is tracked in syncLiveConns88 (see the field note) and
    // swept in onDestroy — the old fire-and-forget shape unbound only inside
    // onServiceConnected, so a callback that never fired left the connection
    // registered with nothing able to unbind it.
    private void syncLiveService() {
        try {
            final android.content.ServiceConnection conn88 = new android.content.ServiceConnection() {
                @Override public void onServiceConnected(android.content.ComponentName n,
                        android.os.IBinder b) {
                    try {
                        AudioService s = ((AudioService.LocalBinder) b).getService();
                        if (s != null) { s.syncSettingsFromPrefs(); s.refreshNotification(); }
                    } catch (Exception ignored) {}
                    try { SettingsActivity.this.unbindService(this); }
                    catch (Exception ignored) {}
                    syncLiveConns88.remove(this);
                }
                @Override public void onServiceDisconnected(android.content.ComponentName n) {}
            };
            if (bindService(new Intent(this, AudioService.class), conn88, 0)) syncLiveConns88.add(conn88);
        } catch (Exception ignored) {}
    }

    // v11.88: no bind, no silent path — the live-track question is answered from the
    // service's own liveHasTrack mirror (v10.40), which is equivalent to hasTrack():
    // currentTitle is assigned only in play() alongside liveHasTrack = true and
    // cleared only in stop() alongside liveHasTrack = false (AudioService:869-870,
    // 3607-3609; onDestroy clears the mirror too, :4956). The old bind deferred the
    // clear to onServiceConnected with no timeout and no fallback, so a service death
    // in that window silently swallowed a confirmed clear — no clear, no toast, no
    // error, while every other outcome in this method toasts. Now the clear always
    // runs synchronously and always toasts, exactly like the bind-failed path did.
    private void clearHistoryWithLiveGuard() {
        doClearHistory(AudioService.liveHasTrack);
    }

    private void doClearHistory(boolean keepLiveAnchors) {
        android.content.SharedPreferences.Editor e =
                getSharedPreferences("dhamma", MODE_PRIVATE).edit().remove("history");
        // v8.33: per-talk resume spots clear in BOTH branches now.
        // The v1.91 live guard kept last* anchors (right: Mp3 Player
        // nav + notification tap still need them while a talk plays),
        // but talkPosMap sat inside the !keep block, so clearing
        // history while any talk played left EVERY half-heard talk's
        // spot behind — the dialog promises "recent listens and
        // resume history will be removed", yet the result depended
        // on whether something happened to be playing. The live talk
        // itself is safe: its resume rides the kept global lastPos /
        // lastPosUrl (every resume path — Room savedPosFor, library
        // savedPosForFile, service savedSeekFor — checks the global
        // spot first), and the service rewrites its per-talk entry
        // on the next 15s checkpoint / pause / seek while it still
        // plays, so clearing the map cannot strand the playing talk.
        // Only the other talks' spots go, which is what was asked.
        e.remove("talkPosMap");
        e.remove("forwardHistoryRaw").remove("hiddenTrail");
        // v14.04 (L7, sixth pass slice 3): the same class, stats side —
        // a Settings clear erased history / resume spots / trails but
        // left "listenStats66" behind, while the History screen's own
        // clear path (HistoryActivity.confirmClear) calls
        // Prefs.statsClear — so after a clear the total hours / day
        // streak / most-listened sayadaw / recent rows still counted
        // exactly the listens just erased, and statsRecent still
        // listed erased talks. One removal in this same editor, both
        // branches like the keys above: the live talk's stats ride
        // Prefs.statsAdd's read-modify-write (AudioService
        // flushListenStats re-reads the store on every 60-banked-
        // second flush and on pause/stop/end/destroy), so a mid-play
        // clear keeps only what the live talk banks after it — the
        // flush lands the banked seconds on the fresh store and
        // nothing pre-clear resurrects, same reasoning as talkPosMap
        // (v8.33). The literal mirrors Prefs.STATS_KEY; sim1472 pins
        // the two equal.
        e.remove("listenStats66");
        // v8.35: the same class, library side — libPrevTrail /
        // libTrailNext are the downloaded library's heard-history
        // stacks (AudioService.noteLibTrail11 calls them "the shelf
        // mirror of the Room's hiddenTrail"): every background
        // auto-advance appends the ended file and names the started
        // file, and DownloadedActivity's Previous walks that chain
        // while the sounding file still equals libTrailNext. Clear
        // history left both keys behind, so after a clear the
        // library's Previous still stepped through exactly the
        // listens just erased, and a later auto-advance stacked
        // fresh entries on the stale prefix (the v8.13 stacking
        // failure, now via a clear instead of a manual pick).
        // Both go in BOTH branches, like forwardHistoryRaw /
        // hiddenTrail: the live talk's resume still rides the kept
        // global anchors (lastLibPath etc. while playing, v8.33),
        // and a cleared trail only makes Previous fall back to
        // shelf order (consumeLibTrailPrev returns null on an
        // empty trail) — graceful, never a crash, and a fresh
        // advance after the clear starts a clean chain.
        // v11.21: the redo stack is history too — v8.35 cleared
        // libPrevTrail/libTrailNext but missed libRedoTrail (it
        // did not exist until v11.17), so a clear left the
        // back-step stack behind: a later fresh advance +
        // back-step stacked new entries on the stale prefix
        // (the v8.13 failure via a clear), and repeated Next
        // walked past the fresh redo entries into pre-clear
        // erased listens. The library reads the stack from
        // prefs on every use, so removing the key here fully
        // closes it, in both branches like the other two keys.
        e.remove("libPrevTrail").remove("libTrailNext").remove("libRedoTrail");
        // v8.36: bump the history-clear generation in BOTH branches,
        // so a Room sitting in the back stack can tell on return
        // that its in-memory stacks predate the clear (see
        // RoomActivity seenHistoryClearGen36): the persisted keys
        // above already clear, but a back-stack Room's prevHistory
        // (in-memory only, no persisted copy) and forwardHistory
        // (persisted copy cleared, in-memory copy untouched until
        // the next Next/Prev tap reconciles it) both survived a
        // clear until now, so Previous after a clear still stepped
        // through erased listens and the next-talk preview still
        // named an erased forward entry. A generation, not a
        // consume-once flag, so every back-stack Room sees it
        // independently and a fresh Room observes the current
        // generation as its baseline. The live talk's resume
        // still rides the kept global anchors, exactly as for the
        // keys above.
        long clearGen36 = getSharedPreferences("dhamma", MODE_PRIVATE)
                .getLong("historyClearGen", 0);
        e.putLong("historyClearGen", clearGen36 + 1);
        // v8.34: the same class, one layer further out — the persisted
        // play-history stacks survived a clear. forwardHistoryRaw is
        // the Room's redo (Next) stack, written on every mutation and
        // consulted by the background advance (v8.27) and adopted on
        // return by reconcileForwardAfterBackground27 (an empty copy
        // is a subsequence of any stack, so a cleared copy empties
        // a live Room's forward stack on its next return too);
        // hiddenTrail is the service's background-advance chain,
        // drained into prevHistory on return (v8.08). Clearing
        // history without them left Previous/Next stepping through
        // exactly the listens the user just erased, and a background
        // advance could still replay a cleared forward entry. Both
        // go in BOTH branches, like talkPosMap: the live talk's own
        // resume still rides the kept global anchors (v8.33), and
        // its in-memory stacks in an already-open Room die with
        // that Room — only the durable copies are cleared here.
        // Deliberately untouched: playList57/playIndex57 (the live
        // session's playlist for auto-advance, not history —
        // clearing it would break the playing session's next talk),
        // queue_* (a hand-built queue is not history), playedTalks
        // (its own clear button), dlMap/dlQueued (downloads stay,
        // per the dialog).
        if (!keepLiveAnchors) {
            e.remove("lastUrl").remove("lastTitle")
             .remove("lastName").remove("lastGroup")
             .remove("lastPage").remove("lastPhoto")
             .remove("lastPosUrl").remove("lastPos")
             // v1.93: the library-session anchors too, or "clear
             // everything" still left Mp3 Player nav opening the
             // library for a session the user just erased.
             .remove("lastKind").remove("lastLibPath").remove("lastLibTitle");
        }
        e.apply();
        android.widget.Toast.makeText(SettingsActivity.this,
                keepLiveAnchors
                        ? Lang.t(SettingsActivity.this, "toast_hist_live")
                        : Lang.t(SettingsActivity.this, "toast_hist"),
                android.widget.Toast.LENGTH_SHORT).show();
        refreshStatsSection2292(); // v16.04 (slice 2292): the clear wipes listenStats66 but never calls refresh() — without this the section would keep the pre-clear totals until the next return
    }

    private void setLabelText(int id, String key) {
        TextView v = findViewById(id);
        if (v != null) v.setText(Lang.t(this, key));
    }

    private void setBtnText(int id, String key) {
        // v12.94: TextView, not Button — the reset/team/policy/downloaded
        // rows are plain labels now (Button would throw ClassCastException).
        android.widget.TextView b = findViewById(id);
        if (b != null) b.setText(Lang.t(this, key));
    }

    // v4.13: live network note for the data-saver button (see
    // refresh()). ACCESS_NETWORK_STATE is already in the manifest
    // (v1.58); getActiveNetworkInfo is deprecated on newer APIs
    // but still returns the live type here, and any failure just
    // yields a blank note, never a wrong one.
    private String dataSaverNetworkNote() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm != null ? cm.getActiveNetworkInfo() : null;
            if (ni == null || !ni.isConnected()) return "";
            if (ni.getType() == android.net.ConnectivityManager.TYPE_WIFI) return " · Wi-Fi";
            if (ni.getType() == android.net.ConnectivityManager.TYPE_VPN) {
                // v10.80: last VPN-blind Wi-Fi site (v10.78/79 fixed the
                // three gating copies only). A VPN active network hides
                // the underlying Wi-Fi from this legacy-type read, so
                // the note went blank on VPN-on-Wi-Fi while the gates
                // correctly treated it as Wi-Fi. Same rule as v10.79:
                // only a CONNECTED TYPE_WIFI network counts, so a merely
                // tracked Wi-Fi object cannot fake the note; no connected
                // Wi-Fi falls through to the mobile suffix (v12.09),
                // never a wrong claim.
                try {
                    for (android.net.Network n : cm.getAllNetworks()) {
                        android.net.NetworkInfo ni2 = cm.getNetworkInfo(n);
                        if (ni2 != null && ni2.isConnected()
                                && ni2.getType() == android.net.ConnectivityManager.TYPE_WIFI)
                            return " · Wi-Fi";
                    }
                } catch (Exception ignored) {}
                // v12.09: a VPN with no connected Wi-Fi underneath is gated as mobile, so
                // the note says mobile instead of going blank (same for the fallthrough
                // below); only a missing/disconnected network still reads blank.
                return Lang.t(SettingsActivity.this, "net_mobile_suffix");
            }
            if (ni.getType() == android.net.ConnectivityManager.TYPE_MOBILE) return Lang.t(SettingsActivity.this, "net_mobile_suffix");
        } catch (Exception ignored) {}
        // v12.09: any other connected transport (Ethernet, ...) is gated as mobile too.
        return Lang.t(SettingsActivity.this, "net_mobile_suffix");
    }

    // v7.53: the downloaded-library button's live counts, extracted
    // verbatim from refresh()'s v4.24 file count ("... (N)") and v4.27
    // in-progress count ("... \u23f3 N") so the 1s strip tick can
    // refresh it too: refresh() runs only on create/return/choice
    // taps, while a bulk download started elsewhere can land while
    // Settings sits foreground (the shade never pauses it, so no
    // return-refresh fires) -- the strip's own \u23f3 suffix already
    // followed within a second (v5.68) while the button below kept
    // the old "(N) \u00b7 \u23f3 M" until the next return, the same
    // split the v7.50 library footer and v7.51 chooser header fixed
    // on their screens. The label is rebuilt from the base Lang
    // text every call, so suffixes never stack, and the text is
    // only written when it actually changed, so steady ticks never
    // touch the button (and never disturb the sleep countdown text
    // refresh() would clobber -- that is why the whole refresh()
    // is NOT put on the tick). Same app-scoped rules as before:
    // .mp3 files in Downloads/Dhamma, in-progress = Dhamma/
    // destination or a dlMap source URL; other apps never count.
    // v16.04 (slice 2292): Settings stats section — the three History
    // stats (total time, day streak, most-listened sayadaw) on the
    // reachable Settings screen; the History screen carrying them has
    // no entry point. Same readers as History.refresh() (the three
    // public Prefs readers, one store read per reader — the History
    // shape), same labels (hs_total_label / hs_streak_label /
    // hs_top_label, no new Lang key), same gold values (0xFFC9A227)
    // and the same "—" empty top sayadaw, with its time as the muted
    // note under it (the History topSub idiom). The section title
    // reuses hs_title (the History screen's own title, 12 languages)
    // — no new key. Values are set plainly, never melted (the v14.16
    // settled decision: values, not appearance changes). Called from
    // refresh() (fresh open, every onResume, every choice tap) and
    // from the clear path, so a clear reads empty at once instead of
    // waiting for a return.
    private String statsNum2292(long n) {
        String s = Long.toString(n);
        return Lang.index(this) == 0 ? Prefs.statsDigitsPure(s) : s;
    }

    private String statsFmtDur2292(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return statsNum2292(h) + " " + Lang.t(this, "hs_hour")
                + " " + statsNum2292(m) + " " + Lang.t(this, "hs_min");
        if (m > 0) return statsNum2292(m) + " " + Lang.t(this, "hs_min");
        return statsNum2292(s) + " " + Lang.t(this, "hs_sec");
    }

    private void refreshStatsSection2292() {
        long total2292 = Prefs.statsTotal(this);
        int streak2292 = Prefs.statsStreak(this);
        String[] top2292 = Prefs.statsTopSayadaw(this);
        int fs2292 = Prefs.fontSize(this);
        float btn2292 = fs2292 == 0 ? 14 : (fs2292 == 1 ? 16 : 18);
        float note2292 = fs2292 == 0 ? 12 : (fs2292 == 1 ? 13 : 16);
        TextView tl2292 = findViewById(R.id.lblStatsTotal);
        if (tl2292 != null) tl2292.setText(Lang.t(this, "hs_total_label"));
        TextView tv2292 = findViewById(R.id.statsTotalValue);
        if (tv2292 != null) {
            tv2292.setText(statsFmtDur2292(total2292));
            tv2292.setTextColor(Color.parseColor("#C9A227"));
            tv2292.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        TextView sl2292 = findViewById(R.id.lblStatsStreak);
        if (sl2292 != null) sl2292.setText(Lang.t(this, "hs_streak_label"));
        TextView sv2292 = findViewById(R.id.statsStreakValue);
        if (sv2292 != null) {
            sv2292.setText(statsNum2292(streak2292) + " " + Lang.t(this, "hs_days"));
            sv2292.setTextColor(Color.parseColor("#C9A227"));
            sv2292.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v16.16 (slice 2440, D2): "Longest streak" — the record
        // behind the current streak row above: the longest run of
        // consecutive qualifying days in the DAY store (the public
        // statsLongestStreak reader — no new tracking), formatted
        // with the section's own statsNum2292 + hs_days, the streak
        // row's own value shape; always shown, even at 0 (the
        // total/streak/today/heard rows show 0 the same way — a
        // record that vanished at 0 would make the row count
        // unstable across refreshes). The label is layout-static
        // Burmese (derived from shipped fragments, never hand-typed
        // — the D1 precedent): no Lang key carries "longest streak",
        // so no code sets lblStatsLongest. Rides the same
        // refreshStatsSection2292 funnel (fresh open, every onResume,
        // every choice tap, clear), so no new call site is needed.
        TextView lgV2440 = findViewById(R.id.statsLongestValue);
        if (lgV2440 != null) {
            lgV2440.setText(statsNum2292(Prefs.statsLongestStreak(this)) + " " + Lang.t(this, "hs_days"));
            lgV2440.setTextColor(Color.parseColor("#C9A227"));
            lgV2440.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v16.11 (slice 2358, C3): "listened today" — the fourth stat row:
        // today's seconds from the same per-day store the streak reads
        // (the public statsDaySeconds reader, no new tracking), formatted
        // with the section's own statsFmtDur2292; always shown, even at 0
        // (the total/streak rows show 0 the same way). Read through the
        // public reader — never the raw store directly.
        TextView tdL2358 = findViewById(R.id.lblStatsToday);
        if (tdL2358 != null) tdL2358.setText(Lang.t(this, "hs_today_label"));
        TextView tdV2358 = findViewById(R.id.statsTodayValue);
        if (tdV2358 != null) {
            tdV2358.setText(statsFmtDur2292(Prefs.statsDaySeconds(
                    this, Prefs.statsDayString())));
            tdV2358.setTextColor(Color.parseColor("#C9A227"));
            tdV2358.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v16.15 (slice 2428, D3): "Talks heard" — the fifth stat row:
        // the count of finished talks (playedTalks.size(), the public
        // statsPlayedCount reader — no new tracking), formatted with
        // the section's own statsNum2292; always shown, even at 0
        // (the total/streak/today rows show 0 the same way).
        TextView hdL2428 = findViewById(R.id.lblStatsHeard);
        if (hdL2428 != null) hdL2428.setText(Lang.t(this, "hs_heard_label"));
        TextView hdV2428 = findViewById(R.id.statsHeardValue);
        if (hdV2428 != null) {
            hdV2428.setText(statsNum2292(Prefs.statsPlayedCount(this)));
            hdV2428.setTextColor(Color.parseColor("#C9A227"));
            hdV2428.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v16.16 (slice 2441, D3): "Starred talks" — the
        // starred-count row: the count of starred talks
        // (favTalks.size(), the public statsStarredCount
        // reader — no new tracking), formatted with the
        // section's own statsNum2292, the Heard row's own
        // value shape (a bare count, no unit word); always
        // shown, even at 0 (the total/streak/today/heard rows
        // show 0 the same way — a count that vanished at 0
        // would make the row count unstable across refreshes).
        // The label is layout-static Burmese (derived from
        // shipped fragments, never hand-typed — the D1/D2
        // precedent): no Lang key carries "starred talks",
        // so no code sets lblStatsStarred. Rides the same
        // refreshStatsSection2292 funnel (fresh open, every
        // onResume, every choice tap, clear), so no new call
        // site is needed.
        TextView stV2441 = findViewById(R.id.statsStarredValue);
        if (stV2441 != null) {
            stV2441.setText(statsNum2292(Prefs.statsStarredCount(this)));
            stV2441.setTextColor(Color.parseColor("#C9A227"));
            stV2441.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v16.17 (slice 2454, D4): "Downloaded talks" — the
        // downloaded-count row: the count of .mp3 files in
        // Downloads/Dhamma (the public statsDownloadedCount
        // reader — the dlDirSignature population, no new
        // tracking), formatted with the section's own
        // statsNum2292, the Heard row's own value shape (a
        // bare count, no unit word); always shown, even at 0
        // (the total/streak/today/heard/starred rows show 0
        // the same way — a count that vanished at 0 would
        // make the row count unstable across refreshes).
        // The label is layout-static Burmese (derived from
        // shipped fragments, never hand-typed — the D1/D2
        // precedent): no Lang key carries "downloaded
        // talks", so no code sets lblStatsDownloaded. Rides
        // the same refreshStatsSection2292 funnel (fresh
        // open, every onResume, every choice tap, clear), so
        // no new call site is needed. The dir list is one
        // listFiles call — the same scan the Downloaded
        // footer does on its 1s tick.
        TextView dlV2454 = findViewById(R.id.statsDownloadedValue);
        if (dlV2454 != null) {
            dlV2454.setText(statsNum2292(Prefs.statsDownloadedCount()));
            dlV2454.setTextColor(Color.parseColor("#C9A227"));
            dlV2454.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v17.11 (slice 3232, D4): "Bookmarks" -- the saved-
        // mark count row (Prefs.statsBookmarkCount, both-
        // forms deduped), label bm_title (12 languages),
        // always shown even at 0 (the section rule).
        TextView bmL3232 = findViewById(R.id.lblStatsBookmarks);
        if (bmL3232 != null) bmL3232.setText(Lang.t(this, "bm_title"));
        TextView bmV3232 = findViewById(R.id.statsBookmarksValue);
        if (bmV3232 != null) {
            bmV3232.setText(statsNum2292(Prefs.statsBookmarkCount(this)));
            bmV3232.setTextColor(Color.parseColor("#C9A227"));
            bmV3232.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        // v17.11 (slice 3232, D5): "Playlists" -- the own-
        // lists count row (Prefs.statsPlaylistCount), label
        // pl_title (12 languages), always shown even at 0.
        TextView plL3232 = findViewById(R.id.lblStatsPlaylists);
        if (plL3232 != null) plL3232.setText(Lang.t(this, "pl_title"));
        TextView plV3232 = findViewById(R.id.statsPlaylistsValue);
        if (plV3232 != null) {
            plV3232.setText(statsNum2292(Prefs.statsPlaylistCount(this)));
            plV3232.setTextColor(Color.parseColor("#C9A227"));
            plV3232.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        TextView pl2292 = findViewById(R.id.lblStatsTop);
        if (pl2292 != null) pl2292.setText(Lang.t(this, "hs_top_label"));
        TextView pv2292 = findViewById(R.id.statsTopValue);
        if (pv2292 != null) {
            pv2292.setText(top2292 == null ? "—" : top2292[0]);
            pv2292.setTextColor(Color.parseColor("#C9A227"));
            pv2292.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn2292);
        }
        TextView ps2292 = findViewById(R.id.statsTopSub);
        if (ps2292 != null) {
            String sub2292 = "";
            if (top2292 != null) {
                try {
                    long topSec2834 = Long.parseLong(top2292[1]);
                    sub2292 = statsFmtDur2292(topSec2834)
                            // v16.52 (slice 2834, D3): the sub names
                            // the top sayadaw's share of the total --
                            // "12h . 34%", the percent behind the
                            // duration, total2292 already in scope.
                            // Digits ride statsNum2292 like every
                            // value in the section; clamped 1..100
                            // so a real share never reads 0% and a
                            // store inconsistency never over 100%.
                            // No new Lang key.
                            + (total2292 > 0 && topSec2834 > 0
                                    ? " \u00B7 " + statsNum2292(Math.max(1, Math.min(100,
                                            Math.round(100f * topSec2834 / total2292)))) + "%"
                                    : "");
                } catch (Exception ignored) {}
            }
            ps2292.setText(sub2292);
            // muted, like the downloaded-size note under the Downloaded row
            // (the sub is a note, not a stat value — only the three
            // values above are gold).
            ps2292.setTextColor(Prefs.isNight(this)
                    ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58"));
            ps2292.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, note2292);
        }
        refreshStatsWeekChart2358();
    }

    // v16.12 (slice 2387, D5): the live 7-day bar grow-in animators —
    // cancelled at the top of the next chart refresh (over a copy:
    // cancelling fires onAnimationEnd, which removes from the list),
    // so a stale animator can never write a height into a detached
    // bar after the removeAllViews rebuild.
    private java.util.List<android.animation.ValueAnimator> weekBarAnims2387 =
            new java.util.ArrayList<android.animation.ValueAnimator>();

    // v16.11 (slice 2358, C4): last-7-days listening bar chart — the
    // only chart in the app (Spotify Replay / Apple Music listening-
    // history precedent). Seven bars, oldest left, today rightmost;
    // heights relative to the week's max, gold like the stat values;
    // day labels are the EEE weekday in the app's own UI language
    // (not the device locale). Data is the per-day store the streak
    // already reads (the public statsDaySeconds reader + the pure
    // statsPrevDayPure step, no new tracking). Hidden-when-empty:
    // with nothing listened in 7 days the label and the row go GONE,
    // so the section never shows an empty chart. Rebuilt on every
    // refresh (fresh open, every onResume, every choice tap, clear).
    private void refreshStatsWeekChart2358() {
        android.widget.TextView wl2358 = findViewById(R.id.lblStatsWeek);
        android.widget.LinearLayout wc2358 = findViewById(R.id.statsWeekChart);
        if (wl2358 == null || wc2358 == null) return;
        String[] days2358 = new String[7];
        long[] secs2358 = new long[7];
        long max2358 = 0;
        String d2358 = Prefs.statsDayString();
        for (int i = 6; i >= 0; i--) {
            days2358[i] = d2358;
            long s2358 = (d2358 == null || d2358.length() == 0) ? 0
                    : Prefs.statsDaySeconds(this, d2358);
            secs2358[i] = s2358;
            if (s2358 > max2358) max2358 = s2358;
            if (d2358 == null) break;
            d2358 = Prefs.statsPrevDayPure(d2358);
        }
        if (max2358 <= 0) {
            wl2358.setVisibility(android.view.View.GONE);
            wc2358.setVisibility(android.view.View.GONE);
            return;
        }
        wl2358.setVisibility(android.view.View.VISIBLE);
        // v16.45 (slice 2763, D5): the chart label gains the week's total -- the chart was the only stats surface with no readable number (seven bars, weekday labels, no values, no scale) and no week total existed anywhere in the app. The sum is the already-computed 7-day array (the same reader the chart and the Today row use -- no new tracking); the formatter is the section's own duration formatter, so the total formats identically to the other duration stats. The setText sits after the max<=0 early return, so an empty week still shows no label and no total (the chart's own hidden-when-empty rule). No new view, no new Lang key, no layout change; a separate 9th gold row was rejected (it would duplicate the label).
        long weekTotal2358 = 0;
        for (int i = 0; i < 7; i++) weekTotal2358 += secs2358[i];
        wl2358.setText(Lang.t(this, "hs_week_label") + " · " + statsFmtDur2292(weekTotal2358));
        wc2358.setVisibility(android.view.View.VISIBLE);
        for (android.animation.ValueAnimator a2387
                : new java.util.ArrayList<android.animation.ValueAnimator>(weekBarAnims2387)) a2387.cancel();
        weekBarAnims2387.clear();
        wc2358.removeAllViews();
        int fs2358 = Prefs.fontSize(this);
        float note2358 = fs2358 == 0 ? 12 : (fs2358 == 1 ? 13 : 16);
        int muted2358 = Prefs.isNight(this)
                ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58");
        java.util.Locale loc2358 = statsWeekLocale2358();
        for (int i = 0; i < 7; i++) {
            if (days2358[i] == null) continue;
            android.widget.LinearLayout col2358 =
                    new android.widget.LinearLayout(this);
            col2358.setOrientation(android.widget.LinearLayout.VERTICAL);
            col2358.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            col2358.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.FrameLayout zone2358 =
                    new android.widget.FrameLayout(this);
            zone2358.setLayoutParams(
                    new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            dp2358(64f)));
            android.view.View bar2358 = new android.view.View(this);
            float h2358 = secs2358[i] * 64f / (float) max2358;
            int minPx2387 = dp2358(2f);
            int barPx2358 = Math.max(minPx2387, dp2358(h2358));
            bar2358.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    dp2358(20f), minPx2387,
                    android.view.Gravity.BOTTOM
                            | android.view.Gravity.CENTER_HORIZONTAL));
            // v16.53 (slice 2842, D2): rounded bar tops -- the
            // week bars were square setBackgroundColor blocks
            // (GradientDrawable = 0 in this file) under the
            // grow-in, hard square tops while the downloading
            // bar just became a pill (D1). Top-only 4dp corners
            // on the 20dp bar, bottom square on the baseline;
            // same gold, same alpha split. The grow-in writes
            // height only, so the shape rides the animation.
            android.graphics.drawable.GradientDrawable barBg2842 =
                    new android.graphics.drawable.GradientDrawable();
            barBg2842.setColor(Color.parseColor("#C9A227"));
            float barR2842 = dp2358(4f);
            barBg2842.setCornerRadii(new float[]{barR2842, barR2842, barR2842, barR2842, 0f, 0f, 0f, 0f});
            bar2358.setBackground(barBg2842); if (i < 6) bar2358.setAlpha(0.45f); // v16.49 (slice 2805, D2): past days stepped down, today (index 6) stays full gold
            growWeekBar2387(bar2358, minPx2387, barPx2358, i);
            zone2358.addView(bar2358);
            col2358.addView(zone2358);
            android.widget.TextView lab2358 = new android.widget.TextView(this);
            lab2358.setText(statsWeekDay2358(days2358[i], loc2358));
            lab2358.setTextColor(i == 6 ? 0xFFC9A227 : muted2358); if (i == 6) lab2358.setTypeface(null, android.graphics.Typeface.BOLD); // v16.49 (slice 2805, D2): today's weekday label gold + bold, past days muted
            lab2358.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, note2358);
            lab2358.setGravity(android.view.Gravity.CENTER);
            lab2358.setMaxLines(1);
            lab2358.setEllipsize(android.text.TextUtils.TruncateAt.END);
            lab2358.setPadding(0, dp2358(4f), 0, 0);
            col2358.addView(lab2358);
            wc2358.addView(col2358);
        }
    }

    // v16.12 (slice 2387, D5): grow one chart bar from the 2dp floor
    // to its final height — 300ms Decelerate (the app's melt rhythm),
    // ~40ms stagger per day (oldest first), so opening Settings plays
    // the chart instead of flashing it static. A zero-second day sits
    // at the floor already and gets no animator; the height is written
    // through layoutParams + requestLayout each frame, so the bar
    // keeps its BOTTOM|CENTER_HORIZONTAL gravity while it grows.
    private void growWeekBar2387(final android.view.View bar,
            int fromPx, int toPx, int dayIndex) {
        if (bar == null || toPx <= fromPx) return;
        final android.animation.ValueAnimator anim =
                android.animation.ValueAnimator.ofInt(fromPx, toPx);
        anim.setDuration(300);
        anim.setStartDelay(dayIndex * 40);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                bar.getLayoutParams().height = (Integer) a.getAnimatedValue();
                bar.requestLayout();
            }
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                weekBarAnims2387.remove(a);
            }
        });
        weekBarAnims2387.add(anim);
        anim.start();
    }

    // The EEE weekday for one "yyyy-MM-dd" day in the given locale;
    // "" when the day cannot be parsed (never a crash on a bad store).
    private String statsWeekDay2358(String day, java.util.Locale loc) {
        try {
            java.util.Date dt2358 = new java.text.SimpleDateFormat("yyyy-MM-dd",
                    java.util.Locale.US).parse(day);
            return new java.text.SimpleDateFormat("EEE", loc).format(dt2358);
        } catch (Exception ignored) { return ""; }
    }

    // The weekday locale follows the app's own UI language (Lang.LANGS
    // order), not the device locale — a Burmese-UI phone with an
    // English device locale still shows Burmese day names.
    private java.util.Locale statsWeekLocale2358() {
        switch (Lang.index(this)) {
            case 1: return java.util.Locale.ENGLISH;
            case 2: return new java.util.Locale("th");
            case 3: return java.util.Locale.CHINESE;
            case 4: return new java.util.Locale("vi");
            case 5: return new java.util.Locale("lo");
            case 6: return new java.util.Locale("km");
            case 7: return new java.util.Locale("ms");
            case 8: return java.util.Locale.JAPANESE;
            case 9: return java.util.Locale.KOREAN;
            case 10: return new java.util.Locale("hi");
            case 11: return new java.util.Locale("es");
            default: return new java.util.Locale("my");
        }
    }

    private int dp2358(float dp) {
        return Math.round(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_DIP, dp,
                getResources().getDisplayMetrics()));
    }

    private void refreshDownloadedButton53(boolean melt94) {
        try {
            android.widget.TextView dlBtn = findViewById(R.id.btnDownloaded);
            if (dlBtn == null) return;
            String label = Lang.t(this, "downloaded");
            // v11.88: the in-progress pass runs FIRST now, so the (N) count below can
            // exclude still-downloading partials — DownloadManager writes straight into
            // Downloads/Dhamma under the final filename (Fx.stripResumeDownloadMark
            // v11.58), so a partial file used to count in BOTH "(N)" and "· ⏳ M".
            // Same single DM query as before (no extra scan): this pass also collects
            // the in-progress filenames, with Fx.stripInProgressDlFilenames' exact
            // derivation (decoded Dhamma/ basename, else the dlMap filename for the
            // source URL). The progN rule itself is unchanged.
            java.util.Set<String> inProgNames88 = new java.util.HashSet<String>();
            int progN88 = 0;
            try {
                java.util.Map<String, String> dlNames88 = new java.util.HashMap<String, String>();
                try {
                    org.json.JSONObject map = new org.json.JSONObject(
                            getSharedPreferences("dhamma", MODE_PRIVATE).getString("dlMap", "{}"));
                    java.util.Iterator<String> keys = map.keys();
                    while (keys.hasNext()) { String u = keys.next(); dlNames88.put(u, map.optString(u, "")); }
                } catch (Exception ignored) {}
                android.app.DownloadManager dm = (android.app.DownloadManager)
                        getSystemService(android.content.Context.DOWNLOAD_SERVICE);
                // v12.84: filter in the provider — the v12.70 strip-scan shape; this
                // button pass runs on the 1s strip tick and used to pull every download
                // on the device; the status check below stays as a guard.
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
                            if ((local != null && local.contains("Dhamma/"))
                                    || (src != null && dlNames88.containsKey(SiteHttp.identityUrl(src)))) {
                                progN88++;
                                boolean added88 = false;
                                if (local != null) {
                                    String dec = android.net.Uri.decode(local);
                                    if (dec != null && dec.contains("Dhamma/")) {
                                        int slash = dec.lastIndexOf('/');
                                        if (slash >= 0 && slash + 1 < dec.length()) {
                                            inProgNames88.add(dec.substring(slash + 1));
                                            added88 = true;
                                        }
                                    }
                                }
                                // v13.62 (F-1001-B-03): the DM job's source
                                // URL is the transport form while dlNames88
                                // keys are https — compare by identity.
                                if (!added88 && src != null && dlNames88.containsKey(SiteHttp.identityUrl(src))) {
                                    String fn88 = dlNames88.get(SiteHttp.identityUrl(src));
                                    if (fn88 != null && fn88.length() > 0) inProgNames88.add(fn88);
                                }
                            }
                        }
                    } finally { c.close(); }
                }
            } catch (Exception ignored) {}
            // v13.81 (slice 1073): hoisted out of the dir-scan try so
            // the size note below can read them — the count the label
            // shows and the total bytes the note shows come from the
            // same single scan and can never disagree.
            int n81 = 0;
            long totalBytes81 = 0;
            try {
                java.io.File dlDir = new java.io.File(
                        android.os.Environment.getExternalStoragePublicDirectory(
                                android.os.Environment.DIRECTORY_DOWNLOADS), "Dhamma");
                if (dlDir.isDirectory()) {
                    java.io.File[] dlFiles = dlDir.listFiles();
                    if (dlFiles != null) {
                        for (java.io.File df : dlFiles)
                            // v13.49 (L3 rider): a 0-byte file never plays — v13.48 F3 class; it is not a downloaded talk
                            if (df.isFile() && df.length() > 0 && df.getName().toLowerCase().endsWith(".mp3")
                                    && !inProgNames88.contains(df.getName())) { n81++; totalBytes81 += df.length(); }
                    }
                    if (n81 > 0) label += " (" + n81 + ")";
                }
            } catch (Exception ignored) {}
            if (progN88 > 0) label += " \u00b7 \u23f3 " + progN88;
            CharSequence cur = dlBtn.getText();
            if (cur == null || !label.equals(cur.toString())) {
                // v14.94 (slice 1752): the label melts on a structural
                // change instead of snapping — a download landing (or
                // a file deleted, a download starting/finishing) while
                // Settings sits open used to jump "Downloaded" ->
                // "Downloaded (12)" / "· ⏳ 1" in one frame, while the
                // size note directly below it already melts the same
                // landing (v14.66). The v14.66 note said this label
                // "must never melt" because its "· ⏳ M" ticks — read
                // first-hand, it does not tick: (N) counts finished
                // .mp3s and ⏳ M counts in-progress downloads, so both
                // legs change only on a download starting, finishing,
                // landing or a file leaving; the 1s tick recomputes
                // but the write is change-only, so any change IS the
                // structure and melts, the v14.66 idiom: melt only
                // when the view is VISIBLE and settled (alpha >=
                // 0.999f) and already holds real text — the first
                // fill from "" just appears, and steady tick passes
                // never touch the view. Fx.fadeIn is restart-safe
                // (v3.52), so a second landing inside 250ms restarts
                // the fade instead of stranding it. The melt rides
                // the tick only (melt94): refresh() adopts instantly.
                // The row's tap target is the parent row
                // (rowDownloaded), never this label, so no
                // press/morph animator rides this view and fadeIn's
                // cancel cannot kill a tap squash. Visual only; the
                // label, counts and the DM/dir scans are untouched.
                boolean melt = melt94 && cur != null && cur.length() > 0
                        && dlBtn.getVisibility() == android.view.View.VISIBLE
                        && dlBtn.getAlpha() >= 0.999f;
                dlBtn.setText(label);
                if (melt) Fx.fadeIn(dlBtn, 250);
            }
            // v13.81 (slice 1073): the Downloaded row's live storage
            // note — "total X MB" under the row, from the same single
            // dir scan as the count above (same qualifying rule:
            // finished .mp3 over 0 bytes, in-progress files
            // excluded), so count and size can never disagree. The
            // "%.1f MB" shape and the dl_total_prefix word are both
            // shipped (DownloadedActivity shelf + Lang), so no new
            // Lang key. Change-only write + visibility, the
            // refreshDataSaverButton54 pattern; hidden while nothing
            // is downloaded. Locale.US keeps the decimal point a dot
            // on every device locale, like the app's timers.
            android.widget.TextView sizeNote = findViewById(R.id.downloadedSizeNote);
            if (sizeNote != null) {
                boolean wasVisible66 = sizeNote.getVisibility() == android.view.View.VISIBLE;
                boolean settled66 = sizeNote.getAlpha() >= 0.999f;
                if (n81 > 0) {
                    String sizeLine = Lang.t(this, "dl_total_prefix")
                            + String.format(java.util.Locale.US, "%.1f MB", totalBytes81 / 1048576.0);
                    CharSequence curSize = sizeNote.getText();
                    if (curSize == null || !sizeLine.equals(curSize.toString())) {
                        // v14.66 (slice 1723): the size note melts on a
                        // structural change instead of snapping — a
                        // download landing (or a file deleted) while
                        // Settings sits open used to jump "total 12.3 MB"
                        // -> "total 24.6 MB" in one frame. The note has
                        // no live-ticking part (the in-progress "· ⏳ M"
                        // count lives on the button label above, not
                        // here; the size moves only when a finished
                        // file lands or leaves), so any change IS the
                        // structure and melts, with the settled idiom
                        // of the sleep value (v14.65) and the drawer
                        // header (v14.58): melt only when the view is
                        // VISIBLE and settled (alpha >= 0.999f) and
                        // already holds real text — the first fill from
                        // "" while GONE (first download, rotation,
                        // create) just appears, and the 1s tick's
                        // steady passes never touch the view.
                        // Fx.fadeIn is restart-safe (v3.52), so a
                        // second landing inside 250ms restarts the
                        // fade instead of stranding it; the show/hide
                        // below fades the same way (v15.38, slice
                        // 1902), and refresh()'s colour/size repaint
                        // never writes
                        // text, so no channel fight. The button label
                        // above is untouched — its "· ⏳ M" ticks while
                        // a download runs, so it must never melt.
                        boolean melt66 = curSize != null && curSize.length() > 0
                                && sizeNote.getVisibility() == android.view.View.VISIBLE
                                && sizeNote.getAlpha() >= 0.999f;
                        sizeNote.setText(sizeLine);
                        if (melt66) Fx.fadeIn(sizeNote, 250);
                    }
                    // v15.38 (slice 1902): the note's appear now
                    // fades in instead of snapping — the text already
                    // melted (v14.66) but the show/hide still stamped:
                    // the first download landing while Settings sits
                    // open popped the note in under the Downloaded row
                    // in one frame, and the last file leaving popped
                    // it out. The v14.68 data-saver note already fades
                    // all three edges; this is the same idiom on the
                    // one note that never got it: appear fades in
                    // 250ms via Fx.fadeIn (including a landing
                    // mid-fadeOut, where fadeIn cancels the fade and
                    // bumps the gen so the stale end-action can never
                    // GONE the re-shown view — the v14.14 strip-slide
                    // family guarantee), vanish fades out 200ms via
                    // Fx.fadeOut. Tick-only (melt94): refresh()
                    // adopts instantly — create rides the entrance
                    // cascade, a return rides the enter transition, a
                    // choice tap rides the theme dip. The known flag
                    // is the v14.68 first-read adoption: the first
                    // fill on create / rotation just appears.
                    boolean appear66 = melt94 && sizeNoteKnown66
                            && (!wasVisible66 || !settled66);
                    if (appear66) {
                        if (!wasVisible66) sizeNote.setVisibility(android.view.View.VISIBLE);
                        Fx.fadeIn(sizeNote, 250);
                    } else if (!wasVisible66) {
                        sizeNote.setVisibility(android.view.View.VISIBLE);
                    }
                } else if (wasVisible66) {
                    // v15.38 (slice 1902): the last file leaving
                    // fades the note out 200ms via Fx.fadeOut (see
                    // the appear comment above); refresh() adopts
                    // instantly, as before.
                    if (melt94 && sizeNoteKnown66) Fx.fadeOut(sizeNote, 200);
                    else sizeNote.setVisibility(android.view.View.GONE);
                }
                sizeNoteKnown66 = true;
            }
        } catch (Exception ignored) {}
    }

    // v12.68: the auto-download status note — "not yet checked"
    // before the first run, else "last check <date time> · N new
    // talks" (Latin digits, like the app's timers). A failed or
    // Wi-Fi-less run never updates the stored stamp, so the note
    // always names a real completed check.
    private String autoDlStatusLine() {
        try {
            long last = Prefs.autoDlLastRun(this);
            if (last <= 0) return Lang.t(this, "ad_never");
            String when = new java.text.SimpleDateFormat("dd/MM HH:mm",
                    java.util.Locale.US).format(new java.util.Date(last));
            return Lang.t(this, "ad_last") + " " + when + " · "
                    + Prefs.autoDlLastNew(this) + " " + Lang.t(this, "ad_new");
        } catch (Exception ignored) { return Lang.t(this, "ad_never"); }
    }

    // v13.80 (slice 1072): the auto-download note's live refresh —
    // refresh() runs only on create/return/choice taps, while the
    // seed check a "check now" tap schedules lands up to a minute
    // later and writes a new last-run stamp; without this the note
    // kept the old time until the next return. Change-only write,
    // the refreshDataSaverButton54 pattern, so steady ticks never
    // touch the view; refresh() calls this too, so there is one
    // writer for the note.
    private void refreshAutoDlNote79() {
        try {
            android.widget.TextView adn = findViewById(R.id.autoDlNote);
            if (adn == null) return;
            String line = autoDlStatusLine();
            CharSequence cur = adn.getText();
            if (cur == null || !line.equals(cur.toString())) {
                // v14.67 (slice 1724): the note melts on a structural
                // change instead of snapping — a completed auto-download
                // check landing while Settings sits open used to jump
                // the "not yet checked" / old "last check ..." line to
                // the new stamp + count in one frame. The note has no
                // live-ticking part (the stamp moves only when a check
                // completes; the in-progress state lives on the "check
                // now" row, untouched), so any change IS the structure
                // and melts 250ms via Fx.fadeIn, the settled idiom of
                // the downloaded-size note (v14.66) and the sleep value
                // (v14.65): melt only when the view is VISIBLE and
                // settled (alpha >= 0.999f) and already holds real text,
                // and only after the first write has recorded the
                // baseline (autoDlNoteKnown67 — the layout default is
                // real text, so without it the first fill on create
                // would melt on top of the entrance; the same first-read
                // adoption as refreshBlockedChannelMark88's
                // blockedChanKnown88). A second check landing inside
                // 250ms restarts the fade instead of stranding it
                // (Fx.fadeIn is restart-safe (v3.52)); the 1s tick's
                // steady passes never touch the view (change-only
                // guard). refresh()'s call runs inside
                // Fx.themeDip when a choice changes the theme — the dip
                // animates the ROOT's alpha, so the note's own alpha
                // stays 1.0 and the settled gate does not block a melt
                // there; a language change / return with a landed check
                // may melt the note while the root rises back, which is
                // harmless (no end-action, no strand) and the same
                // exposure the v14.66 size note already carries from
                // refresh()'s own call.
                boolean melt67 = autoDlNoteKnown67 && cur != null && cur.length() > 0
                        && adn.getVisibility() == android.view.View.VISIBLE
                        && adn.getAlpha() >= 0.999f;
                adn.setText(line);
                if (melt67) Fx.fadeIn(adn, 250);
            }
            autoDlNoteKnown67 = true;
        } catch (Exception ignored) {}
    }

    // v16.70 (slice 3014, D5): one writer for the scope row's
    // counted value -- change-only, so the many refresh()
    // passes that change nothing (theme, font, toggles)
    // never touch alpha and their themeDip rides untouched;
    // a real count change (picker dismiss, long-press
    // reset, favourites changed elsewhere) melts like the
    // auto-download note above, the first paint snaps,
    // cancel-first on the painted path (the 3004
    // stale-swap rule). refresh() runs only on create/
    // return/choice taps, never the 1s tick, so every
    // change here is structural.
    private void setAdChooseText3014(String want3014) {
        if (want3014.equals(adChooseValue.getText().toString())) { adChoosePainted3014 = true; return; }
        boolean painted3014 = adChoosePainted3014;
        adChoosePainted3014 = true;
        if (painted3014) {
            boolean settled3014 = adChooseValue.getAlpha() >= 0.999f && adChooseValue.getText().length() > 0;
            Fx.cancelMeltText(adChooseValue);
            if (settled3014) Fx.meltText(adChooseValue, want3014);
            else adChooseValue.setText(want3014);
        } else adChooseValue.setText(want3014);
    }

    // v16.71 (slice 3021, D2): one writer for the font/
    // lang/altar values -- change-only, so the many
    // refresh() passes that change nothing (theme,
    // toggles) never touch alpha and their themeDip
    // rides untouched; a real change (picker tap,
    // long-press reset, reset-all, a language change
    // carrying the font/altar words with it, a return
    // refresh) melts like the scope value above, the
    // first paint snaps, cancel-first on the painted
    // path (the 3004 stale-swap rule). refresh() runs
    // only on create/return/choice taps, never the 1s
    // tick, so every change here is structural; on a
    // choice tap it runs at the themeDip bottom and
    // the melt rides the root's rise back.
    private void setValueText3021(android.widget.TextView v3021, String want3021, int bit3021) {
        if (want3021.equals(v3021.getText().toString())) { valuesPainted3021 |= bit3021; return; }
        boolean painted3021 = (valuesPainted3021 & bit3021) != 0;
        valuesPainted3021 |= bit3021;
        if (painted3021) {
            boolean settled3021 = v3021.getAlpha() >= 0.999f && v3021.getText().length() > 0;
            Fx.cancelMeltText(v3021);
            if (settled3021) Fx.meltText(v3021, want3021);
            else v3021.setText(want3021);
        } else v3021.setText(want3021);
    }

    // v16.71 (slice 3023, D4): one writer for the
    // backup row's count -- reads the same four
    // lists the backup tap reads and counts them
    // with ListBackup.count, so the number on the
    // row is exactly what a tap would copy (0 =
    // nothing yet, visible before the toast).
    // Written through the 3021 change-only writer
    // (first-paint bit 8), digits via statsNum2292
    // like the clear-data counts in the same Data
    // section; refresh() runs only on
    // create/return/choice taps, never the 1s
    // tick, so every change is structural, and
    // the restore merge calls it directly so the
    // count melts up in place.
    private void refreshBackupCount3023() {
        if (backupValue == null) return;
        android.content.SharedPreferences pp3023 = getSharedPreferences("dhamma", MODE_PRIVATE);
        int n3023 = ListBackup.count(pp3023.getStringSet("favs", null),
                pp3023.getStringSet("favTalks", null),
                pp3023.getStringSet("playedTalks", null),
                Prefs.recentSearches(this));
        setValueText3021(backupValue, statsNum2292(n3023), 8);
    }

    // v16.71 (slice 3022, D3): one writer for the altar
    // row thumbnail -- change-only, so the many
    // refresh() passes that change nothing never
    // touch alpha and their themeDip rides untouched;
    // a real change (picker tap, long-press reset,
    // reset-all) melts like the name beside it
    // (3021): random -> fixed fades in, fixed ->
    // random fades out to GONE with the photo up
    // through the fade, fixed -> fixed dips, swaps
    // at the bottom and rises. The first paint
    // snaps. Cancel-first with a generation guard
    // (the 3004 stale-swap rule); a pick landing
    // mid-fade adopts instantly at full alpha (the
    // meltText non-settled rule). refresh() runs
    // only on create/return/choice taps, never the
    // 1s tick, so every change here is structural;
    // on a choice tap it runs at the themeDip
    // bottom and the melt rides the root's rise
    // back.
    private void setAltarThumb3022(int fixed3022, final android.graphics.Bitmap bmp3022) {
        int want3022 = bmp3022 != null ? fixed3022 : -1;
        if (want3022 == altarThumbShown3022) return;
        boolean painted3022 = altarThumbShown3022 != -2;
        boolean wasShown3022 = altarThumbShown3022 >= 0;
        altarThumbShown3022 = want3022;
        final int gen3022 = ++altarThumbGen3022;
        if (!painted3022) {
            altarRowThumb.setImageBitmap(bmp3022);
            altarRowThumb.setVisibility(bmp3022 != null
                    ? android.view.View.VISIBLE : android.view.View.GONE);
            return;
        }
        if (bmp3022 == null) { Fx.fadeOut(altarRowThumb, 180); return; }
        if (!wasShown3022 || altarRowThumb.getVisibility() != android.view.View.VISIBLE) {
            altarRowThumb.setImageBitmap(bmp3022);
            altarRowThumb.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(altarRowThumb, 180);
            return;
        }
        Fx.cancelFade(altarRowThumb);
        if (altarRowThumb.getAlpha() < 0.999f) {
            altarRowThumb.setImageBitmap(bmp3022);
            altarRowThumb.setAlpha(1f);
            return;
        }
        altarRowThumb.animate().alpha(0f).setDuration(90)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (gen3022 != altarThumbGen3022) return;
                        altarRowThumb.setImageBitmap(bmp3022);
                        altarRowThumb.animate().alpha(1f).setDuration(180)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .start();
                    }
                }).start();
    }

    // v16.72 (slice 3032, D3): one writer for the widget
    // row's gold check -- change-only, so the many
    // refresh() passes that change nothing never touch
    // alpha and their themeDip rides untouched; a real
    // change (returning from the pin dialog with the
    // widget placed, or removing it while Settings sat
    // in the back stack) fades like the values beside
    // it (3021/3023): appearing fades in 250ms, leaving
    // fades out 200ms to GONE with the check up through
    // the fade. The first paint snaps. Fx.fadeIn and
    // Fx.fadeOut are generation-guarded (v3.62), so a
    // superseded fade can never strand the check
    // half-transparent or hide a live one. refresh()
    // runs only on create/return/choice taps, never the
    // 1s tick, so every change here is structural.
    private void setWidgetCheck3032(boolean placed3032) {
        int want3032 = placed3032 ? 1 : 0;
        if (want3032 == widgetCheckShown3032) return;
        boolean painted3032 = widgetCheckShown3032 != -2;
        widgetCheckShown3032 = want3032;
        if (!painted3032) {
            widgetValue.setVisibility(placed3032
                    ? android.view.View.VISIBLE : android.view.View.GONE);
            return;
        }
        if (placed3032) {
            widgetValue.setVisibility(android.view.View.VISIBLE);
            Fx.fadeIn(widgetValue, 250);
        } else Fx.fadeOut(widgetValue, 200);
    }

    // v7.54: the data-saver button's live network note, extracted
    // verbatim from refresh()'s v4.13 line (base Lang label + on/off
    // + dataSaverNetworkNote()) so the 1s strip tick can refresh it
    // too: refresh() runs only on create/return/choice taps, while a
    // Wi-Fi/mobile switch (or a loss/regain of connection) while
    // Settings sits foreground left the button's note stale --
    // "· Wi-Fi" after moving to mobile data, or a note lingering
    // after going offline -- until the next return, the same split
    // the v7.53 Downloaded button fixed on this same screen. The
    // label is rebuilt from the base Lang text every call, so the
    // note never stacks, and the text is only written when it
    // actually changed, so steady ticks never touch the button
    // (and never disturb the sleep countdown text, which is why
    // the whole refresh() is NOT put on the tick -- only this one
    // button, like v7.53). The network lookup itself is unchanged
    // (dataSaverNetworkNote's existing call, failure = blank note).
    private void refreshDataSaverButton54() {
        // v12.94: the switch holds the label + checked state (set in
        // refresh()); this method owns only the live network note,
        // now a subtext line under the switch ("· Wi-Fi" / "· မိုဘိုင်း",
        // hidden when unknown) — the v7.54 change-only write, same as before.
        // v13.35: the label + checked writes were NOT change-only —
        // setText/setChecked ran on every 1s tick even when nothing
        // changed. Guard both against the live view state, the same
        // pattern as the note below it.
        try {
            if (btnDataSaver == null) return;
            String dsLabel = Lang.t(this, "data_saver");
            CharSequence dsCur = btnDataSaver.getText();
            if (dsCur == null || !dsLabel.equals(dsCur.toString())) btnDataSaver.setText(dsLabel);
            boolean dsOn = Prefs.dataSaver(this);
            if (btnDataSaver.isChecked() != dsOn) btnDataSaver.setChecked(dsOn);
            String note = dataSaverNetworkNote();
            android.widget.TextView dn = findViewById(R.id.dataSaverNote);
            if (dn != null) {
                CharSequence cur = dn.getText();
                if (cur == null || !note.equals(cur.toString())) {
                    // v14.68 (slice 1725): the note melts on a
                    // structural change instead of snapping — walking
                    // out of Wi-Fi range (or back in) while Settings
                    // sits open used to jump " · Wi-Fi" <-> " · မိုဘိုင်း"
                    // in one frame, a lost connection snapped the
                    // note away, and a regained connection snapped
                    // it back in. The structural-vs-live split
                    // (slice 1724's open question) resolves cleanly:
                    // the note has NO live-ticking part —
                    // dataSaverNetworkNote() re-reads the live
                    // network type on every 1s tick, but the text
                    // only changes when the network actually flips
                    // (Wi-Fi/mobile/loss/regain), at most a few
                    // times per session, and the change-only guard
                    // means steady ticks never touch the view — so
                    // every change IS the structure, the same class
                    // as the auto-dl note (v14.67), the size note
                    // (v14.66) and the sleep value (v14.65). Three
                    // edges, the settled idiom throughout: a flip
                    // (non-empty -> non-empty, VISIBLE + settled)
                    // melts 250ms via Fx.fadeIn; an appear ("" ->
                    // non-empty, GONE -> VISIBLE) fades in 250ms
                    // via Fx.fadeIn — including a regain landing
                    // mid-fadeOut, where the view is still VISIBLE
                    // but half-transparent: fadeIn cancels the
                    // fadeOut animator and bumps the fade gen, so
                    // the stale fadeOut end-action can never GONE
                    // the re-shown view (the v14.14 strip-slide
                    // family guarantee; a flip landing mid-fade
                    // flows back up from its current alpha the same
                    // way); a vanish (non-empty -> "", VISIBLE)
                    // fades out 200ms via Fx.fadeOut, whose
                    // gen-guarded end-action sets GONE and restores
                    // alpha to 1, so a later appear starts clean.
                    // The baseline flag's real job is the appear
                    // edge: the layout default is "" + GONE, so
                    // without it the first fill on create would
                    // fade the note in on top of the entrance (the
                    // autoDlNoteKnown67 first-read adoption; the
                    // empty-current-text check alone already blocks
                    // a flip melt on the first fill). refresh()'s
                    // call runs inside Fx.themeDip when a choice
                    // changes the theme — the dip animates the
                    // ROOT's alpha, so the note's own alpha stays
                    // 1.0 and the settled gate does not block a
                    // melt there; a network flip landing inside a
                    // dip may melt the note while the root rises
                    // back, which is harmless (no end-action, no
                    // strand) and the same exposure the v14.66 /
                    // v14.67 notes already carry from refresh()'s
                    // own call.
                    boolean wasVisible68 = dn.getVisibility() == android.view.View.VISIBLE;
                    boolean settled68 = dn.getAlpha() >= 0.999f;
                    boolean melt68 = dataSaverNoteKnown68 && cur != null && cur.length() > 0
                            && note.length() > 0 && wasVisible68 && settled68;
                    boolean appear68 = dataSaverNoteKnown68 && note.length() > 0
                            && (!wasVisible68 || !settled68);
                    boolean vanish68 = dataSaverNoteKnown68 && note.length() == 0 && wasVisible68;
                    dn.setText(note);
                    if (melt68 || appear68) {
                        if (!wasVisible68) dn.setVisibility(android.view.View.VISIBLE);
                        Fx.fadeIn(dn, 250);
                    } else if (vanish68) {
                        Fx.fadeOut(dn, 200);
                    } else {
                        dn.setVisibility(note.length() == 0 ? android.view.View.GONE : android.view.View.VISIBLE);
                    }
                }
                dataSaverNoteKnown68 = true;
            }
        } catch (Exception ignored) {}
    }

    // v11.88: blocked-channel mark follows the 1s tick — resolveChannelId() migrates the
    // stored channel id when a strip tap posts to a NONE-blocked channel while Settings
    // is foreground, so the ⚠ mark + note drawn by refresh() described an abandoned
    // channel until the next refresh() (onResume or a choice tap). Re-read on the tick
    // and rewrite only the noti button + note when the value changes, mirroring the
    // change-only write pattern of refreshDownloadedButton53(melt94); the sleep countdown
    // button is untouched, and refresh() keeps the cache in step (see its tail).
    // v12.27: the tick reads the combined notiBlockedState() (app-level "APP" wins
    // over a channel id), so a flip of the app-level switch in system Settings while
    // this screen is foreground heals/shows the mark at once too — the same
    // change-only cache covers both, and the note key follows the state.
    private void refreshBlockedChannelMark88() {
        try {
            String blocked = notiBlockedState();
            if (blockedChanKnown88
                    && (blocked == null ? lastBlockedChan88 == null : blocked.equals(lastBlockedChan88))) return;
            // v14.69 (slice 1726): the note melts on a structural
            // change instead of snapping — a block landing (or
            // healing) while Settings sits open used to jump the
            // note under the notification switch in one frame:
            // the tick's change-only write set VISIBLE/GONE +
            // text with a bare setVisibility, so blocking the app
            // in system Settings snapped the fix-naming line in,
            // unblocking snapped it away, and an APP -> channel
            // flip swapped the text in one frame. The note has NO
            // live-ticking part — notiBlockedState() is re-read on
            // every 1s tick, but the value only changes when the
            // app-level switch or the channel importance actually
            // flips, at most a few times per session, and the
            // change-only guard above means steady ticks never
            // touch the view — so every change IS the structure,
            // the same class as the data-saver note (v14.68), the
            // auto-dl note (v14.67), the size note (v14.66) and
            // the sleep value (v14.65). Three edges, the settled
            // idiom throughout: a flip (APP <-> channel id,
            // VISIBLE + settled) melts 250ms via Fx.fadeIn; an
            // appear (no block -> block, GONE -> VISIBLE) fades
            // in 250ms via Fx.fadeIn — including a block landing
            // mid-fadeOut, where the view is still VISIBLE but
            // half-transparent: fadeIn cancels the fadeOut
            // animator and bumps the fade gen, so the stale
            // fadeOut end-action can never GONE the re-shown view
            // (the v14.14 strip-slide family guarantee; a flip
            // landing mid-fade flows back up from its current
            // alpha the same way); a vanish (block -> no block,
            // VISIBLE) fades out 200ms via Fx.fadeOut, whose
            // gen-guarded end-action sets GONE and restores alpha
            // to 1, so a later appear starts clean. The switch's
            // ⚠ mark stays instant — fading the whole switch
            // would fade its thumb, and marks stay instant per
            // the v14.16 settled decision. The baseline flag is
            // the existing blockedChanKnown88: the layout default
            // is "" + GONE, so without the first-read adoption
            // the first fill on create would fade the note in on
            // top of the entrance (the dataSaverNoteKnown68
            // first-read adoption). This method is now the single
            // writer of the mark + note (see refresh()): refresh()
            // used to plain-write both itself, so a block landing
            // while Settings sat in the back stack snapped in on
            // the return refresh — now that return routes through
            // this method and melts. refresh()'s call runs inside
            // Fx.themeDip when a choice changes the theme — the
            // dip animates the ROOT's alpha, so the note's own
            // alpha stays 1.0 and the settled gate does not block
            // a melt there; a block flip landing inside a dip may
            // melt the note while the root rises back, which is
            // harmless (no end-action, no strand) and the same
            // exposure the v14.66/v14.67/v14.68 notes already
            // carry from refresh()'s own call.
            String prev88 = lastBlockedChan88;
            boolean first88 = !blockedChanKnown88;
            lastBlockedChan88 = blocked;
            blockedChanKnown88 = true;
            if (btnNoti != null) { btnNoti.setText(Lang.t(this, "noti") + (blocked != null ? " ⚠" : "")); btnNoti.setChecked(Prefs.notiEnabled(this)); }
            android.widget.TextView nn = findViewById(R.id.notiNote);
            if (nn != null) {
                // v12.94: the note exists only while a block is live.
                String want88 = blocked == null ? "" : Lang.t(this, "APP".equals(blocked) ? "noti_app_blocked" : "noti_channel_blocked");
                boolean wasVisible88 = nn.getVisibility() == android.view.View.VISIBLE;
                boolean settled88 = nn.getAlpha() >= 0.999f;
                boolean melt88 = !first88 && prev88 != null && blocked != null && wasVisible88 && settled88;
                boolean appear88 = !first88 && blocked != null && (!wasVisible88 || !settled88);
                boolean vanish88 = !first88 && blocked == null && wasVisible88;
                nn.setText(want88);
                if (melt88 || appear88) {
                    if (!wasVisible88) nn.setVisibility(android.view.View.VISIBLE);
                    Fx.fadeIn(nn, 250);
                } else if (vanish88) {
                    Fx.fadeOut(nn, 200);
                } else {
                    nn.setVisibility(blocked == null ? android.view.View.GONE : android.view.View.VISIBLE);
                }
            }
        } catch (Exception ignored) {}
    }

    // v10.86: the live channel the service actually posts to, when
    // it is blocked — or null. Reads the same "dhamma" prefs key
    // the service's resolveChannelId() migrates (default
    // "playback_media", the service's CHANNEL_ID) and asks the
    // system for that channel's live importance, so this is never
    // a stale flag: a channel unblocked in system Settings reads
    // healthy on the next refresh, and a channel the service just
    // migrated away from is no longer the stored id. A NONE
    // channel is one silent-drop class the v10.74–v10.77
    // service fixes cannot surface on their own — posting to it
    // succeeds and throws nothing, while the app-level Allow stays
    // ON, so without this check the listener has no screen anywhere
    // that says why no card ever appears. The other class is the
    // app-level switch itself (appNotiBlocked() below, v12.27).
    // IMPORTANCE_NONE only: a LOW/MIN channel still shows in
    // the shade, so it is not a "no notification at all" case
    // and earns no warning.
    private String blockedChannelId() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) return null;
            String id = getSharedPreferences("dhamma", MODE_PRIVATE).getString("notiChannelId", "playback_media");
            if (id == null || id.length() == 0) return null;
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm == null) return null;
            android.app.NotificationChannel ch = nm.getNotificationChannel(id);
            if (ch != null && ch.getImportance() == android.app.NotificationManager.IMPORTANCE_NONE) return id;
            return null;
        } catch (Exception ignored) { return null; }
    }

    // v12.27: the app-level switch — the second silent-drop class
    // blockedChannelId() above cannot see. areNotificationsEnabled()
    // is false when the listener turned the app's notifications off
    // in system Settings (or denied POST_NOTIFICATIONS on API 33+);
    // posting to any channel then drops silently, exactly like a
    // NONE channel, while the channel itself stays healthy — so
    // the v10.86 mark + note stayed silent for it and nothing on
    // any screen said why no card ever appears. SDK>=26 gate
    // mirrors blockedChannelId(); the in-app toggle is irrelevant
    // here, since a blocked app-level switch silences even the
    // button-less plain card the toggle-off path posts.
    private boolean appNotiBlocked() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) return false;
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            return !nm.areNotificationsEnabled();
        } catch (Exception ignored) { return false; }
    }

    // v12.27: one combined blocked state for the ⚠ mark, the note
    // and the long-press target, so the three can never disagree:
    // "APP" when the app-level switch is off (fix at the app page
    // first — the channel page cannot help while the app is off),
    // otherwise the blocked channel id, otherwise null. "APP" can
    // never collide with a channel id (the ids are playback_media
    // / playback_media2, fixed in AudioService), so the v11.88
    // change-only cache can hold this string as-is.
    private String notiBlockedState() {
        try {
            if (appNotiBlocked()) return "APP";
            return blockedChannelId();
        } catch (Exception ignored) { return null; }
    }

    private void refresh() {
        // v10.50: keep-screen-on was honoured on the Room, Talks, library
        // and (v10.49) Main windows but never on Settings itself — the
        // fifth screen with a mini-player strip. Toggling it ON here
        // flipped only the label while this window stayed dimmable
        // mid-listen, and a fresh Settings open never set the flag at
        // all. One live read here covers all three paths because
        // refresh() runs on fresh open, on every onResume and inside
        // the toggle's dip runnable, mirroring the Main v10.49
        // onResume block; the else-clear drops a flag a previous
        // visit set when the setting is now off.
        if (Prefs.keepScreenOn(this))
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean night = Prefs.isNight(this);
        Fx.applySystemBars(this, night); // v13.07: bars follow the theme
        int ink = night ? Color.parseColor("#FFF6E0") : Color.parseColor("#3B2314");
        int muted = night ? Color.parseColor("#C9BBA3") : Color.parseColor("#7A6A58");
        root.setBackgroundResource(night ? R.drawable.bg_gradient_night : R.drawable.bg_gradient_day);
        // v1.58: the inner content layout has its own parchment
        // background, which used to cover the ScrollView's night
        // background entirely — night mode left white labels on a
        // light background, i.e. invisible. Colour the content too.
        View content = findViewById(R.id.content);
        if (content != null)
            content.setBackgroundResource(night ? R.drawable.bg_gradient_night : R.drawable.bg_gradient_day);
        // v12.94: no cards remain — rows sit on the screen background.
        // v14.14 (L5, sixth pass slice 15): the titleText field
        // was the only bare deref left in refresh() — every
        // other view here is null-guarded, and R.id.titleText
        // exists in the layout so this is unreachable today,
        // the same class as the Talks L1 setSelection guard
        // (v14.09). Guard all three sites; a null titleText
        // now skips the title writes and the rest of refresh()
        // still runs.
        if (titleText != null) titleText.setTextColor(night ? Color.parseColor("#C9A227") : Color.parseColor("#7A2E1F"));
        // v1.96: this screen never followed the font-size setting it
        // exists to change — its title, labels, notes and buttons
        // stayed at fixed layout sizes, so a large-text listener set
        // ကြီး elsewhere and still read small text here. Scale every
        // existing text element with the same steps as the other
        // screens (labels 14/16/20, notes 12/13/16, buttons 14/16/18,
        // title 22/26/32); refresh() runs on create, on return and on
        // every choice tap, so picking ကြီး resizes this screen at once.
        int fs = Prefs.fontSize(this);
        float lbl = fs == 0 ? 14 : (fs == 1 ? 16 : 20);
        float note = fs == 0 ? 12 : (fs == 1 ? 13 : 16);
        float btn = fs == 0 ? 14 : (fs == 1 ? 16 : 18);
        if (titleText != null) titleText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, fs == 0 ? 22 : (fs == 1 ? 26 : 32));
        // v16.67 (slice 2979, D1): six row labels added after
        // this loop froze (widget, ad-choose, backup, restore,
        // check-update, share-app) never got ink or font size
        // -- layout @color/ink #3B2314 at fixed 16sp, near-
        // invisible on the night gradient and stuck small at
        // large font, while their byte-identical layout
        // siblings go warm-white and 20sp. They join the loop;
        // day + normal font render exactly as before (the
        // layout values are the day values).
        int[] labelIds = {R.id.labelLanguage, R.id.labelFont, R.id.labelAltar, R.id.lblRepeat, R.id.lblSleep, R.id.lblStatsTotal, R.id.lblStatsStreak, R.id.lblStatsTop, R.id.lblClearData, R.id.lblVersion, R.id.btnDownloaded, R.id.btnTeam, R.id.btnPolicy, R.id.btnWidget, R.id.labelAdChoose, R.id.lblBackup, R.id.lblRestore, R.id.btnCheckUpdate, R.id.btnShareApp};
        for (int id : labelIds) { TextView lv = findViewById(id); if (lv != null) { lv.setTextColor(ink); lv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, lbl); } }
        // v12.94: section headers — small muted caps, not card titles.
        for (int id : new int[]{R.id.secAppearance, R.id.secPlayback, R.id.secStats, R.id.secNoti, R.id.secData, R.id.secAbout}) { TextView hv = findViewById(id); if (hv != null) { hv.setTextColor(muted); hv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, note); } }
        for (int id : new int[]{R.id.notiNote, R.id.autoDlNote, R.id.dataSaverNote, R.id.downloadedSizeNote, R.id.aboutSrc}) { TextView nv = findViewById(id); if (nv != null) { nv.setTextColor(muted); nv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, note); } }
        // v13.35: no second Prefs.fontSize read here — fs above is reused below (was int f).
        // v14.69 (slice 1726): refreshBlockedChannelMark88() is now
        // the single writer of the ⚠ mark + note — refresh() used
        // to plain-write both itself (the cache sync above + the
        // btnNoti write + the nn0 block in the tail), so a block
        // landing while Settings sat in the back stack snapped the
        // note in on the return refresh; the return now routes
        // through the method and melts (see there). The combined
        // notiBlockedState() ("APP" for the app-level switch, else
        // the blocked channel id) is read inside the method, so the
        // mark + note + long-press target still name the same block
        // (v10.86/v12.27), and the method owns the change-only
        // cache, so the 1s tick never rewrites what this refresh
        // just drew (v11.88).
        refreshBlockedChannelMark88();
        // v12.94: switches show the label only — the thumb IS the on/off
        // state now (no more "label: ဖွင့်/ပိတ်" text). Value rows show
        // the value only; their labels live in lblRepeat/lblSleep below.
        if (btnAutoplay != null) { btnAutoplay.setText(Lang.t(this, "autoplay")); btnAutoplay.setChecked(Prefs.autoplay(this)); }
        int rm = Prefs.repeatMode(this);
        if (btnRepeat != null) btnRepeat.setText(rm == 0 ? Lang.t(this, "off") : rm == 1 ? Lang.t(this, "repeat_all") : Lang.t(this, "repeat_one"));
        if (btnShuffle != null) { btnShuffle.setText(Lang.t(this, "shuffle")); btnShuffle.setChecked(Prefs.shuffleOn(this)); }
        if (btnBackground != null) { btnBackground.setText(Lang.t(this, "background")); btnBackground.setChecked(Prefs.backgroundEnabled(this)); }
        if (btnKeepScreen != null) { btnKeepScreen.setText(Lang.t(this, "keep_screen")); btnKeepScreen.setChecked(Prefs.keepScreenOn(this)); }
        if (btnThemeAuto != null) { btnThemeAuto.setText(Lang.t(this, "auto_theme")); btnThemeAuto.setChecked(Prefs.autoTheme(this)); }
        int sl = Prefs.sleepMinutes(this);
        if (btnSleep != null) btnSleep.setText(sl == 0 ? Lang.t(this, "off") : sl + Lang.t(this, "sleep_min"));
        if (btnFx != null) { btnFx.setText(Lang.t(this, "fx")); btnFx.setChecked(Prefs.fxEnabled(this)); }
        refreshDataSaverButton54(); // v7.54: extracted verbatim, see below
        // v12.68: Wi-Fi auto-download toggle + status line — the
        // data-saver shape (label + on/off on the button, live note
        // under it): the note says when the last background check
        // ran and how many new talks it downloaded, or that no
        // check has run yet.
        if (btnAutoDl != null) { btnAutoDl.setText(Lang.t(this, "ad_auto_dl")); btnAutoDl.setChecked(Prefs.autoDlEnabled(this)); }
        refreshAutoDlNote79(); // v13.80: one writer for the note (see above)
        // v13.80: the "check now" action line — visible only while
        // the toggle is ON (the job cannot run while off); gold like
        // the strip title, at the button text step so it reads as a
        // tap target, label re-read from Lang on every refresh.
        android.widget.TextView adCheck = findViewById(R.id.autoDlCheckNow);
        if (adCheck != null) {
            adCheck.setText(Lang.t(this, "ad_check_now"));
            adCheck.setTextColor(Color.parseColor("#C9A227"));
            adCheck.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn);
            // v15.27 (slice 1794): the line melts in/out instead of popping — the last raw visibility flip in refresh(), now through Fx.crossfadeCheckNow: the toggle tap morphs the switch and dips the root, refresh() runs at the dip bottom (root alpha 0.55), and the gold line used to appear/vanish in one frame under the tapped toggle while the screen rose back. The text / colour / size above stay instant (values, not appearance changes, per the v14.16 settled decision); the tap routing (:500 listener, scheduleSoon/cancel, toasts) is untouched — the melt changes appearance only.
            Fx.crossfadeCheckNow(adCheck, Prefs.autoDlEnabled(this));
        }
        // v4.13: live network note on the existing data-saver
        // button (Spotify-style context, no new view): the gate
        // only matters on mobile data, so the button now says
        // which network the phone is actually on right now
        // ("· Wi-Fi" / "· မိုဘိုင်း", blank when unknown).
        // refresh() runs on every onResume, so the note follows
        // a Wi-Fi/mobile switch without reopening Settings; a
        // lookup failure never changes the on/off value itself.
        // v1.96 (cont.): every choice/action button on this screen,
        // including the ones only wired in onCreate, at the same step.
        Button[] allBtns = {btnNoti, btnAutoplay, btnShuffle, btnBackground, btnKeepScreen, btnThemeAuto, btnFx, btnDataSaver, btnAutoDl};
        // v12.94: switches need their label colour here — the layout's
        // fixed @color/ink would stay dark brown at night.
        for (Button b : allBtns) if (b != null) { b.setTextColor(ink); b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); }
        // v12.94: no raised buttons remain — the reset row is plain red
        // text; value texts read muted at the button step, like the
        // font/language values above.
        android.widget.TextView rst = findViewById(R.id.btnResetAll);
        if (rst != null) { rst.setTextColor(night ? Color.parseColor("#EF9A9A") : Color.parseColor("#C0392B")); rst.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); }
        for (int id : new int[]{R.id.btnRepeat, R.id.btnSleep, R.id.versionValue}) { TextView vv = findViewById(id); if (vv != null) { vv.setTextColor(muted); vv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } }
        // v3.76: every Settings text now reads from Lang — title, section
        // labels, font/language values, switch labels, value rows, action
        // rows and the version row (live versionName, so it can never lag
        // behind the build again). refresh() runs on create, on return and
        // inside every choice dip, so a language tap re-reads the whole
        // screen at the dip. Talk/sayadaw names are content, not chrome,
        // and are deliberately untouched by Lang.
        if (titleText != null) titleText.setText(Lang.t(this, "settings"));
        setLabelText(R.id.labelLanguage, "lang_label");
        setLabelText(R.id.labelAltar, "altar_photo");
        setLabelText(R.id.labelAdChoose, "ad_choose");
        setLabelText(R.id.labelFont, "font_label");
        setLabelText(R.id.lblRepeat, "repeat");
        setLabelText(R.id.lblSleep, "sleep");
        // v13.18: the five section headers + version/clear-data
        // labels were the last hardcoded-Burmese chrome on this
        // screen — in every other UI language they stayed Burmese
        // while the rest of the screen followed the language tap.
        // They now read from Lang like the other labels (refresh
        // runs on create, on return and inside every choice dip).
        setLabelText(R.id.secAppearance, "sec_appearance");
        setLabelText(R.id.secPlayback, "sec_playback");
        setLabelText(R.id.secStats, "hs_title"); // v16.04 (slice 2292): the stats section title reuses the History screen's own title — no new Lang key
        setLabelText(R.id.secNoti, "sec_noti");
        setLabelText(R.id.secData, "sec_data");
        setLabelText(R.id.secAbout, "sec_about");
        setLabelText(R.id.lblClearData, "clear_data");
        setLabelText(R.id.lblBackup, "data_backup_lists"); // v15.48 (slice 1957)
        setLabelText(R.id.lblRestore, "data_restore_lists"); // v15.49 (slice 1959)
        setLabelText(R.id.lblVersion, "version");
        if (fontValue != null) { setValueText3021(fontValue, fs == 0 ? Lang.t(this, "font_small") : fs == 1 ? Lang.t(this, "font_normal") : Lang.t(this, "font_large"), 1); fontValue.setTextColor(muted); fontValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } // v16.71 (slice 3021, D2)
        if (langValue != null) { setValueText3021(langValue, Lang.NAMES[Lang.index(this)], 2); langValue.setTextColor(muted); langValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } // v16.71 (slice 3021, D2)
        // v15.44 (slice 1935): the altar row's value — the
        // chosen photo's theme name, or the random word while
        // no photo is fixed.
        if (altarValue != null) { String n35 = altarPhotoName35(); setValueText3021(altarValue, n35 == null ? Lang.t(this, "altar_random") : n35, 4); altarValue.setTextColor(muted); altarValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } // v16.71 (slice 3021, D2)
        // v16.50 (slice 2815, D3): the altar row shows the fixed
        // shrine photo itself, not just its name -- the picker's
        // own cached thumbnail (slice 2798), so no second decode.
        // Random (or a failed decode) keeps the thumbnail gone:
        // no single photo is chosen, so none is shown. Written
        // here beside the value, so a pick or long-press reset
        // repaints it inside the same dip. No new Lang key.
        // v16.71 (slice 3022, D3): the writer melts the
        // change instead of snapping bitmap + visibility.
        if (altarRowThumb != null) {
            int fixed2815 = Prefs.altarPhoto(this);
            android.graphics.Bitmap bmp2815 = AltarPick.isFixed(fixed2815)
                    ? altarThumb2798(fixed2815) : null;
            setAltarThumb3022(fixed2815, bmp2815); // v16.71 (slice 3022, D3)
        }
        // v15.46 (slice 1947): the auto-download scope row's value —
        // how many star favourites the job may check (the effective
        // scope, all of them while nothing is chosen). Latin digits,
        // like the app's other counts.
        if (adChooseValue != null) { int n47 = AutoDlScope.scope(Prefs.favNames(this), Prefs.autoDlChosen(this)).size(); setAdChooseText3014(n47 + " " + Lang.t(this, "ad_sayadaws")); adChooseValue.setTextColor(muted); adChooseValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } // v16.70 (slice 3014, D5)
        if (backupValue != null) { refreshBackupCount3023(); backupValue.setTextColor(muted); backupValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn); } // v16.71 (slice 3023, D4)
        // v11.93: the two "›" chevrons had no id, so refresh() never
        // recoloured them — they kept day muted-brown at night and
        // nearly vanished on the dark card. Same night-grey as the
        // values beside them.
        // v16.67 (slice 2979, D1): the widget/backup/restore
        // chevrons join the recolour loop -- they kept day
        // muted-brown at night beside their now-warm labels.
        for (int id : new int[]{R.id.fontChevron, R.id.langChevron, R.id.altarChevron, R.id.adChooseChevron, R.id.repeatChevron, R.id.sleepChevron, R.id.downloadedChevron, R.id.clearChevron, R.id.teamChevron, R.id.policyChevron, R.id.checkUpdateChevron, R.id.shareAppChevron, R.id.widgetChevron, R.id.backupChevron, R.id.restoreChevron}) { TextView cv = findViewById(id); if (cv != null) cv.setTextColor(muted); }
        // v12.94: the long Android-rules paragraph is gone — the note
        // under the notification row appears ONLY while a block is live
        // (v10.86/v12.27), naming the fix; healthy phones see no note
        // at all, like Spotify. The ⚠ mark on the switch stays either way.
        // v14.69 (slice 1726): the note is written by
        // refreshBlockedChannelMark88() above (single writer) — the
        // plain write that used to sit here would cut a melt in
        // flight short on a return refresh, so it is gone.
        setBtnText(R.id.btnDownloaded, "downloaded");
        refreshDownloadedButton53(false); // v14.94: refresh() adopts instantly — themeDip owns the motion on toggle taps (v14.65 rule)
        refreshStatsSection2292(); // v16.04 (slice 2292): the stats section refreshes with the rest of the screen (fresh open, every onResume, every choice tap)
        setBtnText(R.id.btnResetAll, "reset");
        setLabelText(R.id.aboutSrc, "footer_src");
        setBtnText(R.id.btnTeam, "team_btn");
        setBtnText(R.id.btnPolicy, "policy_btn");
        setBtnText(R.id.btnCheckUpdate, "upd_check");
        setBtnText(R.id.btnShareApp, "about_share_app"); // v15.47 (slice 1948)
        setBtnText(R.id.btnWidget, "settings_add_widget"); // v15.51 (slice 1970)
        // v16.50 (slice 2814, D2): the widget row now says when
        // the widget already sits on the home screen -- a gold
        // check value, shown only while placed. Placed truth is
        // the AppWidgetManager id list for DhammaWidgetProvider
        // (the provider's own refresh idiom); refresh() runs on
        // create, every onResume and every choice tap, so
        // returning from the pin dialog updates it. Guarded: a
        // launcher quirk must never crash Settings. No new
        // Lang key (check glyph only).
        if (widgetValue != null) {
            boolean placed2814 = false;
            try {
                int[] ids2814 = android.appwidget.AppWidgetManager.getInstance(this)
                        .getAppWidgetIds(new android.content.ComponentName(this, DhammaWidgetProvider.class));
                placed2814 = ids2814 != null && ids2814.length > 0;
            } catch (Exception ignored) {}
            widgetValue.setText("\u2713");
            widgetValue.setTextColor(android.graphics.Color.parseColor("#C9A227"));
            widgetValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, btn);
            setWidgetCheck3032(placed2814); // v16.72 (slice 3032, D3): fades like the melted values beside it
        }
        TextView vv2 = findViewById(R.id.versionValue);
        if (vv2 != null) {
            String vn = "";
            try { vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
            catch (Exception ignored) {}
            vv2.setText("v" + vn);
        }
        // v3.71: the return-dip cache lives here, not in onCreate
        // alone — refresh() runs on create, on return, on every
        // choice tap and inside every dip swap, so syncing here
        // means the cache always names the theme/font this screen
        // last actually drew. A tap made in Settings itself therefore
        // never looks like a "change since last draw" on the next
        // return; only a change landing while Settings sits in the
        // back stack does. `night`/`fs` are this call's own drawn
        // values, so no extra Prefs read is needed.
        cachedStNight = night;
        cachedStFont = fs;
    }
}
