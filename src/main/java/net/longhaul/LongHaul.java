package net.longhaul;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.DataResourceLoader;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.boat.BoatSystem;
import net.longhaul.boat.Flotsam;
import net.longhaul.camp.CampStructure;
import net.longhaul.camp.Meals;
import net.longhaul.camp.SafeCamps;
import net.longhaul.data.HaulDataLoader;
import net.longhaul.data.Settings;
import net.longhaul.item.AttachmentSystem;
import net.longhaul.item.ModItems;
import net.longhaul.keeper.Growing;
import net.longhaul.kit.CampKits;
import net.longhaul.map.MapSystem;
import net.longhaul.menu.ModMenus;
import net.longhaul.net.ModNetworking;
import net.longhaul.pack.ModSounds;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackSystem;
import net.longhaul.pack.Rain;
import net.longhaul.raider.RaiderSystem;
import net.longhaul.road.Journey;
import net.longhaul.road.OutpostSystem;
import net.longhaul.works.ModBlocks;
import net.longhaul.works.Territories;
import net.longhaul.works.Thanks;
import net.longhaul.works.Ziplines;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint: registries, networking, server-side systems. */
public class LongHaul implements ModInitializer {
    public static final String MOD_ID = "longhaul";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModBlocks.init();
        ModItems.init();
        ModMenus.init();
        CampStructure.init();
        PackAttachments.init();
        ModSounds.init();
        Journey.init();
        Meals.init();
        ModNetworking.init();

        DataResourceLoader.get().registerReloadListener(HaulDataLoader.ID, new HaulDataLoader());
        DataResourceLoader.get().registerReloadListener(Growing.Loader.ID, new Growing.Loader());
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) ->
                (client ? Settings.client() : Settings.server()).weights().clearCache());

        PackSystem.init();
        BalanceSystem.init();
        OutpostSystem.init();
        RaiderSystem.init(); // Before the next one, which adds a goal to every monster.
        SafeCamps.init();
        MapSystem.init();
        Territories.init();
        Thanks.init();
        Ziplines.init();
        AttachmentSystem.init();
        Rain.init();
        CampKits.init();
        AnimalSystem.init();
        BoatSystem.init();
        Flotsam.init();
    }
}
