package com.alphamonitor.service;

import com.alphamonitor.model.PredictionRecord;
import com.alphamonitor.model.PredictionRecord.Source;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Processes prediction history to generate insights for the Analysis tab.
 */
public class PredictionAnalysisService {

    private final PredictionTracker tracker;

    public PredictionAnalysisService(PredictionTracker tracker) {
        this.tracker = tracker;
    }

    public record DailyStat(LocalDate date, int correct, int total, double rate) {}
    public record HourlyStat(int hour, int count) {}
    public record TradeOpportunity(PredictionRecord record, String reason) {}
    public record PerformanceStat(String category, PredictionTracker.AccuracySummary summary) {}

    /**
     * Computes success rates grouped by day.
     */
    public List<DailyStat> getDailySuccessRates() {
        List<PredictionRecord> resolved = tracker.getResolved();
        Map<LocalDate, List<PredictionRecord>> byDate = new HashMap<>();

        for (PredictionRecord r : resolved) {
            LocalDate date = Instant.ofEpochMilli(r.getCreatedAtMillis())
                    .atZone(ZoneId.systemDefault()).toLocalDate();
            byDate.computeIfAbsent(date, k -> new ArrayList<>()).add(r);
        }

        List<DailyStat> stats = new ArrayList<>();
        for (var entry : byDate.entrySet()) {
            List<PredictionRecord> dayRecords = entry.getValue();
            int correct = 0;
            int total = 0;
            for (PredictionRecord r : dayRecords) {
                Boolean isCorrect = r.isCorrect();
                if (isCorrect != null) {
                    if (isCorrect) correct++;
                    total++;
                }
            }
            double rate = total > 0 ? (correct * 100.0) / total : 0;
            stats.add(new DailyStat(entry.getKey(), correct, total, rate));
        }

        stats.sort(Comparator.comparing(DailyStat::date).reversed());
        return stats;
    }

    /**
     * Computes the number of predictions made during each hour of the day.
     */
    public List<HourlyStat> getHourlyActivity() {
        List<PredictionRecord> all = tracker.getAll();
        int[] hours = new int[24];

        for (PredictionRecord r : all) {
            int hour = Instant.ofEpochMilli(r.getCreatedAtMillis())
                    .atZone(ZoneId.systemDefault()).getHour();
            hours[hour]++;
        }

        List<HourlyStat> stats = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            stats.add(new HourlyStat(i, hours[i]));
        }
        return stats;
    }

    /**
     * Computes success rates for the top coins by accuracy.
     */
    public List<PerformanceStat> getCoinPerformance() {
        List<PredictionRecord> resolved = tracker.getResolved();
        Map<String, List<PredictionRecord>> byCoin = new HashMap<>();
        for (PredictionRecord r : resolved) {
            byCoin.computeIfAbsent(r.getSymbol(), k -> new ArrayList<>()).add(r);
        }
        List<PerformanceStat> stats = new ArrayList<>();
        for (var entry : byCoin.entrySet()) {
            stats.add(new PerformanceStat(entry.getKey(), tracker.computeAccuracy(resolved, r -> r.getSymbol().equals(entry.getKey()))));
        }
        stats.sort((a, b) -> Double.compare(b.summary().getAccuracyPercent(), a.summary().getAccuracyPercent()));
        return stats;
    }

    /**
     * Computes accuracy per timeframe.
     */
    public List<PerformanceStat> getTimeframePerformance() {
        List<PredictionRecord> resolved = tracker.getResolved();
        Set<String> tfs = new HashSet<>();
        for (PredictionRecord r : resolved) tfs.add(r.getTimeframe());
        List<PerformanceStat> stats = new ArrayList<>();
        for (String tf : tfs) {
            stats.add(new PerformanceStat(tf, tracker.computeAccuracy(resolved, r -> tf.equals(r.getTimeframe()))));
        }
        return stats;
    }

    /**
     * Computes accuracy per conviction tier.
     */
    public List<PerformanceStat> getConvictionPerformance() {
        List<PredictionRecord> resolved = tracker.getResolved();
        List<PerformanceStat> stats = new ArrayList<>();
        for (PredictionRecord.ConvictionTier tier : PredictionRecord.ConvictionTier.values()) {
            stats.add(new PerformanceStat(tier.name(), tracker.computeAccuracy(resolved, r -> r.getSource() == PredictionRecord.Source.MOMENTUM_ALERT && r.getConvictionTier() == tier)));
        }
        return stats;
    }

    /**
     * Computes success rates across momentum score brackets.
     */
    public List<PerformanceStat> getMomentumCorrelation() {
        List<PredictionRecord> resolved = tracker.getResolved();
        List<PerformanceStat> stats = new ArrayList<>();
        stats.add(new PerformanceStat("Low (55-69)", tracker.computeAccuracy(resolved, r -> r.getScore() >= 55 && r.getScore() < 70)));
        stats.add(new PerformanceStat("Medium (70-84)", tracker.computeAccuracy(resolved, r -> r.getScore() >= 70 && r.getScore() < 85)));
        stats.add(new PerformanceStat("High (85+)", tracker.computeAccuracy(resolved, r -> r.getScore() >= 85)));
        return stats;
    }

    /**
     * Computes accuracy for trending vs non-trending coins.
     */
    public List<PerformanceStat> getTrendingCorrelation() {
        List<PredictionRecord> resolved = tracker.getResolved();
        List<PerformanceStat> stats = new ArrayList<>();
        stats.add(new PerformanceStat("Trending", tracker.computeAccuracy(resolved, PredictionRecord::isTrending)));
        stats.add(new PerformanceStat("Non-Trending", tracker.computeAccuracy(resolved, r -> !r.isTrending())));
        return stats;
    }

    /**
     * Identifies pending predictions that show high potential based on score and conviction.
     */
    public List<TradeOpportunity> getPotentialOpportunities() {
        List<PredictionRecord> pending = tracker.getPending();
        List<TradeOpportunity> opportunities = new ArrayList<>();

        for (PredictionRecord r : pending) {
            StringBuilder reason = new StringBuilder();
            boolean strong = false;

            if (r.getScore() >= 80) {
                reason.append("Very high momentum score (").append(r.getScore()).append(")). ");
                strong = true;
            } else if (r.getScore() >= 70) {
                reason.append("Strong momentum score. ");
                strong = true;
            }

            if (r.getSource() == Source.MOMENTUM_ALERT) {
                String convLabel = r.getConvictionLabel();
                if (convLabel.contains("Unanimous") || convLabel.contains("Strong")) {
                    reason.append("High indicator conviction (").append(convLabel).append("). ");
                    strong = true;
                }
            } else if (r.getSource() == Source.SPOT_PICK) {
                if (r.getScore() >= 80) {
                    reason.append("High-grade accumulation setup. ");
                    strong = true;
                }
            }

            if (strong) {
                if (reason.length() == 0) reason.append("Strong technical alignment.");
                opportunities.add(new TradeOpportunity(r, reason.toString().trim()));
            }
        }

        // Sort by score descending
        opportunities.sort((a, b) -> Integer.compare(b.record().getScore(), a.record().getScore()));
        return opportunities;
    }
}
