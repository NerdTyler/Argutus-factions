package com.argutus.factions.model;

public enum Relation {
    ALLY,
    TRUCE,
    NEUTRAL,
    ENEMY;

    public static Relation fromName(String name) {
        if (name == null) {
            return NEUTRAL;
        }
        try {
            return Relation.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            return NEUTRAL;
        }
    }
}
