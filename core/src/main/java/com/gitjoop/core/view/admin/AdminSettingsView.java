package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminSettingsView(
        String environmentLabel,
        boolean previewMode,
        String llmModel,
        String llmEffort,
        String llmFallbackModel,
        @Nullable String dailyCostLimit,
        boolean scheduleEnabled,
        boolean deadlineEnabled,
        String publicBaseUrl,
        String operatorAddress,
        List<AdminSecretView> secrets) {}
