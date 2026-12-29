package com.gitjoop.core.view.admin;

import com.gitjoop.core.config.RunEnvironment;
import org.jspecify.annotations.Nullable;

public record AdminHeaderView(
        RunEnvironment environment,
        String environmentLabel,
        boolean production,
        @Nullable String uncheckedInquiries) {

    public String bandClass() {
        if (production) {
            return "env-band--production";
        }
        return environment == RunEnvironment.DEVELOPMENT ? "env-band--development" : "env-band--local";
    }
}
