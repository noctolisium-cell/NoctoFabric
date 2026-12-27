package com.noctolisium.noctofabric.core.machine;

import com.noctolisium.noctofabric.api.machine.NetworkNodeRole;
import com.noctolisium.noctofabric.api.machine.NetworkResourceType;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Кэшируемый граф фабричных сетей (энергия / жидкости / сигналы / предметы):
 *  - Топология перестраивается ТОЛЬКО при добавлении или удалении узла (0 BFS в обычных тиках).
 *  - Вся связная сеть (хоть 10 000 кабелей/труб) обсчитывается одним математическим шагом за тик.
 *  - При подаче ресурса автоматически пробуждает спящие механизмы в NoctoMachineEngine.
 */
public final class NoctoNetworkGraph {
    private static final Map<String, EnumMap<NetworkResourceType, DimensionGraph>> GRAPHS = new ConcurrentHashMap<>();
    private static final AtomicLong LAST_SOLVE_MICROS = new AtomicLong(0L);

    private NoctoNetworkGraph() {}

    public static void putNode(
            String dimensionId,
            BlockPos pos,
            NetworkResourceType type,
            NetworkNodeRole role,
            double ratePerTick,
            double capacity
    ) {
        if (dimensionId == null || pos == null || type == null || role == null) {
            return;
        }
        DimensionGraph graph = getOrCreateGraph(dimensionId, type);
        long packed = pos.asLong();
        graph.nodes.put(packed, new GraphNode(
                pos.getX(), pos.getY(), pos.getZ(), packed,
                role, Math.max(0.0, ratePerTick), Math.max(0.0, capacity)
        ));
        graph.dirty = true;
    }

    public static void removeNode(String dimensionId, BlockPos pos, NetworkResourceType type) {
        if (dimensionId == null || pos == null || type == null) {
            return;
        }
        EnumMap<NetworkResourceType, DimensionGraph> byType = GRAPHS.get(dimensionId);
        if (byType == null) {
            return;
        }
        DimensionGraph graph = byType.get(type);
        if (graph != null && graph.nodes.remove(pos.asLong()) != null) {
            graph.dirty = true;
        }
    }

    /** Возвращает долю удовлетворённого спроса (0.0 .. 1.0) для потребителя или текущий заряд буфера. */
    public static double getNodeStored(String dimensionId, BlockPos pos, NetworkResourceType type) {
        GraphNode n = findNode(dimensionId, pos, type);
        return n == null ? 0.0 : n.stored;
    }

    public static double getNodeSatisfaction(String dimensionId, BlockPos pos, NetworkResourceType type) {
        GraphNode n = findNode(dimensionId, pos, type);
        return n == null ? 0.0 : n.lastSatisfaction;
    }

    public static void tickDimension(String dimensionId) {
        EnumMap<NetworkResourceType, DimensionGraph> byType = GRAPHS.get(dimensionId);
        if (byType == null || byType.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        for (DimensionGraph graph : byType.values()) {
            if (graph.nodes.isEmpty()) {
                continue;
            }
            if (graph.dirty) {
                graph.rebuildComponents();
            }
            graph.solveAllNetworks(dimensionId);
        }
        LAST_SOLVE_MICROS.set((System.nanoTime() - start) / 1_000L);
    }

    public static void clearAll() {
        GRAPHS.clear();
        LAST_SOLVE_MICROS.set(0L);
    }

    public static int totalNodes() {
        int sum = 0;
        for (var byType : GRAPHS.values()) {
            for (DimensionGraph g : byType.values()) {
                sum += g.nodes.size();
            }
        }
        return sum;
    }

    public static int totalNetworks() {
        int sum = 0;
        for (var byType : GRAPHS.values()) {
            for (DimensionGraph g : byType.values()) {
                sum += g.components.size();
            }
        }
        return sum;
    }

    public static long lastSolveMicros() {
        return LAST_SOLVE_MICROS.get();
    }

    private static GraphNode findNode(String dimId, BlockPos pos, NetworkResourceType type) {
        if (dimId == null || pos == null || type == null) return null;
        EnumMap<NetworkResourceType, DimensionGraph> byType = GRAPHS.get(dimId);
        if (byType == null) return null;
        DimensionGraph g = byType.get(type);
        return g == null ? null : g.nodes.get(pos.asLong());
    }

    private static DimensionGraph getOrCreateGraph(String dimId, NetworkResourceType type) {
        EnumMap<NetworkResourceType, DimensionGraph> byType = GRAPHS.computeIfAbsent(
                dimId, k -> new EnumMap<>(NetworkResourceType.class)
        );
        synchronized (byType) {
            return byType.computeIfAbsent(type, k -> new DimensionGraph());
        }
    }

    private static final class DimensionGraph {
        final Map<Long, GraphNode> nodes = new HashMap<>();
        final List<NetworkComponent> components = new ArrayList<>();
        volatile boolean dirty = false;

        void rebuildComponents() {
            components.clear();
            Set<Long> visited = new HashSet<>(nodes.size() * 2);
            ArrayDeque<GraphNode> queue = new ArrayDeque<>();

            for (GraphNode start : nodes.values()) {
                if (!visited.add(start.packedPos)) {
                    continue;
                }
                NetworkComponent comp = new NetworkComponent();
                queue.add(start);
                while (!queue.isEmpty()) {
                    GraphNode cur = queue.poll();
                    switch (cur.role) {
                        case PRODUCER -> comp.producers.add(cur);
                        case CONSUMER -> comp.consumers.add(cur);
                        case STORAGE -> comp.storages.add(cur);
                        case CONDUIT -> comp.conduitCount++;
                    }
                    long[] neighbors = {
                            BlockPos.asLong(cur.x + 1, cur.y, cur.z),
                            BlockPos.asLong(cur.x - 1, cur.y, cur.z),
                            BlockPos.asLong(cur.x, cur.y + 1, cur.z),
                            BlockPos.asLong(cur.x, cur.y - 1, cur.z),
                            BlockPos.asLong(cur.x, cur.y, cur.z + 1),
                            BlockPos.asLong(cur.x, cur.y, cur.z - 1)
                    };
                    for (long np : neighbors) {
                        GraphNode next = nodes.get(np);
                        if (next != null && visited.add(np)) {
                            queue.add(next);
                        }
                    }
                }
                components.add(comp);
            }
            dirty = false;
        }

        void solveAllNetworks(String dimId) {
            for (NetworkComponent comp : components) {
                if (comp.producers.isEmpty() && comp.storages.isEmpty()) {
                    for (GraphNode c : comp.consumers) {
                        c.lastSatisfaction = 0.0;
                    }
                    continue;
                }

                double supply = 0.0;
                for (GraphNode p : comp.producers) {
                    supply += p.ratePerTick;
                }

                double demand = 0.0;
                for (GraphNode c : comp.consumers) {
                    demand += c.ratePerTick;
                }

                double available = supply;
                if (available < demand && !comp.storages.isEmpty()) {
                    double deficit = demand - available;
                    for (GraphNode s : comp.storages) {
                        if (deficit <= 0.0) break;
                        double pull = Math.min(s.stored, Math.min(deficit, s.ratePerTick > 0 ? s.ratePerTick : deficit));
                        s.stored -= pull;
                        available += pull;
                        deficit -= pull;
                    }
                }

                double satisfaction = demand <= 0.0 ? 1.0 : Math.min(1.0, available / demand);
                for (GraphNode c : comp.consumers) {
                    double prev = c.lastSatisfaction;
                    c.lastSatisfaction = satisfaction;
                    if (prev <= 0.0 && satisfaction > 0.0) {
                        NoctoMachineEngine.wake(dimId, c.packedPos);
                    }
                }

                double surplus = available - demand;
                if (surplus > 0.0 && !comp.storages.isEmpty()) {
                    for (GraphNode s : comp.storages) {
                        if (surplus <= 0.0) break;
                        double room = Math.max(0.0, s.capacity - s.stored);
                        double push = Math.min(room, Math.min(surplus, s.ratePerTick > 0 ? s.ratePerTick : surplus));
                        s.stored += push;
                        surplus -= push;
                    }
                }
            }
        }
    }

    private static final class NetworkComponent {
        final List<GraphNode> producers = new ArrayList<>();
        final List<GraphNode> consumers = new ArrayList<>();
        final List<GraphNode> storages = new ArrayList<>();
        int conduitCount = 0;
    }

    private static final class GraphNode {
        final int x;
        final int y;
        final int z;
        final long packedPos;
        final NetworkNodeRole role;
        final double ratePerTick;
        final double capacity;
        double stored = 0.0;
        double lastSatisfaction = 0.0;

        GraphNode(int x, int y, int z, long packedPos, NetworkNodeRole role, double ratePerTick, double capacity) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.packedPos = packedPos;
            this.role = role;
            this.ratePerTick = ratePerTick;
            this.capacity = capacity;
        }
    }
}
