package com.custom.pillagerraids;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PillagerEventHandler {
    public static final String TAG_RAID_MEMBER = "pillagerraids_raid_member";
    private static final String TAG_GUN_ID = "pillagerraids_gun_id";
    private static final String TAG_HP_INITIALIZED = "pillagerraids_hp_init";

    private static final UUID PILLAGER_HEALTH_UUID = UUID.fromString("c9d0e1f2-3456-4789-abcd-ef0123456789");
    private static final UUID PILLAGER_FOLLOW_UUID = UUID.fromString("d0e1f2a3-4567-489a-bcde-f01234567890");
    private static final double TARGET_MAX_HEALTH = 36.0D; // 18 сердец

    private static final float AMMO_DROP_CHANCE = 0.03F; // 3%
    private static final float FOOD_DROP_CHANCE = 0.05F; // 5%

    private static final Item[] FOOD_POOL = {
            Items.BREAD,
            Items.COOKED_BEEF,
            Items.COOKED_PORKCHOP,
            Items.COOKED_CHICKEN,
            Items.COOKED_MUTTON,
            Items.COOKED_RABBIT,
            Items.BAKED_POTATO,
            Items.APPLE,
            Items.CARROT,
            Items.GOLDEN_CARROT,
            Items.COOKED_COD,
            Items.COOKED_SALMON,
            Items.COOKIE,
            Items.PUMPKIN_PIE,
            Items.MELON_SLICE,
            Items.SWEET_BERRIES,
            Items.BEETROOT,
            Items.DRIED_KELP
    };

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (!(event.getEntity() instanceof Pillager pillager)) return;

        MobSpawnType type = event.getSpawnType();
        if (type == MobSpawnType.SPAWN_EGG || type == MobSpawnType.COMMAND || type == MobSpawnType.MOB_SUMMONED) {
            return;
        }

        ServerLevel level = event.getLevel().getLevel();
        if (level.dimension().equals(Level.OVERWORLD)) {
            BlockPos pos = pillager.blockPosition();
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
            if (!level.canSeeSky(pos) && pos.getY() < surfaceY - 2) {
                event.setSpawnCancelled(true);
            }
        }
    }

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;

        Entity entity = event.getEntity();
        if (entity instanceof Pillager pillager) {
            setupPillager(pillager);
        } else if (entity instanceof Zombie zombie) {
            setupZombieAggro(zombie);
        }
    }

    private void setupPillager(Pillager pillager) {
        AttributeInstance healthAttr = pillager.getAttribute(Attributes.MAX_HEALTH);
        if (healthAttr != null && healthAttr.getModifier(PILLAGER_HEALTH_UUID) == null) {
            double delta = TARGET_MAX_HEALTH - healthAttr.getBaseValue();
            if (Math.abs(delta) > 0.01D) {
                healthAttr.addPermanentModifier(new AttributeModifier(
                        PILLAGER_HEALTH_UUID,
                        "Pillager 18 Hearts",
                        delta,
                        AttributeModifier.Operation.ADDITION
                ));
            }
        }

        CompoundTag data = pillager.getPersistentData();
        if (!data.getBoolean(TAG_HP_INITIALIZED)) {
            pillager.setHealth((float) TARGET_MAX_HEALTH);
            data.putBoolean(TAG_HP_INITIALIZED, true);
        }

        if (data.getBoolean(TAG_RAID_MEMBER)) {
            AttributeInstance followAttr = pillager.getAttribute(Attributes.FOLLOW_RANGE);
            if (followAttr != null && followAttr.getModifier(PILLAGER_FOLLOW_UUID) == null) {
                followAttr.addPermanentModifier(new AttributeModifier(
                        PILLAGER_FOLLOW_UUID,
                        "Pillager Raid Follow Range",
                        32.0D,
                        AttributeModifier.Operation.ADDITION
                ));
            }
        }

        equipTaczGun(pillager);

        pillager.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        pillager.setDropChance(EquipmentSlot.OFFHAND, 0.0F);

        replaceCrossbowGoalWithGunGoal(pillager);
        addTargetGoalIfAbsent(pillager, Zombie.class, 3);
    }

    private void equipTaczGun(Pillager pillager) {
        if (!TaczCompat.isAvailable()) return;

        ItemStack mainHand = pillager.getMainHandItem();
        CompoundTag data = pillager.getPersistentData();

        if (!TaczCompat.isTaczGun(mainHand)) {
            ItemStack gunStack = ItemStack.EMPTY;
            if (data.contains(TAG_GUN_ID)) {
                ResourceLocation savedId = ResourceLocation.tryParse(data.getString(TAG_GUN_ID));
                if (savedId != null) {
                    gunStack = TaczCompat.createGunById(savedId);
                }
            }
            if (gunStack.isEmpty()) {
                gunStack = TaczCompat.createRandomGun(pillager.getRandom());
            }
            if (!gunStack.isEmpty()) {
                pillager.setItemSlot(EquipmentSlot.MAINHAND, gunStack);
                ResourceLocation gunId = TaczCompat.getGunId(gunStack);
                if (gunId != null) {
                    data.putString(TAG_GUN_ID, gunId.toString());
                }
            }
        } else {
            ResourceLocation gunId = TaczCompat.getGunId(mainHand);
            if (gunId != null && !data.contains(TAG_GUN_ID)) {
                data.putString(TAG_GUN_ID, gunId.toString());
            }
        }

        if (TaczCompat.isTaczGun(pillager.getMainHandItem())) {
            TaczCompat.initAndDraw(pillager);
        }
    }

    private void replaceCrossbowGoalWithGunGoal(Pillager pillager) {
        List<WrappedGoal> toRemove = new ArrayList<>();
        boolean hasGunGoal = false;

        for (WrappedGoal wrapped : pillager.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof RangedCrossbowAttackGoal) {
                toRemove.add(wrapped);
            } else if (wrapped.getGoal() instanceof PillagerGunAttackGoal) {
                hasGunGoal = true;
            }
        }
        for (WrappedGoal wrapped : toRemove) {
            pillager.goalSelector.removeGoal(wrapped.getGoal());
        }
        if (!hasGunGoal) {
            pillager.goalSelector.addGoal(3, new PillagerGunAttackGoal(pillager, 1.05D, 28.0F));
        }
    }

    private void setupZombieAggro(Zombie zombie) {
        addTargetGoalIfAbsent(zombie, Pillager.class, 3);
    }

    private <T extends LivingEntity> void addTargetGoalIfAbsent(Mob mob, Class<T> targetClass, int priority) {
        for (WrappedGoal wrapped : mob.targetSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof PillagerCustomTargetGoal<?> custom
                    && custom.getTargetClass() == targetClass) {
                return;
            }
        }
        mob.targetSelector.addGoal(priority, new PillagerCustomTargetGoal<>(mob, targetClass));
    }

    @SubscribeEvent
    public void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof Pillager && event.getSource().getEntity() instanceof Pillager) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Pillager pillager)) return;
        if (!(pillager.level() instanceof ServerLevel serverLevel)) return;

        Entity attacker = event.getSource().getEntity();
        Entity direct = event.getSource().getDirectEntity();
        boolean killedByZombie = (attacker instanceof Zombie) || (direct instanceof Zombie);
        if (!killedByZombie) return;

        Zombie newZombie = EntityType.ZOMBIE.create(serverLevel);
        if (newZombie == null) return;

        newZombie.moveTo(pillager.getX(), pillager.getY(), pillager.getZ(), pillager.getYRot(), pillager.getXRot());
        newZombie.finalizeSpawn(
                serverLevel,
                serverLevel.getCurrentDifficultyAt(pillager.blockPosition()),
                MobSpawnType.CONVERSION,
                null,
                null
        );
        serverLevel.addFreshEntity(newZombie);
    }

    @SubscribeEvent
    public void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Pillager pillager)) return;
        if (pillager.level().isClientSide()) return;

        event.getDrops().removeIf(itemEntity -> {
            ItemStack stack = itemEntity.getItem();
            return TaczCompat.isTaczGun(stack) || stack.getItem() instanceof CrossbowItem;
        });

        RandomSource random = pillager.getRandom();

        if (random.nextFloat() < AMMO_DROP_CHANCE) {
            ResourceLocation gunId = TaczCompat.getGunId(pillager.getMainHandItem());
            if (gunId == null && pillager.getPersistentData().contains(TAG_GUN_ID)) {
                gunId = ResourceLocation.tryParse(pillager.getPersistentData().getString(TAG_GUN_ID));
            }
            if (gunId != null) {
                int ammoCount = 1 + random.nextInt(3);
                ItemStack ammoStack = TaczCompat.createAmmoForGun(gunId, ammoCount);
                if (!ammoStack.isEmpty()) {
                    event.getDrops().add(new ItemEntity(
                            pillager.level(),
                            pillager.getX(), pillager.getY(), pillager.getZ(),
                            ammoStack
                    ));
                }
            }
        }

        if (random.nextFloat() < FOOD_DROP_CHANCE) {
            Item food = FOOD_POOL[random.nextInt(FOOD_POOL.length)];
            event.getDrops().add(new ItemEntity(
                    pillager.level(),
                    pillager.getX(), pillager.getY(), pillager.getZ(),
                    new ItemStack(food, 1)
            ));
        }
    }

    private static class PillagerCustomTargetGoal<T extends LivingEntity>
            extends NearestAttackableTargetGoal<T> {
        private final Class<T> targetClass;

        public PillagerCustomTargetGoal(Mob mob, Class<T> targetClass) {
            super(mob, targetClass, true);
            this.targetClass = targetClass;
        }

        public Class<T> getTargetClass() {
            return this.targetClass;
        }
    }
}
