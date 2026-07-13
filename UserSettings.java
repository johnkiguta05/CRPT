package com.alphamonitor.model;

/**
 * Holds all user-configurable settings for scanning, alerting, and hedge sizing.
 * A single mutable instance is shared across the application and can be
 * persisted to / loaded from a properties file.
 */
public class UserSettings {

    private double portfolioSizeUsd = 1000.0;
    private double riskPerTradePercent = 2.0;
    private double hedgeRatio = 0.5; // 0.25, 0.5, 0.75

    private int minMomentumScore = 55;
    private double minVolumeSpike = 1.5;
    private int minAccumulationScore = 60;

    private boolean soundAlertsEnabled = true;
    private boolean desktopNotificationsEnabled = true;

    private int autoScanIntervalSeconds = 300; // 5 minutes
    private boolean autoScanEnabled = false;

    // Pre-fills the amount field when the user clicks "Convert Now" on a
    // prediction card and launches Binance's Convert page. The app never
    // executes this conversion itself \u2014 it only opens the browser with the
    // coin pair and amount pre-selected so the user can review and confirm
    // on Binance directly.
    private double defaultConvertAmountUsd = 100.0;

    /**
     * How many of Binance's top-volume USDT pairs to scan, fetched live
     * (replaces a fixed hardcoded coin list). Higher values cover more of
     * Binance's market but proportionally increase scan time and API calls
     * \u2014 each additional coin costs one API call per active timeframe plus
     * one for accumulation analysis. Default of 50 balances coverage against
     * scan duration; raise with care if running very frequent auto-scans.
     */
    private int coinScanLimit = 80;

    public double getPortfolioSizeUsd() { return portfolioSizeUsd; }
    public void setPortfolioSizeUsd(double portfolioSizeUsd) { this.portfolioSizeUsd = portfolioSizeUsd; }

    public double getRiskPerTradePercent() { return riskPerTradePercent; }
    public void setRiskPerTradePercent(double riskPerTradePercent) { this.riskPerTradePercent = riskPerTradePercent; }

    public double getHedgeRatio() { return hedgeRatio; }
    public void setHedgeRatio(double hedgeRatio) { this.hedgeRatio = hedgeRatio; }

    public int getMinMomentumScore() { return minMomentumScore; }
    public void setMinMomentumScore(int minMomentumScore) { this.minMomentumScore = minMomentumScore; }

    public double getMinVolumeSpike() { return minVolumeSpike; }
    public void setMinVolumeSpike(double minVolumeSpike) { this.minVolumeSpike = minVolumeSpike; }

    public int getMinAccumulationScore() { return minAccumulationScore; }
    public void setMinAccumulationScore(int minAccumulationScore) { this.minAccumulationScore = minAccumulationScore; }

    public boolean isSoundAlertsEnabled() { return soundAlertsEnabled; }
    public void setSoundAlertsEnabled(boolean soundAlertsEnabled) { this.soundAlertsEnabled = soundAlertsEnabled; }

    public boolean isDesktopNotificationsEnabled() { return desktopNotificationsEnabled; }
    public void setDesktopNotificationsEnabled(boolean desktopNotificationsEnabled) { this.desktopNotificationsEnabled = desktopNotificationsEnabled; }

    public int getAutoScanIntervalSeconds() { return autoScanIntervalSeconds; }
    public void setAutoScanIntervalSeconds(int autoScanIntervalSeconds) { this.autoScanIntervalSeconds = autoScanIntervalSeconds; }

    public boolean isAutoScanEnabled() { return autoScanEnabled; }
    public void setAutoScanEnabled(boolean autoScanEnabled) { this.autoScanEnabled = autoScanEnabled; }

    public double getDefaultConvertAmountUsd() { return defaultConvertAmountUsd; }
    public void setDefaultConvertAmountUsd(double defaultConvertAmountUsd) { this.defaultConvertAmountUsd = defaultConvertAmountUsd; }

    public int getCoinScanLimit() { return coinScanLimit; }
    public void setCoinScanLimit(int coinScanLimit) { this.coinScanLimit = coinScanLimit; }
}
