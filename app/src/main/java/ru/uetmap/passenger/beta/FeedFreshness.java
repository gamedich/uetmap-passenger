package ru.uetmap.passenger.beta;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

final class FeedFreshness {
    private static final long MAX_HTTP_AGE_MS = 5 * 60 * 1000L;

    static boolean accepts(String mime, String date, String age, long now) {
        if (mime == null || !mime.split(";", 2)[0].trim().equalsIgnoreCase("application/json")
                || date == null) return false;
        SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getTimeZone("GMT"));
        ParsePosition parsed = new ParsePosition(0);
        Date serverTime = format.parse(date, parsed);
        if (serverTime == null || parsed.getIndex() != date.length()
                || Math.abs(now - serverTime.getTime()) > MAX_HTTP_AGE_MS) return false;
        return age == null || (age.matches("[0-9]{1,9}") && Long.parseLong(age) <= 60);
    }
}
