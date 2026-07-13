package com.alphamonitor.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the human-readable "hold horizon" strings produced by
 * {@code HedgeAdvisor} and {@code AccumulationPlanner} (e.g.
 * "35-70 minutes", "2-4 hours", "12 hours - 2 days") into a concrete
 * number of minutes, so the system can determine when a prediction's
 * outcome should be checked.
 *
 * For ranged horizons, the upper bound is used as the "due" time —
 * this gives the prediction the full benefit of the predicted window
 * before being marked as resolved.
 */
public final class HorizonParser {

    private HorizonParser() {}

    private static final Pattern NUMBER_UNIT = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(minute|min|hour|hr|week|wk|day|d)s?", Pattern.CASE_INSENSITIVE);

    /** Fallback horizon if a string can't be parsed (1 hour). */
    public static final long DEFAULT_MINUTES = 60;

    /**
     * Parses a horizon string and returns the upper-bound duration in minutes.
     * If the string contains multiple numeric quantities (e.g. a range or a
     * mixed "12 hours - 2 days"), the largest equivalent-minutes value is used.
     * Returns {@link #DEFAULT_MINUTES} if nothing could be parsed.
     */
    public static long toMinutes(String horizon) {
        if (horizon == null || horizon.isBlank()) return DEFAULT_MINUTES;

        Matcher m = NUMBER_UNIT.matcher(horizon);
        long maxMinutes = -1;

        while (m.find()) {
            double value = Double.parseDouble(m.group(1));
            String unit = m.group(2).toLowerCase();
            long minutes;
            if (unit.startsWith("min")) {
                minutes = Math.round(value);
            } else if (unit.startsWith("hour") || unit.equals("hr")) {
                minutes = Math.round(value * 60);
            } else if (unit.startsWith("week") || unit.equals("wk")) {
                minutes = Math.round(value * 60 * 24 * 7);
            } else { // day / d
                minutes = Math.round(value * 60 * 24);
            }
            if (minutes > maxMinutes) {
                maxMinutes = minutes;
            }
        }

        return maxMinutes > 0 ? maxMinutes : DEFAULT_MINUTES;
    }
}
