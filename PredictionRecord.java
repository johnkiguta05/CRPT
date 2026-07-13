package com.alphamonitor.model;

/**
 * Represents a single prediction made by the system (either a momentum
 * alert/trade-plan signal or a spot accumulation pick), captured at the
 * moment it was raised so its outcome can be checked later once the
 * predicted hold horizon has elapsed.
 *
 * This is the backbone of the "Results" tab, which compares each
 * prediction's expected outcome against what actually happened in the
 * market, so the user can judge how reliable the system's signals are.
 */
public class PredictionRecord {

    /** Where this prediction originated. */
    public enum Source {
        MOMENTUM_ALERT,
        SPOT_PICK
    }

    /** Predicted direction of price movement. */
    public enum Direction {
        BULLISH,
        BEARISH
    }

    /**
     * How unanimous the directional vote was across all scoring indicators,
     * based on the ratio of the winning side's weighted points to total
     * weighted votes cast. Only meaningful for MOMENTUM_ALERT predictions,
     * since SPOT_PICK predictions don't carry a real bearish vote.
     */
    public enum ConvictionTier {
        /** Every indicator that voted agreed (losing side cast ~0 points). */
        UNANIMOUS,
        /** The winning side holds at least 70% of total weighted votes. */
        STRONG_MAJORITY,
        /** The winning side holds the bare minimum to clear NEUTRAL (15-70%). */
        NARROW_MAJORITY,
        /** No directional votes were cast at all (shouldn't normally occur for a recorded prediction). */
        UNKNOWN
    }

    /** Lifecycle / outcome status of a prediction. */
    public enum Status {
        /** Hold horizon has not yet elapsed and no target/stop has been hit. */
        PENDING,
        /** Price reached the (first) target before the horizon elapsed or at evaluation. */
        TARGET_HIT,
        /** Price hit the stop loss before the horizon elapsed or at evaluation. */
        STOP_HIT,
        /** Horizon elapsed; price moved in the predicted direction (beyond a noise threshold) without hitting target/stop. */
        EXPIRED_CORRECT,
        /** Horizon elapsed; price moved against the predicted direction (beyond a noise threshold). */
        EXPIRED_WRONG,
        /** Horizon elapsed; price was essentially flat (within the noise threshold) — inconclusive. */
        EXPIRED_FLAT,
        /** Could not be evaluated (e.g. price data unavailable). */
        UNRESOLVED
    }

    private String id;
    private Source source;
    private String symbol;
    private String pair;
    private String timeframe;
    private String signalLabel;
    private int score;
    private Direction direction;
    private int bullishPoints;   // weighted directional evidence in favor of bullish, at prediction time
    private int bearishPoints;   // weighted directional evidence in favor of bearish, at prediction time

    private double entryPrice;
    private double stopLoss;       // 0 if not applicable (e.g. spot pick without hedge advice)
    private double targetPrice;    // primary target (take-profit 1, or accumulation target zone low)
    private double targetPrice2;   // secondary/stretch target (take-profit 2, or accumulation target zone high); 0 if n/a

    private String holdHorizon;        // human-readable, e.g. "35-70 minutes"
    private long createdAtMillis;
    private long dueAtMillis;          // createdAtMillis + parsed horizon

    private Status status = Status.PENDING;
    private double exitPrice;          // price observed when resolved; 0 if unresolved
    private long resolvedAtMillis;     // 0 if unresolved
    private double outcomePercent;     // % change from entry to exit, signed by actual market move
    private boolean trending;
    public boolean isTrending() { return trending; }
    public void setTrending(boolean trending) { this.trending = trending; }

    public PredictionRecord() {
        // no-arg constructor for JSON (de)serialization
    }

    public PredictionRecord(String id, Source source, String symbol, String pair, String timeframe,
                             String signalLabel, int score, Direction direction,
                             double entryPrice, double stopLoss, double targetPrice, double targetPrice2,
                             String holdHorizon, long createdAtMillis, long dueAtMillis) {
        this.id = id;
        this.source = source;
        this.symbol = symbol;
        this.pair = pair;
        this.timeframe = timeframe;
        this.signalLabel = signalLabel;
        this.score = score;
        this.direction = direction;
        this.entryPrice = entryPrice;
        this.stopLoss = stopLoss;
        this.targetPrice = targetPrice;
        this.targetPrice2 = targetPrice2;
        this.holdHorizon = holdHorizon;
        this.createdAtMillis = createdAtMillis;
        this.dueAtMillis = dueAtMillis;
    }

    // --- Getters & setters ---

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public Source getSource() { return source; }
    public void setSource(Source source) { this.source = source; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }

    public String getPair() { return pair; }
    public void setPair(String pair) { this.pair = pair; }

    public String getTimeframe() { return timeframe; }
    public void setTimeframe(String timeframe) { this.timeframe = timeframe; }

    public String getSignalLabel() { return signalLabel; }
    public void setSignalLabel(String signalLabel) { this.signalLabel = signalLabel; }

    public int getScore() { return score; }
    public void setScore(int score) { this.score = score; }

    public Direction getDirection() { return direction; }
    public void setDirection(Direction direction) { this.direction = direction; }

    public int getBullishPoints() { return bullishPoints; }
    public void setBullishPoints(int bullishPoints) { this.bullishPoints = bullishPoints; }

    public int getBearishPoints() { return bearishPoints; }
    public void setBearishPoints(int bearishPoints) { this.bearishPoints = bearishPoints; }

    public double getEntryPrice() { return entryPrice; }
    public void setEntryPrice(double entryPrice) { this.entryPrice = entryPrice; }

    public double getStopLoss() { return stopLoss; }
    public void setStopLoss(double stopLoss) { this.stopLoss = stopLoss; }

    public double getTargetPrice() { return targetPrice; }
    public void setTargetPrice(double targetPrice) { this.targetPrice = targetPrice; }

    public double getTargetPrice2() { return targetPrice2; }
    public void setTargetPrice2(double targetPrice2) { this.targetPrice2 = targetPrice2; }

    public String getHoldHorizon() { return holdHorizon; }
    public void setHoldHorizon(String holdHorizon) { this.holdHorizon = holdHorizon; }

    public long getCreatedAtMillis() { return createdAtMillis; }
    public void setCreatedAtMillis(long createdAtMillis) { this.createdAtMillis = createdAtMillis; }

    public long getDueAtMillis() { return dueAtMillis; }
    public void setDueAtMillis(long dueAtMillis) { this.dueAtMillis = dueAtMillis; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public double getExitPrice() { return exitPrice; }
    public void setExitPrice(double exitPrice) { this.exitPrice = exitPrice; }

    public long getResolvedAtMillis() { return resolvedAtMillis; }
    public void setResolvedAtMillis(long resolvedAtMillis) { this.resolvedAtMillis = resolvedAtMillis; }

    public double getOutcomePercent() { return outcomePercent; }
    public void setOutcomePercent(double outcomePercent) { this.outcomePercent = outcomePercent; }

    // --- Derived helpers ---

    public boolean isPending() { return status == Status.PENDING; }

    public boolean isDue(long nowMillis) { return nowMillis >= dueAtMillis; }

    public boolean isResolved() {
        return status != Status.PENDING && status != Status.UNRESOLVED;
    }

    /**
     * Whether the resolved outcome agrees with the predicted direction.
     * TARGET_HIT and EXPIRED_CORRECT count as correct; STOP_HIT and
     * EXPIRED_WRONG count as incorrect; EXPIRED_FLAT and UNRESOLVED/PENDING
     * are excluded from accuracy counts entirely.
     */
    public Boolean isCorrect() {
        switch (status) {
            case TARGET_HIT:
            case EXPIRED_CORRECT:
                return Boolean.TRUE;
            case STOP_HIT:
            case EXPIRED_WRONG:
                return Boolean.FALSE;
            default:
                return null;
        }
    }

    /**
     * Classifies how unanimous the directional vote was at prediction time,
     * based on the winning side's share of total weighted votes cast.
     * Mirrors the same 15% NEUTRAL margin used by MomentumScorer, so a
     * NARROW_MAJORITY here is, by construction, the weakest verdict that
     * still cleared the bar to be recorded as a prediction at all.
     */
    public ConvictionTier getConvictionTier() {
        int totalVotes = bullishPoints + bearishPoints;
        if (totalVotes == 0) return ConvictionTier.UNKNOWN;

        int winningPoints = Math.max(bullishPoints, bearishPoints);
        double winningShare = winningPoints / (double) totalVotes;

        if (winningShare >= 0.999) return ConvictionTier.UNANIMOUS;
        if (winningShare >= 0.70) return ConvictionTier.STRONG_MAJORITY;
        return ConvictionTier.NARROW_MAJORITY;
    }

    public String getConvictionLabel() {
        switch (getConvictionTier()) {
            case UNANIMOUS: return "\uD83D\uDD35 Unanimous";
            case STRONG_MAJORITY: return "\uD83D\uDFE2 Strong Majority";
            case NARROW_MAJORITY: return "\uD83D\uDFE1 Narrow Majority";
            default: return "\u2014";
        }
    }

    public String getStatusLabel() {
        switch (status) {
            case TARGET_HIT: return "\u2705 Target Hit";
            case STOP_HIT: return "\u274C Stop Hit";
            case EXPIRED_CORRECT: return "\u2705 Correct Direction";
            case EXPIRED_WRONG: return "\u274C Wrong Direction";
            case EXPIRED_FLAT: return "\u27A1\uFE0F Flat / Inconclusive";
            case UNRESOLVED: return "\u2753 Unresolved";
            default: return "\u23F3 Pending";
        }
    }
}
