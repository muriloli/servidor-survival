package com.khaojee05.kjgrass;

import java.nio.file.Path;

/** What the mod needs from the mod loader (Fabric / NeoForge / Forge); each loader module gives one. */
public interface Platform {
    /** the folder of the config files ("config") */
    Path configDir();

    /** true when a mod with this id is loaded */
    boolean isModLoaded(String id);
}
