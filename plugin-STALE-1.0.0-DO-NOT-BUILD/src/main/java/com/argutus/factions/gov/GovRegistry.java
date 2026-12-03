package com.argutus.factions.gov;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Registry of implemented governments. Phase 1: monarchy, republic, warband. */
public final class GovRegistry {

    private final Map<String, GovernmentModule> modules = new LinkedHashMap<>();

    public GovRegistry(FileConfiguration config) {
        register(new MonarchyModule(config));
        register(new RepublicModule(config));
        register(new WarbandModule(config));
    }

    private void register(GovernmentModule module) {
        modules.put(module.id(), module);
    }

    public GovernmentModule get(String id) {
        return id == null ? null : modules.get(id.toLowerCase());
    }

    public boolean exists(String id) {
        return get(id) != null;
    }

    public Collection<GovernmentModule> all() {
        return modules.values();
    }
}
