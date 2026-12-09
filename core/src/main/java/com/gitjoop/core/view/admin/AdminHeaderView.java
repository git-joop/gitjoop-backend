package com.gitjoop.core.view.admin;

import com.gitjoop.core.config.RunEnvironment;

public record AdminHeaderView(RunEnvironment environment, String environmentLabel, boolean production) {

    public String bandClass() {
        if (production) {
            return "env-band--production";
        }
        return environment == RunEnvironment.DEVELOPMENT ? "env-band--development" : "env-band--local";
    }
}
