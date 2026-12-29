package com.custom.pillagerraids;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public class RaidSavedData extends SavedData {
    private static final String DATA_NAME = "pillagerraids_schedule";

    private long lastWarn2Cycle = -1L;
    private long lastWarn1Cycle = -1L;
    private long lastRaidCycle = 0L;

    public RaidSavedData() {}

    public static RaidSavedData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(
                RaidSavedData::load,
                RaidSavedData::new,
                DATA_NAME
        );
    }

    public static RaidSavedData load(CompoundTag tag) {
        RaidSavedData data = new RaidSavedData();
        data.lastWarn2Cycle = tag.contains("LastWarn2Cycle") ? tag.getLong("LastWarn2Cycle") : -1L;
        data.lastWarn1Cycle = tag.contains("LastWarn1Cycle") ? tag.getLong("LastWarn1Cycle") : -1L;
        data.lastRaidCycle = tag.contains("LastRaidCycle") ? tag.getLong("LastRaidCycle") : 0L;
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("LastWarn2Cycle", this.lastWarn2Cycle);
        tag.putLong("LastWarn1Cycle", this.lastWarn1Cycle);
        tag.putLong("LastRaidCycle", this.lastRaidCycle);
        return tag;
    }

    public long getLastWarn2Cycle() {
        return this.lastWarn2Cycle;
    }

    public void setLastWarn2Cycle(long cycle) {
        this.lastWarn2Cycle = cycle;
        this.setDirty();
    }

    public long getLastWarn1Cycle() {
        return this.lastWarn1Cycle;
    }

    public void setLastWarn1Cycle(long cycle) {
        this.lastWarn1Cycle = cycle;
        this.setDirty();
    }

    public long getLastRaidCycle() {
        return this.lastRaidCycle;
    }

    public void setLastRaidCycle(long cycle) {
        this.lastRaidCycle = cycle;
        this.setDirty();
    }
}
