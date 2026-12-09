package com.gitjoop.core.view.admin;

import com.gitjoop.core.config.RunEnvironment;

public record AdminHeaderView(RunEnvironment environment, String environmentLabel, boolean production) {}
