package ru.uetmap.passenger.beta;

import java.util.Map;

public final class MovementStateTest {
    private static final long MINUTE = 60 * 1000L, START = 20 * MINUTE;
    private static final Map<String, String> EMPTY = Map.of();
    private static final Map<String, String> ONE = Map.of("641", "улица Октябрьская");
    private static final String GMT = "Sat, 12 Dec 2026 22:58:54 GMT";
    private static int assertions;

    public static void main(String[] args) {
        var baseline = ClosureChanges.compare(Map.of(), 0, ONE, START);
        expect(baseline.changes.isEmpty() && baseline.entries.containsKey("641"), "no replay on opt-in");
        var absent = ClosureChanges.compare(baseline.entries, START, EMPTY, 35 * MINUTE);
        expect(absent.changes.isEmpty() && absent.entries.containsKey("641"), "one absence is not a reopening");
        var duplicate = ClosureChanges.compare(absent.entries, 35 * MINUTE, EMPTY, 36 * MINUTE);
        expect(duplicate.changes.isEmpty(), "immediate duplicate snapshot cannot confirm absence");
        var repair = ClosureChanges.compare(absent.entries, 35 * MINUTE, ONE, 50 * MINUTE);
        expect(repair.changes.isEmpty() && repair.entries.get("641").missingSince == 0, "transient disappearance reset");
        var confirmed = ClosureChanges.compare(absent.entries, 35 * MINUTE, EMPTY, 50 * MINUTE);
        expect(confirmed.changes.size() == 1 && !confirmed.changes.get(0).appeared
                && confirmed.entries.isEmpty(), "second fresh absence leaves active list");
        var repeated = ClosureChanges.compare(confirmed.entries, 50 * MINUTE, EMPTY, 65 * MINUTE);
        expect(repeated.changes.isEmpty(), "no duplicate removal");
        var newClosure = ClosureChanges.compare(repeated.entries, 65 * MINUTE, ONE, 80 * MINUTE);
        expect(newClosure.changes.size() == 1 && newClosure.changes.get(0).appeared, "new active closure");
        var editedTitle = ClosureChanges.compare(newClosure.entries, 80 * MINUTE,
                Map.of("641", "updated"), 95 * MINUTE);
        expect(editedTitle.changes.isEmpty(), "metadata edit does not alert as new");
        var expired = ClosureChanges.compare(baseline.entries, START, Map.of("642", "other"), 400 * MINUTE);
        expect(expired.changes.isEmpty() && expired.entries.containsKey("642"), "quiet rebaseline after long outage");
        var clockReset = ClosureChanges.compare(baseline.entries, START, EMPTY, 15 * MINUTE);
        expect(clockReset.changes.isEmpty(), "clock rollback cannot create alerts");

        long observed = java.time.Instant.parse("2026-12-12T22:58:55Z").toEpochMilli();
        expect(FeedFreshness.accepts("application/json; charset=utf-8", GMT, null, observed), "live response shape");
        expect(!FeedFreshness.accepts("text/html", GMT, null, observed), "HTML rejected");
        expect(!FeedFreshness.accepts("application/json", null, null, observed), "missing Date rejected");
        expect(!FeedFreshness.accepts("application/json", GMT + " junk", null, observed), "malformed Date rejected");
        expect(!FeedFreshness.accepts("application/json", GMT, "61", observed), "cached response rejected");
        expect(!FeedFreshness.accepts("application/json", GMT, "oops", observed), "malformed Age rejected");
        expect(!FeedFreshness.accepts("application/json", GMT, null, observed + 6 * MINUTE), "old Date rejected");
        expect(!FeedFreshness.accepts("application/json", GMT, null, observed - 6 * MINUTE), "future Date rejected");
        System.out.println("PASS: " + assertions + " movement state and freshness assertions");
    }

    private static void expect(boolean accepted, String name) {
        if (!accepted) throw new AssertionError(name);
        assertions++;
    }
}
