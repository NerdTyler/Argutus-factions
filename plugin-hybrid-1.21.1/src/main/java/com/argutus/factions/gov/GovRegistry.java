package com.argutus.factions.gov;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Registry of implemented governments. Full roster of 11 (Phases 1-3). */
public final class GovRegistry {

    private final Map<String, GovernmentModule> modules = new LinkedHashMap<>();

    public GovRegistry(FileConfiguration config) {
        register(new MonarchyModule(config));
        register(new RepublicModule(config));
        register(new TheocracyModule(config));
        register(new OligarchyModule(config));
        register(new WarbandModule(config));
        register(new CollectiveModule(config));
        register(new FascistModule(config));
        register(new JuntaModule(config));
        register(new AnarchistModule(config));
        register(new FeudalModule(config));
        register(new TechnocracyModule(config));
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
