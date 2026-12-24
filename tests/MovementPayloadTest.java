package ru.uetmap.passenger.beta;

public final class MovementPayloadTest {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        expect(ClosureSnapshot.parse("[]").isEmpty(), "empty list");
        var one = ClosureSnapshot.parse("[{\"closure_id\":641,\"passenger_alert\":{\"title\":\"Октябрьская\"},"
                + "\"affected_routes\":[1,\"22\"]}]");
        expect(one.get("641").equals("Октябрьская · Маршруты: 1, 22"), "public closure field mapping");
        var fallback = ClosureSnapshot.parse("[{\"closure_id\":\"x\",\"blocked_segment\":{\"title\":\"Мост\"}}]");
        expect(fallback.get("x").equals("Мост"), "fallback details");
        rejected("{\"status\":\"error\"}");
        rejected("[{\"passenger_alert\":{}}]");
        rejected("[{\"closure_id\":1},{\"closure_id\":\"1\"}]");
        rejected("[{\"closure_id\":true}]");
        rejected("[{\"closure_id\":null}]");
        rejected("[{\"closure_id\":\"\"}]");
        rejected("[null]");
        rejected("[{\"closure_id\":1},]");
        rejected("[{\"closure_id\":1}");
        rejected("[] {}");
        rejected("[{'closure_id':1}]");
        System.out.println("PASS: " + assertions + " Android JSON payload assertions");
    }

    private static void rejected(String value) throws Exception {
        boolean rejected = false;
        try {
            ClosureSnapshot.parse(value);
        } catch (org.json.JSONException | java.io.IOException expected) {
            rejected = true;
        }
        expect(rejected, "reject malformed payload: " + value);
    }

    private static void expect(boolean accepted, String name) {
        if (!accepted) throw new AssertionError(name);
        assertions++;
    }
}
