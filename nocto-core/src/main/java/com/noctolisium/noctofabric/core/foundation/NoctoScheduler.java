package com.noctolisium.noctofabric.core.foundation;

import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.server.MinecraftServer;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Централизованный серверный планировщик отложенных и периодических задач ядра:
 * избавляет контент-моды от самописных счётчиков тиков и автоматически очищает задачи
 * при выходе игрока или выгрузке сущности.
 */
public final class NoctoScheduler {
    private static final AtomicLong NEXT_ID = new AtomicLong(1L);
    private static final AtomicLong SERVER_TICK = new AtomicLong(0L);
    private static final List<ScheduledTask> TASKS = new CopyOnWriteArrayList<>();

    private NoctoScheduler() {}

    public static long runLater(int delayTicks, Runnable action) {
        return schedule(null, delayTicks, 0, action);
    }

    public static long runRepeating(int delayTicks, int periodTicks, Runnable action) {
        return schedule(null, delayTicks, Math.max(1, periodTicks), action);
    }

    /** Задача, привязанная к сущности/игроку: автоматически отменяется при выходе или выгрузке. */
    public static long runForOwner(UUID ownerUuid, int delayTicks, Runnable action) {
        return schedule(ownerUuid, delayTicks, 0, action);
    }

    public static long runRepeatingForOwner(UUID ownerUuid, int delayTicks, int periodTicks, Runnable action) {
        return schedule(ownerUuid, delayTicks, Math.max(1, periodTicks), action);
    }

    public static boolean cancel(long taskId) {
        for (ScheduledTask t : TASKS) {
            if (t.id == taskId) {
                t.cancelled = true;
                return true;
            }
        }
        return false;
    }

    public static int cancelByOwner(UUID ownerUuid) {
        if (ownerUuid == null) {
            return 0;
        }
        int count = 0;
        for (ScheduledTask t : TASKS) {
            if (ownerUuid.equals(t.ownerUuid)) {
                t.cancelled = true;
                count++;
            }
        }
        return count;
    }

    public static void tickServer(MinecraftServer server) {
        long now = SERVER_TICK.incrementAndGet();
        if (TASKS.isEmpty()) {
            return;
        }
        Iterator<ScheduledTask> it = TASKS.iterator();
        while (it.hasNext()) {
            ScheduledTask task = it.next();
            if (task.cancelled) {
                TASKS.remove(task);
                continue;
            }
            if (now >= task.nextRunTick) {
                try {
                    task.action.run();
                } catch (Throwable t) {
                    NoctoFabricCore.LOGGER.error("[NoctoScheduler] Ошибка задачи #{}: {}", task.id, t.getMessage());
                    task.cancelled = true;
                }
                if (task.cancelled || task.periodTicks <= 0) {
                    TASKS.remove(task);
                } else {
                    task.nextRunTick = now + task.periodTicks;
                }
            }
        }
    }

    public static int activeTaskCount() {
        return TASKS.size();
    }

    public static long currentServerTick() {
        return SERVER_TICK.get();
    }

    public static void clearAll() {
        TASKS.clear();
        SERVER_TICK.set(0L);
    }

    private static long schedule(UUID ownerUuid, int delayTicks, int periodTicks, Runnable action) {
        if (action == null) {
            return -1L;
        }
        long id = NEXT_ID.getAndIncrement();
        long runAt = SERVER_TICK.get() + Math.max(1, delayTicks);
        TASKS.add(new ScheduledTask(id, ownerUuid, runAt, periodTicks, action));
        return id;
    }

    private static final class ScheduledTask {
        final long id;
        final UUID ownerUuid;
        final int periodTicks;
        final Runnable action;
        long nextRunTick;
        volatile boolean cancelled = false;

        ScheduledTask(long id, UUID ownerUuid, long nextRunTick, int periodTicks, Runnable action) {
            this.id = id;
            this.ownerUuid = ownerUuid;
            this.nextRunTick = nextRunTick;
            this.periodTicks = periodTicks;
            this.action = action;
        }
    }
}
