package com.gitjoop.core.view;

public enum MoleFace {
    CHEERING("mole-09-cheering", "오늘의 1위"),
    SURPRISED("mole-03-surprised", "처음 들어온 저장소"),
    RELIEVED("mole-08-relieved", "다시 돌아온 저장소"),
    EMPTY_HANDED("mole-12-empty", "오늘은 빈손이에요");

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
