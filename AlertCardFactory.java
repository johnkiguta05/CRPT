package com.alphamonitor.ui;

import com.alphamonitor.model.CoinData;
import com.alphamonitor.model.CoinData.DirectionVerdict;
import com.alphamonitor.model.HedgeAdvice;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.service.HedgeAdvisor;
import com.alphamonitor.util.BinanceLinkBuilder;
import com.alphamonitor.util.FormatUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.*;

import java.awt.Desktop;
import java.net.URI;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/**
 * Builds the visual "alert card" for a single CoinData signal, including
 * the collapsible hedge advice panel.
 */
public final class AlertCardFactory {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private AlertCardFactory() {}

    /**
     * Creates an alert card node.
     *
     * @param data            the coin/timeframe analysis result
     * @param settings        current user settings (for hedge sizing)
     * @param onDismiss       called when the user dismisses this card
     * @param onTradePlan     called with a descriptive prompt when "Trade Plan" is clicked
     * @param onWhyMoving     called with a descriptive prompt when "Why Moving?" is clicked
     */
    public static VBox create(CoinData data, UserSettings settings,
                               Runnable onDismiss,
                               Consumer<String> onTradePlan,
                               Consumer<String> onWhyMoving) {

        String category = data.getSignalCategory().toLowerCase();

        VBox card = new VBox(6);
        card.getStyleClass().addAll("alert-card", category);
        card.setPadding(new Insets(10, 12, 10, 12));

        // --- Header row ---
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label signalLabel = new Label(data.getSignalLabel());
        signalLabel.getStyleClass().addAll("alert-label", category);

        Label coinLabel = new Label(data.getSymbol());
        coinLabel.getStyleClass().add("alert-coin-name");

        Label changeLabel = new Label(FormatUtils.percent(data.getChangePercent24h()));
        changeLabel.getStyleClass().add(data.getChangePercent24h() >= 0 ? "text-up" : "text-down");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label tfLabel = new Label(data.getTimeframe());
        tfLabel.getStyleClass().addAll("tag", "tag-gray");

        Label timeLabel = new Label(LocalTime.now().format(TIME_FMT));
        timeLabel.getStyleClass().add("alert-time");

        header.getChildren().addAll(signalLabel, coinLabel, changeLabel, spacer, tfLabel, timeLabel);

        // --- Message row ---
        DirectionVerdict verdict = data.getDirectionVerdict();
        // For display purposes, NEUTRAL still shows bullish-oriented levels
        // (informational only) but is clearly flagged as "No Trade" since
        // PredictionTracker won't record a prediction for it.
        DirectionVerdict hedgeDirection = verdict == DirectionVerdict.NEUTRAL ? DirectionVerdict.BULLISH : verdict;
        HedgeAdvice hedge = HedgeAdvisor.build(data, settings, hedgeDirection);

        String directionText = switch (verdict) {
            case BULLISH -> "Bullish";
            case BEARISH -> "Bearish";
            case NEUTRAL -> "No Trade (mixed)";
        };
        Label msg = new Label(String.format("Score %d/100  ·  Direction: %s (%d\u2191/%d\u2193)  ·  Entry %s  ·  Hold ~%s  ·  R:R %.1f:1",
                data.getMomentumScore(), directionText, data.getBullishPoints(), data.getBearishPoints(),
                FormatUtils.price(data.getPrice()), hedge.getHoldHorizon(), hedge.getRiskRewardRatio()));
        msg.getStyleClass().add("alert-msg");

        // --- Tags row ---
        FlowPane tags = new FlowPane(4, 4);
        String verdictTag = switch (verdict) {
            case BULLISH -> "\u2191 Bullish Verdict";
            case BEARISH -> "\u2193 Bearish Verdict";
            case NEUTRAL -> "\u2194 No Trade (Mixed)";
        };
        String verdictTagClass = switch (verdict) {
            case BULLISH -> "tag-green";
            case BEARISH -> "tag-red";
            case NEUTRAL -> "tag-gray";
        };
        tags.getChildren().add(buildTag(verdictTag, verdictTagClass));
        int votePct = (int) Math.round(data.getWinningVoteShare() * 100);
        String voteTagText = data.isUnanimous()
                ? "\u2705 Unanimous Vote"
                : "\u2705 " + votePct + "% Vote Conviction";
        tags.getChildren().add(buildTag(voteTagText, "tag-blue"));
        tags.getChildren().add(buildTag("RSI " + Math.round(data.getRsi()),
                data.getRsi() < 35 ? "tag-green" : data.getRsi() > 65 ? "tag-red" : "tag-gray"));
        tags.getChildren().add(buildTag("MACD " + (data.isMacdBullish() ? "Bullish" : "Bearish"),
                data.isMacdBullish() ? "tag-green" : "tag-red"));
        tags.getChildren().add(buildTag("Vol " + FormatUtils.oneDecimal(data.getVolumeSpike()) + "x",
                data.getVolumeSpike() >= 2 ? "tag-green" : data.getVolumeSpike() >= 1.5 ? "tag-amber" : "tag-gray"));
        tags.getChildren().add(buildTag("Stoch " + Math.round(data.getStochasticK()),
                data.getStochasticK() < 25 ? "tag-green" : data.getStochasticK() > 75 ? "tag-red" : "tag-gray"));

        for (String pattern : data.getCandlePatterns()) {
            boolean bullish = data.getBullishSignals().stream().anyMatch(s -> s.contains(pattern));
            boolean bearish = data.getBearishSignals().stream().anyMatch(s -> s.contains(pattern));
            tags.getChildren().add(buildTag(pattern, bullish ? "tag-green" : bearish ? "tag-red" : "tag-blue"));
        }

        if (data.isTrending()) {
            tags.getChildren().add(buildTag("Trending #" + data.getTrendRank(), "tag-purple"));
        }

        // --- Hedge panel (collapsible) ---
        VBox hedgePanel = buildHedgePanel(data, hedge, settings, hedgeDirection);
        hedgePanel.setVisible(false);
        hedgePanel.setManaged(false);

        // --- Action buttons ---
        HBox actions = new HBox(6);
        actions.setAlignment(Pos.CENTER_LEFT);

        Button tradeBtn = new Button("Trade Plan \u2197");
        tradeBtn.getStyleClass().add("button-primary");
        tradeBtn.setOnAction(e -> onTradePlan.accept(buildTradePlanPrompt(data, settings)));

        Button hedgeBtn = new Button("\uD83D\uDEE1 Hedge Advice");
        hedgeBtn.getStyleClass().add("button-hedge");
        hedgeBtn.setOnAction(e -> {
            boolean show = !hedgePanel.isVisible();
            hedgePanel.setVisible(show);
            hedgePanel.setManaged(show);
        });

        Button whyBtn = new Button("\uD83D\uDCF0 Why Moving?");
        whyBtn.getStyleClass().add("button-news");
        whyBtn.setOnAction(e -> onWhyMoving.accept(buildWhyMovingPrompt(data)));

        // Convert Now \u2014 opens Binance's own Convert page in the user's browser
        // with the coin pair pre-selected. This never executes a conversion
        // itself; the user reviews Binance's live quote and confirms there.
        // Bullish: convert USDT -> coin (buying in). Bearish: convert coin -> USDT
        // (exiting / reducing exposure), since this app cannot open short positions.
        Button convertBtn = new Button("\uD83D\uDD04 Convert Now");
        convertBtn.getStyleClass().add("button-news");
        convertBtn.setTooltip(new Tooltip("Opens Binance Convert. Your default amount is $"
                + String.format("%.0f", settings.getDefaultConvertAmountUsd()) + " \u2014 type this in on Binance's page."));
        convertBtn.setOnAction(e -> {
            boolean bullish = verdict != DirectionVerdict.BEARISH;
            String url = bullish
                    ? BinanceLinkBuilder.buildConvertUrl("USDT", data.getSymbol())
                    : BinanceLinkBuilder.buildConvertUrl(data.getSymbol(), "USDT");
            openInBrowser(url);
        });

        Button dismissBtn = new Button("Dismiss");
        dismissBtn.setOnAction(e -> onDismiss.run());

        actions.getChildren().addAll(tradeBtn, hedgeBtn, whyBtn, convertBtn, dismissBtn);

        card.getChildren().addAll(header, msg, tags, actions, hedgePanel);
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

    private static VBox buildHedgePanel(CoinData data, HedgeAdvice hedge, UserSettings settings, DirectionVerdict direction) {
        VBox panel = new VBox(8);
        panel.getStyleClass().add("hedge-panel");
        panel.setPadding(new Insets(10));

        boolean bearish = direction == DirectionVerdict.BEARISH;

        Label title = new Label("\uD83D\uDEE1 Hedge Strategy \u2014 " + data.getSymbol() + " \u00B7 " + data.getTimeframe()
                + (bearish ? " \u00B7 Short-style" : " \u00B7 Long-style"));
        title.getStyleClass().add("hedge-title");

        Label adviceText = new Label(hedge.getAdviceText());
        adviceText.getStyleClass().add("hedge-advice-text");
        adviceText.setWrapText(true);
        adviceText.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setPercentWidth(50);
        grid.getColumnConstraints().addAll(c1, c2);

        String stopSub = bearish ? "1.5x ATR above" : "1.5x ATR below";
        String tp1Sub = (bearish ? "2x ATR below" : "2x ATR above") + " \u00B7 R:R "
                + FormatUtils.oneDecimal(hedge.getRiskRewardRatio()) + ":1";
        String tp2Sub = bearish ? "4x ATR stretch below" : "4x ATR stretch above";

        grid.add(statCard("ENTRY", FormatUtils.price(hedge.getEntryPrice()), "Market price", null), 0, 0);
        grid.add(statCard("STOP LOSS", FormatUtils.price(hedge.getStopLoss()), stopSub, "down"), 1, 0);
        grid.add(statCard("TARGET 1", FormatUtils.price(hedge.getTakeProfit1()), tp1Sub, "up"), 0, 1);
        grid.add(statCard("TARGET 2", FormatUtils.price(hedge.getTakeProfit2()), tp2Sub, "up"), 1, 1);
        grid.add(statCard("POSITION SIZE", FormatUtils.oneDecimal(hedge.getPositionSizeUnits()) + " coins",
                "Risk $" + FormatUtils.oneDecimal(hedge.getRiskAmountUsd()), null), 0, 2);
        grid.add(statCard("HEDGE SIZE", FormatUtils.oneDecimal(hedge.getHedgeSizeUnits()) + " coins",
                Math.round(settings.getHedgeRatio() * 100) + "% of position", "accent"), 1, 2);

        VBox instrumentCard = statCard("HEDGE INSTRUMENT", hedge.getHedgeInstrument(),
                "Horizon: " + hedge.getHoldHorizon(), null);
        GridPane.setColumnSpan(instrumentCard, 2);
        grid.add(instrumentCard, 0, 3);

        panel.getChildren().addAll(title, adviceText, grid);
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

    private static String buildTradePlanPrompt(CoinData data, UserSettings settings) {
        return String.format(
                "Full trade plan for %s on the %s timeframe: momentum score %d/100, RSI %.0f, " +
                        "MACD %s, volume spike %.1fx. Entry, stop loss, targets, and position size for a $%.0f portfolio.",
                data.getSymbol(), data.getTimeframe(), data.getMomentumScore(), data.getRsi(),
                data.isMacdBullish() ? "bullish" : "bearish", data.getVolumeSpike(), settings.getPortfolioSizeUsd());
    }

    private static String buildWhyMovingPrompt(CoinData data) {
        return String.format(
                "Search for the latest news about %s cryptocurrency and tell me what could be driving its current %s of %.2f%% today.",
                data.getSymbol(), data.getChangePercent24h() >= 0 ? "rise" : "drop", Math.abs(data.getChangePercent24h()));
    }
}
