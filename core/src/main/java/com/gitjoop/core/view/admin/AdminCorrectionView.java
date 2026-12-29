package com.gitjoop.core.view.admin;

import com.gitjoop.core.view.OptionView;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminCorrectionView(
        String saveUrl,
        String resetUrl,
        List<OptionView> categories,
        String summary,
        String aiCategoryLabel,
        String aiSummary,
        String statusLabel,
        boolean corrected,
        @Nullable String summaryError) {}
