package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record IntroLogView(
        String dateLabel,
        String rankLabel,
        MoleFace face,
        @Nullable String line,
        boolean shortOnly,
        String dayUrl,
        @Nullable String introUrl) {

    public boolean lead() {
        return face == MoleFace.CHEERING;
    }
}
