package com.alphamonitor.service;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lightweight client for CoinGecko's free, no-API-key endpoints.
 * Used to obtain "trending" coins (search interest) and overall market sentiment
 * (Fear &amp; Greed index via alternative.me, and global market cap data).
 */
public class CoinGeckoClient {

    private final HttpClient httpClient;

    public CoinGeckoClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * Fetches the current set of trending coin symbols (uppercase) and their details.
     */
    public TrendingResult getTrending() {
        TrendingResult result = new TrendingResult();
        try {
            String body = sendGet("https://api.coingecko.com/api/v3/search/trending");
            JSONObject json = new JSONObject(body);
            JSONArray coins = json.optJSONArray("coins");
            if (coins == null) return result;

            for (int i = 0; i < coins.length(); i++) {
                JSONObject item = coins.getJSONObject(i).getJSONObject("item");
                String symbol = item.optString("symbol", "").toUpperCase();
                String name = item.optString("name", symbol);
                int rank = item.optInt("market_cap_rank", -1);
                int score = item.optInt("score", 0);

                result.symbols.add(symbol);
                TrendingItem t = new TrendingItem();
                t.symbol = symbol;
                t.name = name;
                t.marketCapRank = rank;
                t.score = score;
                result.items.add(t);
            }
        } catch (Exception e) {
            // Network issues are non-fatal for trending data; return empty result.
        }
        return result;
    }

    /**
     * Fetches the Fear &amp; Greed index (0-100) and its classification label.
     */
    public FearGreedResult getFearAndGreed() {
        FearGreedResult result = new FearGreedResult();
        try {
            String body = sendGet("https://api.alternative.me/fng/");
            JSONObject json = new JSONObject(body);
            JSONArray data = json.optJSONArray("data");
            if (data != null && data.length() > 0) {
                JSONObject entry = data.getJSONObject(0);
                result.value = Integer.parseInt(entry.optString("value", "50"));
                result.classification = entry.optString("value_classification", "Neutral");
                result.available = true;
            }
        } catch (Exception e) {
            result.available = false;
        }
        return result;
    }

    /**
     * Fetches overall global market data: total market cap 24h change and BTC dominance.
     */
    public GlobalMarketResult getGlobalMarket() {
        GlobalMarketResult result = new GlobalMarketResult();
        try {
            String body = sendGet("https://api.coingecko.com/api/v3/global");
            JSONObject json = new JSONObject(body).getJSONObject("data");
            result.marketCapChange24hPercent = json.optDouble("market_cap_change_percentage_24h_usd", 0);
            JSONObject dominance = json.optJSONObject("market_cap_percentage");
            if (dominance != null) {
                result.btcDominancePercent = dominance.optDouble("btc", 0);
            }
            result.available = true;
        } catch (Exception e) {
            result.available = false;
        }
        return result;
    }

    private String sendGet(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("CoinGecko API returned HTTP " + response.statusCode());
        }
        return response.body();
    }

    // --- Result holders ---

    public static class TrendingResult {
        public Set<String> symbols = new HashSet<>();
        public List<TrendingItem> items = new ArrayList<>();
    }

    public static class TrendingItem {
        public String symbol;
        public String name;
        public int marketCapRank;
        public int score;
    }

    public static class FearGreedResult {
        public boolean available = false;
        public int value = 50;
        public String classification = "Neutral";
    }

    public static class GlobalMarketResult {
        public boolean available = false;
        public double marketCapChange24hPercent = 0;
        public double btcDominancePercent = 0;
    }
}
