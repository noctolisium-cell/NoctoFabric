package com.noctolisium.noctofabric.core.machine;

import com.noctolisium.noctofabric.api.machine.MachineTickContext;
import com.noctolisium.noctofabric.api.machine.MachineTickMode;
import com.noctolisium.noctofabric.api.machine.NoctoMachineHandler;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Централизованный адаптивный планировщик механизмов и машин для огромных фабрик:
 *  - SLEEPING (0 CPU): простаивающие машины полностью исключаются из тика до события wake() / wakeNeighbors().
 *  - ACTIVE_NEAR: машины рядом с игроками тикают с базовым интервалом.
 *  - ACTIVE_FAR_BATCHED: далёкие машины тикают пакетами (по умолчанию раз в 20 тиков) с накопленным deltaTicks.
 *  - MSPT Budget Guard: ограничение бюджета микросекунд на тик с round-robin переносом и компенсацией deltaTicks.
 */
public final class NoctoMachineEngine {
    private static volatile double nearRadiusSq = 48.0 * 48.0;
    private static volatile int farBatchIntervalTicks = 20;
    private static volatile long maxTickBudgetNanos = 2_500_000L; // 2.5 ms по умолчанию

    private static final Map<String, NoctoMachineHandler> HANDLERS = new ConcurrentHashMap<>();
    private static final Map<String, Map<Long, MachineEntry>> BY_DIMENSION = new ConcurrentHashMap<>();
    private static final Map<String, AtomicInteger> ROUND_ROBIN_CURSOR = new ConcurrentHashMap<>();

    private static final AtomicLong LAST_TICK_MICROS = new AtomicLong(0L);
    private static final AtomicInteger LAST_DEFERRED_COUNT = new AtomicInteger(0);
    private static final AtomicLong TOTAL_MACHINE_TICKS = new AtomicLong(0L);

    private NoctoMachineEngine() {}

    public static void configure(double nearRadiusBlocks, int farBatchTicks, long maxBudgetMicros) {
        double r = Math.max(8.0, nearRadiusBlocks);
        nearRadiusSq = r * r;
        farBatchIntervalTicks = Math.max(2, farBatchTicks);
        maxTickBudgetNanos = Math.max(250_000L, maxBudgetMicros * 1_000L);
    }

    /** Регистрирует обработчик типа механизма (например, "my_mod:ore_crusher"). */
    public static void registerMachineType(String machineTypeId, NoctoMachineHandler handler) {
        if (machineTypeId == null || machineTypeId.isBlank() || handler == null) {
            return;
        }
        HANDLERS.put(machineTypeId, handler);
    }

    /** Добавляет или обновляет конкретный экземпляр машины в мире. */
    public static void registerMachine(String dimensionId, BlockPos pos, String machineTypeId, int baseIntervalTicks) {
        registerMachine(dimensionId, pos.getX(), pos.getY(), pos.getZ(), machineTypeId, baseIntervalTicks);
    }

    public static void registerMachine(String dimensionId, int x, int y, int z, String machineTypeId, int baseIntervalTicks) {
        if (dimensionId == null || machineTypeId == null) {
            return;
        }
        long packed = BlockPos.asLong(x, y, z);
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.computeIfAbsent(dimensionId, k -> new ConcurrentHashMap<>());
        dimMap.put(packed, new MachineEntry(x, y, z, packed, machineTypeId, Math.max(1, baseIntervalTicks)));
    }

    /** Удаляет машину (при разрушении блока или выгрузке). */
    public static void unregisterMachine(String dimensionId, BlockPos pos) {
        if (dimensionId == null || pos == null) {
            return;
        }
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap != null) {
            dimMap.remove(pos.asLong());
        }
    }

    /** Мгновенно пробуждает спящую машину (например, при подаче предмета/энергии). */
    public static boolean wake(String dimensionId, BlockPos pos) {
        return pos != null && wake(dimensionId, pos.asLong());
    }

    public static boolean wake(String dimensionId, long packedPos) {
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null) {
            return false;
        }
        MachineEntry entry = dimMap.get(packedPos);
        if (entry == null) {
            return false;
        }
        entry.sleeping = false;
        return true;
    }

    /** Пробуждает до 6 соседних машин вокруг координаты (при изменении соседнего блока/трубы/провода). */
    public static int wakeNeighbors(String dimensionId, int x, int y, int z) {
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null || dimMap.isEmpty()) {
            return 0;
        }
        int woken = 0;
        long[] neighbors = {
                BlockPos.asLong(x + 1, y, z),
                BlockPos.asLong(x - 1, y, z),
                BlockPos.asLong(x, y + 1, z),
                BlockPos.asLong(x, y - 1, z),
                BlockPos.asLong(x, y, z + 1),
                BlockPos.asLong(x, y, z - 1)
        };
        for (long np : neighbors) {
            MachineEntry e = dimMap.get(np);
            if (e != null && e.sleeping) {
                e.sleeping = false;
                woken++;
            }
        }
        return woken;
    }

    /** Удаляет все машины в выгруженном чанке (предотвращает утечки памяти). */
    public static int unloadChunk(String dimensionId, int chunkX, int chunkZ) {
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null || dimMap.isEmpty()) {
            return 0;
        }
        int removed = 0;
        var it = dimMap.entrySet().iterator();
        while (it.hasNext()) {
            MachineEntry e = it.next().getValue();
            if ((e.x >> 4) == chunkX && (e.z >> 4) == chunkZ) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public static void clearAll() {
        BY_DIMENSION.clear();
        ROUND_ROBIN_CURSOR.clear();
        LAST_TICK_MICROS.set(0L);
        LAST_DEFERRED_COUNT.set(0);
    }

    /** Вызывается из NoctoLifecycle.onLevelTickEnd для каждого измерения. */
    public static void tickLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        String dimId = level.dimension().identifier().toString();
        Map<Long, MachineEntry> dimMap = BY_DIMENSION.get(dimId);
        if (dimMap == null || dimMap.isEmpty()) {
            return;
        }

        long startNanos = System.nanoTime();
        long deadlineNanos = startNanos + maxTickBudgetNanos;

        List<ServerPlayer> players = level.players();
        int playerCount = players.size();
        double[] px = new double[playerCount];
        double[] py = new double[playerCount];
        double[] pz = new double[playerCount];
        for (int i = 0; i < playerCount; i++) {
            ServerPlayer p = players.get(i);
            px[i] = p.getX();
            py[i] = p.getY();
            pz[i] = p.getZ();
        }

        List<MachineEntry> activeList = new ArrayList<>();
        for (MachineEntry entry : dimMap.values()) {
            if (!entry.sleeping) {
                entry.accumulatedTicks++;
                activeList.add(entry);
            }
        }

        int size = activeList.size();
        if (size == 0) {
            LAST_TICK_MICROS.set((System.nanoTime() - startNanos) / 1_000L);
            LAST_DEFERRED_COUNT.set(0);
            return;
        }

        AtomicInteger cursorRef = ROUND_ROBIN_CURSOR.computeIfAbsent(dimId, k -> new AtomicInteger(0));
        int startIdx = Math.floorMod(cursorRef.get(), size);
        int deferred = 0;
        int processed = 0;

        for (int offset = 0; offset < size; offset++) {
            if ((offset & 15) == 15 && System.nanoTime() >= deadlineNanos) {
                deferred = size - offset;
                cursorRef.set((startIdx + offset) % size);
                break;
            }

            MachineEntry entry = activeList.get((startIdx + offset) % size);
            boolean near = isNearAnyPlayer(entry.x + 0.5, entry.y + 0.5, entry.z + 0.5, px, py, pz, playerCount);
            int targetInterval = near ? entry.baseIntervalTicks : Math.max(entry.baseIntervalTicks, farBatchIntervalTicks);

            if (entry.accumulatedTicks < targetInterval) {
                continue;
            }

            NoctoMachineHandler handler = HANDLERS.get(entry.machineTypeId);
            if (handler == null) {
                entry.sleeping = true;
                entry.accumulatedTicks = 0;
                continue;
            }

            int delta = entry.accumulatedTicks;
            entry.accumulatedTicks = 0;
            MachineTickMode mode = near ? MachineTickMode.ACTIVE_NEAR : MachineTickMode.ACTIVE_FAR_BATCHED;
            MachineTickContext ctx = new MachineTickContext(
                    dimId, entry.x, entry.y, entry.z, entry.packedPos,
                    entry.machineTypeId, delta, mode, level
            );

            try {
                boolean stayAwake = handler.tickMachine(ctx);
                if (!stayAwake) {
                    entry.sleeping = true;
                }
                processed++;
            } catch (Throwable t) {
                entry.sleeping = true;
                NoctoFabricCore.LOGGER.error(
                        "[NoctoMachineEngine] Ошибка тика машины {} в ({},{},{}): {} (усыплена)",
                        entry.machineTypeId, entry.x, entry.y, entry.z, t.getMessage()
                );
            }
        }

        if (deferred == 0) {
            cursorRef.set(0);
        }
        if (processed > 0) {
            TOTAL_MACHINE_TICKS.addAndGet(processed);
        }
        LAST_DEFERRED_COUNT.set(deferred);
        LAST_TICK_MICROS.set((System.nanoTime() - startNanos) / 1_000L);
    }

    private static boolean isNearAnyPlayer(
            double x, double y, double z,
            double[] px, double[] py, double[] pz,
            int count
    ) {
        double limitSq = nearRadiusSq;
        for (int i = 0; i < count; i++) {
            double dx = x - px[i];
            double dy = y - py[i];
            double dz = z - pz[i];
            if (dx * dx + dy * dy + dz * dz <= limitSq) {
                return true;
            }
        }
        return false;
    }

    public static int registeredTypeCount() {
        return HANDLERS.size();
    }

    public static int totalMachines() {
        int sum = 0;
        for (Map<Long, MachineEntry> m : BY_DIMENSION.values()) {
            sum += m.size();
        }
        return sum;
    }

    public static int sleepingMachines() {
        int sum = 0;
        for (Map<Long, MachineEntry> m : BY_DIMENSION.values()) {
            for (MachineEntry e : m.values()) {
                if (e.sleeping) sum++;
            }
        }
        return sum;
    }

    public static int activeMachines() {
        return totalMachines() - sleepingMachines();
    }

    public static int lastDeferredCount() {
        return LAST_DEFERRED_COUNT.get();
    }

    public static long lastTickMicros() {
        return LAST_TICK_MICROS.get();
    }

    public static long totalMachineTicks() {
        return TOTAL_MACHINE_TICKS.get();
    }

    private static final class MachineEntry {
        final int x;
        final int y;
        final int z;
        final long packedPos;
        final String machineTypeId;
        final int baseIntervalTicks;
        volatile boolean sleeping = false;
        int accumulatedTicks = 0;

        MachineEntry(int x, int y, int z, long packedPos, String machineTypeId, int baseIntervalTicks) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.packedPos = packedPos;
            this.machineTypeId = machineTypeId;
            this.baseIntervalTicks = baseIntervalTicks;
        }
    }
}
