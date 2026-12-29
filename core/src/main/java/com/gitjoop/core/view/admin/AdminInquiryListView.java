package com.gitjoop.core.view.admin;

import com.gitjoop.core.view.PagerView;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminInquiryListView(
        List<AdminInquiryFilterView> filters,
        List<AdminInquiryRowView> rows,
        String filter,
        int page,
        @Nullable PagerView pager) {}
