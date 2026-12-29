package com.gitjoop.core.view;

import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record InquiryForm(
        List<InquiryKindView> kinds,
        String placeholder,
        String content,
        @Nullable InquiryError error) {

    public InquiryForm {
        kinds = List.copyOf(kinds);
    }

    public static InquiryForm blank() {
        return of(InquiryKind.BUG, "", null);
    }

    public static InquiryForm of(InquiryKind chosen, String content, @Nullable InquiryError error) {
        List<InquiryKindView> kinds = Arrays.stream(InquiryKind.values())
                .map(kind -> new InquiryKindView(kind.value(), kind.label(), kind.placeholder(), kind == chosen))
                .toList();
        return new InquiryForm(kinds, chosen.placeholder(), content, error);
    }

    public boolean emptyError() {
        return error == InquiryError.EMPTY;
    }

    public boolean tooLongError() {
        return error == InquiryError.TOO_LONG;
    }

    public boolean limitError() {
        return error == InquiryError.LIMIT;
    }

    public boolean contentError() {
        return emptyError() || tooLongError();
    }
}
