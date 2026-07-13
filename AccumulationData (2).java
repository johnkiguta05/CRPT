package com.alphamonitor.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a "spot accumulation" analysis for a coin: how close it is
 * to its recent low, how far from its recent high, and whether it shows
 * early signs of reversal — used to surface coins worth buying and
 * holding for potential growth, as opposed to short-term momentum trades.
 */
public class AccumulationData {

    private String symbol;
    private String pair;
    private String timeframe;
    private double price;
    private double changePercent24h;

    private double recentLow;          // lowest close over the lookback window
    private double recentHigh;         // highest close over the lookback window
    private double percentAboveLow;    // how far current price is above the recent low (%)
    private double percentBelowHigh;   // how far current price is below the recent high (%)

    private double rsi;
    private double bollingerPercentB;
    private boolean trending;
    private int trendRank;

    private int accumulationScore;     // 0-100, higher = more attractive accumulation candidate
    private List<String> reasons = new ArrayList<>();

    public AccumulationData(String symbol, String pair, String timeframe) {
        this.symbol = symbol;
        this.pair = pair;
        this.timeframe = timeframe;
    }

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

    public double getRecentLow() { return recentLow; }
    public void setRecentLow(double recentLow) { this.recentLow = recentLow; }

    public double getRecentHigh() { return recentHigh; }
    public void setRecentHigh(double recentHigh) { this.recentHigh = recentHigh; }

    public double getPercentAboveLow() { return percentAboveLow; }
    public void setPercentAboveLow(double percentAboveLow) { this.percentAboveLow = percentAboveLow; }

    public double getPercentBelowHigh() { return percentBelowHigh; }
    public void setPercentBelowHigh(double percentBelowHigh) { this.percentBelowHigh = percentBelowHigh; }

    public double getRsi() { return rsi; }
    public void setRsi(double rsi) { this.rsi = rsi; }

    public double getBollingerPercentB() { return bollingerPercentB; }
    public void setBollingerPercentB(double bollingerPercentB) { this.bollingerPercentB = bollingerPercentB; }

    public boolean isTrending() { return trending; }
    public void setTrending(boolean trending) { this.trending = trending; }

    public int getTrendRank() { return trendRank; }
    public void setTrendRank(int trendRank) { this.trendRank = trendRank; }

    public int getAccumulationScore() { return accumulationScore; }
    public void setAccumulationScore(int accumulationScore) { this.accumulationScore = accumulationScore; }

    public List<String> getReasons() { return reasons; }
    public void setReasons(List<String> reasons) { this.reasons = reasons; }

    /**
     * Human readable classification of the accumulation score.
     */
    public String getRatingLabel() {
        if (accumulationScore >= 75) return "Strong Accumulation Zone";
        if (accumulationScore >= 60) return "Good Value Zone";
        if (accumulationScore >= 40) return "Fair \u2014 Watch";
        return "Not Cheap Right Now";
    }

    /**
     * Category used for colour-coding, mirrors CoinData.getSignalCategory().
     */
    public String getRatingCategory() {
        if (accumulationScore >= 75) return "HOT";
        if (accumulationScore >= 60) return "WARN";
        if (accumulationScore >= 40) return "INFO";
        return "DANGER";
    }
}
