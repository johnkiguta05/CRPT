package com.alphamonitor.service;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.service.BinanceClient.Candle;
import com.alphamonitor.service.TechnicalIndicators.BollingerResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Scores a coin for "spot accumulation" potential: how attractive it is
 * to buy now and hold for growth, as opposed to short-term momentum
 * trading. Rewards coins trading near their recent lows with early signs
 * of reversal, rather than coins already pumping.
 *
 * Scoring weights (0-100 total):
 *  - Proximity to recent low:      up to 30 points (closer to low = higher)
 *  - RSI oversold / recovering:    up to 25 points
 *  - Bollinger %B near/below lower band: up to 15 points
 *  - Room to recent high (upside): up to 15 points
 *  - 24h change not yet pumped:    up to 10 points
 *  - Trending bonus (future demand signal): +10 points
 */
public final class AccumulationScorer {

    /** Number of candles to look back for the recent low/high range. */
    public static final int LOOKBACK = 50;

    private AccumulationScorer() {}

    public static void score(AccumulationData data, List<Candle> candles, boolean isTrending, int trendRank) {
        if (candles.isEmpty()) {
            data.setAccumulationScore(0);
            return;
        }

        List<Double> closes = new ArrayList<>();
        for (Candle c : candles) closes.add(c.close);

        double recentLow = candles.stream().mapToDouble(c -> c.low).min().orElse(data.getPrice());
        double recentHigh = candles.stream().mapToDouble(c -> c.high).max().orElse(data.getPrice());
        double price = data.getPrice();

        double range = recentHigh - recentLow;
        double percentAboveLow = range == 0 ? 0 : ((price - recentLow) / range) * 100.0;
        double percentBelowHigh = range == 0 ? 0 : ((recentHigh - price) / range) * 100.0;

        double rsi = TechnicalIndicators.rsi(closes, 14);
        BollingerResult bb = TechnicalIndicators.bollinger(closes, 20);

        data.setRecentLow(recentLow);
        data.setRecentHigh(recentHigh);
        data.setPercentAboveLow(percentAboveLow);
        data.setPercentBelowHigh(percentBelowHigh);
        data.setRsi(rsi);
        data.setBollingerPercentB(bb.percentB);
        data.setTrending(isTrending);
        data.setTrendRank(trendRank);

        List<String> reasons = new ArrayList<>();
        int score = 0;

        // 1. Proximity to recent low (30 points) - lower percentAboveLow = closer to the low = better
        if (percentAboveLow <= 10) {
            score += 30;
            reasons.add("Trading within 10% of its " + LOOKBACK + "-candle low");
        } else if (percentAboveLow <= 25) {
            score += 22;
            reasons.add("Trading near the lower part of its recent range (" + round(percentAboveLow) + "% above low)");
        } else if (percentAboveLow <= 40) {
            score += 12;
            reasons.add("Below the midpoint of its recent range");
        } else if (percentAboveLow >= 80) {
            score -= 10;
            reasons.add("Near its recent high \u2014 not a discount right now");
        }

        // 2. RSI oversold / recovering (25 points)
        if (rsi < 30) {
            score += 25;
            reasons.add("RSI deeply oversold (" + round(rsi) + ") \u2014 selling may be exhausted");
        } else if (rsi < 40) {
            score += 18;
            reasons.add("RSI low (" + round(rsi) + ") \u2014 potential early recovery zone");
        } else if (rsi >= 40 && rsi <= 55) {
            score += 8;
            reasons.add("RSI neutral (" + round(rsi) + ") \u2014 room to move either way");
        } else if (rsi > 70) {
            score -= 12;
            reasons.add("RSI overbought (" + round(rsi) + ") \u2014 already heating up");
        }

        // 3. Bollinger %B near/below lower band (15 points)
        if (bb.percentB < 5) {
            score += 15;
            reasons.add("Price is below its lower Bollinger Band \u2014 statistically stretched to the downside");
        } else if (bb.percentB < 20) {
            score += 10;
            reasons.add("Price is near its lower Bollinger Band");
        } else if (bb.percentB > 90) {
            score -= 5;
            reasons.add("Price is near its upper Bollinger Band");
        }

        // 4. Room to recent high / upside potential (15 points)
        if (percentBelowHigh >= 50) {
            score += 15;
            reasons.add("Significant upside room: " + round(percentBelowHigh) + "% below its recent high");
        } else if (percentBelowHigh >= 25) {
            score += 10;
            reasons.add("Moderate upside room to its recent high (" + round(percentBelowHigh) + "%)");
        } else if (percentBelowHigh < 5) {
            score -= 5;
            reasons.add("Very little room left to its recent high");
        }

        // 5. 24h change not yet pumped (10 points)
        double change = data.getChangePercent24h();
        if (change <= 0 && change > -8) {
            score += 10;
            reasons.add("Flat-to-down over 24h \u2014 hasn't pumped yet");
        } else if (change <= -8) {
            score += 5;
            reasons.add("Sharp 24h drop \u2014 could mean capitulation or continued weakness, watch closely");
        } else if (change > 5) {
            score -= 8;
            reasons.add("Already up " + round(change) + "% in 24h \u2014 chasing here reduces the discount");
        }

        // 6. Trending bonus - future demand signal even though price hasn't moved yet
        if (isTrending) {
            score += 10;
            reasons.add("Currently trending on CoinGecko (#" + trendRank + ") \u2014 rising interest while price is still low");
        }

        score = Math.max(0, Math.min(100, score));
        data.setAccumulationScore(score);
        data.setReasons(reasons);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
