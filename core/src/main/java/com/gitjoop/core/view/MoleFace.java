package com.gitjoop.core.view;

public enum MoleFace {
    HAPPY("mole-face-happy-240.png", "1위", "mole-face-happy.svg"),
    SURPRISED("mole-face-surprised-240.png", "새로 들어온 레포", "mole-face-surprised.svg"),
    BASIC("mole-face-basic-240.png", "두더지", "mole-face-basic.svg");

    private final String mailFile;
    private final String mailAlt;
    private final String webFile;

    MoleFace(String mailFile, String mailAlt, String webFile) {
        this.mailFile = mailFile;
        this.mailAlt = mailAlt;
        this.webFile = webFile;
    }

    public String mailFile() {
        return mailFile;
    }

    public String mailAlt() {
        return mailAlt;
    }

    public String webFile() {
        return webFile;
    }
}
