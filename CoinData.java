package com.alphamonitor.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents the full analysis snapshot for a single coin on a single timeframe.
 */
public class CoinData {

    private String symbol;        // e.g. BTC
    private String pair;          // e.g. BTCUSDT
    private String timeframe;     // e.g. 15m
    private double price;
    private double changePercent24h;
    private double rsi;
    private double macdHistogram;
    private boolean macdBullish;
    private double bollingerPercentB;
    private double volumeSpike;
    private double stochasticK;
    private double atrPercent;
    private double quoteVolume24h;
    private int momentumScore;     // 0-100
    private boolean trending;      // from CoinGecko trending list
    private int trendRank;
    private List<String> candlePatterns = new ArrayList<>();
    private List<String> bullishSignals = new ArrayList<>();
    private List<String> bearishSignals = new ArrayList<>();
    private int bullishPoints;     // sum of weighted points from bullish-leaning indicators
    private int bearishPoints;     // sum of weighted points from bearish-leaning indicators
    private DirectionVerdict directionVerdict = DirectionVerdict.NEUTRAL;

    /** Overall directional verdict from weighing every scoring indicator. */
    public enum DirectionVerdict {
        BULLISH,
        BEARISH,
        NEUTRAL
    }

    public CoinData(String symbol, String pair, String timeframe) {
        this.symbol = symbol;
        this.pair = pair;
        this.timeframe = timeframe;
    }

    // --- Getters & setters ---

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }

    public String getPair() { return pair; }
    public void setPair(String pair) { this.pair = pair; }

    public String getTimeframe() { return timeframe; }
    public void setTimeframe(String timeframe) { this.timeframe = timeframe; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }

    public double getChangePercent24h() { return changePercent24h; }
    public void setChangePercent24h(double changePercent24h) { this.changePercent24h = changePercent24h; }

    public double getRsi() { return rsi; }
    public void setRsi(double rsi) { this.rsi = rsi; }

    public double getMacdHistogram() { return macdHistogram; }
    public void setMacdHistogram(double macdHistogram) { this.macdHistogram = macdHistogram; }

    public boolean isMacdBullish() { return macdBullish; }
    public void setMacdBullish(boolean macdBullish) { this.macdBullish = macdBullish; }

    public double getBollingerPercentB() { return bollingerPercentB; }
    public void setBollingerPercentB(double bollingerPercentB) { this.bollingerPercentB = bollingerPercentB; }

    public double getVolumeSpike() { return volumeSpike; }
    public void setVolumeSpike(double volumeSpike) { this.volumeSpike = volumeSpike; }

    public double getStochasticK() { return stochasticK; }
    public void setStochasticK(double stochasticK) { this.stochasticK = stochasticK; }

    public double getAtrPercent() { return atrPercent; }
    public void setAtrPercent(double atrPercent) { this.atrPercent = atrPercent; }

    public double getQuoteVolume24h() { return quoteVolume24h; }
    public void setQuoteVolume24h(double quoteVolume24h) { this.quoteVolume24h = quoteVolume24h; }

    public int getMomentumScore() { return momentumScore; }
    public void setMomentumScore(int momentumScore) { this.momentumScore = momentumScore; }

    public boolean isTrending() { return trending; }
    public void setTrending(boolean trending) { this.trending = trending; }

    public int getTrendRank() { return trendRank; }
    public void setTrendRank(int trendRank) { this.trendRank = trendRank; }

    public List<String> getCandlePatterns() { return candlePatterns; }
    public void setCandlePatterns(List<String> candlePatterns) { this.candlePatterns = candlePatterns; }

    public List<String> getBullishSignals() { return bullishSignals; }
    public void setBullishSignals(List<String> bullishSignals) { this.bullishSignals = bullishSignals; }

    public List<String> getBearishSignals() { return bearishSignals; }
    public void setBearishSignals(List<String> bearishSignals) { this.bearishSignals = bearishSignals; }

    public int getBullishPoints() { return bullishPoints; }
    public void setBullishPoints(int bullishPoints) { this.bullishPoints = bullishPoints; }

    public int getBearishPoints() { return bearishPoints; }
    public void setBearishPoints(int bearishPoints) { this.bearishPoints = bearishPoints; }

    public DirectionVerdict getDirectionVerdict() { return directionVerdict; }
    public void setDirectionVerdict(DirectionVerdict directionVerdict) { this.directionVerdict = directionVerdict; }

    /**
     * True only if every directional indicator that cast a vote agreed —
     * i.e. the losing side accumulated effectively zero weighted points
     * (the winning side holds \u226599.9% of total weighted votes). A coin
     * with a NEUTRAL verdict (no clear majority) is never unanimous.
     * This mirrors {@code PredictionRecord.ConvictionTier.UNANIMOUS} so the
     * pre-recording gate and the post-recording classification agree.
     */
    public boolean isUnanimous() {
        if (directionVerdict == DirectionVerdict.NEUTRAL) return false;
        int totalVotes = bullishPoints + bearishPoints;
        if (totalVotes == 0) return false;
        int winningPoints = Math.max(bullishPoints, bearishPoints);
        double winningShare = winningPoints / (double) totalVotes;
        return winningShare >= 0.999;
    }

    /**
     * Returns the winning side's share of total weighted directional votes,
     * as a value from 0.0 to 1.0. Returns 0.0 if no votes were cast or the
     * verdict is NEUTRAL (no clear majority to measure).
     */
    public double getWinningVoteShare() {
        if (directionVerdict == DirectionVerdict.NEUTRAL) return 0.0;
        int totalVotes = bullishPoints + bearishPoints;
        if (totalVotes == 0) return 0.0;
        int winningPoints = Math.max(bullishPoints, bearishPoints);
        return winningPoints / (double) totalVotes;
    }

    /**
     * True if the winning side of the directional vote holds at least
     * {@code minSharePercent}% of total weighted votes (e.g. 90.0 for a
     * 90% conviction gate). This is the general-purpose check the bot uses
     * to decide whether a signal is confident enough to act on; for the
     * strictest case (100%/Unanimous) use {@link #isUnanimous()} instead.
     */
    public boolean meetsConvictionThreshold(double minSharePercent) {
        if (directionVerdict == DirectionVerdict.NEUTRAL) return false;
        int totalVotes = bullishPoints + bearishPoints;
        if (totalVotes == 0) return false;
        return getWinningVoteShare() * 100.0 >= minSharePercent;
    }

    /**
     * Returns a human readable signal classification based on the momentum score.
     */
    public String getSignalLabel() {
        if (momentumScore >= 75 && volumeSpike >= 2) return "Strong Entry";
        if (momentumScore >= 65 && rsi < 35) return "Oversold Bounce";
        if (momentumScore >= 65 && macdBullish) return "MACD Breakout";
        if (momentumScore >= 55 && volumeSpike >= 1.5) return "Volume Spike";
        if (momentumScore >= 55) return "Watch Closely";
        if (rsi > 72) return "Overbought Risk";
        return "Monitoring";
    }

    /**
     * Returns a category used to colour-code the UI.
     * One of: HOT, WARN, DANGER, INFO
     */
    public String getSignalCategory() {
        if (momentumScore >= 70) return "HOT";
        if (momentumScore >= 55) return "WARN";
        if (rsi > 72) return "DANGER";
        return "INFO";
    }
}
