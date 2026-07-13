package com.alphamonitor.service;

import com.alphamonitor.model.CoinData;
import com.alphamonitor.service.BinanceClient.Candle;
import com.alphamonitor.service.TechnicalIndicators.BollingerResult;
import com.alphamonitor.service.TechnicalIndicators.MacdResult;
import com.alphamonitor.service.TechnicalIndicators.PatternResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Combines all individual technical indicators into a single 0-100
 * "momentum score" and populates the human-readable bullish/bearish
 * signal lists used by the UI.
 *
 * The scoring weights mirror the original prototype:
 *  - RSI:            up to 25 points
 *  - MACD:           up to 20 points
 *  - Bollinger %B:   up to 15 points
 *  - Volume spike:   up to 20 points
 *  - Candle patterns: +8 / -5 per pattern
 *  - Stochastic %K:  up to 10 points
 *  - 24h price change: up to 15 points
 *  - ATR (volatility bonus): +5 points
 *  - Trending bonus (news/sentiment proxy): +8 points
 *
 * In addition to the combined 0-100 score, each directional indicator
 * (RSI, MACD, Bollinger %B, volume spike, candle patterns, stochastic, and
 * 24h change) casts a weighted vote toward {@code bullishPoints} or
 * {@code bearishPoints}. ATR and the trending bonus are context signals
 * without inherent direction, so they don't vote. The resulting
 * {@link CoinData.DirectionVerdict} (BULLISH / BEARISH / NEUTRAL) reflects
 * which side has a clear majority of weighted evidence; a roughly even split
 * yields NEUTRAL.
 */
public final class MomentumScorer {

    private MomentumScorer() {}

    public static final int TRENDING_BONUS = 8;

    /**
     * Computes indicators from the given candles/ticker data and fills in the
     * provided CoinData object's indicator fields, score, and signal lists.
     */
    public static void score(CoinData data, List<Candle> candles, boolean isTrending, int trendRank) {
        List<Double> closes = new ArrayList<>();
        List<Double> volumes = new ArrayList<>();
        for (Candle c : candles) {
            closes.add(c.close);
            volumes.add(c.volume);
        }

        double rsi = TechnicalIndicators.rsi(closes, 14);
        MacdResult macd = TechnicalIndicators.macd(closes);
        BollingerResult bb = TechnicalIndicators.bollinger(closes, 20);
        double volSpike = TechnicalIndicators.volumeSpike(volumes);
        double stochK = TechnicalIndicators.stochasticK(candles, 14);
        double atrPct = TechnicalIndicators.atrPercent(candles, 14);
        List<PatternResult> patterns = TechnicalIndicators.detectPatterns(candles);

        data.setRsi(rsi);
        data.setMacdHistogram(macd.histogram);
        data.setMacdBullish(macd.bullish);
        data.setBollingerPercentB(bb.percentB);
        data.setVolumeSpike(volSpike);
        data.setStochasticK(stochK);
        data.setAtrPercent(atrPct);
        data.setTrending(isTrending);
        data.setTrendRank(trendRank);

        List<String> bullish = new ArrayList<>();
        List<String> bearish = new ArrayList<>();
        List<String> patternNames = new ArrayList<>();

        int score = 0;
        int bullishPoints = 0;
        int bearishPoints = 0;
        double change = data.getChangePercent24h();

        // RSI (25)
        if (rsi < 30) { score += 25; bullishPoints += 25; bullish.add("RSI Oversold (" + round(rsi) + ")"); }
        else if (rsi < 40) { score += 18; bullishPoints += 18; bullish.add("RSI Low (" + round(rsi) + ")"); }
        else if (rsi > 70) { score -= 10; bearishPoints += 10; bearish.add("RSI Overbought (" + round(rsi) + ")"); }
        else if (rsi > 55) { score += 12; bullishPoints += 12; bullish.add("RSI Bullish (" + round(rsi) + ")"); }

        // MACD (20)
        if (macd.bullish) { score += 20; bullishPoints += 20; bullish.add("MACD Bullish Cross"); }
        else if (macd.histogram > 0) { score += 10; bullishPoints += 10; bullish.add("MACD Positive"); }
        else { score -= 8; bearishPoints += 8; bearish.add("MACD Bearish"); }

        // Bollinger %B (15)
        if (bb.percentB < 10) { score += 15; bullishPoints += 15; bullish.add("Below Lower Bollinger Band"); }
        else if (bb.percentB < 25) { score += 10; bullishPoints += 10; bullish.add("Near Lower Bollinger Band"); }
        else if (bb.percentB > 95) { score -= 5; bearishPoints += 5; bearish.add("At Upper Bollinger Band"); }
        else if (bb.percentB > 50 && bb.percentB < 80) { score += 8; bullishPoints += 8; bullish.add("Bollinger Momentum"); }

        // Volume spike (20)
        if (volSpike >= 3) { score += 20; bullishPoints += 20; bullish.add("Volume Spike 3x+"); }
        else if (volSpike >= 2) { score += 14; bullishPoints += 14; bullish.add("Volume Spike 2x"); }
        else if (volSpike >= 1.5) { score += 8; bullishPoints += 8; bullish.add("Volume Rising"); }
        else if (volSpike < 0.7) { score -= 5; bearishPoints += 5; bearish.add("Volume Low"); }

        // Candle patterns
        for (PatternResult p : patterns) {
            patternNames.add(p.name);
            if (p.direction > 0) { score += 8; bullishPoints += 8; bullish.add("Pattern: " + p.name); }
            else if (p.direction < 0) { score -= 5; bearishPoints += 5; bearish.add("Pattern: " + p.name); }
        }

        // Stochastic (10)
        if (stochK < 20) { score += 10; bullishPoints += 10; bullish.add("Stochastic Oversold"); }
        else if (stochK > 80) { score -= 5; bearishPoints += 5; bearish.add("Stochastic Overbought"); }
        else if (stochK > 50) { score += 5; bullishPoints += 5; bullish.add("Stochastic Bullish"); }

        // 24h price change (15)
        if (change > 5) { score += 15; bullishPoints += 15; bullish.add("Strong 24h Gain (+" + round(change) + "%)"); }
        else if (change > 2) { score += 10; bullishPoints += 10; bullish.add("Rising 24h (+" + round(change) + "%)"); }
        else if (change > 0) { score += 5; bullishPoints += 5; bullish.add("Slightly Up (+" + round(change) + "%)"); }
        else if (change < -5) { score -= 10; bearishPoints += 10; bearish.add("Sharp 24h Drop (" + round(change) + "%)"); }

        // ATR volatility bonus (context only — high volatility means "room to move"
        // in either direction, so it doesn't cast a directional vote).
        if (atrPct > 2) { score += 5; bullish.add("High Volatility (room to move)"); }

        // Trending / news proxy bonus (context only — elevated search interest
        // doesn't indicate which way the move will go, so it doesn't cast a
        // directional vote either).
        if (isTrending) {
            score += TRENDING_BONUS;
            bullish.add("Trending on CoinGecko (#" + trendRank + ")");
        }

        score = Math.max(0, Math.min(100, score));

        // --- Directional verdict: weigh every directional indicator's vote ---
        CoinData.DirectionVerdict verdict;
        int diff = bullishPoints - bearishPoints;
        int totalVotes = bullishPoints + bearishPoints;
        // A clear majority is required (>15% net edge of total weighted evidence);
        // otherwise the evidence is too mixed to call a direction confidently.
        if (totalVotes == 0 || Math.abs(diff) < totalVotes * 0.15) {
            verdict = CoinData.DirectionVerdict.NEUTRAL;
        } else if (diff > 0) {
            verdict = CoinData.DirectionVerdict.BULLISH;
        } else {
            verdict = CoinData.DirectionVerdict.BEARISH;
        }

        data.setBullishPoints(bullishPoints);
        data.setBearishPoints(bearishPoints);
        data.setDirectionVerdict(verdict);

        data.setMomentumScore(score);
        data.setCandlePatterns(patternNames);
        data.setBullishSignals(bullish);
        data.setBearishSignals(bearish);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
