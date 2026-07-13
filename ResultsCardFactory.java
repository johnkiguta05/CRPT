package com.alphamonitor.ui;

import com.alphamonitor.model.PredictionRecord;
import com.alphamonitor.model.PredictionRecord.Source;
import com.alphamonitor.model.PredictionRecord.Status;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.service.AccumulationPlanner;
import com.alphamonitor.service.PredictionTracker;
import com.alphamonitor.service.PredictionTracker.AccuracySummary;
import com.alphamonitor.util.BinanceLinkBuilder;
import com.alphamonitor.util.FormatUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.awt.Desktop;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Builds the visual components for the "Results" tab: an accuracy summary
 * panel (overall + broken down by signal source) and individual cards
 * showing each prediction's expected vs. actual outcome.
 *
 * This is the UI layer for {@code PredictionTracker}, helping the user
 * judge how reliable the system's momentum alerts and spot picks have
 * been in practice.
 */
public final class ResultsCardFactory {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MMM d, HH:mm")
            .withZone(ZoneId.systemDefault());

    private ResultsCardFactory() {}

    // ------------------------------------------------------------------
    // Accuracy summary panel
    // ------------------------------------------------------------------

    /**
     * Builds the top-of-tab summary panel showing overall accuracy, a
     * breakdown for momentum alerts and spot picks, and a second breakdown
     * by how unanimous each momentum alert's directional vote was
     * (Unanimous / Strong Majority / Narrow Majority) — letting the user see
     * whether higher-conviction calls actually resolve more accurately.
     *
     * @param showMomentumAlerts whether momentum alert results are currently
     *                           visible in the Results tab; when false, the
     *                           Momentum Alerts tile and the entire
     *                           conviction-tier row (which only applies to
     *                           momentum alerts) are omitted.
     * @param showSpotPicks      whether spot pick results are currently
     *                           visible; when false, the Spot Picks tile is
     *                           omitted.
     */
    public static VBox buildSummaryPanel(AccuracySummary overall, AccuracySummary alerts, AccuracySummary spotPicks,
                                          AccuracySummary unanimous, AccuracySummary strongMajority,
                                          AccuracySummary narrowMajority, AccuracySummary unscored, int pendingCount,
                                          boolean showMomentumAlerts, boolean showSpotPicks) {
        VBox panel = new VBox(10);
        panel.getStyleClass().add("settings-section");
        panel.setPadding(new Insets(14));

        Label title = new Label("\uD83D\uDCCA PREDICTION ACCURACY");
        title.getStyleClass().add("settings-section-title");

        HBox row = new HBox(10);

        row.getChildren().add(summaryCard("OVERALL ACCURACY", overall, "All resolved predictions"));
        if (showMomentumAlerts) {
            row.getChildren().add(summaryCard("MOMENTUM ALERTS", alerts, "Trade-plan style signals"));
        }
        if (showSpotPicks) {
            row.getChildren().add(summaryCard("SPOT PICKS", spotPicks, "Buy-and-hold accumulation calls"));
        }
        row.getChildren().add(pendingCard(pendingCount));
        for (var n : row.getChildren()) {
            HBox.setHgrow(n, Priority.ALWAYS);
        }

        Label convictionTitle = null;
        HBox convictionRow = null;
        if (showMomentumAlerts) {
            convictionTitle = new Label("\uD83D\uDDF3 ACCURACY BY VOTE CONVICTION (Momentum Alerts Only)");
            convictionTitle.getStyleClass().add("settings-section-title");

            convictionRow = new HBox(10);
            convictionRow.getChildren().addAll(
                    summaryCard("\uD83D\uDD35 UNANIMOUS", unanimous, "All voting indicators agreed"),
                    summaryCard("\uD83D\uDFE2 STRONG MAJORITY", strongMajority, "\u226570% of weighted votes agreed"),
                    summaryCard("\uD83D\uDFE1 NARROW MAJORITY", narrowMajority, "15-70% vote margin \u2014 barely cleared"),
                    summaryCard("\u26AA LEGACY / UNSCORED", unscored, "Recorded before vote-tracking was added")
            );
            for (var n : convictionRow.getChildren()) {
                HBox.setHgrow(n, Priority.ALWAYS);
            }
        }

        Label explainer = new Label(
                "Accuracy compares each prediction's direction against what the market actually did once its " +
                "predicted hold horizon elapsed (or as soon as a target/stop was hit). \"Flat\" outcomes \u2014 where " +
                "price barely moved \u2014 are tracked separately and excluded from the accuracy percentage. " +
                "The conviction breakdown shows whether predictions with more unanimous indicator agreement " +
                "actually resolve more accurately than narrow, split-vote calls. \"Legacy / Unscored\" covers " +
                "predictions recorded before directional vote-tracking existed \u2014 use \"Clear Prediction History\" " +
                "in Settings if you'd rather start fresh and compare tiers on equal footing. " +
                "This reflects historical performance only and is not a guarantee of future results."
        );
        explainer.setWrapText(true);
        explainer.getStyleClass().add("status-text");

        panel.getChildren().addAll(title, row);
        if (convictionTitle != null) {
            panel.getChildren().addAll(convictionTitle, convictionRow);
        }
        panel.getChildren().add(explainer);
        return panel;
    }

    private static VBox summaryCard(String label, AccuracySummary summary, String sub) {
        VBox box = new VBox(4);
        box.getStyleClass().add("metric-card");
        box.setAlignment(Pos.CENTER_LEFT);

        Label l = new Label(label);
        l.getStyleClass().add("metric-label");

        double acc = summary.getAccuracyPercent();
        Label value = new Label(acc >= 0 ? Math.round(acc) + "%" : "\u2014");
        value.getStyleClass().add("accuracy-big-number");
        if (acc >= 0) {
            value.getStyleClass().add(acc >= 60 ? "text-up" : acc >= 45 ? "text-neutral" : "text-down");
        }

        String breakdown = summary.getDecidedTotal() > 0
                ? summary.correct + " correct / " + summary.incorrect + " incorrect"
                        + (summary.flat > 0 ? "  \u00B7  " + summary.flat + " flat" : "")
                : "No resolved predictions yet";
        Label breakdownLabel = new Label(breakdown);
        breakdownLabel.getStyleClass().add("watch-price");

        Label subLabel = new Label(sub);
        subLabel.getStyleClass().add("watch-price");

        box.getChildren().addAll(l, value, breakdownLabel, subLabel);

        if (summary.getTotal() > 0) {
            Label avgLabel = new Label("Avg move: " + FormatUtils.percent(summary.avgOutcomePercent));
            avgLabel.getStyleClass().add(summary.avgOutcomePercent >= 0 ? "text-up" : "text-down");
            box.getChildren().add(avgLabel);
        }
        return box;
    }

    private static VBox pendingCard(int pendingCount) {
        VBox box = new VBox(4);
        box.getStyleClass().add("metric-card");
        box.setAlignment(Pos.CENTER_LEFT);

        Label l = new Label("AWAITING OUTCOME");
        l.getStyleClass().add("metric-label");

        Label value = new Label(String.valueOf(pendingCount));
        value.getStyleClass().addAll("accuracy-big-number", "text-neutral");

        Label sub = new Label("Predictions still within their hold horizon");
        sub.getStyleClass().add("watch-price");
        sub.setWrapText(true);

        box.getChildren().addAll(l, value, sub);
        return box;
    }

    // ------------------------------------------------------------------
    // Individual prediction cards
    // ------------------------------------------------------------------

    /**
     * Builds a card for a single prediction, showing what was predicted
     * (entry, target, stop, horizon) alongside what actually happened
     * (exit price, % move, status), a "Convert Now" action for predictions
     * still pending, and a per-coin accuracy navigator showing how this
     * coin's previous predictions have historically performed, with
     * Prev/Next controls to step through that coin's resolved history
     * without leaving the card.
     */
    public static VBox create(PredictionRecord r, UserSettings settings, PredictionTracker tracker) {
        String statusClass = statusStyleClass(r.getStatus());

        VBox card = new VBox(6);
        card.getStyleClass().addAll("result-card", statusClass);
        card.setPadding(new Insets(10, 12, 10, 12));

        // --- Header row ---
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label coinLabel = new Label(r.getSymbol());
        coinLabel.getStyleClass().add("alert-coin-name");

        Label sourceTag = new Label(r.getSource() == Source.SPOT_PICK ? "Spot Pick" : "Momentum Alert");
        sourceTag.getStyleClass().addAll("tag", r.getSource() == Source.SPOT_PICK ? "tag-purple" : "tag-blue");

        Label tfTag = new Label(r.getTimeframe());
        tfTag.getStyleClass().addAll("tag", "tag-gray");

        boolean bullish = r.getDirection() == PredictionRecord.Direction.BULLISH;
        Label dirTag = new Label(bullish ? "Predicted: Bullish" : "Predicted: Bearish");
        dirTag.getStyleClass().addAll("tag", bullish ? "tag-green" : "tag-red");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label statusPill = new Label(r.getStatusLabel());
        statusPill.getStyleClass().addAll("result-status-pill", statusClass);

        header.getChildren().addAll(coinLabel, sourceTag, tfTag, dirTag);
        if (r.getSource() == Source.MOMENTUM_ALERT) {
            Label convictionTag = new Label(r.getConvictionLabel());
            convictionTag.getStyleClass().addAll("tag", "tag-gray");
            header.getChildren().add(convictionTag);
        }
        header.getChildren().addAll(spacer, statusPill);

        // --- Signal label / score row ---
        String voteText = r.getSource() == Source.MOMENTUM_ALERT
                ? "  \u00B7  Vote: " + r.getBullishPoints() + "\u2191 / " + r.getBearishPoints() + "\u2193"
                : "";
        Label signalLabel = new Label(r.getSignalLabel() + "  \u00B7  Score " + r.getScore() + "/100"
                + voteText + "  \u00B7  Predicted hold: " + r.getHoldHorizon());
        signalLabel.getStyleClass().add("alert-msg");
        signalLabel.setWrapText(true);

        // --- Prediction vs outcome grid ---
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        for (int i = 0; i < 4; i++) {
            ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(25);
            grid.getColumnConstraints().add(c);
        }

        grid.add(statCard("ENTRY (PREDICTED)", FormatUtils.price(r.getEntryPrice()),
                formatTime(r.getCreatedAtMillis()), null), 0, 0);

        if (r.getTargetPrice() > 0) {
            double targetGapPercent = r.getEntryPrice() > 0
                    ? ((r.getTargetPrice() - r.getEntryPrice()) / r.getEntryPrice()) * 100.0
                    : 0;
            String sub;
            if (r.getSource() == Source.SPOT_PICK) {
                // Only claim the guarantee if this specific prediction's
                // recorded numbers actually clear the bar. Predictions made
                // before the profit-floor logic existed (or recorded against
                // a slightly different entry reference) won't necessarily
                // satisfy it, and asserting the guarantee unconditionally
                // would show a contradiction like "+0.13% (\u22650.55% guaranteed)".
                boolean meetsFloor = targetGapPercent >= AccumulationPlanner.MIN_PROFIT_PERCENT - 0.01;
                sub = meetsFloor
                        ? String.format("+%.2f%% vs entry (\u2265%.2f%% guaranteed)", targetGapPercent, AccumulationPlanner.MIN_PROFIT_PERCENT)
                        : String.format("+%.2f%% vs entry (pre-floor prediction, no guarantee applied)", targetGapPercent);
            } else {
                sub = r.getTargetPrice2() > 0 ? "Stretch: " + FormatUtils.price(r.getTargetPrice2()) : "Predicted direction";
            }
            grid.add(statCard("TARGET", FormatUtils.price(r.getTargetPrice()), sub, "up"), 1, 0);
        } else {
            grid.add(statCard("TARGET", "\u2014", "Not specified", null), 1, 0);
        }

        if (r.getStopLoss() > 0) {
            grid.add(statCard("STOP LOSS", FormatUtils.price(r.getStopLoss()), "Invalidation level", "down"), 2, 0);
        } else {
            grid.add(statCard("STOP LOSS", "\u2014", "Not applicable", null), 2, 0);
        }

        if (r.isResolved()) {
            String moveClass = r.getOutcomePercent() >= 0 ? "up" : "down";
            grid.add(statCard("ACTUAL OUTCOME", FormatUtils.price(r.getExitPrice()),
                    FormatUtils.percent(r.getOutcomePercent()) + "  \u00B7  " + formatTime(r.getResolvedAtMillis()), moveClass), 3, 0);
        } else {
            String dueText = "Due " + formatTime(r.getDueAtMillis());
            grid.add(statCard("ACTUAL OUTCOME", "\u23F3 Pending", dueText, null), 3, 0);
        }

        card.getChildren().addAll(header, signalLabel, grid);

        // Convert Now \u2014 only offered while the prediction is still pending;
        // once resolved, the entry window has already passed (the recorded
        // entry price was a point-in-time snapshot, not a live quote).
        if (r.isPending()) {
            HBox actions = new HBox(6);
            actions.setAlignment(Pos.CENTER_LEFT);

            // Reuses `bullish`, already computed above for the direction tag.
            Button convertBtn = new Button("\uD83D\uDD04 Convert Now");
            convertBtn.getStyleClass().add("button-news");
            convertBtn.setTooltip(new Tooltip("Opens Binance Convert. Your default amount is $"
                    + String.format("%.0f", settings.getDefaultConvertAmountUsd())
                    + " \u2014 type this in on Binance's page. Binance's live price may differ from the entry "
                    + "recorded when this prediction was made."));
            convertBtn.setOnAction(e -> {
                String url = bullish
                        ? BinanceLinkBuilder.buildConvertUrl("USDT", r.getSymbol())
                        : BinanceLinkBuilder.buildConvertUrl(r.getSymbol(), "USDT");
                openInBrowser(url);
            });

            actions.getChildren().add(convertBtn);
            card.getChildren().add(actions);
        }

        card.getChildren().add(buildCoinNavigator(r, tracker));

        return card;
    }

    /**
     * Builds a compact navigator showing this coin's overall historical
     * accuracy (across every past resolved prediction, any source/timeframe)
     * plus Prev/Next controls to step through that coin's individual past
     * predictions inline, without leaving the card or scrolling the page.
     */
    private static VBox buildCoinNavigator(PredictionRecord current, PredictionTracker tracker) {
        VBox nav = new VBox(4);
        nav.getStyleClass().add("hedge-stat-card");
        nav.setPadding(new Insets(8, 10, 8, 10));

        AccuracySummary coinAcc = tracker.getAccuracyBySymbol(current.getSymbol());
        // Includes this card's own prediction if it has already resolved \u2014
        // that's correct, since it's genuinely part of this coin's track
        // record; the navigator just lets the user step through all of them.
        List<PredictionRecord> history = tracker.getResolvedBySymbol(current.getSymbol());

        HBox summaryRow = new HBox(8);
        summaryRow.setAlignment(Pos.CENTER_LEFT);

        Label navTitle = new Label("\uD83D\uDCC8 " + current.getSymbol() + " TRACK RECORD");
        navTitle.getStyleClass().add("hedge-stat-label");

        double acc = coinAcc.getAccuracyPercent();
        String accText = acc >= 0
                ? Math.round(acc) + "% accurate (" + coinAcc.correct + "/" + coinAcc.getDecidedTotal() + ")"
                : "No resolved predictions for " + current.getSymbol() + " yet";
        Label accLabel = new Label(accText);
        accLabel.getStyleClass().add("hedge-stat-value");
        if (acc >= 0) {
            accLabel.getStyleClass().add(acc >= 60 ? "text-up" : acc >= 45 ? "text-neutral" : "text-down");
        }

        summaryRow.getChildren().addAll(navTitle, accLabel);
        nav.getChildren().add(summaryRow);

        if (history.isEmpty()) {
            Label emptyNote = new Label("This is the first tracked prediction for " + current.getSymbol() + ".");
            emptyNote.getStyleClass().add("watch-price");
            nav.getChildren().add(emptyNote);
            return nav;
        }

        // Stepper: lets the user page through this coin's past resolved
        // predictions one at a time. Index 0 = most recent (history is
        // already newest-first via PredictionTracker.getResolvedBySymbol).
        int[] index = {0};

        HBox stepperRow = new HBox(8);
        stepperRow.setAlignment(Pos.CENTER_LEFT);

        Button prevBtn = new Button("\u25C0");
        Button nextBtn = new Button("\u25B6");
        Label stepLabel = new Label();
        stepLabel.getStyleClass().add("watch-price");
        Label stepDetail = new Label();
        stepDetail.getStyleClass().add("watch-price");
        stepDetail.setWrapText(true);

        Runnable refresh = () -> {
            PredictionRecord past = history.get(index[0]);
            stepLabel.setText("Prediction " + (index[0] + 1) + " of " + history.size());
            String dirArrow = past.getDirection() == PredictionRecord.Direction.BULLISH ? "\u2191" : "\u2193";
            stepDetail.setText(dirArrow + " " + formatTime(past.getCreatedAtMillis()) + "  \u00B7  "
                    + past.getStatusLabel() + "  \u00B7  " + FormatUtils.percent(past.getOutcomePercent())
                    + "  \u00B7  " + past.getTimeframe() + " " + (past.getSource() == Source.SPOT_PICK ? "Spot Pick" : "Alert"));
            prevBtn.setDisable(index[0] >= history.size() - 1);
            nextBtn.setDisable(index[0] <= 0);
        };

        prevBtn.setOnAction(e -> {
            if (index[0] < history.size() - 1) {
                index[0]++;
                refresh.run();
            }
        });
        nextBtn.setOnAction(e -> {
            if (index[0] > 0) {
                index[0]--;
                refresh.run();
            }
        });

        refresh.run();

        stepperRow.getChildren().addAll(prevBtn, stepLabel, nextBtn);
        nav.getChildren().addAll(stepperRow, stepDetail);

        return nav;
    }

    private static VBox statCard(String label, String value, String sub, String accentClass) {
        VBox box = new VBox(2);
        box.getStyleClass().add("hedge-stat-card");
        Label l = new Label(label);
        l.getStyleClass().add("hedge-stat-label");
        Label v = new Label(value);
        v.getStyleClass().add("hedge-stat-value");
        v.setWrapText(true);
        if ("up".equals(accentClass)) v.getStyleClass().add("text-up");
        if ("down".equals(accentClass)) v.getStyleClass().add("text-down");
        Label s = new Label(sub);
        s.getStyleClass().add("watch-price");
        s.setWrapText(true);
        box.getChildren().addAll(l, v, s);
        return box;
    }

    /**
     * Opens a URL in the user's default browser. Used only for "Convert
     * Now" links to Binance's own Convert page \u2014 never for executing any
     * action automatically. Fails silently (no crash) if the desktop
     * environment doesn't support browsing (e.g. headless environments).
     */
    private static void openInBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            }
        } catch (Exception ignored) {
            // No browser available or URI malformed \u2014 nothing to do; the
            // user can still copy the coin symbol and navigate manually.
        }
    }

    private static String formatTime(long millis) {
        if (millis <= 0) return "\u2014";
        return TIME_FMT.format(Instant.ofEpochMilli(millis));
    }

    private static String statusStyleClass(Status status) {
        switch (status) {
            case TARGET_HIT:
            case EXPIRED_CORRECT:
                return "correct";
            case STOP_HIT:
            case EXPIRED_WRONG:
                return "incorrect";
            case EXPIRED_FLAT:
                return "flat";
            default:
                return "pending";
        }
    }
}
