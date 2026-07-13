package com.alphamonitor.service;

import com.alphamonitor.model.CoinData;
import com.alphamonitor.model.CoinData.DirectionVerdict;
import com.alphamonitor.model.HedgeAdvice;
import com.alphamonitor.model.UserSettings;

/**
 * Generates a {@link HedgeAdvice} (entry, stop loss, targets, position sizing,
 * and a hedge recommendation) for a given coin's analysis, scaled to the
 * user's configured portfolio size and risk tolerance.
 */
public final class HedgeAdvisor {

    private HedgeAdvisor() {}

    /**
     * Builds bullish-oriented hedge advice (stop below entry, targets above).
     * Equivalent to {@code build(data, settings, DirectionVerdict.BULLISH)}.
     */
    public static HedgeAdvice build(CoinData data, UserSettings settings) {
        return build(data, settings, DirectionVerdict.BULLISH);
    }

    /**
     * Builds hedge advice oriented to the given direction.
     *
     * For BULLISH (long-style): stop loss is placed below entry, take-profit
     * levels above entry.
     * For BEARISH (short-style): stop loss is placed above entry (price
     * rising invalidates the short), take-profit levels below entry (price
     * falling realizes the gain). The hedge becomes a long-side hedge instead
     * of a short-side one.
     */
    public static HedgeAdvice build(CoinData data, UserSettings settings, DirectionVerdict direction) {
        HedgeAdvice advice = new HedgeAdvice();

        double price = data.getPrice();
        double atrPct = data.getAtrPercent();
        double atr = atrPct > 0 ? price * (atrPct / 100.0) : price * 0.01;

        boolean bearish = direction == DirectionVerdict.BEARISH;

        double stopLoss = bearish ? price + atr * 1.5 : price - atr * 1.5;
        double tp1 = bearish ? price - atr * 2.0 : price + atr * 2.0;
        double tp2 = bearish ? price - atr * 4.0 : price + atr * 4.0;

        double riskAmount = settings.getPortfolioSizeUsd() * (settings.getRiskPerTradePercent() / 100.0);
        double riskPerUnit = Math.max(Math.abs(price - stopLoss), 0.0001);
        double positionSize = riskAmount / riskPerUnit;
        double hedgeSize = positionSize * settings.getHedgeRatio();
        double riskReward = Math.abs(tp1 - price) / riskPerUnit;

        String horizon = computeHoldHorizon(data);

        int score = data.getMomentumScore();
        double rsi = data.getRsi();
        int hedgePct = (int) Math.round(settings.getHedgeRatio() * 100);

        String hedgeInstrument;
        String adviceText;

        if (bearish) {
            hedgeInstrument = "Open a short on " + data.getSymbol()
                    + "USDT Perpetual Futures (Binance Futures), or hedge an existing spot holding "
                    + "by selling " + hedgePct + "% into USDT";
            adviceText = "Bearish signal (bullish votes: " + data.getBullishPoints() + ", bearish votes: "
                    + data.getBearishPoints() + "). Consider a short position sized to "
                    + (100 - hedgePct) + "% of the planned position, or if you hold " + data.getSymbol()
                    + " spot, hedge " + hedgePct + "% of it by selling into USDT or opening a short "
                    + "perpetual futures position. Use a stop above the recent swing high to protect "
                    + "against a reversal.";
        } else if (score >= 70) {
            hedgeInstrument = "Hold " + hedgePct + "% of allocation in USDT as exit liquidity / dry powder";
            adviceText = "Strong bullish signal. Consider going long " + data.getSymbol()
                    + " with " + (100 - hedgePct) + "% of the planned position size. Keep " + hedgePct
                    + "% in USDT, ready to average down or exit. Use a trailing stop loss, "
                    + "raising it as price climbs to lock in profits.";
        } else if (rsi > 68) {
            hedgeInstrument = "Open a small short on " + data.getSymbol()
                    + "USDT Perpetual Futures (Binance Futures) as insurance";
            adviceText = "Overbought zone (RSI " + Math.round(rsi)
                    + ") — risky to open new longs here. If you already hold " + data.getSymbol()
                    + ", consider hedging " + hedgePct + "% by selling a portion into USDT or opening "
                    + "a small short perpetual futures position to protect unrealized gains.";
        } else {
            hedgeInstrument = "Hedge the remainder with a USDT-M perpetual short on "
                    + data.getSymbol() + "USDT";
            adviceText = "Mixed signals (score " + score + "/100). Consider reducing position size to about "
                    + "half of normal. Hedge the remaining exposure with a small USDT-M perpetual short on Binance. "
                    + "Keep the stop loss tight and avoid moving it wider after entry.";
        }

        if (data.isTrending()) {
            adviceText += " Note: " + data.getSymbol() + " is currently trending in search interest "
                    + "(#" + data.getTrendRank() + " on CoinGecko) — expect higher-than-usual volatility, "
                    + "so consider widening the stop slightly to avoid premature exits.";
        }

        advice.setEntryPrice(price);
        advice.setStopLoss(stopLoss);
        advice.setTakeProfit1(tp1);
        advice.setTakeProfit2(tp2);
        advice.setPositionSizeUnits(positionSize);
        advice.setHedgeSizeUnits(hedgeSize);
        advice.setRiskAmountUsd(riskAmount);
        advice.setRiskRewardRatio(riskReward);
        advice.setHoldHorizon(horizon);
        advice.setHedgeInstrument(hedgeInstrument);
        advice.setAdviceText(adviceText);

        return advice;
    }

    /**
     * Computes an analytics-driven hold horizon for a momentum-based spot trade.
     *
     * The candle timeframe establishes the base duration window — a 1m signal
     * inherently resolves faster than a 4h signal. Within that window, the
     * momentum score, RSI, volume spike, MACD, and Stochastic determine whether
     * the hold should lean toward the shorter, middle, or longer end of the range.
     *
     * Rules of thumb:
     *  - Strong signal (score >= 70, volume >= 2x, MACD bullish)  -> upper end of window
     *  - Oversold confirmation (RSI < 35, Stochastic < 25)        -> extends the upper bound
     *  - Weak signal (score < 60, MACD bearish, RSI > 60)         -> lower end of window
     *  - Default (mixed)                                           -> middle of window
     */
    private static String computeHoldHorizon(CoinData data) {
        String tf        = data.getTimeframe();
        int    score     = data.getMomentumScore();
        double rsi       = data.getRsi();
        double volSpike  = data.getVolumeSpike();
        boolean macdBull = data.isMacdBullish();
        double stochK    = data.getStochasticK();
        double atrPct    = data.getAtrPercent();

        boolean strongSignal   = score >= 70 && volSpike >= 2.0 && macdBull;
        boolean oversold       = rsi < 35 && stochK < 25;
        boolean weakSignal     = score < 60 || (!macdBull && rsi > 60);
        boolean highVolatility = atrPct > 3.0;

        switch (tf) {
            case "1m":
                if (strongSignal && oversold) return "15-25 minutes";
                if (strongSignal)             return "10-20 minutes";
                if (weakSignal)               return "3-8 minutes";
                return "5-15 minutes";

            case "5m":
                if (strongSignal && oversold) return "60-120 minutes";
                if (strongSignal)             return "35-70 minutes";
                if (weakSignal)               return "10-25 minutes";
                return "20-50 minutes";

            case "15m":
                if (strongSignal && oversold) return highVolatility ? "2-4 hours" : "3-6 hours";
                if (strongSignal)             return highVolatility ? "1.5-3 hours" : "2-4 hours";
                if (weakSignal)               return "30-75 minutes";
                return "1-3 hours";

            case "1h":
                if (strongSignal && oversold) return highVolatility ? "8-18 hours" : "12-24 hours";
                if (strongSignal)             return "6-12 hours";
                if (weakSignal)               return "1.5-4 hours";
                return "3-9 hours";

            case "4h":
                if (strongSignal && oversold) return highVolatility ? "2-4 days" : "3-5 days";
                if (strongSignal)             return "1.5-3 days";
                if (weakSignal)               return "6-16 hours";
                return "12 hours - 2 days";

            default:
                return "varies";
        }
    }
}