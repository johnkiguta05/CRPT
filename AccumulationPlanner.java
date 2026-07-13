package com.alphamonitor.service;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.model.AccumulationPlan;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a spot accumulation plan (entry zone, optional DCA levels, target
 * zone) for a coin based on its recent trading range and accumulation score.
 * Oriented toward "buy now, hold for growth" rather than leveraged/hedged
 * short-term trades.
 */
public final class AccumulationPlanner {

    /**
     * Minimum guaranteed profit (%) the target zone must represent over the
     * worst-case (highest, i.e. least-discounted) entry price in the plan.
     * E.g. 0.55 means a $100 investment filled at the worst entry price in
     * the plan must reach at least $100.55 once the target is hit. This is
     * a floor on top of the technical-range target, not a replacement for
     * it \u2014 if the technical target already clears this bar, it's left as is.
     */
    public static final double MIN_PROFIT_PERCENT = 0.55;

    private AccumulationPlanner() {}

    public static AccumulationPlan build(AccumulationData data, UserSettings settings) {
        AccumulationPlan plan = new AccumulationPlan();

        double price = data.getPrice();
        double low = data.getRecentLow();
        double high = data.getRecentHigh();
        double range = high - low;

        // Entry zone: current price down to a small buffer above the recent low,
        // so the plan doesn't ask the user to chase a price that's already passed.
        double entryLow = low + range * 0.05;
        double entryHigh = Math.min(price, low + range * 0.25);
        if (entryHigh < entryLow) entryHigh = entryLow + (range * 0.05);

        // DCA levels: split the entry zone into staggered buy levels,
        // plus one deeper "extra dip" level near the recent low.
        List<Double> dcaLevels = new ArrayList<>();
        dcaLevels.add(roundPrice(entryHigh));                         // first tranche near current price
        dcaLevels.add(roundPrice((entryHigh + entryLow) / 2.0));      // middle tranche
        dcaLevels.add(roundPrice(low + range * 0.08));                // deep tranche near the low

        // Target zone: midpoint-to-high of the recent range, since reaching the
        // prior high would already represent a full range recovery.
        double targetLow = low + range * 0.55;
        double targetHigh = high;

        // Minimum profit floor: regardless of where the technical target
        // zone falls, the user must clear at least MIN_PROFIT_PERCENT once
        // targetLow is hit, even in the worst case where every dollar was
        // filled at entryHigh (the least-discounted price in the plan).
        // This guarantees a $100 investment becomes at least $100.55 (etc.)
        // by the time the lower edge of the target zone is reached.
        double minTargetLow = entryHigh * (1.0 + MIN_PROFIT_PERCENT / 100.0);
        if (targetLow < minTargetLow) {
            targetLow = minTargetLow;
        }
        // Keep the zone from inverting if the floor pushed targetLow above
        // the technical targetHigh \u2014 widen targetHigh to stay at least as
        // profitable, preserving a small zone rather than a single point.
        if (targetHigh < targetLow) {
            targetHigh = targetLow * (1.0 + MIN_PROFIT_PERCENT / 100.0);
        }

        // Allocation: a conservative slice of the portfolio per accumulation idea,
        // scaled slightly by how strong the accumulation score is.
        double baseAllocationPct = 5.0; // 5% of portfolio as a baseline per coin
        double scoreFactor = data.getAccumulationScore() / 100.0;
        double allocationPct = baseAllocationPct * (0.5 + scoreFactor); // 2.5%-7.5% range
        double allocationUsd = settings.getPortfolioSizeUsd() * (allocationPct / 100.0);

        plan.setCurrentPrice(price);
        plan.setEntryZoneLow(entryLow);
        plan.setEntryZoneHigh(entryHigh);
        plan.setDcaLevels(dcaLevels);
        plan.setTargetZoneLow(targetLow);
        plan.setTargetZoneHigh(targetHigh);
        // Worst case: filled entirely at entryHigh, exited at targetLow.
        // Will be >= MIN_PROFIT_PERCENT by construction, but may be higher
        // if the technical target zone already cleared the floor on its own.
        double guaranteedProfitPercent = ((targetLow - entryHigh) / entryHigh) * 100.0;
        plan.setMinGuaranteedProfitPercent(guaranteedProfitPercent);
        plan.setAllocationUsd(allocationUsd);

        String summary = buildSummary(data, entryLow, entryHigh, targetLow, targetHigh, allocationPct, guaranteedProfitPercent);
        plan.setSummary(summary);

        populateHoldTimeframe(plan, data);

        return plan;
    }

    private static String buildSummary(AccumulationData data, double entryLow, double entryHigh,
                                         double targetLow, double targetHigh, double allocationPct,
                                         double guaranteedProfitPercent) {
        StringBuilder sb = new StringBuilder();
        int score = data.getAccumulationScore();

        if (score >= 75) {
            sb.append(data.getSymbol()).append(" is trading deep in its recent range with oversold signals \u2014 ")
              .append("this is a strong candidate for spot accumulation. ");
        } else if (score >= 60) {
            sb.append(data.getSymbol()).append(" is trading below the middle of its recent range, offering a ")
              .append("reasonable discount for accumulation. ");
        } else if (score >= 40) {
            sb.append(data.getSymbol()).append(" is fairly priced within its recent range \u2014 worth watching, ")
              .append("but not currently at a strong discount. ");
        } else {
            sb.append(data.getSymbol()).append(" is trading near the top of its recent range \u2014 ")
              .append("consider waiting for a pullback before accumulating. ");
        }

        sb.append("Consider building a position between ").append(FormatUtils.price(entryLow))
          .append(" and ").append(FormatUtils.price(entryHigh))
          .append(", splitting your buy into the suggested DCA levels rather than a single lump sum. ");

        sb.append("A reasonable target zone for taking partial profit or reassessing is between ")
          .append(FormatUtils.price(targetLow)).append(" and ").append(FormatUtils.price(targetHigh))
          .append(", which corresponds to the upper half of its recent trading range. ");

        sb.append(String.format("Even in the worst case \u2014 buying entirely at the top of the entry zone \u2014 " +
                "reaching the target zone guarantees at least %.2f%% profit per coin; for example, a $100 " +
                "investment would grow to at least $%.2f. ", guaranteedProfitPercent, 100.0 + guaranteedProfitPercent));

        sb.append(String.format("A conservative allocation here is around %.1f%% of your portfolio, ", allocationPct))
          .append("split across the DCA levels rather than bought all at once. ");

        sb.append("Spot accumulation works best with patience \u2014 plan to hold through normal volatility ")
          .append("rather than reacting to short-term price swings.");

        if (data.isTrending()) {
            sb.append(" Note: ").append(data.getSymbol())
              .append(" is currently trending in search interest, which can mean increased volatility in the near term.");
        }

        return sb.toString();
    }

    /** Rounds display values (RSI, percentages) to one decimal place. */
    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** Rounds price values to 6 significant figures to keep DCA levels clean. */
    private static double roundPrice(double v) {
        return Math.round(v * 1_000_000.0) / 1_000_000.0;
    }

    /**
     * Derives a specific suggested hold timeframe for a spot accumulation position
     * from the coin's analytics. The primary drivers are the accumulation score and
     * RSI depth (how oversold), with Bollinger %B, price-in-range, and trending
     * status used as modifiers.
     */
    private static void populateHoldTimeframe(AccumulationPlan plan, AccumulationData data) {
        int    score          = data.getAccumulationScore();
        double rsi            = data.getRsi();
        double percentAboveLow = data.getPercentAboveLow();
        double bbPctB         = data.getBollingerPercentB();
        double percentBelowHigh = data.getPercentBelowHigh();
        boolean trending      = data.isTrending();

        String holdTimeframe;
        StringBuilder rationale = new StringBuilder();

        // ── Primary window: score + RSI depth ──────────────────────────────────
        if (score >= 75 && rsi < 30 && percentAboveLow <= 10) {
            holdTimeframe = "2–4 weeks";
            rationale.append("RSI is deeply oversold (").append(round(rsi))
                     .append(") and the price is within 10% of its recent low")
                     .append(" with a strong accumulation score of ").append(score).append("/100.")
                     .append(" This combination points to a potential bottoming-out phase with significant")
                     .append(" recovery runway — a 2–4 week hold allows the reversal to mature toward")
                     .append(" the mid-to-upper trading range.");

        } else if (score >= 75 && rsi < 40) {
            holdTimeframe = "1–2 weeks";
            rationale.append("Strong accumulation zone (score ").append(score).append("/100)")
                     .append(" with RSI at ").append(round(rsi)).append(" — oversold but not at extreme levels.")
                     .append(" Expect a recovery toward the upper half of the recent range within 1–2 weeks;")
                     .append(" hold through short-term volatility rather than reacting to daily candles.");

        } else if (score >= 75) {
            holdTimeframe = "5–10 days";
            rationale.append("High accumulation score (").append(score).append("/100)")
                     .append(" with RSI at ").append(round(rsi)).append(".")
                     .append(" The value setup is strong but RSI has not yet reached oversold territory,")
                     .append(" so a 5–10 day window is appropriate to capture the range-recovery move");

        } else if (score >= 60 && rsi < 35) {
            holdTimeframe = "1–2 weeks";
            rationale.append("Good value zone (score ").append(score).append("/100)")
                     .append(" with RSI deeply oversold at ").append(round(rsi)).append(".")
                     .append(" The oversold RSI reading independently signals that selling pressure")
                     .append(" may be exhausted; a 1–2 week hold gives the bounce time to develop.");

        } else if (score >= 60 && rsi < 50) {
            holdTimeframe = "5–10 days";
            rationale.append("Solid accumulation candidate (score ").append(score).append("/100)")
                     .append(" with RSI at ").append(round(rsi)).append(" — subdued but not yet oversold.")
                     .append(" A 5–10 day window allows the setup to play out while keeping exposure manageable.");

        } else if (score >= 60) {
            holdTimeframe = "3–7 days";
            rationale.append("Good value zone (score ").append(score).append("/100)")
                     .append(" but RSI at ").append(round(rsi)).append(" has not signalled oversold conditions yet.")
                     .append(" A 3–7 day hold is appropriate — reassess momentum midway")
                     .append(" and cut early if the price fails to hold the entry zone.");

        } else if (score >= 40 && rsi < 40) {
            holdTimeframe = "3–5 days";
            rationale.append("Fair value within the range (score ").append(score).append("/100)")
                     .append(" but RSI is low at ").append(round(rsi))
                     .append(", providing a short-term bounce signal.")
                     .append(" A 3–5 day hold targets that bounce without overstaying")
                     .append(" a position that lacks strong accumulation support.");

        } else if (score >= 40) {
            holdTimeframe = "1–3 days";
            rationale.append("Fair pricing within the recent range (score ").append(score).append("/100)")
                     .append(" with no oversold signal (RSI ").append(round(rsi)).append(").")
                     .append(" Keep this a short-term position and exit on any significant move")
                     .append(" toward the midpoint of the range.");

        } else {
            holdTimeframe = "12–24 hours";
            rationale.append("No meaningful discount relative to the recent range (score ")
                     .append(score).append("/100, RSI ").append(round(rsi)).append(").")
                     .append(" If entering at all, treat this as a very short-term position")
                     .append(" with a pre-defined exit — do not hold through a reversal hoping for recovery.");
        }

        // ── Modifier: Bollinger Band extreme ──────────────────────────────────
        if (bbPctB < 5) {
            rationale.append(" Bollinger %B at ").append(round(bbPctB))
                     .append("% — price is below the lower band, a statistically stretched reading")
                     .append(" that adds conviction to the setup; consider holding toward the upper end")
                     .append(" of the suggested window.");
        } else if (bbPctB < 15) {
            rationale.append(" Price is near the lower Bollinger Band (BB %B ")
                     .append(round(bbPctB)).append(") — supports the accumulation case.");
        }

        // ── Modifier: upside room ──────────────────────────────────────────────
        if (percentBelowHigh >= 60) {
            rationale.append(" With ").append(round(percentBelowHigh))
                     .append("% of range still to recover, there is significant room to run if")
                     .append(" momentum builds — full-position patience is warranted.");
        }

        // ── Modifier: trending ─────────────────────────────────────────────────
        if (trending) {
            rationale.append(" Caution: active trending search interest can sharply accelerate")
                     .append(" moves in both directions — consider taking partial profits at the")
                     .append(" first DCA target rather than holding the full position to the target zone.");
        }

        // ── Modifier: too far above low ────────────────────────────────────────
        if (percentAboveLow > 40 && score < 60) {
            rationale.append(" The current price is ").append(round(percentAboveLow))
                     .append("% above the recent low, which limits the margin of safety")
                     .append(" and supports the shorter end of the hold window.");
        }

        plan.setHoldTimeframe(holdTimeframe);
        plan.setHoldRationale(rationale.toString());
    }
}