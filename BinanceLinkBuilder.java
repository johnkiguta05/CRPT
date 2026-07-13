package com.alphamonitor.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Builds links to Binance's website, pre-filling whatever the URL's query
 * parameters support (e.g. the Convert page's from/to coin selectors).
 *
 * Deliberately does NOT call any Binance API to execute a conversion \u2014
 * Binance's Convert feature is an authenticated, account-specific action
 * with no public API for automated execution. This only builds a URL that
 * opens the user's own browser to Binance's own Convert page with the coin
 * pair pre-selected, so the user reviews Binance's live quote and clicks
 * "Convert" themselves. No funds move without that manual confirmation.
 */
public final class BinanceLinkBuilder {

    private static final String CONVERT_BASE_URL = "https://www.binance.com/en/convert";

    private BinanceLinkBuilder() {}

    /**
     * Builds a Binance Convert page URL with the "from" and "to" coins
     * pre-selected. Amount is not passed as a query parameter because
     * Binance's Convert page does not support pre-filling the amount via
     * URL \u2014 the user enters it directly on the page, where they can also
     * see Binance's live, authoritative quote before confirming.
     *
     * @param fromSymbol the asset being sold/converted from, e.g. "USDT"
     * @param toSymbol   the asset being bought/converted to, e.g. "BTC"
     */
    public static String buildConvertUrl(String fromSymbol, String toSymbol) {
        String from = urlEncode(fromSymbol.toUpperCase());
        String to = urlEncode(toSymbol.toUpperCase());
        return CONVERT_BASE_URL + "?fromCoin=" + from + "&toCoin=" + to;
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
