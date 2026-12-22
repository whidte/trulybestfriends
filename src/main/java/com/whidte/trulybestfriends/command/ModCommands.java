package com.whidte.trulybestfriends.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.network.OpenPetScreenPacket;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.trulybestfriends;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.ToDoubleFunction;

/** Registers {@code /tbf} commands and the manual-registration item interaction (Fabric). */
public class ModCommands {
    private static final double PICK_REACH = 5.0D;
    private static final double SUGGEST_RADIUS = 8.0D;
    private static final int SUGGEST_LIMIT = 8;
    private static final long CLEAR_CONFIRMATION_TIMEOUT_MS = 30_000L;
    private static final java.util.Map<UUID, Long> pendingClearConfirmations =
            new java.util.concurrent.ConcurrentHashMap<>();

    private ModCommands() {}

    /** Called from the common mod initializer. */
    public static void register() {
        CommandRegistrationCallback.EVENT.register(ModCommands::onRegisterCommands);
        UseEntityCallback.EVENT.register(ModCommands::onEntityInteract);
    }

    private static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                           CommandBuildContext buildContext,
                                           Commands.CommandSelection environment) {
        var root = Commands.literal("tbf")
                .then(Commands.literal("load")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> loadPointedPet(ctx.getSource(), false))
                        .then(Commands.literal("master")
                                .executes(ctx -> loadPointedPet(ctx.getSource(), true))));
        for (Config.EntityTypeList list : Config.EntityTypeList.values()) {
            root.then(Commands.literal(list.commandLiteral())
                    .requires(source -> source.hasPermission(2))
                    .executes(ctx -> addPointedEntityType(ctx.getSource(), list)));
        }
        dispatcher.register(root
                .then(Commands.literal("clear")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> requestClear(ctx.getSource()))
                        .then(Commands.literal("confirm")
                                .executes(ctx -> confirmClear(ctx.getSource()))))
                .then(Commands.literal("open")
                        .then(Commands.argument("pet", UuidArgument.uuid())
                                .suggests(ModCommands::suggestNearbyEntityUuids)
                                .executes(ctx -> openPetTab(ctx.getSource(),
                                        UuidArgument.getUuid(ctx, "pet")))))
        );
    }

    private static int openPetTab(CommandSourceStack source, UUID petUuid) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean owned = PetIOUtil.getOwnerDir(player).resolve(petUuid + ".nbt").toFile().exists()
                || PetIOUtil.getShoulderEntity(player, petUuid) != null;
        if (!owned) {
            source.sendFailure(Component.translatable("trulybestfriends.command.open.unknown_pet"));
            return 0;
        }
        OpenPetScreenPacket.send(player, petUuid);
        return 1;
    }

    private static CompletableFuture<Suggestions> suggestNearbyEntityUuids(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return builder.buildFuture();

        Entity crosshair = pickPointedEntity(player, SUGGEST_RADIUS);
        if (crosshair instanceof Player) crosshair = null;

        Vec3 eye = player.getEyePosition(1.0F);
        List<Entity> candidates = player.serverLevel().getEntitiesOfClass(
                Entity.class,
                player.getBoundingBox().inflate(SUGGEST_RADIUS),
                entity -> !entity.isSpectator() && entity.isPickable()
                        && !entity.equals(player) && !(entity instanceof Player));

        String remaining = builder.getRemainingLowerCase();
        for (Entity entity : orderForSuggestion(crosshair, candidates,
                candidate -> candidate.distanceToSqr(eye), SUGGEST_LIMIT)) {
            String uuid = entity.getUUID().toString();
            if (!remaining.isEmpty() && !uuid.startsWith(remaining)) continue;
            builder.suggest(uuid, suggestionTooltip(entity, player, entity == crosshair));
        }
        return builder.buildFuture();
    }

    static <T> List<T> orderForSuggestion(T crosshair, List<T> candidates,
                                          ToDoubleFunction<T> distance, int limit) {
        List<T> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.<T, Boolean>comparing(candidate -> candidate != crosshair)
                .thenComparingDouble(distance));
        if (limit >= 0 && ordered.size() > limit) {
            return new ArrayList<>(ordered.subList(0, limit));
        }
        return ordered;
    }

    private static Component suggestionTooltip(Entity entity, ServerPlayer viewer, boolean crosshair) {
        MutableComponent tooltip = Component.empty();
        if (crosshair) {
            tooltip.append(Component.translatable("trulybestfriends.command.open.suggest.crosshair"))
                    .append(Component.literal(" · "));
        }
        tooltip.append(entity.getDisplayName())
                .append(Component.literal(" · "))
                .append(Component.literal(entityTypeId(entity)))
                .append(Component.literal(" · "))
                .append(Component.translatable("trulybestfriends.command.open.suggest.distance",
                        Math.round(Math.sqrt(entity.distanceToSqr(viewer.position())))));

        UUID owner = trulybestfriends.getCompatOwnerUUID(entity);
        if (owner != null && owner.equals(viewer.getUUID())) {
            tooltip.append(Component.literal(" · "))
                    .append(Component.translatable("trulybestfriends.command.open.suggest.own_pet"));
        }
        return tooltip;
    }

    private static String entityTypeId(Entity entity) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return id != null ? id.toString() : entity.getType().getDescription().getString();
    }

    private static Entity requirePointedEntity(CommandSourceStack source, ServerPlayer player, String noEntityKey) {
        Entity pointed = pickPointedEntity(player);
        if (pointed == null) source.sendFailure(Component.translatable(noEntityKey));
        return pointed;
    }

    private static int addPointedEntityType(CommandSourceStack source, Config.EntityTypeList list)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity pointed = requirePointedEntity(source, player, "trulybestfriends.command.no_entity");
        if (pointed == null) return 0;

        var entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(pointed.getType());
        if (entityTypeId == null) {
            source.sendFailure(Component.translatable("trulybestfriends.command.unknown_entity_type"));
            return 0;
        }

        String id = entityTypeId.toString();
        String listKey = "trulybestfriends.command.list." + list.translationSuffix();
        try {
            if (!Config.addEntityType(list, id)) {
                source.sendFailure(Component.translatable(
                        "trulybestfriends.command.list.already_present", id, Component.translatable(listKey)));
                return 0;
            }
        } catch (RuntimeException e) {
            trulybestfriends.LOGGER.error("Failed to add {} to {}", id, list, e);
            source.sendFailure(Component.translatable("trulybestfriends.command.list.save_failed", id));
            return 0;
        }

        source.sendSuccess(() -> Component.translatable(
                "trulybestfriends.command.list.added", id, Component.translatable(listKey)), true);
        return 1;
    }

    private static int requestClear(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        long now = System.currentTimeMillis();
        pendingClearConfirmations.entrySet().removeIf(entry -> entry.getValue() < now);
        pendingClearConfirmations.put(player.getUUID(), now + CLEAR_CONFIRMATION_TIMEOUT_MS);

        Component confirm = Component.translatable("trulybestfriends.command.clear.confirm")
                .withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withBold(true)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tbf clear confirm"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("trulybestfriends.command.clear.confirm_hover"))));
        source.sendSuccess(() -> Component.translatable(
                "trulybestfriends.command.clear.warning", confirm), false);
        return 1;
    }

    private static int confirmClear(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Long expiresAt = pendingClearConfirmations.remove(player.getUUID());
        if (expiresAt == null || expiresAt < System.currentTimeMillis()) {
            source.sendFailure(Component.translatable("trulybestfriends.command.clear.expired"));
            return 0;
        }

        int cleared = trulybestfriends.clearAllPetData(player);
        if (cleared < 0) {
            source.sendFailure(Component.translatable("trulybestfriends.command.clear.failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "trulybestfriends.command.clear.success", cleared), false);
        return 1;
    }

    private static InteractionResult onEntityInteract(Player player, Level world, InteractionHand hand,
                                                      Entity target, EntityHitResult hitResult) {
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
        // Fabric fires UseEntityCallback for both INTERACT_AT and INTERACT; react only once.
        if (hitResult != null) return InteractionResult.PASS;
        trulybestfriends.invalidateOwnerlessCache(target.getUUID());
        ItemStack heldItem = serverPlayer.getItemInHand(hand);
        var heldItemId = BuiltInRegistries.ITEM.getKey(heldItem.getItem());
        if (heldItemId == null || !heldItemId.toString().equals(Config.manualRegisterItem)) {
            return InteractionResult.PASS;
        }

        CommandSourceStack source = serverPlayer.createCommandSourceStack();
        boolean shouldConsume = Config.consumeManualRegisterItem && !serverPlayer.getAbilities().instabuild;
        if (shouldConsume && heldItem.getCount() < Config.manualRegisterItemConsumeCount) {
            source.sendFailure(Component.translatable(
                    "trulybestfriends.load.not_enough_register_items", Config.manualRegisterItemConsumeCount));
        } else {
            int result = loadPet(source, serverPlayer, target, false);
            if (result > 0 && shouldConsume) {
                heldItem.shrink(Config.manualRegisterItemConsumeCount);
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static int loadPointedPet(CommandSourceStack source, boolean force) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity pointed = requirePointedEntity(source, player, "trulybestfriends.load.no_entity");
        if (pointed == null) return 0;
        if (!force) return loadPet(source, player, pointed, true);
        trulybestfriends.LoadResult result = trulybestfriends.tryForceLoadPet(pointed, player, player.serverLevel());
        return reportLoadResult(source, pointed, result,
                "trulybestfriends.load.master.success",
                "trulybestfriends.load.master.not_living", true);
    }

    private static int loadPet(CommandSourceStack source, ServerPlayer player, Entity pointed,
                               boolean informAdmins) {
        ServerLevel level = player.serverLevel();

        java.util.Optional<trulybestfriends.LoadResult> claimed =
                trulybestfriends.tryClaimOwnerlessPet(player, pointed, level);
        if (claimed.isPresent()) {
            return reportLoadResult(source, pointed, claimed.get(),
                    "trulybestfriends.load.claimed", "trulybestfriends.load.not_a_pet", informAdmins);
        }

        UUID ownerUUID = trulybestfriends.getCompatOwnerUUID(pointed);
        if (ownerUUID != null
                && !ownerUUID.equals(player.getUUID())
                && !source.hasPermission(2)) {
            source.sendFailure(Component.translatable("trulybestfriends.load.no_permission"));
            return 0;
        }

        trulybestfriends.LoadResult result = trulybestfriends.tryLoadPet(pointed, level);
        return reportLoadResult(source, pointed, result,
                "trulybestfriends.load.success", "trulybestfriends.load.not_a_pet", informAdmins);
    }

    private static int reportLoadResult(CommandSourceStack source, Entity entity,
                                        trulybestfriends.LoadResult result, String successKey,
                                        String notPetKey, boolean informAdmins) {
        if (result == trulybestfriends.LoadResult.OK) {
            Component entityName = entity.getDisplayName().copy().withStyle(style -> style.withHoverEvent(
                    new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(entity.getUUID().toString()))));
            source.sendSuccess(() -> Component.translatable(successKey, entityName), informAdmins);
            return 1;
        }

        Component failure = switch (result) {
            case NOT_A_PET -> Component.translatable(notPetKey);
            case UNKNOWN_OWNER -> Component.translatable("trulybestfriends.load.unknown_owner");
            case TYPE_BLACKLISTED -> Component.translatable("trulybestfriends.load.type_blacklisted");
            case LIMIT_REACHED -> Component.translatable("trulybestfriends.load.limit_reached", Config.maxPets);
            case UNBLACKLIST_FAILED -> Component.translatable("trulybestfriends.load.unblacklist_failed");
            case SAVE_FAILED -> Component.translatable("trulybestfriends.load.save_failed");
            case OK -> throw new IllegalStateException("handled above");
        };
        source.sendFailure(failure);
        return 0;
    }

    private static Entity pickPointedEntity(ServerPlayer player) {
        return pickPointedEntity(player, PICK_REACH);
    }

    private static Entity pickPointedEntity(ServerPlayer player, double reach) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 view = player.getLookAngle();
        Vec3 end = eye.add(view.scale(reach));
        AABB box = player.getBoundingBox()
                .expandTowards(view.scale(reach))
                .inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player, eye, end, box,
                e -> !e.isSpectator() && e.isPickable() && !e.equals(player),
                reach * reach);
        return hit == null ? null : hit.getEntity();
    }
}
