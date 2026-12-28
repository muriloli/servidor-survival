package com.khaojee05.kjgrass.fabric;

import com.khaojee05.kjgrass.GrassConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Adds the "Configure" button of KJ Foliage in Mod Menu (Mod Menu is optional: without it the button on the pause menu and the key G do the same). */
public final class KJGrassModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return GrassConfigScreen::new;
    }
}
