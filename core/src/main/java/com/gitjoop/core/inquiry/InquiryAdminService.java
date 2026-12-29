package com.gitjoop.core.inquiry;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.format.Paging;
import com.gitjoop.core.view.InquiryKind;
import com.gitjoop.core.view.admin.AdminInquiryFilterView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InquiryAdminService {

    static final int PAGE_SIZE = 20;

    private static final String LIST_URL = "/admin/inquiries";
    private static final DateTimeFormatter RECEIVED_AT = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final InquiryRepository inquiries;
    private final Clock clock;

    public InquiryAdminService(InquiryRepository inquiries, Clock clock) {
        this.inquiries = inquiries;
        this.clock = clock;
    }

    public static String listUrl(@Nullable String filter, @Nullable String page) {
        return url(InquiryFilter.fromValue(filter), Paging.requestedPage(page));
    }

    public static String anchorId(long id) {
        return "inquiry-" + id;
    }

    @Transactional(readOnly = true)
    public @Nullable String uncheckedCount() {
        long count = inquiries.countByCheckedAtIsNull();
        return count == 0 ? null : Long.toString(count);
    }

    @Transactional(readOnly = true)
    public AdminInquiryListView list(@Nullable String filterValue, @Nullable String page) {
        InquiryFilter filter = InquiryFilter.fromValue(filterValue);
        int lastPage = Paging.lastPage(count(filter), PAGE_SIZE);
        int current = Math.min(Paging.requestedPage(page), lastPage);
        List<AdminInquiryRowView> rows = find(filter, PageRequest.of(current - 1, PAGE_SIZE)).stream()
                .map(InquiryAdminService::row)
                .toList();
        return new AdminInquiryListView(
                filters(filter), rows, filter.value(), current, Paging.pager(current, lastPage, n -> url(filter, n)));
    }

    @Transactional
    public boolean setChecked(long id, boolean checked) {
        int updated = checked ? inquiries.markChecked(id, clock.instant()) : inquiries.clearChecked(id);
        return updated > 0;
    }

    private long count(InquiryFilter filter) {
        InquiryKind kind = filter.kind();
        if (kind != null) {
            return inquiries.countByKind(kind);
        }
        return filter == InquiryFilter.UNCHECKED ? inquiries.countByCheckedAtIsNull() : inquiries.count();
    }

    private List<Inquiry> find(InquiryFilter filter, Pageable page) {
        InquiryKind kind = filter.kind();
        if (kind != null) {
            return inquiries.findByKindOrderByIdDesc(kind, page);
        }
        return filter == InquiryFilter.UNCHECKED
                ? inquiries.findByCheckedAtIsNullOrderByIdDesc(page)
                : inquiries.findAllByOrderByIdDesc(page);
    }

    private static List<AdminInquiryFilterView> filters(InquiryFilter chosen) {
        return Arrays.stream(InquiryFilter.values())
                .map(filter -> new AdminInquiryFilterView(filter.label(), url(filter, 1), filter == chosen))
                .toList();
    }

    private static String url(InquiryFilter filter, int page) {
        StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
        if (filter != InquiryFilter.ALL) {
            query.add("filter=" + filter.value());
        }
        if (page > 1) {
            query.add("page=" + page);
        }
        return LIST_URL + query;
    }

    private static AdminInquiryRowView row(Inquiry inquiry) {
        long id = Objects.requireNonNull(inquiry.getId());
        boolean checked = inquiry.getCheckedAt() != null;
        return new AdminInquiryRowView(
                id,
                anchorId(id),
                RECEIVED_AT.format(inquiry.getReceivedAt().atZone(CoreConfiguration.ZONE)),
                inquiry.getKind().label(),
                inquiry.getContent(),
                checked,
                checked ? "확인함" : "확인 안 함",
                LIST_URL + "/" + id + "/checked");
    }
}
