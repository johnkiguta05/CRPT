package com.alphamonitor.service;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.model.CoinData;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.service.BinanceClient.Candle;
import com.alphamonitor.service.BinanceClient.Ticker;
import com.alphamonitor.service.CoinGeckoClient.FearGreedResult;
import com.alphamonitor.service.CoinGeckoClient.GlobalMarketResult;
import com.alphamonitor.service.CoinGeckoClient.TrendingResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates a full market scan: for each coin and each active timeframe,
 * fetches candles from Binance, computes indicators/score via
 * {@link MomentumScorer}, and reports results back to the UI through
 * the provided progress callback.
 *
 * Designed to be run on a background thread; all UI updates should be
 * marshalled onto the JavaFX Application Thread by the caller.
 */
public class MarketScanner {

    /**
     * Fallback list of coins used only if the dynamic Binance coin universe
     * fetch fails (e.g. a network error reaching exchangeInfo). Under normal
     * operation, {@link #resolvePairs(int)} is used instead, which pulls the
     * live, current list of top-volume USDT pairs directly from Binance.
     */
    public static final List<String> DEFAULT_PAIRS = List.of(
            // Majors / large-cap L1s
            "BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT",
            "ADAUSDT", "AVAXUSDT", "DOTUSDT", "TRXUSDT", "TONUSDT",
            "ICPUSDT", "ETCUSDT", "BCHUSDT", "XLMUSDT", "HBARUSDT",
            "VETUSDT", "ALGOUSDT", "EOSUSDT", "XTZUSDT", "EGLDUSDT",

            // L2s / scaling
            "MATICUSDT", "ARBUSDT", "OPUSDT",

            // DeFi
            "LINKUSDT", "UNIUSDT", "AAVEUSDT", "MKRUSDT", "LDOUSDT",
            "CRVUSDT", "SNXUSDT", "COMPUSDT", "SUSHIUSDT", "DYDXUSDT",
            "RUNEUSDT", "CAKEUSDT",

            // Exchange / infra tokens
            "RENDERUSDT", "GRTUSDT", "FILUSDT", "ARUSDT", "THETAUSDT",

            // Memecoins
            "DOGEUSDT", "SHIBUSDT", "PEPEUSDT", "FLOKIUSDT", "BONKUSDT",

            // Gaming / metaverse
            "SANDUSDT", "MANAUSDT", "AXSUSDT", "GALAUSDT", "IMXUSDT",
            "APEUSDT",

            // Newer L1/L2 ecosystems
            "ATOMUSDT", "NEARUSDT", "INJUSDT", "SUIUSDT", "APTUSDT",
            "STXUSDT", "SEIUSDT", "TIAUSDT",

            // Legacy / mid-cap majors
            "LTCUSDT", "DASHUSDT", "ZECUSDT", "QTUMUSDT", "WAVESUSDT"
    );

    /**
     * Resolves the actual list of pairs to scan: the top {@code coinLimit}
     * USDT spot pairs on Binance by 24h volume, fetched live. Falls back to
     * {@link #DEFAULT_PAIRS} (trimmed to coinLimit) if the live fetch fails,
     * so a transient network issue with exchangeInfo doesn't break scanning
     * entirely.
     */
    public List<String> resolvePairs(int coinLimit) {
        try {
            List<String> live = binanceClient.getTopUsdtPairsByVolume(coinLimit);
            if (!live.isEmpty()) {
                return live;
            }
        } catch (Exception e) {
            // Fall through to the static fallback list below.
        }
        return DEFAULT_PAIRS.size() > coinLimit ? DEFAULT_PAIRS.subList(0, coinLimit) : DEFAULT_PAIRS;
    }

    private final BinanceClient binanceClient = new BinanceClient();
    private final CoinGeckoClient coinGeckoClient = new CoinGeckoClient();

    private volatile boolean cancelled = false;

    /** Timeframe used for the recent-range/accumulation analysis (broader view than scalping TFs). */
    public static final String ACCUMULATION_TIMEFRAME = "4h";

    /**
     * Result of a single full scan across all coins and timeframes.
     */
    public static class ScanResult {
        public List<CoinData> allCoinData = new ArrayList<>();           // one entry per coin+timeframe
        public List<AccumulationData> accumulationData = new ArrayList<>(); // one entry per coin
        public FearGreedResult fearGreed;
        public GlobalMarketResult globalMarket;
        public TrendingResult trending;
        public String errorMessage;
    }

    public void cancel() {
        cancelled = true;
    }

    /**
     * Runs a full scan. This is a blocking call intended to be executed on a
     * background thread (e.g. via an ExecutorService or JavaFX Task).
     *
     * @param pairs        list of Binance trading pairs to scan
     * @param timeframes   list of interval strings, e.g. ["1m","5m","15m","1h","4h"]
     * @param settings     current user settings (used only indirectly here; scoring itself
     *                      does not depend on settings, but kept for future extension)
     * @param progress     callback invoked with (currentIndex, totalCount, statusMessage)
     *                      after each coin is processed, for progress bar updates
     * @return the full scan result
     */
    public ScanResult runScan(List<String> pairs, List<String> timeframes, UserSettings settings,
                               TriConsumer<Integer, Integer, String> progress) {
        cancelled = false;
        ScanResult result = new ScanResult();

        try {
            // 1. Fetch tickers and sentiment data up front.
            var tickers = binanceClient.get24hrTickers(pairs);
            TrendingResult trending = coinGeckoClient.getTrending();
            FearGreedResult fearGreed = coinGeckoClient.getFearAndGreed();
            GlobalMarketResult globalMarket = coinGeckoClient.getGlobalMarket();

            result.trending = trending;
            result.fearGreed = fearGreed;
            result.globalMarket = globalMarket;

            int total = pairs.size();
            for (int i = 0; i < pairs.size(); i++) {
                if (cancelled) break;

                String pair = pairs.get(i);
                String symbol = pair.replace("USDT", "");

                if (progress != null) {
                    progress.accept(i, total, "Scanning " + symbol + "...");
                }

                Ticker ticker = BinanceClient.findTicker(tickers, pair);
                double price = ticker != null ? ticker.lastPrice : 0;
                double change = ticker != null ? ticker.priceChangePercent : 0;
                double quoteVolume = ticker != null ? ticker.quoteVolume : 0;

                boolean isTrending = trending.symbols.contains(symbol);
                int trendRank = -1;
                if (isTrending) {
                    for (var item : trending.items) {
                        if (item.symbol.equals(symbol)) {
                            trendRank = item.marketCapRank > 0 ? item.marketCapRank : (trending.items.indexOf(item) + 1);
                            break;
                        }
                    }
                }

                for (String tf : timeframes) {
                    if (cancelled) break;
                    try {
                        List<Candle> candles = binanceClient.getKlines(pair, tf, 50);

                        CoinData data = new CoinData(symbol, pair, tf);
                        data.setPrice(price);
                        data.setChangePercent24h(change);
                        data.setQuoteVolume24h(quoteVolume);

                        MomentumScorer.score(data, candles, isTrending, trendRank);
                        result.allCoinData.add(data);
                    } catch (Exception e) {
                        // Skip this coin/timeframe on error, continue scanning others.
                    }

                    // Small delay to be gentle on rate limits.
                    sleepQuiet(60);
                }

                // Spot accumulation analysis: independent of selected momentum timeframes,
                // always uses a broader timeframe to assess the recent trading range.
                if (!cancelled) {
                    try {
                        List<Candle> accCandles = binanceClient.getKlines(pair, ACCUMULATION_TIMEFRAME, AccumulationScorer.LOOKBACK);

                        AccumulationData accData = new AccumulationData(symbol, pair, ACCUMULATION_TIMEFRAME);
                        accData.setPrice(price);
                        accData.setChangePercent24h(change);

                        AccumulationScorer.score(accData, accCandles, isTrending, trendRank);
                        result.accumulationData.add(accData);
                    } catch (Exception e) {
                        // Skip accumulation analysis for this coin on error.
                    }
                    sleepQuiet(60);
                }
            }
        } catch (Exception e) {
            result.errorMessage = "Scan failed: " + e.getMessage();
        }

        return result;
    }

    private void sleepQuiet(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Functional interface for three-argument progress callbacks.
     */
    @FunctionalInterface
    public interface TriConsumer<A, B, C> {
        void accept(A a, B b, C c);
    }
}