package com.gogleox.chunklock.claim;

import com.gogleox.chunklock.ChunkLockMod;
import com.gogleox.chunklock.config.ChunkLockConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.NameTagItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Protects animals, decorations and crops in claims, along with blocks that change when they are used. */
public final class ClaimProtection {
    public static final TagKey<Block> PROTECTED_INTERACTIONS = TagKey.create(Registries.BLOCK, id("protected_interactions"));
    public static final TagKey<Block> DOORS_AND_SWITCHES = TagKey.create(Registries.BLOCK, id("doors_and_switches"));
    public static final TagKey<EntityType<?>> PROTECTED_ENTITIES = TagKey.create(Registries.ENTITY_TYPE, id("protected_entities"));
    public static final TagKey<EntityType<?>> UNPROTECTED_ENTITIES = TagKey.create(Registries.ENTITY_TYPE, id("unprotected_entities"));

    private static final ClaimManager CLAIM_MANAGER = new ClaimManager();

    private ClaimProtection() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isProtectedFrom(player, event.getTarget())) {
            event.setCanceled(true);
            ClaimEvents.sendDenialMessage(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        denyInteraction(event, event.getTarget());
    }

    // Armor stands are used through this event instead of EntityInteract
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        denyInteraction(event, event.getTarget());
    }

    /** Covers damage that is not a direct hit, such as sweeping, potions, pets and TNT lit by a player. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingAttack(LivingAttackEvent event) {
        ServerPlayer player = responsiblePlayer(event.getSource());

        if (player != null && isProtectedFrom(player, event.getEntity())) {
            event.setCanceled(true);
            ClaimEvents.sendDenialMessage(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();

        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && projectile.getOwner() instanceof ServerPlayer player
                && isProtectedFrom(player, hit.getEntity())) {
            event.setCanceled(true);
            ClaimEvents.sendDenialMessage(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!ChunkLockConfig.ENABLE_CROP_TRAMPLE_PROTECTION.get() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        Entity entity = event.getEntity();
        Entity actor = entity.getControllingPassenger() != null ? entity.getControllingPassenger() : entity;

        if (actor instanceof ServerPlayer player && ClaimEvents.isProtectedFrom(player, level, new ChunkPos(event.getPos()))) {
            event.setCanceled(true);
            ClaimEvents.sendDenialMessage(player);
        }
    }

    /** True if an explosion must leave this entity alone. */
    static boolean isShieldedFromExplosions(ServerLevel level, Entity entity) {
        return isProtectedType(entity) && CLAIM_MANAGER.isClaimed(level, new ChunkPos(entity.blockPosition()));
    }

    /** True if using this block is denied to the player. Containers are checked separately. */
    static boolean isUseDenied(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        ChunkPos chunkPos = new ChunkPos(pos);

        if (state.is(DOORS_AND_SWITCHES)) {
            return (ChunkLockConfig.PROTECT_DOORS_AND_SWITCHES.get() || isBlocked(player, level, chunkPos))
                    && ClaimEvents.isProtectedFrom(player, level, chunkPos);
        }

        return ChunkLockConfig.ENABLE_BLOCK_USE_PROTECTION.get()
                && state.is(PROTECTED_INTERACTIONS)
                && ClaimEvents.isProtectedFrom(player, level, chunkPos);
    }

    /** A chest outside a claim can form a double chest with one inside it and expose its contents. */
    static boolean joinsProtectedChest(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        return ChunkLockConfig.ENABLE_CONTAINER_PROTECTION.get()
                && state.getBlock() instanceof ChestBlock
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && ClaimEvents.isProtectedFrom(player, level, new ChunkPos(pos.relative(ChestBlock.getConnectedDirection(state))));
    }

    /** Item frames, paintings, armor stands and end crystals are entities, so block placing protection misses them. */
    static boolean placesDecoration(ItemStack stack) {
        return ChunkLockConfig.ENABLE_DECORATION_PROTECTION.get()
                && (stack.getItem() instanceof HangingEntityItem
                || stack.getItem() instanceof ArmorStandItem
                || stack.getItem() instanceof EndCrystalItem);
    }

    private static void denyInteraction(PlayerInteractEvent event, Entity target) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !isProtectedFrom(player, target)
                || isAllowedTrade(player, target, event.getHand())) {
            return;
        }

        event.setCanceled(true);
        // The client may already show a filled bucket or a used item
        player.containerMenu.sendAllDataToRemote();
        ClaimEvents.sendDenialMessage(player);
    }

    private static boolean isAllowedTrade(ServerPlayer player, Entity target, InteractionHand hand) {
        return target instanceof AbstractVillager
                && !(player.getItemInHand(hand).getItem() instanceof NameTagItem)
                && !isBlocked(player, player.serverLevel(), new ChunkPos(target.blockPosition()));
    }

    private static boolean isProtectedFrom(ServerPlayer player, Entity target) {
        return target.level() instanceof ServerLevel level
                && isProtectedType(target)
                && !belongsTo(player, target)
                && !(target instanceof Mob mob && mob.getTarget() == player)
                && ClaimEvents.isProtectedFrom(player, level, new ChunkPos(target.blockPosition()));
    }

    private static boolean isProtectedType(Entity entity) {
        if (entity instanceof Player || entity.getType().is(UNPROTECTED_ENTITIES)) {
            return false;
        }

        if (entity instanceof ArmorStand
                || entity instanceof HangingEntity
                || entity instanceof ContainerEntity
                || entity.getType().is(PROTECTED_ENTITIES)) {
            return ChunkLockConfig.ENABLE_DECORATION_PROTECTION.get();
        }

        return entity instanceof LivingEntity
                && !(entity instanceof Enemy)
                && ChunkLockConfig.ENABLE_ANIMAL_PROTECTION.get();
    }

    /** Visitors keep control of their own pets, and of animals they lead through a claim. */
    private static boolean belongsTo(ServerPlayer player, Entity entity) {
        return entity instanceof OwnableEntity pet && player.getUUID().equals(pet.getOwnerUUID())
                || entity instanceof Mob mob && mob.getLeashHolder() == player;
    }

    private static boolean isBlocked(ServerPlayer player, ServerLevel level, ChunkPos pos) {
        ClaimData claim = CLAIM_MANAGER.getClaim(level, pos);
        return claim != null && claim.isBlocked(player.getUUID());
    }

    private static ServerPlayer responsiblePlayer(DamageSource source) {
        Entity attacker = source.getEntity();

        if (attacker instanceof OwnableEntity pet && pet.getOwner() instanceof ServerPlayer owner) {
            return owner;
        }

        return attacker instanceof ServerPlayer player ? player : null;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(ChunkLockMod.MOD_ID, path);
    }
}
