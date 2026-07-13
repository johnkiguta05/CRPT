package com.alphamonitor.ui;

import com.alphamonitor.model.AccumulationData;
import com.alphamonitor.model.CoinData;
import com.alphamonitor.model.PredictionRecord;
import com.alphamonitor.model.UserSettings;
import com.alphamonitor.service.AccumulationPlanner;
import com.alphamonitor.service.MarketScanner;
import com.alphamonitor.service.MarketScanner.ScanResult;
import com.alphamonitor.service.NotificationService;
import com.alphamonitor.service.PredictionAnalysisService;
import com.alphamonitor.service.PredictionTracker;
import com.alphamonitor.service.PredictionTracker.AccuracySummary;
import com.alphamonitor.util.FormatUtils;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MainController {

    private static final double MIN_CONVICTION_PERCENT = 90.0;

    @SuppressWarnings("unused")
    private final Stage stage;
    private final UserSettings settings = new UserSettings();
    private final MarketScanner scanner = new MarketScanner();
    private final NotificationService notifications = new NotificationService();
    private final PredictionTracker predictionTracker;
    private final PredictionAnalysisService analysisService;


    // ── Firebase migration on startup ────────────────────────────────────────
    // Pushes all existing local predictions to Firestore so the mobile app
    // can display the full history immediately. Runs once on launch on a
    // background thread — no UI impact.
    {
        predictionTracker = new PredictionTracker();
        predictionTracker.migrateAllToFirebase();
        analysisService = new PredictionAnalysisService(predictionTracker);
    }

    // ─────────────────────────────────────────────────────────────────────────

    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "scan-worker");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService autoScanExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "auto-scan-timer");
        t.setDaemon(true);
        return t;
    });

    private final List<String> activeTimeframes = new ArrayList<>(List.of("1m", "5m", "15m", "1h", "4h"));
    private final Map<String, ToggleButton> timeframeButtons = new LinkedHashMap<>();

    private List<CoinData> lastResults = new ArrayList<>();
    private List<AccumulationData> lastAccumulationResults = new ArrayList<>();
    private List<String> lastScannedPairs = new ArrayList<>(MarketScanner.DEFAULT_PAIRS);

    @SuppressWarnings("unused")
    private MarketScanner.ScanResult lastScanResult;
    private int scanCount = 0;

    private VBox alertFeed;
    private VBox watchlistBox;
    private VBox spotPicksBox;
    private VBox multiTfBox;
    private VBox newsBox;
    private VBox resultsBox;
    private VBox analysisBox;
    private boolean showMomentumAlertResults = true;

    private Label resultsFilterHint;
    private TextField resultsSearchField;
    private ComboBox<String> resultsStatusFilter;
    private ComboBox<String> resultsTimeframeFilter;
    private ComboBox<String> resultsConvictionFilter;
    private ComboBox<String> resultsSortFilter;
    private Label resultsFilterCountLabel;

    private static final String FILTER_ALL = "All";
    private boolean suppressResultsFilterEvents = false;
    private Label statusLabel;
    private Label metricAlerts, metricHot, metricTrending, metricNextScan, metricAutoStatus, metricScans, metricSpotPicks, metricAccuracy;
    private ProgressBar progressBar;
    private Label progressLabel;
    private VBox progressWrap;
    private Button scanButton;

    public MainController(Stage stage) {
        this.stage = stage;
    }

    public Node getView() {
        BorderPane root = new BorderPane();
        root.setPadding(new Insets(16));

        VBox top = new VBox(10);
        top.getChildren().addAll(buildHeader(), buildMetricsRow(), buildControlsRow(), buildProgressBar());
        root.setTop(top);

        TabPane tabs = buildTabs();
        BorderPane.setMargin(tabs, new Insets(10, 0, 0, 0));
        root.setCenter(tabs);

        return root;
    }

    private Node buildHeader() {
        VBox box = new VBox(2);
        Label title = new Label("\u26A1 Alpha Alert & Hedge Monitor");
        title.getStyleClass().add("app-title");
        Label subtitle = new Label("Multi-timeframe momentum alerts \u00B7 Hedge strategy advisor \u00B7 News & trending sentiment \u00B7 Powered by Binance + CoinGecko");
        subtitle.getStyleClass().add("app-subtitle");
        box.getChildren().addAll(title, subtitle);
        return box;
    }

    private Node buildMetricsRow() {
        HBox row = new HBox(10);

        metricAlerts = new Label("0");
        metricHot = new Label("\u2014");
        metricTrending = new Label("\u2014");
        metricNextScan = new Label("\u2014");
        metricAutoStatus = new Label("Off");
        metricScans = new Label("0");
        metricSpotPicks = new Label("\u2014");
        metricAccuracy = new Label("\u2014");

        row.getChildren().addAll(
                metricCard("ACTIVE ALERTS", metricAlerts, "positive"),
                metricCard("HOT SIGNALS", metricHot, "positive"),
                metricCard("SPOT PICKS", metricSpotPicks, "accent"),
                metricCard("TRENDING NOW", metricTrending, "accent"),
                metricCard("ACCURACY", metricAccuracy, "accent"),
                metricCard("NEXT SCAN", metricNextScan, null),
                metricCard("AUTO-SCAN", metricAutoStatus, null),
                metricCard("SCANS DONE", metricScans, null)
        );
        for (Node n : row.getChildren()) {
            HBox.setHgrow(n, Priority.ALWAYS);
        }
        return row;
    }

    private VBox metricCard(String labelText, Label valueLabel, String accentClass) {
        VBox box = new VBox(2);
        box.getStyleClass().add("metric-card");
        Label l = new Label(labelText);
        l.getStyleClass().add("metric-label");
        valueLabel.getStyleClass().add("metric-value");
        if (accentClass != null) valueLabel.getStyleClass().add(accentClass);
        box.getChildren().addAll(l, valueLabel);
        return box;
    }

    private Node buildControlsRow() {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);

        Label tfLabel = new Label("Timeframes:");
        tfLabel.getStyleClass().add("settings-label");
        row.getChildren().add(tfLabel);

        for (String tf : List.of("1m", "5m", "15m", "1h", "4h")) {
            ToggleButton btn = new ToggleButton(tf);
            btn.getStyleClass().add("toggle-button");
            btn.setSelected(true);
            btn.setOnAction(e -> {
                if (btn.isSelected()) {
                    if (!activeTimeframes.contains(tf)) activeTimeframes.add(tf);
                } else {
                    if (activeTimeframes.size() > 1) {
                        activeTimeframes.remove(tf);
                    } else {
                        btn.setSelected(true);
                    }
                }
            });
            timeframeButtons.put(tf, btn);
            row.getChildren().add(btn);
        }

        scanButton = new Button("\u25B6 Scan Now");
        scanButton.getStyleClass().add("button-primary");
        scanButton.setOnAction(e -> runScan());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label autoLabel = new Label("Auto-scan:");
        autoLabel.getStyleClass().add("settings-label");

        ToggleButton autoToggle = new ToggleButton("Off");
        autoToggle.getStyleClass().add("toggle-button");
        autoToggle.setOnAction(e -> {
            boolean on = autoToggle.isSelected();
            settings.setAutoScanEnabled(on);
            autoToggle.setText(on ? "On" : "Off");
            metricAutoStatus.setText(on ? "On" : "Off");
            if (on) scheduleAutoScan();
        });

        ComboBox<String> intervalCombo = new ComboBox<>();
        intervalCombo.getItems().addAll("1 min", "5 min", "10 min", "15 min");
        intervalCombo.setValue("5 min");
        intervalCombo.setOnAction(e -> {
            String val = intervalCombo.getValue();
            int seconds = switch (val) {
                case "1 min" -> 60;
                case "10 min" -> 600;
                case "15 min" -> 900;
                default -> 300;
            };
            settings.setAutoScanIntervalSeconds(seconds);
        });

        row.getChildren().addAll(scanButton, spacer, autoLabel, autoToggle, intervalCombo);
        return row;
    }

    private void scheduleAutoScan() {
        autoScanExecutor.schedule(() -> {
            if (!settings.isAutoScanEnabled()) return;
            Platform.runLater(this::runScan);
        }, settings.getAutoScanIntervalSeconds(), TimeUnit.SECONDS);
        startCountdown(settings.getAutoScanIntervalSeconds());
    }

    private void startCountdown(int seconds) {
        final int[] remaining = {seconds};
        ScheduledExecutorService countdownExec = Executors.newSingleThreadScheduledExecutor();
        countdownExec.scheduleAtFixedRate(() -> {
            if (!settings.isAutoScanEnabled() || remaining[0] <= 0) {
                countdownExec.shutdown();
                return;
            }
            remaining[0]--;
            int m = remaining[0] / 60;
            int s = remaining[0] % 60;
            String text = m > 0 ? (m + "m " + s + "s") : (s + "s");
            Platform.runLater(() -> metricNextScan.setText(text));
        }, 1, 1, TimeUnit.SECONDS);
    }

    private Node buildProgressBar() {
        progressWrap = new VBox(4);
        progressWrap.setVisible(false);
        progressWrap.setManaged(false);
        progressWrap.setPadding(new Insets(8, 12, 8, 12));
        progressWrap.getStyleClass().add("settings-section");

        HBox topRow = new HBox();
        Label scanningLabel = new Label("Scanning across all timeframes & sentiment sources...");
        scanningLabel.getStyleClass().add("settings-label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        progressLabel = new Label("0%");
        progressLabel.getStyleClass().add("status-text");
        topRow.getChildren().addAll(scanningLabel, spacer, progressLabel);

        progressBar = new ProgressBar(0);
        progressBar.setMaxWidth(Double.MAX_VALUE);

        statusLabel = new Label("Starting...");
        statusLabel.getStyleClass().add("status-text");

        progressWrap.getChildren().addAll(topRow, progressBar, statusLabel);
        return progressWrap;
    }

    private TabPane buildTabs() {
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        alertFeed = new VBox(8);
        alertFeed.setPadding(new Insets(12));
        alertFeed.getChildren().add(emptyState("\uD83D\uDD14", "Click \"Scan Now\" to start receiving alerts"));
        ScrollPane alertsScroll = new ScrollPane(alertFeed);
        alertsScroll.setFitToWidth(true);
        alertsScroll.getStyleClass().add("scroll-pane");
        Tab alertsTab = new Tab("\uD83D\uDD14 Alert Feed", alertsScroll);

        spotPicksBox = new VBox(8);
        spotPicksBox.setPadding(new Insets(12));
        spotPicksBox.getChildren().add(emptyState("\uD83D\uDCC8", "Click \"Scan Now\" to find spot accumulation candidates"));
        ScrollPane spotScroll = new ScrollPane(spotPicksBox);
        spotScroll.setFitToWidth(true);
        spotScroll.getStyleClass().add("scroll-pane");
        Tab spotTab = new Tab("\uD83D\uDCC8 Spot Picks", spotScroll);

        watchlistBox = new VBox(6);
        watchlistBox.setPadding(new Insets(12));
        watchlistBox.getChildren().add(emptyState("\uD83D\uDC41", "Run a scan to populate the watchlist"));
        ScrollPane wlScroll = new ScrollPane(watchlistBox);
        wlScroll.setFitToWidth(true);
        wlScroll.getStyleClass().add("scroll-pane");
        Tab wlTab = new Tab("\uD83D\uDC41 Watchlist", wlScroll);

        multiTfBox = new VBox(10);
        multiTfBox.setPadding(new Insets(12));
        multiTfBox.getChildren().add(emptyState("\uD83D\uDCD0", "Run a scan to see multi-timeframe confluence"));
        ScrollPane mtfScroll = new ScrollPane(multiTfBox);
        mtfScroll.setFitToWidth(true);
        mtfScroll.getStyleClass().add("scroll-pane");
        Tab mtfTab = new Tab("\uD83D\uDCD0 Multi-TF", mtfScroll);

        newsBox = new VBox(10);
        newsBox.setPadding(new Insets(12));
        newsBox.getChildren().add(emptyState("\uD83D\uDCF0", "Run a scan to load sentiment & trending data"));
        ScrollPane newsScroll = new ScrollPane(newsBox);
        newsScroll.setFitToWidth(true);
        newsScroll.getStyleClass().add("scroll-pane");
        Tab newsTab = new Tab("\uD83D\uDCF0 News & Trending", newsScroll);

        resultsBox = new VBox(10);
        resultsBox.setPadding(new Insets(12));
        resultsBox.getChildren().add(emptyState("\uD83C\uDFAF", "Run a scan to start tracking prediction accuracy"));

        HBox resultsFilterBar = new HBox(10);
        resultsFilterBar.setPadding(new Insets(10, 12, 0, 12));
        resultsFilterBar.setAlignment(Pos.CENTER_LEFT);
        CheckBox momentumToggle = new CheckBox("Show Momentum Alert results");
        momentumToggle.setSelected(showMomentumAlertResults);
        momentumToggle.getStyleClass().add("settings-label");
        momentumToggle.setOnAction(e -> {
            showMomentumAlertResults = momentumToggle.isSelected();
            renderResults();
        });
        resultsFilterHint = new Label(showMomentumAlertResults ? "Showing both signal types" : "Showing Spot Picks only");
        resultsFilterHint.getStyleClass().add("watch-price");
        resultsFilterBar.getChildren().addAll(momentumToggle, resultsFilterHint);

        HBox searchFilterBar = new HBox(8);
        searchFilterBar.setPadding(new Insets(8, 12, 0, 12));
        searchFilterBar.setAlignment(Pos.CENTER_LEFT);

        resultsSearchField = new TextField();
        resultsSearchField.setPromptText("Search by coin or signal (e.g. BTC)");
        resultsSearchField.setPrefWidth(220);
        resultsSearchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!suppressResultsFilterEvents) renderResults();
        });

        resultsStatusFilter = new ComboBox<>();
        resultsStatusFilter.getItems().addAll(FILTER_ALL, "Pending", "Target Hit", "Stop Hit",
                "Correct Direction", "Wrong Direction", "Flat / Inconclusive", "Unresolved");
        resultsStatusFilter.setValue(FILTER_ALL);
        resultsStatusFilter.setOnAction(e -> { if (!suppressResultsFilterEvents) renderResults(); });

        resultsTimeframeFilter = new ComboBox<>();
        resultsTimeframeFilter.getItems().add(FILTER_ALL);
        resultsTimeframeFilter.setValue(FILTER_ALL);
        resultsTimeframeFilter.setOnAction(e -> { if (!suppressResultsFilterEvents) renderResults(); });

        resultsConvictionFilter = new ComboBox<>();
        resultsConvictionFilter.getItems().addAll(FILTER_ALL, "Unanimous", "Strong Majority",
                "Narrow Majority", "Legacy / Unscored");
        resultsConvictionFilter.setValue(FILTER_ALL);
        resultsConvictionFilter.setOnAction(e -> { if (!suppressResultsFilterEvents) renderResults(); });

        resultsSortFilter = new ComboBox<>();
        resultsSortFilter.getItems().addAll("Newest First", "Highest Accuracy", "Lowest Accuracy");
        resultsSortFilter.setValue("Newest First");
        resultsSortFilter.setOnAction(e -> { if (!suppressResultsFilterEvents) renderResults(); });

        Button clearFiltersBtn = new Button("\u2715 Clear Filters");
        clearFiltersBtn.getStyleClass().add("scan-button");
        clearFiltersBtn.setOnAction(e -> {
            suppressResultsFilterEvents = true;
            resultsSearchField.setText("");
            resultsStatusFilter.setValue(FILTER_ALL);
            resultsTimeframeFilter.setValue(FILTER_ALL);
            resultsConvictionFilter.setValue(FILTER_ALL);
            resultsSortFilter.setValue("Newest First");
            suppressResultsFilterEvents = false;
            renderResults();
        });

        resultsFilterCountLabel = new Label();
        resultsFilterCountLabel.getStyleClass().add("watch-price");

        searchFilterBar.getChildren().addAll(resultsSearchField, resultsStatusFilter,
                resultsTimeframeFilter, resultsConvictionFilter, resultsSortFilter, clearFiltersBtn, resultsFilterCountLabel);

        VBox resultsContainer = new VBox();
        resultsContainer.getChildren().addAll(resultsFilterBar, searchFilterBar, resultsBox);

        ScrollPane resultsScroll = new ScrollPane(resultsContainer);
        resultsScroll.setFitToWidth(true);
        resultsScroll.getStyleClass().add("scroll-pane");
        Tab resultsTab = new Tab("\uD83C\uDFAF Results", resultsScroll);

        analysisBox = new VBox(12);
        analysisBox.setPadding(new Insets(12));
        analysisBox.getChildren().add(emptyState("\uD83D\uDCD0", "Run a scan to generate analysis"));
        ScrollPane analysisScroll = new ScrollPane(analysisBox);
        analysisScroll.setFitToWidth(true);
        analysisScroll.getStyleClass().add("scroll-pane");
        Tab analysisTab = new Tab("\uD83D\uDCD0 Analysis", analysisScroll);

        Tab settingsTab = new Tab("\u2699 Settings", buildSettingsPane());

        tabPane.getTabs().addAll(alertsTab, spotTab, wlTab, mtfTab, newsTab, resultsTab, analysisTab, settingsTab);
        return tabPane;
    }

    private VBox emptyState(String icon, String text) {
        VBox box = new VBox(6);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(40));
        Label iconLabel = new Label(icon);
        iconLabel.setStyle("-fx-font-size: 28px;");
        Label textLabel = new Label(text);
        textLabel.getStyleClass().add("status-text");
        box.getChildren().addAll(iconLabel, textLabel);
        return box;
    }

    private ScrollPane buildSettingsPane() {
        VBox content = new VBox(12);
        content.setPadding(new Insets(16));

        VBox alertSection = new VBox(8);
        alertSection.getStyleClass().add("settings-section");
        Label alertTitle = new Label("ALERT THRESHOLDS");
        alertTitle.getStyleClass().add("settings-section-title");

        Spinner<Integer> scoreSpinner = new Spinner<>(10, 95, settings.getMinMomentumScore(), 5);
        scoreSpinner.setEditable(true);
        scoreSpinner.valueProperty().addListener((obs, old, val) -> settings.setMinMomentumScore(val));

        Spinner<Double> volSpinner = new Spinner<>(1.0, 10.0, settings.getMinVolumeSpike(), 0.1);
        volSpinner.setEditable(true);
        volSpinner.valueProperty().addListener((obs, old, val) -> settings.setMinVolumeSpike(val));

        Spinner<Integer> accScoreSpinner = new Spinner<>(10, 95, settings.getMinAccumulationScore(), 5);
        accScoreSpinner.setEditable(true);
        accScoreSpinner.valueProperty().addListener((obs, old, val) -> settings.setMinAccumulationScore(val));

        Spinner<Integer> coinLimitSpinner = new Spinner<>(10, 450, settings.getCoinScanLimit(), 10);
        coinLimitSpinner.setEditable(true);
        coinLimitSpinner.valueProperty().addListener((obs, old, val) -> settings.setCoinScanLimit(val));

        CheckBox soundCheck = new CheckBox("Play sound on new alerts");
        soundCheck.setSelected(settings.isSoundAlertsEnabled());
        soundCheck.selectedProperty().addListener((obs, old, val) -> settings.setSoundAlertsEnabled(val));

        CheckBox notifyCheck = new CheckBox("Show desktop notifications");
        notifyCheck.setSelected(settings.isDesktopNotificationsEnabled());
        notifyCheck.selectedProperty().addListener((obs, old, val) -> settings.setDesktopNotificationsEnabled(val));

        Label coinLimitNote = new Label(
                "Coins are pulled live from Binance's full USDT market list, ranked by 24h trading volume. " +
                "Raising the count scans deeper but takes longer. Set to 450 to cover essentially every actively-traded USDT pair on Binance."
        );
        coinLimitNote.setWrapText(true);
        coinLimitNote.getStyleClass().add("hedge-advice-text");

        alertSection.getChildren().addAll(alertTitle,
                settingsRow("Minimum momentum score to alert (/100)", scoreSpinner),
                settingsRow("Minimum volume spike to alert (x)", volSpinner),
                settingsRow("Minimum accumulation score for Spot Picks (/100)", accScoreSpinner),
                settingsRow("Coins to scan (top N by 24h volume)", coinLimitSpinner),
                coinLimitNote, soundCheck, notifyCheck);

        VBox hedgeSection = new VBox(8);
        hedgeSection.getStyleClass().add("settings-section");
        Label hedgeTitle = new Label("HEDGE PARAMETERS");
        hedgeTitle.getStyleClass().add("settings-section-title");

        Spinner<Double> portfolioSpinner = new Spinner<>(100.0, 1_000_000.0, settings.getPortfolioSizeUsd(), 100.0);
        portfolioSpinner.setEditable(true);
        portfolioSpinner.valueProperty().addListener((obs, old, val) -> settings.setPortfolioSizeUsd(val));

        Spinner<Double> riskSpinner = new Spinner<>(0.5, 10.0, settings.getRiskPerTradePercent(), 0.5);
        riskSpinner.setEditable(true);
        riskSpinner.valueProperty().addListener((obs, old, val) -> settings.setRiskPerTradePercent(val));

        ComboBox<String> hedgeRatioCombo = new ComboBox<>();
        hedgeRatioCombo.getItems().addAll("25%", "50%", "75%");
        hedgeRatioCombo.setValue("50%");
        hedgeRatioCombo.setOnAction(e -> {
            double ratio = switch (hedgeRatioCombo.getValue()) {
                case "25%" -> 0.25;
                case "75%" -> 0.75;
                default -> 0.5;
            };
            settings.setHedgeRatio(ratio);
        });

        hedgeSection.getChildren().addAll(hedgeTitle,
                settingsRow("Portfolio size (USDT)", portfolioSpinner),
                settingsRow("Risk per trade (%)", riskSpinner),
                settingsRow("Hedge ratio", hedgeRatioCombo));

        VBox trackingSection = new VBox(8);
        trackingSection.getStyleClass().add("settings-section");
        Label trackingTitle = new Label("PREDICTION TRACKING");
        trackingTitle.getStyleClass().add("settings-section-title");

        Label trackingNote = new Label(
                "The Results tab keeps a running history of every prediction the system has made. " +
                "Clear the history below if you'd like a clean slate."
        );
        trackingNote.setWrapText(true);
        trackingNote.getStyleClass().add("hedge-advice-text");

        Button clearHistoryBtn = new Button("\uD83D\uDDD1 Clear Prediction History");
        clearHistoryBtn.getStyleClass().add("scan-button");
        clearHistoryBtn.setOnAction(e -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Clear Prediction History");
            confirm.setHeaderText("This permanently deletes all tracked predictions.");
            confirm.setContentText("This cannot be undone. Continue?");
            confirm.showAndWait().ifPresent(response -> {
                if (response == ButtonType.OK) {
                    predictionTracker.clearAll();
                    renderResults();
                    statusLabel.setText("Prediction history cleared.");
                }
            });
        });

        trackingSection.getChildren().addAll(trackingTitle, trackingNote, clearHistoryBtn);

        VBox convertSection = new VBox(8);
        convertSection.getStyleClass().add("settings-section");
        Label convertTitle = new Label("CONVERT SETTINGS");
        convertTitle.getStyleClass().add("settings-section-title");

        Label convertNote = new Label(
                "\"Convert Now\" buttons open Binance's Convert page in your browser. " +
                "The app never moves funds or executes conversions itself."
        );
        convertNote.setWrapText(true);
        convertNote.getStyleClass().add("hedge-advice-text");

        HBox convertAmountRow = new HBox(8);
        convertAmountRow.setAlignment(Pos.CENTER_LEFT);
        Label convertAmountLabel = new Label("Default Convert Amount (USD):");
        convertAmountLabel.getStyleClass().add("settings-label");
        TextField convertAmountField = new TextField(String.valueOf((int) settings.getDefaultConvertAmountUsd()));
        convertAmountField.setPrefWidth(100);
        convertAmountField.textProperty().addListener((obs, oldVal, newVal) -> {
            try {
                double amount = Double.parseDouble(newVal.trim());
                if (amount > 0) settings.setDefaultConvertAmountUsd(amount);
            } catch (NumberFormatException ignored) {}
        });
        convertAmountRow.getChildren().addAll(convertAmountLabel, convertAmountField);
        convertSection.getChildren().addAll(convertTitle, convertNote, convertAmountRow);

        VBox aboutSection = new VBox(6);
        aboutSection.getStyleClass().add("settings-section");
        Label aboutTitle = new Label("ABOUT & DISCLAIMER");
        aboutTitle.getStyleClass().add("settings-section-title");
        Label aboutText = new Label(
                "This tool reads public market data from Binance and CoinGecko only. " +
                "All scores and signals are estimates, not guarantees. Always do your own research."
        );
        aboutText.setWrapText(true);
        aboutText.getStyleClass().add("hedge-advice-text");
        aboutSection.getChildren().addAll(aboutTitle, aboutText);

        content.getChildren().addAll(alertSection, hedgeSection, trackingSection, convertSection, aboutSection);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("scroll-pane");
        return scroll;
    }

    private HBox settingsRow(String labelText, Control control) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        Label label = new Label(labelText);
        label.getStyleClass().add("settings-label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        row.getChildren().addAll(label, spacer, control);
        return row;
    }

    private void runScan() {
        scanButton.setDisable(true);
        scanButton.setText("\u23F3 Scanning...");
        progressWrap.setVisible(true);
        progressWrap.setManaged(true);
        progressBar.setProgress(0);
        progressLabel.setText("0%");
        statusLabel.setText("Fetching market & sentiment data...");

        Task<ScanResult> task = new Task<>() {
            @Override
            protected ScanResult call() {
                List<String> tfSnapshot = new ArrayList<>(activeTimeframes);
                Platform.runLater(() -> statusLabel.setText("Fetching coin list from Binance..."));
                List<String> pairs = scanner.resolvePairs(settings.getCoinScanLimit());
                lastScannedPairs = pairs;
                ScanResult scanResult = scanner.runScan(pairs, tfSnapshot, settings,
                        (index, total, message) -> {
                            double pct = (index / (double) total);
                            Platform.runLater(() -> {
                                progressBar.setProgress(pct);
                                progressLabel.setText(Math.round(pct * 100) + "%");
                                statusLabel.setText(message);
                            });
                        });

                predictionTracker.evaluatePending();
                recordPredictions(scanResult);
                return scanResult;
            }
        };

        task.setOnSucceeded(e -> onScanComplete(task.getValue()));
        task.setOnFailed(e -> {
            statusLabel.setText("Scan failed: " + task.getException().getMessage());
            scanButton.setDisable(false);
            scanButton.setText("\u25B6 Scan Now");
            progressWrap.setVisible(false);
            progressWrap.setManaged(false);
        });

        scanExecutor.submit(task);
    }

    private void onScanComplete(ScanResult result) {
        scanCount++;
        metricScans.setText(String.valueOf(scanCount));
        lastScanResult = result;
        lastResults = result.allCoinData;
        lastAccumulationResults = result.accumulationData;

        progressBar.setProgress(1.0);
        progressLabel.setText("100%");
        statusLabel.setText("Scan complete!");

        if (result.errorMessage != null) statusLabel.setText(result.errorMessage);

        List<CoinData> newAlerts = new ArrayList<>();
        for (CoinData d : lastResults) {
            if (d.getMomentumScore() >= settings.getMinMomentumScore()
                    && d.getVolumeSpike() >= settings.getMinVolumeSpike()
                    && meetsConvictionGate(d)) {
                newAlerts.add(d);
            }
        }
        newAlerts.sort((a, b) -> Integer.compare(b.getMomentumScore(), a.getMomentumScore()));

        long hotCount = lastResults.stream().filter(d -> d.getMomentumScore() >= 65).count();
        metricHot.setText(String.valueOf(hotCount));
        metricTrending.setText(result.trending != null ? String.valueOf(result.trending.symbols.size()) : "\u2014");

        renderAlerts(newAlerts);
        renderSpotPicks();
        renderWatchlist();
        renderMultiTf();
        renderNews(result);
        renderResults();
        renderAnalysis();

        if (!newAlerts.isEmpty()) {
            if (settings.isSoundAlertsEnabled()) notifications.playAlertSound();
            if (settings.isDesktopNotificationsEnabled()) {
                CoinData top = newAlerts.get(0);
                notifications.showAlert("Alpha Alert: " + top.getSymbol(),
                        top.getSignalLabel() + " on " + top.getTimeframe() + " \u2014 score " + top.getMomentumScore() + "/100");
            }
        }

        scanButton.setDisable(false);
        scanButton.setText("\u25B6 Scan Now");
        Platform.runLater(() -> { progressWrap.setVisible(false); progressWrap.setManaged(false); });

        if (settings.isAutoScanEnabled()) scheduleAutoScan();
    }

    private boolean meetsConvictionGate(CoinData d) {
        return d.meetsConvictionThreshold(MIN_CONVICTION_PERCENT);
    }

    private void recordPredictions(ScanResult result) {
        for (CoinData d : result.allCoinData) {
            if (d.getMomentumScore() >= settings.getMinMomentumScore()
                    && d.getVolumeSpike() >= settings.getMinVolumeSpike()
                    && meetsConvictionGate(d)) {
                predictionTracker.recordAlert(d, settings);
            }
        }
        for (AccumulationData d : result.accumulationData) {
            if (d.getAccumulationScore() >= settings.getMinAccumulationScore()) {
                var plan = AccumulationPlanner.build(d, settings);
                predictionTracker.recordSpotPick(d, plan);
            }
        }
    }

    private void renderAlerts(List<CoinData> newAlerts) {
        if (newAlerts.isEmpty()) {
            Label notice = new Label("Scan #" + scanCount + " complete \u2014 no signals reached 90%+ vote conviction.");
            notice.getStyleClass().add("status-text");
            VBox wrapper = new VBox(notice);
            wrapper.setPadding(new Insets(10, 14, 10, 14));
            wrapper.getStyleClass().add("settings-section");
            alertFeed.getChildren().add(0, wrapper);
            metricAlerts.setText(String.valueOf(countAlertCards()));
            return;
        }
        for (CoinData d : newAlerts) {
            VBox card = AlertCardFactory.create(d, settings, () -> {}, this::sendToChat, this::sendToChat);
            Button dismissBtn = findDismissButton(card);
            if (dismissBtn != null) {
                dismissBtn.setOnAction(e -> { alertFeed.getChildren().remove(card); metricAlerts.setText(String.valueOf(countAlertCards())); });
            }
            alertFeed.getChildren().add(0, card);
        }
        metricAlerts.setText(String.valueOf(countAlertCards()));
    }

    private int countAlertCards() {
        int count = 0;
        for (Node n : alertFeed.getChildren()) { if (n.getStyleClass().contains("alert-card")) count++; }
        return count;
    }

    private Button findDismissButton(VBox card) {
        for (Node n : card.getChildren()) {
            if (n instanceof HBox hbox) {
                for (Node child : hbox.getChildren()) {
                    if (child instanceof Button b && "Dismiss".equals(b.getText())) return b;
                }
            }
        }
        return null;
    }

    private void renderSpotPicks() {
        spotPicksBox.getChildren().clear();
        List<AccumulationData> candidates = new ArrayList<>();
        for (AccumulationData d : lastAccumulationResults) {
            if (d.getAccumulationScore() >= settings.getMinAccumulationScore() && meetsProfitFloor(d)) candidates.add(d);
        }
        candidates.sort((a, b) -> Integer.compare(b.getAccumulationScore(), a.getAccumulationScore()));
        metricSpotPicks.setText(String.valueOf(candidates.size()));

        if (lastAccumulationResults.isEmpty()) {
            spotPicksBox.getChildren().add(emptyState("\uD83D\uDCC8", "Click \"Scan Now\" to find spot accumulation candidates"));
            return;
        }
        Label banner = new Label("\uD83D\uDCC8 Spot accumulation candidates \u2014 coins trading low in their recent range with reversal signals.");
        banner.setWrapText(true);
        banner.getStyleClass().addAll("status-text", "settings-section");
        banner.setPadding(new Insets(8, 12, 8, 12));
        spotPicksBox.getChildren().add(banner);

        if (candidates.isEmpty()) {
            Label notice = new Label("No coins currently meet both the minimum accumulation score and profit floor.");
            notice.setWrapText(true);
            notice.getStyleClass().addAll("status-text", "settings-section");
            notice.setPadding(new Insets(10, 14, 10, 14));
            spotPicksBox.getChildren().add(notice);
            return;
        }
        for (AccumulationData d : candidates) {
            VBox card = SpotPickCardFactory.create(d, settings, () -> {}, this::sendToChat);
            Button dismissBtn = findDismissButton(card);
            if (dismissBtn != null) dismissBtn.setOnAction(e -> spotPicksBox.getChildren().remove(card));
            spotPicksBox.getChildren().add(card);
        }
    }

    private boolean meetsProfitFloor(AccumulationData d) {
        var plan = AccumulationPlanner.build(d, settings);
        double entryPrice = d.getPrice();
        double targetPrice = plan.getTargetZoneLow();
        if (entryPrice <= 0 || targetPrice <= 0) return false;
        double gapPercent = ((targetPrice - entryPrice) / entryPrice) * 100.0;
        return gapPercent >= AccumulationPlanner.MIN_PROFIT_PERCENT;
    }

    private void renderWatchlist() {
        watchlistBox.getChildren().clear();
        Map<String, CoinData> bestByCoin = new LinkedHashMap<>();
        for (CoinData d : lastResults) {
            CoinData existing = bestByCoin.get(d.getSymbol());
            if (existing == null || d.getMomentumScore() > existing.getMomentumScore()) bestByCoin.put(d.getSymbol(), d);
        }
        List<CoinData> sorted = new ArrayList<>(bestByCoin.values());
        sorted.sort((a, b) -> Integer.compare(b.getMomentumScore(), a.getMomentumScore()));

        if (sorted.isEmpty()) { watchlistBox.getChildren().add(emptyState("\uD83D\uDC41", "Run a scan to populate the watchlist")); return; }

        for (CoinData d : sorted.subList(0, Math.min(15, sorted.size()))) {
            long bullishTfs = lastResults.stream().filter(x -> x.getSymbol().equals(d.getSymbol()) && x.getMomentumScore() >= 55).count();
            long totalTfs = lastResults.stream().filter(x -> x.getSymbol().equals(d.getSymbol())).count();
            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("watch-row");
            row.setPadding(new Insets(8, 12, 8, 12));
            VBox nameBox = new VBox(1);
            Label nameLabel = new Label(d.getSymbol() + (d.isTrending() ? " \uD83D\uDD25" : ""));
            nameLabel.getStyleClass().add("watch-coin");
            Label priceLabel = new Label(FormatUtils.price(d.getPrice()) + "  " + FormatUtils.percent(d.getChangePercent24h()));
            priceLabel.getStyleClass().add("watch-price");
            nameBox.getChildren().addAll(nameLabel, priceLabel);
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            VBox confBox = new VBox(2);
            Label confLabel = new Label("TF confluence " + bullishTfs + "/" + totalTfs);
            confLabel.getStyleClass().add("watch-price");
            ProgressBar confBar = new ProgressBar(totalTfs > 0 ? bullishTfs / (double) totalTfs : 0);
            confBar.setPrefWidth(120);
            confBox.getChildren().addAll(confLabel, confBar);
            String scoreClass = d.getMomentumScore() >= 70 ? "hot" : d.getMomentumScore() >= 55 ? "warn" : "low";
            Label scorePill = new Label(String.valueOf(d.getMomentumScore()));
            scorePill.getStyleClass().addAll("score-pill", scoreClass);
            row.getChildren().addAll(nameBox, spacer, confBox, scorePill);
            watchlistBox.getChildren().add(row);
        }
    }

    private void renderMultiTf() {
        multiTfBox.getChildren().clear();
        Map<String, CoinData> bestByCoin = new LinkedHashMap<>();
        for (CoinData d : lastResults) {
            CoinData existing = bestByCoin.get(d.getSymbol());
            if (existing == null || d.getMomentumScore() > existing.getMomentumScore()) bestByCoin.put(d.getSymbol(), d);
        }
        List<CoinData> sorted = new ArrayList<>(bestByCoin.values());
        sorted.sort((a, b) -> Integer.compare(b.getMomentumScore(), a.getMomentumScore()));

        if (sorted.isEmpty()) { multiTfBox.getChildren().add(emptyState("\uD83D\uDCD0", "Run a scan to see multi-timeframe confluence")); return; }

        VBox container = new VBox(10);
        container.getStyleClass().add("settings-section");
        for (CoinData best : sorted.subList(0, Math.min(10, sorted.size()))) {
            VBox coinBlock = new VBox(4);
            HBox header = new HBox(8);
            header.setAlignment(Pos.CENTER_LEFT);
            Label nameLabel = new Label(best.getSymbol());
            nameLabel.getStyleClass().add("watch-coin");
            Label priceLabel = new Label(FormatUtils.price(best.getPrice()));
            priceLabel.getStyleClass().add("watch-price");
            long bullishTfs = lastResults.stream().filter(x -> x.getSymbol().equals(best.getSymbol()) && x.getMomentumScore() >= 55).count();
            long totalTfs = lastResults.stream().filter(x -> x.getSymbol().equals(best.getSymbol())).count();
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label confLabel = new Label(bullishTfs + "/" + totalTfs + " TFs bullish");
            confLabel.getStyleClass().add(bullishTfs >= totalTfs * 0.6 ? "text-up" : bullishTfs >= totalTfs * 0.4 ? "text-neutral" : "text-down");
            header.getChildren().addAll(nameLabel, priceLabel, spacer, confLabel);
            HBox pills = new HBox(6);
            for (String tf : activeTimeframes) {
                CoinData tfData = lastResults.stream().filter(x -> x.getSymbol().equals(best.getSymbol()) && x.getTimeframe().equals(tf)).findFirst().orElse(null);
                if (tfData == null) continue;
                VBox pill = new VBox(1);
                pill.setAlignment(Pos.CENTER);
                pill.getStyleClass().add("hedge-stat-card");
                pill.setPadding(new Insets(4, 10, 4, 10));
                Label tfLabel = new Label(tf);
                tfLabel.getStyleClass().add("hedge-stat-label");
                Label scoreLabel = new Label(String.valueOf(tfData.getMomentumScore()));
                scoreLabel.getStyleClass().add("hedge-stat-value");
                scoreLabel.getStyleClass().add(tfData.getMomentumScore() >= 70 ? "text-up" : tfData.getMomentumScore() >= 55 ? "text-neutral" : "text-down");
                pill.getChildren().addAll(tfLabel, scoreLabel);
                pills.getChildren().add(pill);
            }
            coinBlock.getChildren().addAll(header, pills);
            container.getChildren().add(coinBlock);
            container.getChildren().add(new Separator());
        }
        if (!container.getChildren().isEmpty()) container.getChildren().remove(container.getChildren().size() - 1);
        multiTfBox.getChildren().addAll(container, new Label("Score per timeframe \u2014 green 70+, neutral 55+, red below 55"));
    }

    private void renderNews(ScanResult result) {
        newsBox.getChildren().clear();
        Label banner = new Label("\u2139 Sourced from CoinGecko trending searches & global sentiment.");
        banner.setWrapText(true);
        banner.getStyleClass().addAll("status-text", "settings-section");
        banner.setPadding(new Insets(8, 12, 8, 12));
        newsBox.getChildren().add(banner);

        if (result.fearGreed != null && result.fearGreed.available) {
            HBox fgBox = new HBox(14);
            fgBox.setAlignment(Pos.CENTER_LEFT);
            fgBox.getStyleClass().add("settings-section");
            Label scoreLabel = new Label(String.valueOf(result.fearGreed.value));
            scoreLabel.setStyle("-fx-font-size: 26px; -fx-font-weight: bold;");
            int fg = result.fearGreed.value;
            scoreLabel.getStyleClass().add(fg < 30 ? "text-down" : fg < 75 ? "text-neutral" : "text-up");
            VBox textBox = new VBox(2);
            Label fgTitle = new Label("Fear & Greed: " + result.fearGreed.classification);
            fgTitle.getStyleClass().add("watch-coin");
            Label fgSub = new Label("Overall crypto market sentiment right now");
            fgSub.getStyleClass().add("watch-price");
            textBox.getChildren().addAll(fgTitle, fgSub);
            fgBox.getChildren().addAll(scoreLabel, textBox);
            newsBox.getChildren().add(fgBox);
        }

        if (result.globalMarket != null && result.globalMarket.available) {
            Label globalLabel = new Label(String.format("Global market cap 24h change: %s   \u00B7   BTC dominance: %.1f%%",
                    FormatUtils.percent(result.globalMarket.marketCapChange24hPercent), result.globalMarket.btcDominancePercent));
            globalLabel.getStyleClass().add("settings-section");
            globalLabel.setPadding(new Insets(8, 12, 8, 12));
            newsBox.getChildren().add(globalLabel);
        }

        if (result.trending != null && !result.trending.items.isEmpty()) {
            Label trendTitle = new Label("\uD83D\uDD25 TRENDING SEARCHES (COINGECKO)");
            trendTitle.getStyleClass().add("settings-section-title");
            newsBox.getChildren().add(trendTitle);
            VBox trendList = new VBox(4);
            trendList.getStyleClass().add("settings-section");
            int rank = 1;
            for (var item : result.trending.items) {
                if (rank > 10) break;
                HBox row = new HBox(10);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(4, 0, 4, 0));
                Label rankLabel = new Label("#" + rank);
                rankLabel.getStyleClass().add("watch-price");
                rankLabel.setMinWidth(28);
                boolean inScanner = lastScannedPairs.contains(item.symbol + "USDT");
                Label nameLabel = new Label(item.name + " (" + item.symbol + ")" + (inScanner ? "  \u2022 in scanner" : ""));
                nameLabel.getStyleClass().add("settings-label");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label rankInfo = new Label("Mkt cap rank #" + (item.marketCapRank > 0 ? item.marketCapRank : -1));
                rankInfo.getStyleClass().add("watch-price");
                Button newsBtn = new Button("News \u2197");
                newsBtn.getStyleClass().add("button-news");
                String coinName = item.name;
                String symbol = item.symbol;
                newsBtn.setOnAction(e -> sendToChat("Search for recent news about " + coinName + " (" + symbol + ") cryptocurrency."));
                row.getChildren().addAll(rankLabel, nameLabel, spacer, rankInfo, newsBtn);
                trendList.getChildren().add(row);
                rank++;
            }
            newsBox.getChildren().add(trendList);
        } else {
            newsBox.getChildren().add(emptyState("\uD83D\uDCF0", "No trending data available right now."));
        }
    }

    private void renderResults() {
        resultsBox.getChildren().clear();
        boolean showSpotPicks = true;
        resultsFilterHint.setText(showMomentumAlertResults ? "Showing both signal types" : "Showing Spot Picks only");

        List<PredictionRecord> all = predictionTracker.getAll();
        refreshTimeframeFilterOptions(all);

        String searchText = resultsSearchField.getText() == null ? "" : resultsSearchField.getText().trim().toLowerCase();
        String statusFilter = resultsStatusFilter.getValue();
        String timeframeFilter = resultsTimeframeFilter.getValue();
        String convictionFilter = resultsConvictionFilter.getValue();

        List<PredictionRecord> visible = new ArrayList<>();
        for (PredictionRecord r : all) {
            if (r.getSource() == PredictionRecord.Source.MOMENTUM_ALERT && !showMomentumAlertResults) continue;
            if (!matchesSearch(r, searchText)) continue;
            if (!matchesStatusFilter(r, statusFilter)) continue;
            if (!FILTER_ALL.equals(timeframeFilter) && !r.getTimeframe().equals(timeframeFilter)) continue;
            if (!matchesConvictionFilter(r, convictionFilter)) continue;
            visible.add(r);
        }

        boolean filtersActive = !searchText.isEmpty() || !FILTER_ALL.equals(statusFilter)
                || !FILTER_ALL.equals(timeframeFilter) || !FILTER_ALL.equals(convictionFilter);
        resultsFilterCountLabel.setText(filtersActive ? "Showing " + visible.size() + " of " + all.size() + " predictions" : "");

        if (all.isEmpty()) { resultsBox.getChildren().add(emptyState("\uD83C\uDFAF", "Run a scan to start tracking prediction accuracy")); metricAccuracy.setText("\u2014"); return; }
        if (visible.isEmpty()) { resultsBox.getChildren().add(emptyState("\uD83D\uDD0D", "No predictions match the current filters.")); metricAccuracy.setText("\u2014"); return; }

        String sortValue = resultsSortFilter.getValue();
        if (!"Newest First".equals(sortValue)) {
            visible.sort((a, b) -> {
                double accA = predictionTracker.getAccuracyBySymbol(a.getSymbol()).getAccuracyPercent();
                double accB = predictionTracker.getAccuracyBySymbol(b.getSymbol()).getAccuracyPercent();
                int cmp = "Highest Accuracy".equals(sortValue) ? Double.compare(accB, accA) : Double.compare(accA, accB);
                if (cmp == 0) return Long.compare(b.getCreatedAtMillis(), a.getCreatedAtMillis());
                return cmp;
            });
        }

        AccuracySummary overall = predictionTracker.getOverallAccuracy();
        AccuracySummary alertsAcc = predictionTracker.getAccuracyBySource(PredictionRecord.Source.MOMENTUM_ALERT);
        AccuracySummary spotAcc = predictionTracker.getAccuracyBySource(PredictionRecord.Source.SPOT_PICK);
        AccuracySummary unanimousAcc = predictionTracker.getAccuracyByConvictionTier(PredictionRecord.ConvictionTier.UNANIMOUS);
        AccuracySummary strongMajorityAcc = predictionTracker.getAccuracyByConvictionTier(PredictionRecord.ConvictionTier.STRONG_MAJORITY);
        AccuracySummary narrowMajorityAcc = predictionTracker.getAccuracyByConvictionTier(PredictionRecord.ConvictionTier.NARROW_MAJORITY);
        AccuracySummary unscoredAcc = predictionTracker.getAccuracyByConvictionTier(PredictionRecord.ConvictionTier.UNKNOWN);
        int pendingCount = predictionTracker.getPending().size();

        resultsBox.getChildren().add(ResultsCardFactory.buildSummaryPanel(overall, alertsAcc, spotAcc,
                unanimousAcc, strongMajorityAcc, narrowMajorityAcc, unscoredAcc, pendingCount,
                showMomentumAlertResults, showSpotPicks));

        double overallPct = overall.getAccuracyPercent();
        metricAccuracy.setText(overallPct >= 0 ? Math.round(overallPct) + "%" : "\u2014");

        Label listTitle = new Label("\uD83D\uDCDD PREDICTION HISTORY");
        listTitle.getStyleClass().add("settings-section-title");
        resultsBox.getChildren().add(listTitle);

        for (PredictionRecord r : visible) {
            resultsBox.getChildren().add(ResultsCardFactory.create(r, settings, predictionTracker));
        }
    }

    private void refreshTimeframeFilterOptions(List<PredictionRecord> all) {
        List<String> timeframes = new ArrayList<>();
        for (PredictionRecord r : all) { if (r.getTimeframe() != null && !timeframes.contains(r.getTimeframe())) timeframes.add(r.getTimeframe()); }
        timeframes.sort(String::compareTo);
        List<String> desired = new ArrayList<>();
        desired.add(FILTER_ALL);
        desired.addAll(timeframes);
        if (!resultsTimeframeFilter.getItems().equals(desired)) {
            String previousValue = resultsTimeframeFilter.getValue();
            suppressResultsFilterEvents = true;
            resultsTimeframeFilter.getItems().setAll(desired);
            resultsTimeframeFilter.setValue(desired.contains(previousValue) ? previousValue : FILTER_ALL);
            suppressResultsFilterEvents = false;
        }
    }

    private boolean matchesSearch(PredictionRecord r, String searchText) {
        if (searchText.isEmpty()) return true;
        return (r.getSymbol() + " " + r.getSignalLabel()).toLowerCase().contains(searchText);
    }

    private boolean matchesStatusFilter(PredictionRecord r, String statusFilter) {
        if (FILTER_ALL.equals(statusFilter)) return true;
        return switch (statusFilter) {
            case "Pending" -> r.getStatus() == PredictionRecord.Status.PENDING;
            case "Target Hit" -> r.getStatus() == PredictionRecord.Status.TARGET_HIT;
            case "Stop Hit" -> r.getStatus() == PredictionRecord.Status.STOP_HIT;
            case "Correct Direction" -> r.getStatus() == PredictionRecord.Status.EXPIRED_CORRECT;
            case "Wrong Direction" -> r.getStatus() == PredictionRecord.Status.EXPIRED_WRONG;
            case "Flat / Inconclusive" -> r.getStatus() == PredictionRecord.Status.EXPIRED_FLAT;
            case "Unresolved" -> r.getStatus() == PredictionRecord.Status.UNRESOLVED;
            default -> true;
        };
    }

    private boolean matchesConvictionFilter(PredictionRecord r, String convictionFilter) {
        if (FILTER_ALL.equals(convictionFilter)) return true;
        if (r.getSource() != PredictionRecord.Source.MOMENTUM_ALERT) return false;
        return switch (convictionFilter) {
            case "Unanimous" -> r.getConvictionTier() == PredictionRecord.ConvictionTier.UNANIMOUS;
            case "Strong Majority" -> r.getConvictionTier() == PredictionRecord.ConvictionTier.STRONG_MAJORITY;
            case "Narrow Majority" -> r.getConvictionTier() == PredictionRecord.ConvictionTier.NARROW_MAJORITY;
            case "Legacy / Unscored" -> r.getConvictionTier() == PredictionRecord.ConvictionTier.UNKNOWN;
            default -> true;
        };
    }

    private void sendToChat(String prompt) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Analysis Prompt");
        alert.setHeaderText("Copy this prompt into your AI assistant:");
        TextArea textArea = new TextArea(prompt);
        textArea.setWrapText(true);
        textArea.setEditable(false);
        textArea.setPrefRowCount(4);
        alert.getDialogPane().setContent(textArea);
        alert.getDialogPane().getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());
        alert.showAndWait();
    }

    public void shutdown() {
        scanner.cancel();
        scanExecutor.shutdownNow();
        autoScanExecutor.shutdownNow();
    }

    private void renderAnalysis() {
        analysisBox.getChildren().clear();

        Label mainTitle = new Label("📈 PREDICTION ANALYSIS");
        mainTitle.getStyleClass().add("app-title");
        analysisBox.getChildren().add(mainTitle);

        // 1. Daily Performance
        VBox dailySection = new VBox(8);
        dailySection.getStyleClass().add("settings-section");
        Label dailyTitle = new Label("DAILY SUCCESS RATES");
        dailyTitle.getStyleClass().add("settings-section-title");
        dailySection.getChildren().add(dailyTitle);

        var dailyStats = analysisService.getDailySuccessRates();
        if (dailyStats.isEmpty()) {
            dailySection.getChildren().add(new Label("No resolved predictions to analyze."));
        } else {
            VBox dailyList = new VBox(4);
            for (var stat : dailyStats) {
                HBox row = new HBox(10);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("watch-row");
                row.setPadding(new Insets(4, 12, 4, 12));

                Label dateLabel = new Label(stat.date().toString());
                dateLabel.getStyleClass().add("settings-label");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label rateLabel = new Label(String.format("%.1f%% (%d/%d)", stat.rate(), stat.correct(), stat.total()));
                rateLabel.getStyleClass().add(stat.rate() >= 60 ? "text-up" : stat.rate() >= 40 ? "text-neutral" : "text-down");

                row.getChildren().addAll(dateLabel, spacer, rateLabel);
                dailyList.getChildren().add(row);
            }
            dailySection.getChildren().add(dailyList);
        }
        analysisBox.getChildren().add(dailySection);

        // 2. Peak Trading Hours
        VBox hourSection = new VBox(8);
        hourSection.getStyleClass().add("settings-section");
        Label hourTitle = new Label("ACTIVITY BY HOUR (UTC)");
        hourTitle.getStyleClass().add("settings-section-title");
        hourSection.getChildren().add(hourTitle);

        var hourStats = analysisService.getHourlyActivity();
        HBox hourGrid = new HBox(6);
        hourGrid.setPadding(new Insets(8, 0, 8, 0));
        for (var h : hourStats) {
            VBox pill = new VBox(2);
            pill.setAlignment(Pos.CENTER);
            pill.getStyleClass().add("hedge-stat-card");
            pill.setPadding(new Insets(4, 6, 4, 6));
            Label hLabel = new Label(String.valueOf(h.hour()));
            hLabel.getStyleClass().add("hedge-stat-label");
            Label cLabel = new Label(String.valueOf(h.count()));
            cLabel.getStyleClass().add("hedge-stat-value");
            pill.getChildren().addAll(hLabel, cLabel);
            hourGrid.getChildren().add(pill);
        }
        hourSection.getChildren().add(hourGrid);
        analysisBox.getChildren().add(hourSection);

        // 3. Coin Performance
        VBox coinSection = new VBox(8);
        coinSection.getStyleClass().add("settings-section");
        Label coinTitle = new Label("TOP COINS BY ACCURACY");
        coinTitle.getStyleClass().add("settings-section-title");
        coinSection.getChildren().add(coinTitle);

        var coinPerf = analysisService.getCoinPerformance();
        if (coinPerf.isEmpty()) {
            coinSection.getChildren().add(new Label("Insufficient data to rank coins."));
        } else {
            VBox coinList = new VBox(4);
            for (var stat : coinPerf) {
                HBox row = new HBox(10);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("watch-row");
                row.setPadding(new Insets(4, 12, 4, 12));
                Label coinLabel = new Label(stat.category());
                coinLabel.getStyleClass().add("watch-coin");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                double rate = stat.summary().getAccuracyPercent();
                Label rateLabel = new Label(String.format("%.1f%% (%d/%d)", rate, stat.summary().correct, stat.summary().getTotal()));
                rateLabel.getStyleClass().add(rate >= 60 ? "text-up" : rate >= 40 ? "text-neutral" : "text-down");
                row.getChildren().addAll(coinLabel, spacer, rateLabel);
                coinList.getChildren().add(row);
            }
            coinSection.getChildren().add(coinList);
        }
        analysisBox.getChildren().add(coinSection);

        // 4. Timeframe Reliability
        VBox tfSection = new VBox(8);
        tfSection.getStyleClass().add("settings-section");
        Label tfTitle = new Label("RELIABILITY PER TIMEFRAME");
        tfTitle.getStyleClass().add("settings-section-title");
        tfSection.getChildren().add(tfTitle);

        var tfPerf = analysisService.getTimeframePerformance();
        HBox tfGrid = new HBox(6);
        tfGrid.setPadding(new Insets(8, 0, 8, 0));
        for (var stat : tfPerf) {
            VBox pill = new VBox(2);
            pill.setAlignment(Pos.CENTER);
            pill.getStyleClass().add("hedge-stat-card");
            pill.setPadding(new Insets(4, 6, 4, 6));
            Label tfLabel = new Label(stat.category());
            tfLabel.getStyleClass().add("hedge-stat-label");
            double rate = stat.summary().getAccuracyPercent();
            Label rateLabel = new Label(rate >= 0 ? Math.round(rate) + "%" : "—");
            rateLabel.getStyleClass().add("hedge-stat-value");
            rateLabel.getStyleClass().add(rate >= 60 ? "text-up" : rate >= 40 ? "text-neutral" : "text-down");
            pill.getChildren().addAll(tfLabel, rateLabel);
            tfGrid.getChildren().add(pill);
        }
        tfSection.getChildren().add(tfGrid);
        analysisBox.getChildren().add(tfSection);

        // 5. Conviction Tier Performance
        VBox convSection = new VBox(8);
        convSection.getStyleClass().add("settings-section");
        Label convTitle = new Label("CONVICTION TIER PERFORMANCE");
        convTitle.getStyleClass().add("settings-section-title");
        convSection.getChildren().add(convTitle);

        var convPerf = analysisService.getConvictionPerformance();
        VBox convList = new VBox(4);
        for (var stat : convPerf) {
            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("watch-row");
            row.setPadding(new Insets(4, 12, 4, 12));
            Label tierLabel = new Label(stat.category());
            tierLabel.getStyleClass().add("settings-label");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            double rate = stat.summary().getAccuracyPercent();
            Label rateLabel = new Label(String.format("%.1f%% (%d/%d)", rate, stat.summary().correct, stat.summary().getTotal()));
            rateLabel.getStyleClass().add(rate >= 60 ? "text-up" : rate >= 40 ? "text-neutral" : "text-down");
            row.getChildren().addAll(tierLabel, spacer, rateLabel);
            convList.getChildren().add(row);
        }
        convSection.getChildren().add(convList);
        analysisBox.getChildren().add(convSection);

        // 6. Momentum Score Correlation
        VBox momSection = new VBox(8);
        momSection.getStyleClass().add("settings-section");
        Label momTitle = new Label("MOMENTUM SCORE CORRELATION");
        momTitle.getStyleClass().add("settings-section-title");
        momSection.getChildren().add(momTitle);

        var momPerf = analysisService.getMomentumCorrelation();
        VBox momList = new VBox(4);
        for (var stat : momPerf) {
            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("watch-row");
            row.setPadding(new Insets(4, 12, 4, 12));
            Label bracketLabel = new Label(stat.category());
            bracketLabel.getStyleClass().add("settings-label");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            double rate = stat.summary().getAccuracyPercent();
            Label rateLabel = new Label(String.format("%.1f%% (%d/%d)", rate, stat.summary().correct, stat.summary().getTotal()));
            rateLabel.getStyleClass().add(rate >= 60 ? "text-up" : rate >= 40 ? "text-neutral" : "text-down");
            row.getChildren().addAll(bracketLabel, spacer, rateLabel);
            momList.getChildren().add(row);
        }
        momSection.getChildren().add(momList);
        analysisBox.getChildren().add(momSection);

        // 7. Trending Correlation
        VBox trendSection = new VBox(8);
        trendSection.getStyleClass().add("settings-section");
        Label trendTitle = new Label("TRENDING STATUS CORRELATION");
        trendTitle.getStyleClass().add("settings-section-title");
        trendSection.getChildren().add(trendTitle);

        var trendPerf = analysisService.getTrendingCorrelation();
        VBox trendList = new VBox(4);
        for (var stat : trendPerf) {
            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("watch-row");
            row.setPadding(new Insets(4, 12, 4, 12));
            Label trendLabel = new Label(stat.category());
            trendLabel.getStyleClass().add("settings-label");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            double rate = stat.summary().getAccuracyPercent();
            Label rateLabel = new Label(String.format("%.1f%% (%d/%d)", rate, stat.summary().correct, stat.summary().getTotal()));
            rateLabel.getStyleClass().add(rate >= 60 ? "text-up" : rate >= 40 ? "text-neutral" : "text-down");
            row.getChildren().addAll(trendLabel, spacer, rateLabel);
            trendList.getChildren().add(row);
        }
        trendSection.getChildren().add(trendList);
        analysisBox.getChildren().add(trendSection);

        // 8. Potential Opportunities
        VBox oppSection = new VBox(8);
        oppSection.getStyleClass().add("settings-section");
        Label oppTitle = new Label("⚠ POTENTIAL OPPORTUNITIES");
        oppTitle.getStyleClass().add("settings-section-title");
        oppSection.getChildren().add(oppTitle);

        var opps = analysisService.getPotentialOpportunities();
        if (opps.isEmpty()) {
            oppSection.getChildren().add(new Label("No high-conviction pending trades currently identified."));
        } else {
            for (var opp : opps) {
                VBox card = new VBox(4);
                card.getStyleClass().add("alert-card");
                card.setPadding(new Insets(10));

                HBox header = new HBox(10);
                header.setAlignment(Pos.CENTER_LEFT);
                Label coinLabel = new Label(opp.record().getSymbol());
                coinLabel.getStyleClass().add("watch-coin");
                Label scoreLabel = new Label(String.valueOf(opp.record().getScore()));
                scoreLabel.getStyleClass().addAll("score-pill", opp.record().getScore() >= 80 ? "hot" : "warn");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label typeLabel = new Label(opp.record().getSource() == PredictionRecord.Source.SPOT_PICK ? "Spot Pick" : "Momentum");
                typeLabel.getStyleClass().add("watch-price");

                header.getChildren().addAll(coinLabel, spacer, typeLabel, scoreLabel);

                Label reasonLabel = new Label("Reason: " + opp.reason());
                reasonLabel.setWrapText(true);
                reasonLabel.getStyleClass().add("hedge-advice-text");

                card.getChildren().addAll(header, reasonLabel);
                oppSection.getChildren().add(card);
            }
        }
        analysisBox.getChildren().add(oppSection);
    }

}