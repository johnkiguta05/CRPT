package com.alphamonitor.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a buy-and-hold style accumulation plan for a coin: a suggested
 * entry zone, optional DCA (dollar-cost-averaging) levels, and a target
 * zone based on its recent trading range. Unlike {@link HedgeAdvice}, this
 * is oriented toward spot accumulation rather than a leveraged/hedged trade.
 */
public class AccumulationPlan {

    private double currentPrice;
    private double entryZoneLow;
    private double entryZoneHigh;
    private List<Double> dcaLevels = new ArrayList<>();
    private double targetZoneLow;
    private double targetZoneHigh;
    private double minGuaranteedProfitPercent; // worst-case profit % if filled at entryZoneHigh and exited at targetZoneLow
    private double allocationUsd;
    private String summary;
    private String holdTimeframe;   // e.g. "1–2 weeks"
    private String holdRationale;   // analytics-derived explanation

    public double getCurrentPrice() { return currentPrice; }
    public void setCurrentPrice(double currentPrice) { this.currentPrice = currentPrice; }

    public double getEntryZoneLow() { return entryZoneLow; }
    public void setEntryZoneLow(double entryZoneLow) { this.entryZoneLow = entryZoneLow; }

    public double getEntryZoneHigh() { return entryZoneHigh; }
    public void setEntryZoneHigh(double entryZoneHigh) { this.entryZoneHigh = entryZoneHigh; }

    public List<Double> getDcaLevels() { return dcaLevels; }
    public void setDcaLevels(List<Double> dcaLevels) { this.dcaLevels = dcaLevels; }

    public double getTargetZoneLow() { return targetZoneLow; }
    public void setTargetZoneLow(double targetZoneLow) { this.targetZoneLow = targetZoneLow; }

    public double getTargetZoneHigh() { return targetZoneHigh; }
    public void setTargetZoneHigh(double targetZoneHigh) { this.targetZoneHigh = targetZoneHigh; }

    public double getMinGuaranteedProfitPercent() { return minGuaranteedProfitPercent; }
    public void setMinGuaranteedProfitPercent(double minGuaranteedProfitPercent) { this.minGuaranteedProfitPercent = minGuaranteedProfitPercent; }

    public double getAllocationUsd() { return allocationUsd; }
    public void setAllocationUsd(double allocationUsd) { this.allocationUsd = allocationUsd; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getHoldTimeframe() { return holdTimeframe; }
    public void setHoldTimeframe(String holdTimeframe) { this.holdTimeframe = holdTimeframe; }

    public String getHoldRationale() { return holdRationale; }
    public void setHoldRationale(String holdRationale) { this.holdRationale = holdRationale; }
}