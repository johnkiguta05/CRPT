package com.alphamonitor.service;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight client for Binance's public REST API.
 * Only read-only, unauthenticated endpoints are used (no API key required).
 */
public class BinanceClient {

    private static final String BASE_URL = "https://api.binance.com";
    private final HttpClient httpClient;

    public BinanceClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * Fetches 24hr ticker statistics (price, % change, volume) for the given symbols.
     *
     * @param symbols list of trading pairs, e.g. ["BTCUSDT", "ETHUSDT"]
     * @return JSON array of ticker objects
     */
    public JSONArray get24hrTickers(List<String> symbols) throws IOException, InterruptedException {
        JSONArray symbolsJson = new JSONArray(symbols);
        String encoded = URLEncoder.encode(symbolsJson.toString(), StandardCharsets.UTF_8);
        String url = BASE_URL + "/api/v3/ticker/24hr?symbols=" + encoded;

        String body = sendGet(url);
        return new JSONArray(body);
    }

    /**
     * Fetches candlestick (kline) data for a symbol and interval.
     *
     * @param symbol   trading pair, e.g. "BTCUSDT"
     * @param interval Binance interval string, e.g. "1m", "5m", "15m", "1h", "4h"
     * @param limit    number of candles to retrieve
     * @return list of Candle objects, oldest first
     */
    public List<Candle> getKlines(String symbol, String interval, int limit) throws IOException, InterruptedException {
        String url = BASE_URL + "/api/v3/klines?symbol=" + symbol
                + "&interval=" + interval
                + "&limit=" + limit;

        String body = sendGet(url);
        JSONArray raw = new JSONArray(body);

        List<Candle> candles = new ArrayList<>();
        for (int i = 0; i < raw.length(); i++) {
            JSONArray k = raw.getJSONArray(i);
            Candle c = new Candle();
            c.openTime = k.getLong(0);
            c.open = Double.parseDouble(k.getString(1));
            c.high = Double.parseDouble(k.getString(2));
            c.low = Double.parseDouble(k.getString(3));
            c.close = Double.parseDouble(k.getString(4));
            c.volume = Double.parseDouble(k.getString(5));
            candles.add(c);
        }
        return candles;
    }

    /**
     * Fetches every actively-trading USDT spot pair on Binance, ranked by
     * 24h quote volume (most liquid first), and returns up to {@code limit}
     * symbols. This replaces a fixed hardcoded coin list with the real,
     * current set of coins Binance actually lists \u2014 so the scanner covers
     * far more of Binance's market without the list going stale as new
     * coins launch or old ones get delisted.
     *
     * Filters out leveraged tokens (symbols ending in UP/DOWN/BULL/BEAR)
     * and stablecoin-vs-stablecoin pairs, since these aren't meaningful
     * momentum/accumulation candidates.
     *
     * @param limit maximum number of symbols to return (use a sane cap;
     *              scanning hundreds of pairs across multiple timeframes
     *              is slow and risks Binance rate limits)
     */
    public List<String> getTopUsdtPairsByVolume(int limit) throws IOException, InterruptedException {
        String exchangeInfoBody = sendGet(BASE_URL + "/api/v3/exchangeInfo");
        JSONObject exchangeInfo = new JSONObject(exchangeInfoBody);
        JSONArray symbolsArray = exchangeInfo.getJSONArray("symbols");

        List<String> candidateSymbols = new ArrayList<>();
        for (int i = 0; i < symbolsArray.length(); i++) {
            JSONObject s = symbolsArray.getJSONObject(i);
            String symbol = s.getString("symbol");
            String status = s.optString("status", "");
            String quoteAsset = s.optString("quoteAsset", "");
            String baseAsset = s.optString("baseAsset", "");

            if (!"TRADING".equals(status)) continue;
            if (!"USDT".equals(quoteAsset)) continue;
            if (isLeveragedToken(baseAsset)) continue;
            if (isStablecoin(baseAsset)) continue; // e.g. USDCUSDT isn't a momentum/accumulation candidate

            candidateSymbols.add(symbol);
        }

        // Rank by 24h quote volume so the most liquid (and most realistically
        // tradeable) coins are prioritized. Binance's ticker endpoint allows
        // batches; chunk requests to stay well under URL length limits.
        List<Ticker> ranked = new ArrayList<>();
        int chunkSize = 100;
        for (int i = 0; i < candidateSymbols.size(); i += chunkSize) {
            List<String> chunk = candidateSymbols.subList(i, Math.min(i + chunkSize, candidateSymbols.size()));
            JSONArray tickers = get24hrTickers(chunk);
            for (int j = 0; j < tickers.length(); j++) {
                JSONObject t = tickers.getJSONObject(j);
                Ticker ticker = new Ticker();
                ticker.symbol = t.getString("symbol");
                ticker.lastPrice = Double.parseDouble(t.getString("lastPrice"));
                ticker.priceChangePercent = Double.parseDouble(t.getString("priceChangePercent"));
                ticker.quoteVolume = Double.parseDouble(t.getString("quoteVolume"));
                ranked.add(ticker);
            }
        }

        ranked.sort((a, b) -> Double.compare(b.quoteVolume, a.quoteVolume));

        List<String> result = new ArrayList<>();
        for (Ticker t : ranked) {
            if (result.size() >= limit) break;
            result.add(t.symbol);
        }
        return result;
    }

    private boolean isLeveragedToken(String baseAsset) {
        return baseAsset.endsWith("UP") || baseAsset.endsWith("DOWN")
                || baseAsset.endsWith("BULL") || baseAsset.endsWith("BEAR");
    }

    private boolean isStablecoin(String asset) {
        return asset.equals("USDT") || asset.equals("USDC") || asset.equals("BUSD")
                || asset.equals("TUSD") || asset.equals("FDUSD") || asset.equals("DAI")
                || asset.equals("USDP") || asset.equals("EUR") || asset.equals("GBP");
    }

    private String sendGet(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IOException("Binance API returned HTTP " + response.statusCode() + " for " + url
                    + " : " + response.body());
        }
        return response.body();
    }

    /**
     * Simple candlestick data holder.
     */
    public static class Candle {
        public long openTime;
        public double open;
        public double high;
        public double low;
        public double close;
        public double volume;
    }

    /**
     * Convenience: extract a single ticker's last price and 24h % change from a tickers array.
     */
    public static Ticker findTicker(JSONArray tickers, String symbol) {
        for (int i = 0; i < tickers.length(); i++) {
            JSONObject t = tickers.getJSONObject(i);
            if (t.getString("symbol").equals(symbol)) {
                Ticker ticker = new Ticker();
                ticker.symbol = symbol;
                ticker.lastPrice = Double.parseDouble(t.getString("lastPrice"));
                ticker.priceChangePercent = Double.parseDouble(t.getString("priceChangePercent"));
                ticker.quoteVolume = Double.parseDouble(t.getString("quoteVolume"));
                return ticker;
            }
        }
        return null;
    }

    public static class Ticker {
        public String symbol;
        public double lastPrice;
        public double priceChangePercent;
        public double quoteVolume;
    }
}
