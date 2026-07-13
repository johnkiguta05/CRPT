package com.alphamonitor.util;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * Shared number/price formatting helpers so the UI displays values
 * consistently (e.g. small-cap coin prices with more decimal places).
 */
public final class FormatUtils {

    private FormatUtils() {}

    /**
     * Formats a USD price with a sensible number of decimal places
     * depending on magnitude (mirrors typical exchange UI behaviour).
     * For sub-cent "micro-cap" prices (e.g. SHIB-style coins trading at
     * $0.000005), decimal places scale down with magnitude so the price
     * keeps roughly 4 significant figures instead of being truncated to a
     * fixed 6 decimal places \u2014 a fixed cutoff makes an entry and a target
     * that differ by a fraction of a cent display as visually identical.
     */
    public static String price(double p) {
        if (p >= 1000) {
            NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
            nf.setMaximumFractionDigits(0);
            return "$" + nf.format(p);
        } else if (p >= 1) {
            return "$" + new DecimalFormat("0.000").format(p);
        } else if (p >= 0.01) {
            return "$" + new DecimalFormat("0.0000").format(p);
        } else if (p >= 0.000001) {
            // Scale decimals to keep ~4 significant figures: e.g. 0.0012345
            // needs 7 places, 0.000005033 needs 10 places.
            int leadingZeros = (int) Math.ceil(-Math.log10(p));
            int decimals = Math.max(6, leadingZeros + 3);
            return "$" + new DecimalFormat("0." + "0".repeat(decimals)).format(p);
        } else if (p > 0) {
            // Extremely small (sub-millionth) prices: fall back to
            // scientific-style precision via a high fixed decimal count
            // rather than rendering as "$0.000000".
            return "$" + new DecimalFormat("0.00000000000").format(p);
        } else {
            return "$0.00";
        }
    }

    /**
     * Formats large numbers (e.g. trading volume) using K / M / B suffixes.
     */
    public static String compactNumber(double v) {
        if (v >= 1_000_000_000) {
            return new DecimalFormat("0.0").format(v / 1_000_000_000) + "B";
        } else if (v >= 1_000_000) {
            return new DecimalFormat("0.0").format(v / 1_000_000) + "M";
        } else if (v >= 1_000) {
            return new DecimalFormat("0").format(v / 1_000) + "K";
        }
        return new DecimalFormat("0").format(v);
    }

    /**
     * Formats a percentage with a sign prefix, e.g. "+3.25%" or "-1.10%".
     */
    public static String percent(double p) {
        String sign = p >= 0 ? "+" : "";
        return sign + new DecimalFormat("0.00").format(p) + "%";
    }

    /**
     * Formats a generic decimal to one place, used for scores/ratios.
     */
    public static String oneDecimal(double v) {
        return new DecimalFormat("0.0").format(v);
    }
}
