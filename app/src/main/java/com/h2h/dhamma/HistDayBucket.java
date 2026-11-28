package com.h2h.dhamma;

// v16.13 (slice 2397, D1): the History day bucket for a last-heard
// stamp — which day-group header a row belongs under. Buckets:
// 0 Today, 1 Yesterday, 2 This week (2-6 days ago), 3 Earlier (7+
// days). The boundaries are the device's own calendar days
// (midnight to midnight, Calendar.add so a DST day still counts as
// one day), never a new date format — the Prefs stats-day
// yyyy-MM-dd helpers are the shape, the Calendar day is the
// comparison. A pre-timestamp stamp (lastMs <= 0) reads Earlier:
// every listen since v12.82 refreshes lastMs and moves the row to
// index 0 of the store, so under the recency sort (store order, most
// recent first) a legacy row can only sit below every stamped row;
// and the Activity's change-on-walk build keeps each header true to
// the rows beneath it even for a hand-edited store where one sits
// higher. Pure, no Android types beyond Calendar, so a sim can pin
// the bucket constants by text.
public class HistDayBucket {
    static final int TODAY = 0;
    static final int YESTERDAY = 1;
    static final int WEEK = 2;
    static final int EARLIER = 3;

    static int bucket(long lastMs) {
        if (lastMs <= 0) return EARLIER;
        java.util.Calendar today = java.util.Calendar.getInstance();
        today.set(java.util.Calendar.HOUR_OF_DAY, 0);
        today.set(java.util.Calendar.MINUTE, 0);
        today.set(java.util.Calendar.SECOND, 0);
        today.set(java.util.Calendar.MILLISECOND, 0);
        long todayStart = today.getTimeInMillis();
        if (lastMs >= todayStart) return TODAY;
        java.util.Calendar yest = (java.util.Calendar) today.clone();
        yest.add(java.util.Calendar.DAY_OF_MONTH, -1);
        if (lastMs >= yest.getTimeInMillis()) return YESTERDAY;
        java.util.Calendar week = (java.util.Calendar) today.clone();
        week.add(java.util.Calendar.DAY_OF_MONTH, -6);
        if (lastMs >= week.getTimeInMillis()) return WEEK;
        return EARLIER;
    }
}
