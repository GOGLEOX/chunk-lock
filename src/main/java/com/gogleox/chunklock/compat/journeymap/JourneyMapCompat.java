package com.gogleox.chunklock.compat.journeymap;

import com.gogleox.chunklock.ChunkLockMod;
import com.gogleox.chunklock.config.ChunkLockConfig;
import com.gogleox.chunklock.map.ClaimMapProvider;
import java.util.EnumSet;
import journeymap.client.api.ClientPlugin;
import journeymap.client.api.IClientAPI;
import journeymap.client.api.IClientPlugin;
import journeymap.client.api.display.DisplayType;
import journeymap.client.api.display.PolygonOverlay;
import journeymap.client.api.event.ClientEvent;
import journeymap.client.api.model.MapPolygon;
import journeymap.client.api.model.ShapeProperties;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Claim overlays for JourneyMap 5. {@link JourneyMap6Compat} does the same for JourneyMap 6. */
@OnlyIn(Dist.CLIENT)
@ClientPlugin
public final class JourneyMapCompat implements IClientPlugin {
    private IClientAPI api;

    @Override
    public void initialize(IClientAPI jmAPI) {
        this.api = jmAPI;
        ClaimMapProvider.setMapOverlayRefresher(this::refreshOverlays);
        this.api.subscribe(getModId(), EnumSet.of(ClientEvent.Type.MAPPING_STARTED, ClientEvent.Type.MAPPING_STOPPED));
        ChunkLockMod.LOGGER.info("JourneyMap integration initialized for ChunkLock");
    }

    @Override
    public String getModId() {
        return ChunkLockMod.MOD_ID;
    }

    @Override
    public void onEvent(ClientEvent event) {
        if (event.type == ClientEvent.Type.MAPPING_STOPPED) {
            removeOverlays();
            return;
        }

        if (event.type == ClientEvent.Type.MAPPING_STARTED) {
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

        int displayIndex = 0;
        for (ClaimRegions.ClaimRegion region : ClaimRegions.build(ClaimMapProvider.getVisibleClaims())) {
            try {
                api.show(createOverlay(region, displayIndex++));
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

    private PolygonOverlay createOverlay(ClaimRegions.ClaimRegion region, int displayIndex) {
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
                displayId(region, displayIndex),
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

    private static String displayId(ClaimRegions.ClaimRegion region, int displayIndex) {
        return region.dimension().toString().replace(':', '_')
                + "_" + region.ownerId()
                + "_" + displayIndex;
    }
}
