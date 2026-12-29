package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.view.InquiryError;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.InquiryKind;
import java.util.List;

public final class InquirySamples {

    public static final List<String> SCENARIOS = List.of("blank", "empty", "too-long", "limited");

    private static final String SENTENCE = "저장소 상세 화면에서 표가 화면 밖으로 넘쳐요. ";
    private static final int TOO_LONG = 1_001;

    public InquiryForm inquiry(String scenario) {
        return switch (scenario) {
            case "blank" -> InquiryForm.blank();
            case "empty" -> InquiryForm.of(InquiryKind.OPINION, "", InquiryError.EMPTY);
            case "too-long" -> InquiryForm.of(InquiryKind.BUG, tooLong(), InquiryError.TOO_LONG);
            case "limited" -> InquiryForm.of(InquiryKind.BUG, SENTENCE.strip(), InquiryError.LIMIT);
            default -> throw unknown("inquiry", scenario);
        };
    }

    private static String tooLong() {
        String text = SENTENCE.repeat(TOO_LONG / SENTENCE.length() + 1);
        return text.substring(0, TOO_LONG - 1) + "끝";
    }
}
