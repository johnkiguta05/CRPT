package com.alphamonitor.model;

/**
 * Represents a generated trade plan and hedge recommendation for a coin
 * at the moment an alert is triggered.
 */
public class HedgeAdvice {

    private double entryPrice;
    private double stopLoss;
    private double takeProfit1;
    private double takeProfit2;
    private double positionSizeUnits;
    private double hedgeSizeUnits;
    private double riskAmountUsd;
    private double riskRewardRatio;
    private String holdHorizon;
    private String hedgeInstrument;
    private String adviceText;

    public double getEntryPrice() { return entryPrice; }
    public void setEntryPrice(double entryPrice) { this.entryPrice = entryPrice; }

    public double getStopLoss() { return stopLoss; }
    public void setStopLoss(double stopLoss) { this.stopLoss = stopLoss; }

    public double getTakeProfit1() { return takeProfit1; }
    public void setTakeProfit1(double takeProfit1) { this.takeProfit1 = takeProfit1; }

    public double getTakeProfit2() { return takeProfit2; }
    public void setTakeProfit2(double takeProfit2) { this.takeProfit2 = takeProfit2; }

    public double getPositionSizeUnits() { return positionSizeUnits; }
    public void setPositionSizeUnits(double positionSizeUnits) { this.positionSizeUnits = positionSizeUnits; }

    public double getHedgeSizeUnits() { return hedgeSizeUnits; }
    public void setHedgeSizeUnits(double hedgeSizeUnits) { this.hedgeSizeUnits = hedgeSizeUnits; }

    public double getRiskAmountUsd() { return riskAmountUsd; }
    public void setRiskAmountUsd(double riskAmountUsd) { this.riskAmountUsd = riskAmountUsd; }

    public double getRiskRewardRatio() { return riskRewardRatio; }
    public void setRiskRewardRatio(double riskRewardRatio) { this.riskRewardRatio = riskRewardRatio; }

    public String getHoldHorizon() { return holdHorizon; }
    public void setHoldHorizon(String holdHorizon) { this.holdHorizon = holdHorizon; }

    public String getHedgeInstrument() { return hedgeInstrument; }
    public void setHedgeInstrument(String hedgeInstrument) { this.hedgeInstrument = hedgeInstrument; }

    public String getAdviceText() { return adviceText; }
    public void setAdviceText(String adviceText) { this.adviceText = adviceText; }
}
