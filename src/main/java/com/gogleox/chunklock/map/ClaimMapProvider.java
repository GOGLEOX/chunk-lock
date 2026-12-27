package com.gogleox.chunklock.map;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public final class ClaimMapProvider {
    private static Runnable mapOverlayRefresher = () -> {
    };
    private static List<ClaimMapEntry> clientClaims = List.of();
    private static Map<ClaimChunkKey, ClaimMapEntry> clientClaimsByChunk = Map.of();

    public static Collection<ClaimMapEntry> getVisibleClaims() {
        return Collections.unmodifiableList(clientClaims);
    }

    public static Collection<ClaimMapEntry> getClaimsOwnedByCurrentPlayer() {
        return clientClaims.stream()
                .filter(ClaimMapEntry::ownedByCurrentPlayer)
                .toList();
    }

    public static Collection<ClaimMapEntry> getVisibleClaims(ResourceLocation dimension) {
        return clientClaims.stream()
                .filter(claim -> claim.dimension().equals(dimension))
                .toList();
    }

    public static Optional<ClaimMapEntry> getClaimAt(ResourceLocation dimension, int chunkX, int chunkZ) {
        return Optional.ofNullable(clientClaimsByChunk.get(new ClaimChunkKey(dimension, chunkX, chunkZ)));
    }

    public static void replaceClientClaims(Collection<ClaimMapEntry> claims) {
        List<ClaimMapEntry> copiedClaims = List.copyOf(new ArrayList<>(claims));
        Map<ClaimChunkKey, ClaimMapEntry> claimsByChunk = new HashMap<>(copiedClaims.size());

        for (ClaimMapEntry claim : copiedClaims) {
            claimsByChunk.put(new ClaimChunkKey(claim.dimension(), claim.chunkX(), claim.chunkZ()), claim);
        }

        clientClaims = copiedClaims;
        clientClaimsByChunk = Map.copyOf(claimsByChunk);
        mapOverlayRefresher.run();
    }

    public static void clearClientClaims() {
        clientClaims = List.of();
        clientClaimsByChunk = Map.of();
        mapOverlayRefresher.run();
    }

    /** Set by whichever map plugin is loaded, so this class never touches optional map mod classes. */
    public static void setMapOverlayRefresher(Runnable refresher) {
        mapOverlayRefresher = refresher;
    }

    private ClaimMapProvider() {
    }

    private record ClaimChunkKey(ResourceLocation dimension, int chunkX, int chunkZ) {
    }
}
