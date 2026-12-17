package com.ikhsan.sakuin.risk.dto;

public record RiskDecision(boolean allowed, String reasonCode) {
    public static RiskDecision allow() {
        return new RiskDecision(true, null);
    }

    public static RiskDecision deny(String reasonCode) {
        return new RiskDecision(false, reasonCode);
    }
}
