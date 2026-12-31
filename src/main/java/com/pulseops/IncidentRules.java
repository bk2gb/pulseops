package com.pulseops;

/** Open after 3 failures in a row, close after 2 successes in a row. */
public final class IncidentRules {
    public enum Action { NONE, OPEN, CLOSE }
    public record Result(int fails, int oks, Action action) {}

    public static Result apply(int fails, int oks, boolean open, boolean ok) {
        int f = ok ? 0 : fails + 1;
        int s = ok ? oks + 1 : 0;
        Action a = !open && f >= 3 ? Action.OPEN : open && s >= 2 ? Action.CLOSE : Action.NONE;
        return new Result(f, s, a);
    }
}
