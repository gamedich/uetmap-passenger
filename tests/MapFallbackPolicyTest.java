package ru.uetmap.passenger.beta;

public final class MapFallbackPolicyTest {
    private static int checked;
    public static void main(String[] args) {
        String map = MapFallbackPolicy.START_URL;
        check(true, true, 500, map);
        check(true, true, 503, map + "?from=offline");
        check(true, true, 599, map);
        check(false, false, 503, map);
        check(false, false, 503, map + "tiles/1/1/1.png");
        check(false, true, 404, map);
        check(false, true, 600, map);
        check(false, true, 503, null);
        System.out.println("PASS: " + checked + " offline HTTP routing assertions");
    }
    private static void check(boolean expected, boolean main, int code, String url) {
        checked++;
        if (MapFallbackPolicy.onHttpError(main, code, url) != expected)
            throw new AssertionError("case " + checked);
    }
}
