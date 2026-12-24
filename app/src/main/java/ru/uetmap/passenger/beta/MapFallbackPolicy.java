package ru.uetmap.passenger.beta;

/** Main-document HTTP failures only; an image/API error must not hide a usable map. */
final class MapFallbackPolicy {
    static final String START_URL = "https://uet-map.ru/";

    private MapFallbackPolicy() {}

    static boolean onHttpError(boolean mainFrame, int status, String url) {
        return mainFrame && status >= 500 && status < 600 && url != null
                && (START_URL.equals(url) || url.startsWith(START_URL + "?"));
    }
}
