package com.exchange.platform.research.api.response;

/** 已应用公司行为及来源原文/计算结果回看。 */
public record AccountCorporateActionView(String id, String assetCode, String sourceKey, String exDate,
        String sourceJson, String resultJson, String appliedAt) {
}
