package ru.uetmap.passenger.beta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure state transition; caller must only supply a validated, fresh snapshot. */
final class ClosureChanges {
    static final long REBASE_AFTER_MS = 6 * 60 * 60 * 1000L;
    static final long CONFIRM_AFTER_MS = 10 * 60 * 1000L;

    static final class Entry {
        final String detail;
        final long missingSince;
        Entry(String detail, long missingSince) { this.detail = detail; this.missingSince = missingSince; }
    }

    static final class Change {
        final String id, detail;
        final boolean appeared;
        Change(String id, String detail, boolean appeared) {
            this.id = id; this.detail = detail; this.appeared = appeared;
        }
    }

    static final class Result {
        final Map<String, Entry> entries = new LinkedHashMap<>();
        final List<Change> changes = new ArrayList<>();
    }

    static Result compare(Map<String, Entry> previous, long lastChecked,
                          Map<String, String> current, long now) {
        Result result = new Result();
        boolean baseline = lastChecked <= 0 || now < lastChecked || now - lastChecked >= REBASE_AFTER_MS;
        for (Map.Entry<String, String> entry : current.entrySet()) {
            String id = entry.getKey();
            String detail = entry.getValue();
            result.entries.put(id, new Entry(detail, 0));
            if (!baseline && !previous.containsKey(id)) result.changes.add(new Change(id, detail, true));
        }
        if (!baseline) for (Map.Entry<String, Entry> item : previous.entrySet()) {
            if (current.containsKey(item.getKey())) continue;
            Entry entry = item.getValue();
            if (entry.missingSince > 0 && now - entry.missingSince >= CONFIRM_AFTER_MS) {
                result.changes.add(new Change(item.getKey(), entry.detail, false));
            } else {
                result.entries.put(item.getKey(), entry.missingSince > 0 ? entry : new Entry(entry.detail, now));
            }
        }
        return result;
    }
}
