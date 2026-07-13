package com.alphamonitor.ui;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.model.AccumulationPlan;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.service.AccumulationPlanner;
import com.alphamonitor.util.BinanceLinkBuilder;
import com.alphamonitor.util.FormatUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.awt.Desktop;
import java.net.URI;
import java.util.function.Consumer;

/**
 * Builds the visual "spot pick" card for a single coin's accumulation
 * analysis, including the collapsible accumulation plan panel.
 *
 * Mirrors AlertCardFactory but is oriented toward "buy now and
 * hold for growth" rather than short-term momentum trades.
 */
public final class SpotPickCardFactory {

    private SpotPickCardFactory() {}

    /**
     * Creates a spot pick card node.
     *
     * @param data        the coin's accumulation analysis result
     * @param settings    current user settings (for allocation sizing)
     * @param onDismiss   called when the user dismisses this card
     * @param onAskMore   called with a descriptive prompt when "Ask About This Coin" is clicked
     */
    public static VBox create(AccumulationData data, UserSettings settings,
                               Runnable onDismiss,
                               Consumer<String> onAskMore) {

        String category = data.getRatingCategory().toLowerCase();

        VBox card = new VBox(6);
        card.getStyleClass().addAll("alert-card", category);
        card.setPadding(new Insets(10, 12, 10, 12));

        // --- Header row ---
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label ratingLabel = new Label(data.getRatingLabel());
        ratingLabel.getStyleClass().addAll("alert-label", category);

        Label coinLabel = new Label(data.getSymbol());
        coinLabel.getStyleClass().add("alert-coin-name");

        Label changeLabel = new Label(FormatUtils.percent(data.getChangePercent24h()));
        changeLabel.getStyleClass().add(data.getChangePercent24h() >= 0 ? "text-up" : "text-down");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label scoreTag = new Label("Score " + data.getAccumulationScore() + "/100");
        scoreTag.getStyleClass().addAll("tag",
                data.getAccumulationScore() >= 70 ? "tag-green" : data.getAccumulationScore() >= 55 ? "tag-blue" : "tag-amber");

        header.getChildren().addAll(ratingLabel, coinLabel, changeLabel, spacer, scoreTag);

        // --- Range row ---
        Label rangeMsg = new Label(String.format(
                "Price %s  \u00B7  %.1f%% above 50-candle low  \u00B7  %.1f%% below 50-candle high  (4h range)",
                FormatUtils.price(data.getPrice()), data.getPercentAboveLow(), data.getPercentBelowHigh()));
        rangeMsg.getStyleClass().add("alert-msg");

        // --- Tags row (reasons) ---
        FlowPane tags = new FlowPane(4, 4);
        tags.getChildren().add(buildTag("RSI " + Math.round(data.getRsi()),
                data.getRsi() < 35 ? "tag-green" : data.getRsi() > 65 ? "tag-red" : "tag-gray"));
        tags.getChildren().add(buildTag("BB %B " + Math.round(data.getBollingerPercentB()),
                data.getBollingerPercentB() < 20 ? "tag-green" : data.getBollingerPercentB() > 80 ? "tag-red" : "tag-gray"));
        tags.getChildren().add(buildTag("Range Low " + FormatUtils.price(data.getRecentLow()), "tag-gray"));
        tags.getChildren().add(buildTag("Range High " + FormatUtils.price(data.getRecentHigh()), "tag-gray"));
        if (data.isTrending()) {
            tags.getChildren().add(buildTag("Trending #" + data.getTrendRank(), "tag-purple"));
        }

        // --- Reasons list ---
        VBox reasonsBox = new VBox(2);
        for (String reason : data.getReasons()) {
            Label r = new Label("\u2022 " + reason);
            r.getStyleClass().add("alert-msg");
            r.setWrapText(true);
            reasonsBox.getChildren().add(r);
        }

        // --- Accumulation plan panel (collapsible) ---
        VBox planPanel = buildPlanPanel(data, settings);
        planPanel.setVisible(false);
        planPanel.setManaged(false);

        // --- Action buttons ---
        HBox actions = new HBox(6);
        actions.setAlignment(Pos.CENTER_LEFT);

        Button planBtn = new Button("\uD83D\uDCCA Accumulation Plan");
        planBtn.getStyleClass().add("button-primary");
        planBtn.setOnAction(e -> {
            boolean show = !planPanel.isVisible();
            planPanel.setVisible(show);
            planPanel.setManaged(show);
        });

        Button askBtn = new Button("\uD83D\uDCAC Ask About This Coin");
        askBtn.getStyleClass().add("button-news");
        askBtn.setOnAction(e -> onAskMore.accept(buildAskPrompt(data)));

        // Convert Now \u2014 opens Binance's own Convert page in the user's browser
        // with USDT -> coin pre-selected (spot picks are always buy-and-hold
        // theses). Never executes anything itself; the user reviews Binance's
        // live quote and confirms there.
        Button convertBtn = new Button("\uD83D\uDD04 Convert Now");
        convertBtn.getStyleClass().add("button-news");
        convertBtn.setTooltip(new Tooltip("Opens Binance Convert. Your default amount is $"
                + String.format("%.0f", settings.getDefaultConvertAmountUsd()) + " \u2014 type this in on Binance's page."));
        convertBtn.setOnAction(e -> openInBrowser(BinanceLinkBuilder.buildConvertUrl("USDT", data.getSymbol())));

        Button dismissBtn = new Button("Dismiss");
        dismissBtn.setOnAction(e -> onDismiss.run());

        actions.getChildren().addAll(planBtn, askBtn, convertBtn, dismissBtn);

        card.getChildren().addAll(header, rangeMsg, tags, reasonsBox, actions, planPanel);
        return card;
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

    private static Label buildTag(String text, String styleClass) {
        Label l = new Label(text);
        l.getStyleClass().addAll("tag", styleClass);
        return l;
    }

    private static VBox buildPlanPanel(AccumulationData data, UserSettings settings) {
        AccumulationPlan plan = AccumulationPlanner.build(data, settings);

        VBox panel = new VBox(8);
        panel.getStyleClass().add("hedge-panel");
        panel.setPadding(new Insets(10));

        Label title = new Label("\uD83D\uDCCA Accumulation Plan \u2014 " + data.getSymbol());
        title.getStyleClass().add("hedge-title");

        Label summary = new Label(plan.getSummary());
        summary.getStyleClass().add("hedge-advice-text");
        summary.setWrapText(true);
        summary.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setPercentWidth(50);
        grid.getColumnConstraints().addAll(c1, c2);

        grid.add(statCard("ENTRY ZONE",
                FormatUtils.price(plan.getEntryZoneLow()) + " \u2013 " + FormatUtils.price(plan.getEntryZoneHigh()),
                "Suggested buy range", null), 0, 0);
        grid.add(statCard("CURRENT PRICE", FormatUtils.price(plan.getCurrentPrice()), "Market price", null), 1, 0);

        StringBuilder dcaText = new StringBuilder();
        for (int i = 0; i < plan.getDcaLevels().size(); i++) {
            if (i > 0) dcaText.append("  \u2192  ");
            dcaText.append(FormatUtils.price(plan.getDcaLevels().get(i)));
        }
        VBox dcaCard = statCard("DCA LEVELS", dcaText.toString(), "Split your buy across these levels", null);
        GridPane.setColumnSpan(dcaCard, 2);
        grid.add(dcaCard, 0, 1);

        grid.add(statCard("TARGET ZONE",
                FormatUtils.price(plan.getTargetZoneLow()) + " \u2013 " + FormatUtils.price(plan.getTargetZoneHigh()),
                String.format("Guarantees \u2265%.2f%% profit even at worst-case entry", plan.getMinGuaranteedProfitPercent()), "up"), 0, 2);
        grid.add(statCard("SUGGESTED ALLOCATION",
                FormatUtils.price(plan.getAllocationUsd()),
                "Based on your portfolio size", "accent"), 1, 2);

        // Minimum guaranteed profit \u2014 full width, makes the $100 \u2192 $100.55+
        // promise explicit rather than something the user has to compute themselves.
        double exampleResult = 100.0 + plan.getMinGuaranteedProfitPercent();
        VBox guaranteeCard = statCard("MIN. GUARANTEED PROFIT",
                String.format("+%.2f%%", plan.getMinGuaranteedProfitPercent()),
                String.format("A $100 investment at the worst entry price becomes at least $%.2f at target", exampleResult),
                "up");
        GridPane.setColumnSpan(guaranteeCard, 2);
        grid.add(guaranteeCard, 0, 3);

        // Hold timeframe — analytics-driven, full width
        VBox holdCard = statCard("SUGGESTED HOLD", plan.getHoldTimeframe(),
                "Derived from score, RSI, Bollinger \u00B7 4h range", "up");
        GridPane.setColumnSpan(holdCard, 2);
        grid.add(holdCard, 0, 4);

        // Hold rationale — detailed explanation, full width
        if (plan.getHoldRationale() != null && !plan.getHoldRationale().isEmpty()) {
            Label rationaleLabel = new Label("\uD83D\uDCA1 " + plan.getHoldRationale());
            rationaleLabel.getStyleClass().add("hedge-advice-text");
            rationaleLabel.setWrapText(true);
            rationaleLabel.setMaxWidth(Double.MAX_VALUE);
            GridPane.setColumnSpan(rationaleLabel, 2);
            grid.add(rationaleLabel, 0, 5);
        }

        panel.getChildren().addAll(title, summary, grid);
        return panel;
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
        if ("accent".equals(accentClass)) v.setStyle("-fx-text-fill: #B7A8FF;");
        Label s = new Label(sub);
        s.getStyleClass().add("watch-price");
        box.getChildren().addAll(l, v, s);
        return box;
    }

    private static String buildAskPrompt(AccumulationData data) {
        return String.format(
                "I'm considering %s for spot accumulation. It's trading at %s, which is %.1f%% above its recent 4h " +
                        "range low of %s and %.1f%% below its recent high of %s. RSI is %.0f. " +
                        "Can you research %s's recent news, fundamentals, and any upcoming catalysts that could affect " +
                        "whether this is a good accumulation candidate right now?",
                data.getSymbol(), FormatUtils.price(data.getPrice()), data.getPercentAboveLow(),
                FormatUtils.price(data.getRecentLow()), data.getPercentBelowHigh(), FormatUtils.price(data.getRecentHigh()),
                data.getRsi(), data.getSymbol());
    }
}