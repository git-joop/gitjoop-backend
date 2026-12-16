package com.gitjoop.core.view;

public enum MoleFace {
    HAPPY("mole-09-cheering", "1위"),
    SURPRISED("mole-03-surprised", "새로 들어온 레포"),
    BASIC("mole-01-basic", "두더지");

    private final String file;
    private final String alt;

    MoleFace(String file, String alt) {
        this.file = file;
        this.alt = alt;
    }

    public String file() {
        return file;
    }

    public String alt() {
        return alt;
    }
}
