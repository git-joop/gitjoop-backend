package com.gitjoop.core.view.admin;

import java.util.List;

public record AdminSettingsView(
        String environmentLabel,
        boolean previewMode,
        String llmModel,
        String llmEffort,
        String dailyCostLimit,
        boolean scheduleEnabled,
        boolean deadlineEnabled,
        String publicBaseUrl,
        String operatorAddress,
        List<AdminSecretView> secrets) {}
