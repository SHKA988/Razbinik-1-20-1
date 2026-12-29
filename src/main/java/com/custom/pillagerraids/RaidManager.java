package com.custom.pillagerraids;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class RaidManager {
    private static final long TICKS_PER_DAY = 24000L;
    private static final long RAID_INTERVAL_DAYS = 7L;

    private static final String[] WARN_2_DAYS_MESSAGES = {
            "В лесу кто-то есть...",
            "Где-то вдалеке слышен хруст веток и чужие голоса...",
            "Среди деревьев мелькнули вооружённые силуэты..."
    };

    private static final String[] WARN_1_DAY_MESSAGES = {
            "Где-то слышно выстрелы...",
            "Неподалёку прозвучала короткая очередь из оружия...",
            "Вдалеке слышны выстрелы и щелчки затворов..."
    };

    private static final String[] RAID_START_MESSAGES = {
            "Разбойники вышли на охоту! Осторожно, слышны выстрелы совсем рядом!",
            "Отряд вооружённых разбойников приближается к вам!"
    };

    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel level)) return;
        if (!level.dimension().equals(Level.OVERWORLD)) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        if (level.getGameTime() % 20L != 0L) return;

        List<ServerPlayer> activePlayers = getActivePlayers(level);
        if (activePlayers.isEmpty()) return;

        long day = level.getDayTime() / TICKS_PER_DAY;
        long cycle = day / RAID_INTERVAL_DAYS;
        int dayInCycle = (int) (day % RAID_INTERVAL_DAYS);

        RaidSavedData data = RaidSavedData.get(level);
        RandomSource random = level.getRandom();

        if (dayInCycle == 5 && data.getLastWarn2Cycle() < cycle) {
            data.setLastWarn2Cycle(cycle);
            String msg = WARN_2_DAYS_MESSAGES[random.nextInt(WARN_2_DAYS_MESSAGES.length)];
            broadcastOverworld(activePlayers, Component.literal(msg).withStyle(ChatFormatting.YELLOW));
        }

        if (dayInCycle == 6 && data.getLastWarn1Cycle() < cycle) {
            data.setLastWarn1Cycle(cycle);
            String msg = WARN_1_DAY_MESSAGES[random.nextInt(WARN_1_DAY_MESSAGES.length)];
            broadcastOverworld(activePlayers, Component.literal(msg).withStyle(ChatFormatting.GOLD));
        }

        if (cycle > 0 && data.getLastRaidCycle() < cycle) {
            data.setLastRaidCycle(cycle);
            triggerRaidForPlayers(level, activePlayers);
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("pillagerraid")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("trigger").executes(ctx -> {
                            ServerLevel overworld = ctx.getSource().getServer().overworld();
                            List<ServerPlayer> players = getActivePlayers(overworld);
                            if (players.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("В обычном мире нет активных игроков."));
                                return 0;
                            }
                            int spawned = triggerRaidForPlayers(overworld, players);
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("Рейд разбойников запущен! Заспавнено: " + spawned),
                                    true
                            );
                            return spawned;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerLevel overworld = ctx.getSource().getServer().overworld();
                            long day = overworld.getDayTime() / TICKS_PER_DAY;
                            long nextRaidDay = ((day / RAID_INTERVAL_DAYS) + 1L) * RAID_INTERVAL_DAYS;
                            long remaining = nextRaidDay - day;
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("Текущий день: " + day + ". До следующей атаки разбойников: " + remaining + " дн."),
                                    false
                            );
                            return 1;
                        }))
        );
    }

    private List<ServerPlayer> getActivePlayers(ServerLevel level) {
        List<ServerPlayer> result = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.isAlive()) {
                result.add(player);
            }
        }
        return result;
    }

    private void broadcastOverworld(List<ServerPlayer> players, Component message) {
        for (ServerPlayer player : players) {
            player.sendSystemMessage(message);
        }
    }

    private int triggerRaidForPlayers(ServerLevel level, List<ServerPlayer> players) {
        RandomSource random = level.getRandom();
        String alert = RAID_START_MESSAGES[random.nextInt(RAID_START_MESSAGES.length)];
        broadcastOverworld(players, Component.literal(alert).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));

        List<ServerPlayer> anchors = new ArrayList<>();
        for (ServerPlayer player : players) {
            boolean nearExisting = false;
            for (ServerPlayer anchor : anchors) {
                if (player.distanceToSqr(anchor) < 96.0D * 96.0D) {
                    nearExisting = true;
                    break;
                }
            }
            if (!nearExisting) {
                anchors.add(player);
            }
        }

        int totalSpawned = 0;
        for (ServerPlayer targetPlayer : anchors) {
            int squadSize = 7 + random.nextInt(9); // от 7 до 15 разбойников
            totalSpawned += spawnSurfaceSquad(level, targetPlayer, squadSize);
        }
        return totalSpawned;
    }

    private int spawnSurfaceSquad(ServerLevel level, ServerPlayer target, int count) {
        RandomSource random = level.getRandom();
        double baseAngle = random.nextDouble() * Math.PI * 2.0D;
        int spawned = 0;

        for (int i = 0; i < count; i++) {
            BlockPos pos = findSafeSurfacePos(level, target.blockPosition(), baseAngle, random);
            if (pos == null) continue;

            Pillager pillager = EntityType.PILLAGER.create(level);
            if (pillager == null) continue;

            pillager.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, random.nextFloat() * 360.0F, 0.0F);
            pillager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.EVENT, null, null);
            pillager.getPersistentData().putBoolean(PillagerEventHandler.TAG_RAID_MEMBER, true);
            pillager.setTarget(target);

            if (level.addFreshEntity(pillager)) {
                spawned++;
            }
        }
        return spawned;
    }

    @Nullable
    private BlockPos findSafeSurfacePos(ServerLevel level, BlockPos center, double baseAngle, RandomSource random) {
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = baseAngle + (random.nextDouble() - 0.5D) * 0.9D;
            double dist = 26.0D + random.nextDouble() * 20.0D;

            int x = center.getX() + (int) Math.round(Math.cos(angle) * dist);
            int z = center.getZ() + (int) Math.round(Math.sin(angle) * dist);

            BlockPos checkPos = new BlockPos(x, 0, z);
            if (!level.hasChunkAt(checkPos)) continue;

            BlockPos surfacePos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, checkPos);
            BlockPos groundPos = surfacePos.below();

            if (!level.canSeeSky(surfacePos)) continue;

            BlockState ground = level.getBlockState(groundPos);
            BlockState feet = level.getBlockState(surfacePos);
            BlockState head = level.getBlockState(surfacePos.above());

            if (!ground.blocksMotion() || !ground.getFluidState().isEmpty()) continue;
            if (feet.blocksMotion() || !feet.getFluidState().isEmpty()) continue;
            if (head.blocksMotion() || !head.getFluidState().isEmpty()) continue;

            return surfacePos;
        }
        return null;
    }
}
