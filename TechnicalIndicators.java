package com.alphamonitor.service;

import com.alphamonitor.service.BinanceClient.Candle;

import java.util.ArrayList;
import java.util.List;

/**
 * Static helper methods that compute common technical indicators from
 * candlestick (kline) data. All methods are pure functions operating on
 * lists of closing prices / candles, oldest-first.
 */
public final class TechnicalIndicators {

    private TechnicalIndicators() {}

    /**
     * Relative Strength Index over the given period (default 14).
     * Returns a value 0-100. Returns 50 (neutral) if not enough data.
     */
    public static double rsi(List<Double> closes, int period) {
        if (closes.size() < period + 1) return 50.0;

        double gains = 0, losses = 0;
        int start = closes.size() - period;
        for (int i = start; i < closes.size(); i++) {
            double diff = closes.get(i) - closes.get(i - 1);
            if (diff > 0) gains += diff;
            else losses -= diff;
        }
        double avgGain = gains / period;
        double avgLoss = losses / period;
        if (avgLoss == 0) return 100.0;
        double rs = avgGain / avgLoss;
        return 100.0 - (100.0 / (1.0 + rs));
    }

    /**
     * Exponential moving average of the full series.
     */
    public static double ema(List<Double> data, int period) {
        if (data.isEmpty()) return 0;
        double k = 2.0 / (period + 1);
        double emaVal = data.get(0);
        for (int i = 1; i < data.size(); i++) {
            emaVal = data.get(i) * k + emaVal * (1 - k);
        }
        return emaVal;
    }

    /**
     * MACD result: histogram value and whether MACD line is above both zero and signal line.
     */
    public static MacdResult macd(List<Double> closes) {
        MacdResult result = new MacdResult();
        if (closes.size() < 26) {
            result.histogram = 0;
            result.bullish = false;
            return result;
        }
        double ema12 = ema(closes, 12);
        double ema26 = ema(closes, 26);
        double macdLine = ema12 - ema26;

        List<Double> tail9 = closes.subList(Math.max(0, closes.size() - 9), closes.size());
        double signalLine = ema(tail9, 9);

        result.histogram = macdLine - signalLine;
        result.bullish = macdLine > signalLine && macdLine > 0;
        return result;
    }

    public static class MacdResult {
        public double histogram;
        public boolean bullish;
    }

    /**
     * Bollinger Bands %B: where the last close sits relative to the bands (0-100+).
     * 0 = at lower band, 100 = at upper band.
     */
    public static BollingerResult bollinger(List<Double> closes, int period) {
        BollingerResult result = new BollingerResult();
        if (closes.size() < period) {
            result.percentB = 50;
            return result;
        }
        List<Double> window = closes.subList(closes.size() - period, closes.size());
        double mean = window.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = window.stream().mapToDouble(c -> Math.pow(c - mean, 2)).average().orElse(0);
        double stdDev = Math.sqrt(variance);

        double upper = mean + 2 * stdDev;
        double lower = mean - 2 * stdDev;
        double last = closes.get(closes.size() - 1);

        result.upper = upper;
        result.lower = lower;
        result.middle = mean;
        result.percentB = stdDev == 0 ? 50 : ((last - lower) / (upper - lower)) * 100.0;
        return result;
    }

    public static class BollingerResult {
        public double upper;
        public double middle;
        public double lower;
        public double percentB;
    }

    /**
     * Volume spike ratio: latest volume vs average of the previous 14 candles.
     * 1.0 = normal, 2.0 = double the usual volume, etc.
     */
    public static double volumeSpike(List<Double> volumes) {
        if (volumes.size() < 10) return 1.0;
        int n = volumes.size();
        List<Double> prior = volumes.subList(Math.max(0, n - 15), n - 1);
        double avg = prior.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        if (avg == 0) return 1.0;
        return volumes.get(n - 1) / avg;
    }

    /**
     * Stochastic Oscillator %K over the given period.
     */
    public static double stochasticK(List<Candle> candles, int period) {
        if (candles.size() < period) return 50.0;
        List<Candle> window = candles.subList(candles.size() - period, candles.size());
        double highestHigh = window.stream().mapToDouble(c -> c.high).max().orElse(0);
        double lowestLow = window.stream().mapToDouble(c -> c.low).min().orElse(0);
        double lastClose = candles.get(candles.size() - 1).close;
        if (highestHigh == lowestLow) return 50.0;
        return ((lastClose - lowestLow) / (highestHigh - lowestLow)) * 100.0;
    }

    /**
     * Average True Range, expressed as a percentage of the latest close.
     */
    public static double atrPercent(List<Candle> candles, int period) {
        if (candles.size() < 2) return 0;
        List<Double> trueRanges = new ArrayList<>();
        for (int i = 1; i < candles.size(); i++) {
            Candle cur = candles.get(i);
            Candle prev = candles.get(i - 1);
            double tr = Math.max(cur.high - cur.low,
                    Math.max(Math.abs(cur.high - prev.close), Math.abs(cur.low - prev.close)));
            trueRanges.add(tr);
        }
        int n = Math.min(period, trueRanges.size());
        List<Double> window = trueRanges.subList(trueRanges.size() - n, trueRanges.size());
        double atr = window.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double lastClose = candles.get(candles.size() - 1).close;
        if (lastClose == 0) return 0;
        return (atr / lastClose) * 100.0;
    }

    /**
     * Detects simple candlestick patterns from the last 3 candles.
     * Returns a list of pattern names with a bullish (+1) / bearish (-1) / neutral (0) tag
     * encoded via {@link PatternResult}.
     */
    public static List<PatternResult> detectPatterns(List<Candle> candles) {
        List<PatternResult> patterns = new ArrayList<>();
        if (candles.size() < 3) return patterns;

        Candle c1 = candles.get(candles.size() - 3);
        Candle c2 = candles.get(candles.size() - 2);
        Candle c3 = candles.get(candles.size() - 1);

        double body3 = Math.abs(c3.close - c3.open);
        double range3 = c3.high - c3.low;

        // Hammer
        if (c3.close > c3.open && (c3.open - c3.low) > body3 * 2 && (c3.high - c3.close) < body3 * 0.5) {
            patterns.add(new PatternResult("Hammer", 1));
        }
        // Bullish engulfing
        if (c2.close < c2.open && c3.close > c3.open && c3.open < c2.close && c3.close > c2.open) {
            patterns.add(new PatternResult("Bullish Engulfing", 1));
        }
        // Bearish engulfing
        if (c2.close > c2.open && c3.close < c3.open && c3.open > c2.close && c3.close < c2.open) {
            patterns.add(new PatternResult("Bearish Engulfing", -1));
        }
        // Doji
        if (range3 > 0 && body3 < range3 * 0.1) {
            patterns.add(new PatternResult("Doji", 0));
        }
        // Shooting star
        if (c3.close < c3.open && (c3.high - c3.open) > body3 * 2) {
            patterns.add(new PatternResult("Shooting Star", -1));
        }
        // Three white soldiers
        if (c1.close > c1.open && c2.close > c2.open && c3.close > c3.open
                && c2.open > c1.open && c3.open > c2.open) {
            patterns.add(new PatternResult("Three Soldiers", 1));
        }

        return patterns;
    }

    public static class PatternResult {
        public final String name;
        public final int direction; // 1 = bullish, -1 = bearish, 0 = neutral

        public PatternResult(String name, int direction) {
            this.name = name;
            this.direction = direction;
        }
    }
}
