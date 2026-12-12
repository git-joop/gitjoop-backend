package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import java.util.EnumSet;
import java.util.Set;

public final class FormSamples {

    public SubscribeForm form(String scenario) {
        return switch (scenario) {
            case "blank" -> SubscribeForm.blank();
            case "invalid-email" -> new SubscribeForm("not-an-email", true, formErrors(scenario));
            case "consent-required" -> new SubscribeForm("reader@example.com", false, formErrors(scenario));
            default -> throw unknown("form", scenario);
        };
    }

    public Set<SubscribeError> formErrors(String scenario) {
        return switch (scenario) {
            case "blank" -> EnumSet.noneOf(SubscribeError.class);
            case "invalid-email" -> EnumSet.of(SubscribeError.INVALID_EMAIL);
            case "consent-required" -> EnumSet.of(SubscribeError.CONSENT_REQUIRED);
            default -> throw unknown("form", scenario);
        };
    }
}
