package com.argutus.factions.model;

public enum Rank {
    LEADER("Leader", 3),
    OFFICER("Officer", 2),
    MEMBER("Member", 1),
    RECRUIT("Recruit", 0);

    private final String display;
    private final int level;

    Rank(String display, int level) {
        this.display = display;
        this.level = level;
    }

    public String display() {
        return display;
    }

    public int level() {
        return level;
    }

    public boolean atLeast(Rank other) {
        return this.level >= other.level;
    }

    public static Rank fromName(String name) {
        if (name == null) {
            return MEMBER;
        }
        try {
            return Rank.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            return MEMBER;
        }
    }
}
