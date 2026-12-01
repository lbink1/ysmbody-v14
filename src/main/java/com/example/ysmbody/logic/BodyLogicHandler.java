package com.example.ysmbody.logic;

import com.example.ysmbody.YsmBodyMod;
import com.example.ysmbody.data.BodyContents;
import com.example.ysmbody.data.PlayerBodyAttachment;
import com.example.ysmbody.data.ShopSavedData;
import com.example.ysmbody.entity.BodyEntity;
import com.example.ysmbody.item.MysticTotemItem;
import com.example.ysmbody.network.OpenArmorStandPosePayload;
import com.example.ysmbody.network.SyncArmorStandPayload;
import com.example.ysmbody.network.SyncBodyStatePayload;
import com.example.ysmbody.network.SyncShopStatePayload;
import com.example.ysmbody.network.UpdateArmorStandPosePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = YsmBodyMod.MODID)
public class BodyLogicHandler {
    private static final ResourceLocation SLIME_SCALE_ID = ResourceLocation.fromNamespaceAndPath(YsmBodyMod.MODID, "slime_scale");

    public static boolean hasBindingCurse(Player player) {
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (!att.hasBody()) return false;
        BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
        return contents != null && contents.bindingCursed();
    }

    public static boolean hasEquippedVibratorEgg(Player player) {
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (!att.hasBody()) return false;
        BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
        return contents != null && !contents.specialSlot().isEmpty() && contents.specialSlot().is(YsmBodyMod.VIBRATOR_EGG.get());
    }

    public static void playEnterBodySlimeSound(ServerPlayer player) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.SLIME_ATTACK, SoundSource.PLAYERS, 1.0F, 1.35F);
        player.level().playSound(null, player.blockPosition(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 0.85F, 1.45F);
    }

    public static void playDetachBodySlimeSound(ServerPlayer player) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.1F, 0.72F);
        player.level().playSound(null, player.blockPosition(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.PLAYERS, 0.9F, 0.85F);
    }

    @SubscribeEvent
    public static void onRegisterBrewing(RegisterBrewingRecipesEvent event) {
        // Awkward Potion + Slime Ball -> 3 bottles of Personality Excretion Potion
        event.getBuilder().addMix(Potions.AWKWARD, Items.SLIME_BALL, YsmBodyMod.PERSONALITY_EXCRETION_POTION);
    }

    @SubscribeEvent
    public static void onExcretionEffectAdded(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && inst.getEffect().equals(YsmBodyMod.EXCRETION_EFFECT)) {
            if (hasBindingCurse(player)) {
                player.sendSystemMessage(Component.translatable("message.ysmbody.excretion_cursed_ineffective").withStyle(ChatFormatting.DARK_PURPLE));
            }
        }
    }

    @SubscribeEvent
    public static void onFinishUseItem(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().is(Items.MILK_BUCKET)) {
            if (hasEquippedVibratorEgg(player)) {
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, true, false, true));
            }
        }
    }

    @SubscribeEvent
    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getEffect().equals(MobEffects.MOVEMENT_SLOWDOWN)) {
            if (hasEquippedVibratorEgg(player)) {
                player.server.execute(() -> {
                    if (hasEquippedVibratorEgg(player)) {
                        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, true, false, true));
                    }
                });
            }
        }
    }

    public static void enterBody(ServerPlayer player, ItemStack bodyStack) {
        if (bodyStack == null || bodyStack.isEmpty()) return;
        if (player.hasEffect(YsmBodyMod.BLOCKAGE_EFFECT)) {
            player.displayClientMessage(Component.translatable("message.ysmbody.blocked_enter").withStyle(ChatFormatting.RED), true);
            return;
        }
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (att.hasBody()) return;

        ItemStack bodySingle = bodyStack.copyWithCount(1);
        BodyContents contents = bodySingle.get(YsmBodyMod.BODY_CONTENTS.get());
        if (contents == null) {
            contents = BodyContents.createFresh("default", "-", "默认模型", player.getGameProfile().getName());
            bodySingle.set(YsmBodyMod.BODY_CONTENTS.get(), contents);
        }

        loadBodySlotsIntoPlayer(player, contents);
        att.setEquippedBody(bodySingle);
        applyBodyVisuals(player, contents);
        syncPlayerState(player);
        player.inventoryMenu.broadcastChanges();
        playEnterBodySlimeSound(player);
    }

    public static boolean detachBodyToWorldEntity(ServerPlayer player, Vec3 spawnPos) {
        return detachBodyInternal(player, spawnPos, false);
    }

    public static boolean forceExcreteBodyToWorldEntity(ServerPlayer player, Vec3 spawnPos) {
        return detachBodyInternal(player, spawnPos, false);
    }

    private static boolean detachBodyInternal(ServerPlayer player, Vec3 spawnPos, boolean ignoreCurse) {
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        ItemStack bodyStack = att.getEquippedBody();
        if (bodyStack.isEmpty()) return false;

        BodyContents contents = bodyStack.get(YsmBodyMod.BODY_CONTENTS.get());
        if (!ignoreCurse && contents != null && contents.bindingCursed()) {
            return false;
        }

        att.setEquippedBody(ItemStack.EMPTY);
        att.setClimaxCooldownTicks(-1);

        if (contents == null) {
            contents = BodyContents.createFresh("default", "-", "默认模型", player.getGameProfile().getName());
        }

        Inventory inv = player.getInventory();
        List<ItemStack> savedSlots = new ArrayList<>(BodyContents.STORED_SIZE);
        for (int i = 0; i < 27; i++) {
            savedSlots.add(inv.getItem(9 + i).copy());
            inv.setItem(9 + i, ItemStack.EMPTY);
        }
        for (int i = 0; i < 4; i++) {
            savedSlots.add(inv.armor.get(i).copy());
            inv.armor.set(i, ItemStack.EMPTY);
        }
        // Slime can equip items in offhand, so leave player's offhand intact and store empty placeholder in slot 31
        savedSlots.add(ItemStack.EMPTY);

        // Preserve the body's special accessory slot item on the detached BodyStack
        ItemStack packedBody = bodyStack.copyWithCount(1);
        packedBody.set(YsmBodyMod.BODY_CONTENTS.get(), contents.withStoredSlots(savedSlots));

        applySlimeVisuals(player);
        syncPlayerState(player);
        player.inventoryMenu.broadcastChanges();
        playDetachBodySlimeSound(player);

        ServerLevel level = player.serverLevel();
        BodyEntity entity = new BodyEntity(YsmBodyMod.BODY_ENTITY.get(), level);
        entity.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0F);
        entity.setBodyStack(packedBody);
        entity.setOwnerUUID(player.getUUID());
        level.addFreshEntity(entity);
        return true;
    }

    private static void loadBodySlotsIntoPlayer(ServerPlayer player, BodyContents contents) {
        Inventory inv = player.getInventory();
        List<ItemStack> stored = contents.storedSlots();
        for (int i = 0; i < 27; i++) {
            inv.setItem(9 + i, i < stored.size() ? stored.get(i).copy() : ItemStack.EMPTY);
        }
        for (int i = 0; i < 4; i++) {
            int idx = 27 + i;
            inv.armor.set(i, idx < stored.size() ? stored.get(idx).copy() : ItemStack.EMPTY);
        }
        ItemStack savedOffhand = 31 < stored.size() ? stored.get(31).copy() : ItemStack.EMPTY;
        if (!savedOffhand.isEmpty()) {
            if (inv.offhand.get(0).isEmpty()) {
                inv.offhand.set(0, savedOffhand);
            } else {
                inv.placeItemBackInInventory(savedOffhand);
            }
        }
    }

    public static void applyBodyVisuals(ServerPlayer player, BodyContents contents) {
        AttributeInstance scaleAttr = player.getAttribute(Attributes.SCALE);
        if (scaleAttr != null) {
            scaleAttr.removeModifier(SLIME_SCALE_ID);
        }
        player.refreshDisplayName();
        player.refreshTabListName();
        YsmBridge.applyModelToPlayer(player, contents.modelId(), contents.textureId());
    }

    public static void applySlimeVisuals(ServerPlayer player) {
        AttributeInstance scaleAttr = player.getAttribute(Attributes.SCALE);
        if (scaleAttr != null && !scaleAttr.hasModifier(SLIME_SCALE_ID)) {
            scaleAttr.addTransientModifier(new AttributeModifier(SLIME_SCALE_ID, -0.62, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        player.refreshDisplayName();
        player.refreshTabListName();
    }

    public static void syncPlayerState(ServerPlayer player) {
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                player,
                new SyncBodyStatePayload(player.getId(), att.getEquippedBody())
        );
    }

    public static void syncShopState(ServerPlayer player) {
        ShopSavedData shop = ShopSavedData.get(player.serverLevel());
        PacketDistributor.sendToPlayer(player, new SyncShopStatePayload(
                shop.getPriceForPlayer(player.getUUID()),
                !shop.hasClaimedFree(player.getUUID()),
                shop.getPurchasedOwners()
        ));
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        ServerLevel srvLevel = player.serverLevel();

        // Handle Personality Excretion Potion countdown (5s Blindness + Nausea -> eject uncursed body + 15s Blockage buff)
        MobEffectInstance excretionInst = player.getEffect(YsmBodyMod.EXCRETION_EFFECT);
        if (excretionInst != null) {
            att.setExcretionActive(true);
            att.setExcretionLastDuration(excretionInst.getDuration());
        } else if (att.isExcretionActive()) {
            boolean completedNaturally = att.getExcretionLastDuration() <= 2;
            att.setExcretionActive(false);
            att.setExcretionLastDuration(0);
            if (completedNaturally && att.hasBody() && !hasBindingCurse(player)) {
                if (detachBodyToWorldEntity(player, player.position())) {
                    player.addEffect(new MobEffectInstance(YsmBodyMod.BLOCKAGE_EFFECT, 300, 0));
                }
            }
        }

        // Handle Climax effect particles & stronger crotch water drip + louder/more frequent drip sound
        boolean isClimaxing = player.hasEffect(YsmBodyMod.CLIMAX_EFFECT);
        if (isClimaxing) {
            double crotchY = player.getY() + (player.isShiftKeyDown() ? 0.56 : 0.72);
            // FALLING_DRIPSTONE_WATER falls immediately without hovering in midair
            srvLevel.sendParticles(
                    ParticleTypes.FALLING_DRIPSTONE_WATER,
                    player.getX(), crotchY, player.getZ(),
                    4, 0.14, 0.02, 0.14, 0.0
            );
            if (player.tickCount % 7 == 0) {
                srvLevel.playSound(
                        null,
                        player.getX(), crotchY, player.getZ(),
                        SoundEvents.POINTED_DRIPSTONE_DRIP_WATER,
                        SoundSource.PLAYERS,
                        0.75F,
                        0.95F + srvLevel.random.nextFloat() * 0.25F
                );
            }
            if (player.tickCount % 3 == 0) {
                srvLevel.sendParticles(
                        ParticleTypes.HEART,
                        player.getX(), player.getY() + player.getBbHeight() + 0.35, player.getZ(),
                        2, 0.28, 0.18, 0.28, 0.02
                );
            }
        }

        // Handle Vibrator Egg equipped in current body's special accessory slot
        if (hasEquippedVibratorEgg(player)) {
            // Permanent Slowness II (amplifier = 1), cannot be cleared by milk
            MobEffectInstance slow = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            if (slow == null || slow.getAmplifier() < 1 || slow.getDuration() <= 10) {
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, true, false, true));
            }

            double crotchY = player.getY() + (player.isShiftKeyDown() ? 0.56 : 0.72);

            // Req 2 & 4: Very subtle, uniform low hum for nearby players within 3.5 blocks (wearer plays centered local ambience on client)
            if (player.tickCount % 18 == 0) {
                float buzzVol = 0.04F;
                float buzzPitch = 0.45F;
                for (ServerPlayer listener : srvLevel.players()) {
                    if (listener != player && listener.distanceToSqr(player) <= 12.25) {
                        listener.playNotifySound(SoundEvents.BEE_LOOP, SoundSource.PLAYERS, buzzVol, buzzPitch);
                    }
                }
            }

            // Req 3: Normal crotch drip particle using FALLING_DRIPSTONE_WATER so drops fall immediately without hovering
            if (!isClimaxing) {
                if (player.tickCount % 10 == 0) {
                    srvLevel.sendParticles(
                            ParticleTypes.FALLING_DRIPSTONE_WATER,
                            player.getX(), crotchY, player.getZ(),
                            1, 0.05, 0.01, 0.05, 0.0
                    );
                }
                if (player.tickCount % 28 == 0) {
                    srvLevel.playSound(
                            null,
                            player.getX(), crotchY, player.getZ(),
                            SoundEvents.POINTED_DRIPSTONE_DRIP_WATER,
                            SoundSource.PLAYERS,
                            0.32F,
                            1.05F + srvLevel.random.nextFloat() * 0.2F
                    );
                }
            }

            // Random 0.5 - 3 minutes (600 - 3600 ticks) interval to trigger 10s (200 ticks) Climax buff
            int cd = att.getClimaxCooldownTicks();
            if (cd < 0) {
                att.setClimaxCooldownTicks(600 + srvLevel.random.nextInt(3001));
            } else if (cd == 0) {
                player.addEffect(new MobEffectInstance(YsmBodyMod.CLIMAX_EFFECT, 200, 0, false, true, true));
                att.setClimaxCooldownTicks(600 + srvLevel.random.nextInt(3001));
            } else {
                att.setClimaxCooldownTicks(cd - 1);
            }
        } else {
            if (att.getClimaxCooldownTicks() != -1) {
                att.setClimaxCooldownTicks(-1);
                // Req 5: Immediately stop buzzing sound upon unequipping the Vibrator Egg
                ClientboundStopSoundPacket stopPacket = new ClientboundStopSoundPacket(
                        SoundEvents.BEE_LOOP.getLocation(),
                        SoundSource.PLAYERS
                );
                for (ServerPlayer listener : srvLevel.players()) {
                    if (listener == player || listener.distanceToSqr(player) <= 25.0) {
                        listener.connection.send(stopPacket);
                    }
                }
            }
        }

        if (player.onGround() && player.getY() > player.level().getMinBuildHeight() + 2) {
            BlockPos below = player.blockPosition().below();
            if (!player.level().getBlockState(below).isAir()) {
                att.updateSafePos(player.blockPosition(), player.level().dimension().location().toString());
            }
        }

        if (att.hasBody()) {
            BodyContents worn = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
            if (worn != null) {
                String srvModel = YsmBridge.getServerPlayerYsmModelId(player);
                String srvTex = YsmBridge.getServerPlayerYsmTextureId(player);
                String expectedTex = YsmBridge.normalizeTextureId(worn.textureId());
                if ((!srvModel.isEmpty() && !srvModel.equals(worn.modelId()))
                        || (!expectedTex.isEmpty() && !expectedTex.equals(srvTex))) {
                    YsmBridge.applyModelToPlayer(player, worn.modelId(), worn.textureId());
                }
            }
        } else {
            String srvModel = YsmBridge.getServerPlayerYsmModelId(player);
            if (!srvModel.isEmpty() && !"default".equals(srvModel)) {
                YsmBridge.applyModelToPlayer(player, "default", "-");
            }
            applySlimeVisuals(player);
            Inventory inv = player.getInventory();
            boolean ejectedAny = false;
            for (int i = 9; i < 36; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty()) {
                    inv.setItem(i, ItemStack.EMPTY);
                    player.drop(s, false);
                    ejectedAny = true;
                }
            }
            for (int i = 0; i < 4; i++) {
                ItemStack s = inv.armor.get(i);
                if (!s.isEmpty()) {
                    inv.armor.set(i, ItemStack.EMPTY);
                    player.drop(s, false);
                    ejectedAny = true;
                }
            }
            // Slime form is allowed to equip items in the offhand slot (slot 40)
            if (ejectedAny) {
                player.displayClientMessage(Component.translatable("message.ysmbody.slime_no_bag").withStyle(ChatFormatting.RED), true);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
            if (att.hasBody()) {
                BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
                if (contents != null) applyBodyVisuals(player, contents);
            } else {
                applySlimeVisuals(player);
            }
            syncPlayerState(player);
            syncShopState(player);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            PlayerBodyAttachment att = target.getData(YsmBodyMod.PLAYER_BODY);
            PacketDistributor.sendToPlayer(
                    viewer,
                    new SyncBodyStatePayload(target.getId(), att.getEquippedBody())
            );
        }
    }

    @SubscribeEvent
    public static void onNameFormat(PlayerEvent.NameFormat event) {
        Player player = event.getEntity();
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (att.hasBody()) {
            BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
            if (contents != null) {
                event.setDisplayname(Component.literal(contents.getEffectiveOverheadName()));
                return;
            }
        }
        event.setDisplayname(Component.literal(player.getGameProfile().getName()));
    }

    @SubscribeEvent
    public static void onTabListNameFormat(PlayerEvent.TabListNameFormat event) {
        Player player = event.getEntity();
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (att.hasBody()) {
            BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
            if (contents != null) {
                event.setDisplayName(Component.literal(contents.getEffectiveOverheadName()));
                return;
            }
        }
        event.setDisplayName(Component.literal(player.getGameProfile().getName()));
    }

    @SubscribeEvent
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack left = event.getLeft();
        if (left.is(YsmBodyMod.BODY_SHELL.get()) && event.getRight().isEmpty()) {
            String newName = event.getName();
            BodyContents contents = left.get(YsmBodyMod.BODY_CONTENTS.get());
            if (contents != null && newName != null && !newName.isBlank()) {
                ItemStack out = left.copy();
                BodyContents updated = contents.withCustomName(newName);
                out.set(YsmBodyMod.BODY_CONTENTS.get(), updated);
                out.set(DataComponents.CUSTOM_NAME, Component.literal(newName).withStyle(ChatFormatting.AQUA));
                event.setOutput(out);
                event.setCost(1);
                event.setMaterialCost(0);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractArmorStandSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getTarget() instanceof ArmorStand stand)) return;
        if (event.getLevel().isClientSide) return;
        if (handleArmorStandServer(event.getEntity(), stand, event.getHand())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractArmorStandGeneral(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof ArmorStand stand)) return;
        if (event.getLevel().isClientSide) return;
        if (handleArmorStandServer(event.getEntity(), stand, event.getHand())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    private static boolean handleArmorStandServer(Player player, ArmorStand stand, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) return false;
        ItemStack held = serverPlayer.getItemInHand(hand);
        boolean hasStoredBody = stand.getPersistentData().contains("YsmBodyItem");

        // Block offhand from ever placing armor/items onto an ArmorStand that holds a body
        if (hand != InteractionHand.MAIN_HAND) {
            return hasStoredBody;
        }

        PlayerBodyAttachment att = serverPlayer.getData(YsmBodyMod.PLAYER_BODY);

        if (held.is(YsmBodyMod.BODY_SHELL.get())) {
            ItemStack existing = hasStoredBody
                    ? ItemStack.parseOptional(serverPlayer.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"))
                    : ItemStack.EMPTY;

            ItemStack toPlace = held.copyWithCount(1);
            stand.getPersistentData().put("YsmBodyItem", toPlace.save(serverPlayer.registryAccess()));
            stand.getPersistentData().putString("YsmStandAnim", "idle");
            stand.getPersistentData().putInt("YsmStandFrame", 0);
            stand.setCustomName(null);
            stand.setCustomNameVisible(false);
            stand.setShowArms(true);

            if (!serverPlayer.getAbilities().instabuild) {
                held.shrink(1);
            }
            if (!existing.isEmpty()) {
                serverPlayer.getInventory().placeItemBackInInventory(existing);
            }
            syncArmorStandToClients(stand, toPlace, "idle", 0);
            serverPlayer.level().playSound(null, stand.blockPosition(), SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
            return true;
        } else if (hasStoredBody) {
            // Whenever the ArmorStand has a body, NEVER allow vanilla equipment/item placement onto the stand!
            if (!att.hasBody()) {
                if (serverPlayer.hasEffect(YsmBodyMod.BLOCKAGE_EFFECT)) {
                    serverPlayer.displayClientMessage(Component.translatable("message.ysmbody.blocked_enter").withStyle(ChatFormatting.RED), true);
                    return true;
                }
                ItemStack body = ItemStack.parseOptional(serverPlayer.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"));
                stand.getPersistentData().remove("YsmBodyItem");
                stand.getPersistentData().remove("YsmStandAnim");
                stand.getPersistentData().remove("YsmStandFrame");
                stand.setCustomName(null);
                stand.setCustomNameVisible(false);
                syncArmorStandToClients(stand, ItemStack.EMPTY, "idle", 0);
                if (!body.isEmpty()) {
                    enterBody(serverPlayer, body);
                }
                return true;
            } else if (serverPlayer.isShiftKeyDown()) {
                // Req 6: Sneak + right-click retrieves the body from the ArmorStand into player's inventory
                ItemStack body = ItemStack.parseOptional(serverPlayer.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"));
                stand.getPersistentData().remove("YsmBodyItem");
                stand.getPersistentData().remove("YsmStandAnim");
                stand.getPersistentData().remove("YsmStandFrame");
                stand.setCustomName(null);
                stand.setCustomNameVisible(false);
                syncArmorStandToClients(stand, ItemStack.EMPTY, "idle", 0);
                if (!body.isEmpty()) {
                    serverPlayer.getInventory().placeItemBackInInventory(body);
                }
                serverPlayer.level().playSound(null, stand.blockPosition(), SoundEvents.ARMOR_STAND_HIT, SoundSource.BLOCKS, 1.0F, 1.2F);
                return true;
            } else {
                // Req 6: Normal right-click ONLY triggers Mystic Totem if held in offhand; otherwise no action (and blocks vanilla armor placement)
                ItemStack offhand = serverPlayer.getOffhandItem();
                if (offhand.getItem() instanceof MysticTotemItem) {
                    ItemStack body = ItemStack.parseOptional(serverPlayer.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"));
                    ItemStack updated = MysticTotemItem.tryToggleCurseOnBodyStack(serverPlayer, offhand, body, stand.blockPosition());
                    if (updated != null) {
                        stand.getPersistentData().put("YsmBodyItem", updated.save(serverPlayer.registryAccess()));
                        String anim = stand.getPersistentData().getString("YsmStandAnim");
                        if (anim.isEmpty()) anim = "idle";
                        int frame = stand.getPersistentData().getInt("YsmStandFrame");
                        syncArmorStandToClients(stand, updated, anim, frame);
                    }
                }
                return true;
            }
        }
        return false;
    }

    public static void handleArmorStandPoseUpdate(ServerPlayer player, UpdateArmorStandPosePayload payload) {
        if (!(player.level() instanceof ServerLevel level)) return;
        Entity target = level.getEntity(payload.entityId());
        if (!(target instanceof ArmorStand stand)) return;
        if (!stand.getPersistentData().contains("YsmBodyItem")) return;

        ItemStack body = ItemStack.parseOptional(player.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"));
        if (payload.retrieve()) {
            stand.getPersistentData().remove("YsmBodyItem");
            stand.getPersistentData().remove("YsmStandAnim");
            stand.getPersistentData().remove("YsmStandFrame");
            stand.setCustomName(null);
            stand.setCustomNameVisible(false);
            syncArmorStandToClients(stand, ItemStack.EMPTY, "idle", 0);
            if (!body.isEmpty()) {
                player.getInventory().placeItemBackInInventory(body);
            }
            level.playSound(null, stand.blockPosition(), SoundEvents.ARMOR_STAND_HIT, SoundSource.BLOCKS, 1.0F, 1.2F);
        } else {
            String anim = (payload.animName() == null || payload.animName().isBlank()) ? "idle" : payload.animName();
            int frame = Math.max(0, Math.min(200, payload.frameTick()));
            stand.getPersistentData().putString("YsmStandAnim", anim);
            stand.getPersistentData().putInt("YsmStandFrame", frame);
            stand.setYRot(payload.yaw());
            stand.setYBodyRot(payload.yaw());
            stand.setYHeadRot(payload.yaw());
            syncArmorStandToClients(stand, body, anim, frame);
            level.playSound(null, stand.blockPosition(), SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.7F, 1.25F);
        }
    }

    public static void syncArmorStandToClients(ArmorStand stand, ItemStack bodyStack, String animName, int frameTick) {
        PacketDistributor.sendToPlayersTrackingEntity(
                stand,
                new SyncArmorStandPayload(stand.getId(), bodyStack, animName, frameTick)
        );
    }

    @SubscribeEvent
    public static void onTrackArmorStand(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ArmorStand stand && event.getEntity() instanceof ServerPlayer viewer) {
            if (stand.getPersistentData().contains("YsmBodyItem")) {
                ItemStack body = ItemStack.parseOptional(stand.registryAccess(), stand.getPersistentData().getCompound("YsmBodyItem"));
                String anim = stand.getPersistentData().getString("YsmStandAnim");
                if (anim.isEmpty()) anim = "idle";
                int frame = stand.getPersistentData().getInt("YsmStandFrame");
                PacketDistributor.sendToPlayer(viewer, new SyncArmorStandPayload(stand.getId(), body, anim, frame));
            }
        }
    }

    @SubscribeEvent
    public static void onArmorStandRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand)) return;
        if (stand.level().isClientSide || !(stand.level() instanceof ServerLevel serverLevel)) return;

        Entity.RemovalReason reason = stand.getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) return;

        if (stand.getPersistentData().contains("YsmBodyItem")) {
            ItemStack body = ItemStack.parseOptional(
                    stand.registryAccess(),
                    stand.getPersistentData().getCompound("YsmBodyItem")
            );
            stand.getPersistentData().remove("YsmBodyItem");
            stand.getPersistentData().remove("YsmStandAnim");
            stand.getPersistentData().remove("YsmStandFrame");

            if (!body.isEmpty()) {
                syncArmorStandToClients(stand, ItemStack.EMPTY, "idle", 0);

                BodyEntity bodyEntity = new BodyEntity(YsmBodyMod.BODY_ENTITY.get(), serverLevel);
                bodyEntity.moveTo(stand.getX(), stand.getY(), stand.getZ(), stand.getYRot(), 0.0F);
                bodyEntity.setBodyStack(body.copyWithCount(1));
                serverLevel.addFreshEntity(bodyEntity);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
        if (!att.hasBody()) return;

        // If cursed, keep body attached and schedule message 1 tick later so it appears strictly AFTER the vanilla death message!
        if (hasBindingCurse(player)) {
            player.server.execute(() -> {
                if (player.isAlive() || player.isDeadOrDying()) {
                    player.sendSystemMessage(Component.literal("有股力量让我无法离开这具身体").withStyle(ChatFormatting.DARK_PURPLE));
                }
            });
            return;
        }

        ServerLevel level = player.serverLevel();
        Vec3 spawnPos = player.position();
        boolean inVoid = event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || player.getY() < level.getMinBuildHeight();

        if (inVoid) {
            BlockPos safe = att.getLastSafePos();
            if (safe.equals(BlockPos.ZERO)) {
                safe = level.getSharedSpawnPos();
            }
            spawnPos = Vec3.atBottomCenterOf(safe.above());
            player.sendSystemMessage(Component.translatable(
                    "message.ysmbody.void_recovered",
                    safe.getX(), safe.getY() + 1, safe.getZ()
            ).withStyle(ChatFormatting.GOLD));
        } else {
            player.sendSystemMessage(Component.translatable(
                    "message.ysmbody.death_dropped",
                    (int) spawnPos.x, (int) spawnPos.y, (int) spawnPos.z
            ).withStyle(ChatFormatting.YELLOW));
        }

        detachBodyToWorldEntity(player, spawnPos);
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer newPlayer)) return;
        if (!(event.getOriginal() instanceof ServerPlayer oldPlayer)) return;

        PlayerBodyAttachment oldAtt = oldPlayer.getData(YsmBodyMod.PLAYER_BODY);
        PlayerBodyAttachment newAtt = newPlayer.getData(YsmBodyMod.PLAYER_BODY);
        newAtt.updateSafePos(oldAtt.getLastSafePos(), oldAtt.getLastSafeDim());

        if (event.isWasDeath() && oldAtt.hasBody() && hasBindingCurse(oldPlayer)) {
            newAtt.setEquippedBody(oldAtt.getEquippedBody().copy());
            BodyContents contents = newAtt.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
            if (contents != null) {
                loadBodySlotsIntoPlayer(newPlayer, contents);
                applyBodyVisuals(newPlayer, contents);
            }
        } else {
            newAtt.setEquippedBody(ItemStack.EMPTY);
            applySlimeVisuals(newPlayer);
        }
        syncPlayerState(newPlayer);
        syncShopState(newPlayer);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerBodyAttachment att = player.getData(YsmBodyMod.PLAYER_BODY);
            if (att.hasBody()) {
                BodyContents contents = att.getEquippedBody().get(YsmBodyMod.BODY_CONTENTS.get());
                if (contents != null) {
                    applyBodyVisuals(player, contents);
                }
            } else {
                applySlimeVisuals(player);
            }
            syncPlayerState(player);
            syncShopState(player);
        }
    }
}
