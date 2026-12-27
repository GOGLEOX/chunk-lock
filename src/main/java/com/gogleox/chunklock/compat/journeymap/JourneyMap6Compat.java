package com.gogleox.chunklock.compat.journeymap;

import com.gogleox.chunklock.ChunkLockMod;
import com.gogleox.chunklock.config.ChunkLockConfig;
import com.gogleox.chunklock.map.ClaimMapProvider;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.display.DisplayType;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.event.MappingEvent;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.ClientEventRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Claim overlays for JourneyMap 6, which replaced the plugin API used by {@link JourneyMapCompat}. */
@OnlyIn(Dist.CLIENT)
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyMap6Compat implements IClientPlugin {
    private IClientAPI api;

    @Override
    public void initialize(IClientAPI jmAPI) {
        this.api = jmAPI;
        ClaimMapProvider.setMapOverlayRefresher(this::refreshOverlays);
        ClientEventRegistry.MAPPING_EVENT.subscribe(getModId(), this::onMappingEvent);
        ChunkLockMod.LOGGER.info("JourneyMap integration initialized for ChunkLock");
    }

    @Override
    public String getModId() {
        return ChunkLockMod.MOD_ID;
    }

    private void onMappingEvent(MappingEvent event) {
        if (event.getStage() == MappingEvent.Stage.MAPPING_STOPPED) {
            removeOverlays();
            return;
        }

        if (event.getStage() == MappingEvent.Stage.MAPPING_STARTED) {
            refreshOverlays();
        }
    }

    private void refreshOverlays() {
        if (ClaimRegions.isOverlayEnabled()) {
            rebuildOverlays();
        }
    }

    private void rebuildOverlays() {
        if (!api.playerAccepts(ChunkLockMod.MOD_ID, DisplayType.Polygon)) {
            return;
        }

        removeOverlays();

        for (ClaimRegions.ClaimRegion region : ClaimRegions.build(ClaimMapProvider.getVisibleClaims())) {
            try {
                api.show(createOverlay(region));
            } catch (Exception exception) {
                ChunkLockMod.LOGGER.warn("Unable to show JourneyMap claim overlay for {}", region.ownerName(), exception);
            }
        }
    }

    private void removeOverlays() {
        if (api != null) {
            api.removeAll(ChunkLockMod.MOD_ID, DisplayType.Polygon);
        }
    }

    private PolygonOverlay createOverlay(ClaimRegions.ClaimRegion region) {
        int color = region.ownedByCurrentPlayer() ? ClaimRegions.OWNER_COLOR : ClaimRegions.OTHER_COLOR;
        String ownerText = "Claimed by: " + region.ownerName();

        ShapeProperties properties = new ShapeProperties()
                .setStrokeColor(color)
                .setFillColor(color)
                .setStrokeOpacity(0.75F)
                .setFillOpacity(0.18F)
                .setStrokeWidth(1.0F);

        PolygonOverlay overlay = new PolygonOverlay(
                ChunkLockMod.MOD_ID,
                ResourceKey.create(Registries.DIMENSION, region.dimension()),
                properties,
                new MapPolygon(region.outline()),
                region.holes().stream().map(MapPolygon::new).toList()
        );
        overlay.setOverlayGroupName(ClaimRegions.OVERLAY_GROUP);
        overlay.setTitle(ownerText);
        overlay.setDisplayOrder(100);

        if (ChunkLockConfig.SHOW_CLAIM_OWNER_NAMES.get()) {
            overlay.setLabel(ownerText);
        }

        return overlay;
    }
}
