package com.alphamonitor.service;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.model.AccumulationPlan;
import com.alphamonitor.model.CoinData;
import com.alphamonitor.model.HedgeAdvice;
import com.alphamonitor.model.PredictionRecord;
import com.alphamonitor.model.PredictionRecord.Direction;
import com.alphamonitor.model.PredictionRecord.Source;
import com.alphamonitor.model.PredictionRecord.Status;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.util.HorizonParser;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tracks every prediction the system has surfaced, persists locally to JSON,
 * and syncs to Firebase Firestore so the mobile app can read real-time data.
 *
 * Firebase push calls are fire-and-forget on a background thread so they
 * never block the UI or scan cycle.
 */
public class PredictionTracker {

    private static final double FLAT_THRESHOLD_PERCENT = 0.15;
    private static final int MAX_RECORDS = 500;

    private final List<PredictionRecord> records = new ArrayList<>();
    private final BinanceClient binanceClient = new BinanceClient();
    private final Path storePath;

    // Background thread for Firebase pushes — keeps UI responsive.
    private final ExecutorService firebaseExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "firebase-sync");
        t.setDaemon(true);
        return t;
    });

    public PredictionTracker() {
        this(defaultStorePath());
    }

    public PredictionTracker(Path storePath) {
        this.storePath = storePath;
        load();
    }

    private static Path defaultStorePath() {
        String home = System.getProperty("user.home", ".");
        return Paths.get(home, ".alphamonitor", "predictions.json");
    }

    // ------------------------------------------------------------------
    // Recording new predictions
    // ------------------------------------------------------------------

    public synchronized HedgeAdvice recordAlert(CoinData data, UserSettings settings) {
        CoinData.DirectionVerdict verdict = data.getDirectionVerdict();
        if (verdict == CoinData.DirectionVerdict.NEUTRAL) return null;

        Direction direction = verdict == CoinData.DirectionVerdict.BEARISH
                ? Direction.BEARISH : Direction.BULLISH;

        HedgeAdvice hedge = HedgeAdvisor.build(data, settings, verdict);
        double target = hedge.getTakeProfit1();
        double target2 = hedge.getTakeProfit2();
        double stop = hedge.getStopLoss();

        PredictionRecord record = addRecord(
                Source.MOMENTUM_ALERT, data.getSymbol(), data.getPair(), data.getTimeframe(),
                data.getSignalLabel(), data.getMomentumScore(), direction,
                data.getPrice(), stop, target, target2, hedge.getHoldHorizon(),
                data.getBullishPoints(), data.getBearishPoints(), data.isTrending());

        if (record != null) pushToFirebase(record);
        return hedge;
    }

    public synchronized boolean recordSpotPick(AccumulationData data, AccumulationPlan plan) {
        double entryPrice = data.getPrice();
        double targetPrice = plan.getTargetZoneLow();

        if (entryPrice <= 0 || targetPrice <= 0) return false;

        double actualGapPercent = ((targetPrice - entryPrice) / entryPrice) * 100.0;
        if (actualGapPercent < AccumulationPlanner.MIN_PROFIT_PERCENT) return false;

        PredictionRecord record = addRecord(
                Source.SPOT_PICK, data.getSymbol(), data.getPair(), data.getTimeframe(),
                data.getRatingLabel(), data.getAccumulationScore(), Direction.BULLISH,
                entryPrice, 0.0, targetPrice, plan.getTargetZoneHigh(),
                plan.getHoldTimeframe(), data.getAccumulationScore(), 0, data.isTrending());

        if (record != null) pushToFirebase(record);
        return record != null;
    }

    private static long repeatCooldownMillis(String timeframe) {
        long minutes = switch (timeframe) {
            case "1m" -> 5;
            case "5m" -> 15;
            case "15m" -> 45;
            case "1h" -> 90;
            case "4h" -> 4 * 60;
            default -> 60;
        };
        return minutes * 60_000L;
    }

    /** Returns the new record, or null if it was blocked by the cooldown. */
    private PredictionRecord addRecord(Source source, String symbol, String pair, String timeframe,
                                        String signalLabel, int score, Direction direction,
                                        double entryPrice, double stopLoss, double target, double target2,
                                        String holdHorizon, int bullishPoints, int bearishPoints, boolean trending) {
        long now = System.currentTimeMillis();
        long cooldownMillis = repeatCooldownMillis(timeframe);

        for (PredictionRecord r : records) {
            if (r.getSource() != source || !r.getSymbol().equals(symbol) || !r.getTimeframe().equals(timeframe)) continue;
            if (r.isPending() || now - r.getCreatedAtMillis() < cooldownMillis) return null;
            break;
        }

        long horizonMinutes = HorizonParser.toMinutes(holdHorizon);
        long dueAt = now + horizonMinutes * 60_000L;
        String id = symbol + "-" + timeframe + "-" + source + "-" + now;

        PredictionRecord record = new PredictionRecord(id, source, symbol, pair, timeframe,
                signalLabel, score, direction, entryPrice, stopLoss, target, target2,
                holdHorizon, now, dueAt);
        record.setBullishPoints(bullishPoints);
        record.setBearishPoints(bearishPoints);
        record.setTrending(trending);

        records.add(0, record);
        if (records.size() > MAX_RECORDS) records.subList(MAX_RECORDS, records.size()).clear();
        save();
        return record;
    }

    // ------------------------------------------------------------------
    // Evaluating outcomes
    // ------------------------------------------------------------------

    public synchronized boolean evaluatePending() {
        long now = System.currentTimeMillis();
        List<String> pendingPairs = new ArrayList<>();
        for (PredictionRecord r : records) {
            if (r.isPending() && !pendingPairs.contains(r.getPair())) pendingPairs.add(r.getPair());
        }
        if (pendingPairs.isEmpty()) return false;

        Map<String, Double> latestPrices = new LinkedHashMap<>();
        try {
            JSONArray tickers = binanceClient.get24hrTickers(pendingPairs);
            for (String pair : pendingPairs) {
                BinanceClient.Ticker t = BinanceClient.findTicker(tickers, pair);
                if (t != null) latestPrices.put(pair, t.lastPrice);
            }
        } catch (Exception e) {
            return false;
        }

        boolean changed = false;
        List<PredictionRecord> updated = new ArrayList<>();
        for (PredictionRecord r : records) {
            if (!r.isPending()) continue;
            Double price = latestPrices.get(r.getPair());
            if (price == null) continue;
            Status resolution = checkResolution(r, price, r.isDue(now));
            if (resolution != null) {
                r.setStatus(resolution);
                r.setExitPrice(price);
                r.setResolvedAtMillis(now);
                r.setOutcomePercent(percentChange(r.getEntryPrice(), price));
                changed = true;
                updated.add(r);
            }
        }

        if (changed) {
            save();
            // Push all resolved records to Firebase
            for (PredictionRecord r : updated) pushToFirebase(r);
        }
        return changed;
    }

    private Status checkResolution(PredictionRecord r, double price, boolean due) {
        boolean bullish = r.getDirection() == Direction.BULLISH;
        if (r.getTargetPrice() > 0) {
            boolean targetHit = bullish ? price >= r.getTargetPrice() : price <= r.getTargetPrice();
            if (targetHit) return Status.TARGET_HIT;
        }
        if (r.getStopLoss() > 0) {
            boolean stopHit = bullish ? price <= r.getStopLoss() : price >= r.getStopLoss();
            if (stopHit) return Status.STOP_HIT;
        }
        if (!due) return null;
        double change = percentChange(r.getEntryPrice(), price);
        if (Math.abs(change) < FLAT_THRESHOLD_PERCENT) return Status.EXPIRED_FLAT;
        boolean movedUp = change > 0;
        boolean correct = bullish == movedUp;
        return correct ? Status.EXPIRED_CORRECT : Status.EXPIRED_WRONG;
    }

    private double percentChange(double from, double to) {
        if (from == 0) return 0;
        return ((to - from) / from) * 100.0;
    }

    // ------------------------------------------------------------------
    // Firebase push (fire-and-forget)
    // ------------------------------------------------------------------

    private void pushToFirebase(PredictionRecord r) {
        firebaseExecutor.submit(() -> FirebaseSync.pushRecord(r));
    }

    /**
     * One-time migration: push all existing local predictions to Firestore.
     * Call this once from MainController or a menu action after setting up Firebase.
     */
    public void migrateAllToFirebase() {
        List<PredictionRecord> snapshot;
        synchronized (this) { snapshot = new ArrayList<>(records); }
        firebaseExecutor.submit(() -> FirebaseSync.pushAll(snapshot));
    }

    // ------------------------------------------------------------------
    // Access for the UI (unchanged)
    // ------------------------------------------------------------------

    public synchronized List<PredictionRecord> getAll() { return new ArrayList<>(records); }

    public synchronized void clearAll() { records.clear(); save(); }

    public synchronized List<PredictionRecord> getResolved() {
        List<PredictionRecord> out = new ArrayList<>();
        for (PredictionRecord r : records) { if (r.isResolved()) out.add(r); }
        return out;
    }

    public synchronized List<PredictionRecord> getPending() {
        List<PredictionRecord> out = new ArrayList<>();
        for (PredictionRecord r : records) { if (r.isPending()) out.add(r); }
        return out;
    }

    public synchronized AccuracySummary getOverallAccuracy() { return computeAccuracy(getResolved(), r -> true); }
    public synchronized AccuracySummary getAccuracyBySource(Source source) { return computeAccuracy(getResolved(), r -> r.getSource() == source); }
    public synchronized AccuracySummary getAccuracyByConvictionTier(PredictionRecord.ConvictionTier tier) {
        return computeAccuracy(getResolved(), r -> r.getSource() == Source.MOMENTUM_ALERT && r.getConvictionTier() == tier);
    }
    public synchronized AccuracySummary getAccuracyBySymbol(String symbol) { return computeAccuracy(getResolved(), r -> r.getSymbol().equals(symbol)); }
    public synchronized List<PredictionRecord> getResolvedBySymbol(String symbol) {
        List<PredictionRecord> out = new ArrayList<>();
        for (PredictionRecord r : getResolved()) { if (r.getSymbol().equals(symbol)) out.add(r); }
        return out;
    }

    public synchronized AccuracySummary computeAccuracy(List<PredictionRecord> resolved, java.util.function.Predicate<PredictionRecord> filter) {
        int correct = 0, incorrect = 0, flat = 0;
        double sumOutcome = 0;
        int sumCount = 0;
        for (PredictionRecord r : resolved) {
            if (!filter.test(r)) continue;
            Boolean isCorrect = r.isCorrect();
            if (isCorrect == null) flat++;
            else if (isCorrect) correct++;
            else incorrect++;
            sumOutcome += r.getOutcomePercent();
            sumCount++;
        }
        return new AccuracySummary(correct, incorrect, flat, sumCount > 0 ? sumOutcome / sumCount : 0);
    }

    public static class AccuracySummary {
        public final int correct, incorrect, flat;
        public final double avgOutcomePercent;
        public AccuracySummary(int correct, int incorrect, int flat, double avgOutcomePercent) {
            this.correct = correct; this.incorrect = incorrect; this.flat = flat; this.avgOutcomePercent = avgOutcomePercent;
        }
        public int getDecidedTotal() { return correct + incorrect; }
        public int getTotal() { return correct + incorrect + flat; }
        public double getAccuracyPercent() { int d = getDecidedTotal(); return d > 0 ? (correct * 100.0) / d : -1; }
    }

    // ------------------------------------------------------------------
    // Persistence (unchanged)
    // ------------------------------------------------------------------

    private synchronized void load() {
        try {
            if (!Files.exists(storePath)) return;
            String json = Files.readString(storePath, StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) records.add(fromJson(arr.getJSONObject(i)));
        } catch (Exception e) { /* start fresh */ }
    }

    private synchronized void save() {
        try {
            Path parent = storePath.getParent();
            if (parent != null) Files.createDirectories(parent);
            JSONArray arr = new JSONArray();
            for (PredictionRecord r : records) arr.put(toJson(r));
            Files.writeString(storePath, arr.toString(2), StandardCharsets.UTF_8);
        } catch (IOException e) { /* non-fatal */ }
    }

    private JSONObject toJson(PredictionRecord r) {
        JSONObject o = new JSONObject();
        o.put("id", r.getId()); o.put("source", r.getSource().name()); o.put("symbol", r.getSymbol());
        o.put("pair", r.getPair()); o.put("timeframe", r.getTimeframe()); o.put("signalLabel", r.getSignalLabel());
        o.put("score", r.getScore()); o.put("direction", r.getDirection().name());
        o.put("bullishPoints", r.getBullishPoints()); o.put("bearishPoints", r.getBearishPoints());
        o.put("entryPrice", r.getEntryPrice()); o.put("stopLoss", r.getStopLoss());
        o.put("targetPrice", r.getTargetPrice()); o.put("targetPrice2", r.getTargetPrice2());
        o.put("holdHorizon", r.getHoldHorizon()); o.put("createdAtMillis", r.getCreatedAtMillis());
        o.put("dueAtMillis", r.getDueAtMillis()); o.put("trending", r.isTrending()); o.put("status", r.getStatus().name());
        o.put("exitPrice", r.getExitPrice()); o.put("resolvedAtMillis", r.getResolvedAtMillis());
        o.put("outcomePercent", r.getOutcomePercent());
        return o;
    }

    private PredictionRecord fromJson(JSONObject o) {
        PredictionRecord r = new PredictionRecord();
        r.setId(o.optString("id")); r.setSource(Source.valueOf(o.optString("source", "MOMENTUM_ALERT")));
        r.setSymbol(o.optString("symbol")); r.setPair(o.optString("pair")); r.setTimeframe(o.optString("timeframe"));
        r.setSignalLabel(o.optString("signalLabel")); r.setScore(o.optInt("score"));
        r.setDirection(Direction.valueOf(o.optString("direction", "BULLISH")));
        r.setBullishPoints(o.optInt("bullishPoints")); r.setBearishPoints(o.optInt("bearishPoints"));
        r.setEntryPrice(o.optDouble("entryPrice")); r.setStopLoss(o.optDouble("stopLoss"));
        r.setTargetPrice(o.optDouble("targetPrice")); r.setTargetPrice2(o.optDouble("targetPrice2"));
        r.setHoldHorizon(o.optString("holdHorizon")); r.setCreatedAtMillis(o.optLong("createdAtMillis"));
        r.setDueAtMillis(o.optLong("dueAtMillis")); r.setTrending(o.optBoolean("trending")); r.setStatus(Status.valueOf(o.optString("status", "PENDING")));
        r.setExitPrice(o.optDouble("exitPrice")); r.setResolvedAtMillis(o.optLong("resolvedAtMillis"));
        r.setOutcomePercent(o.optDouble("outcomePercent"));
        return r;
    }
}
