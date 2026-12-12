package com.gitjoop.core.view;

public enum MoleFace {
    HAPPY("mole-face-happy-240.png", "1위"),
    SURPRISED("mole-face-surprised-240.png", "새로 들어온 레포"),
    BASIC("mole-face-basic-240.png", "두더지");

    private final String mailFile;
    private final String mailAlt;

    MoleFace(String mailFile, String mailAlt) {
        this.mailFile = mailFile;
        this.mailAlt = mailAlt;
    }

    public String mailFile() {
        return mailFile;
    }

    public String mailAlt() {
        return mailAlt;
    }
}
