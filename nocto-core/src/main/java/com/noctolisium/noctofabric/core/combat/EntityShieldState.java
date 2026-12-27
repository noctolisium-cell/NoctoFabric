package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.combat.ShieldLayer;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Серверное состояние многослойных щитов одной сущности.
 * Слои отсортированы по убыванию priority, а при равном приоритете — по возрастанию оставшегося времени.
 */
public final class EntityShieldState {
    private static final Comparator<ShieldLayer> LAYER_ORDER = Comparator
            .comparingInt(ShieldLayer::priority).reversed()
            .thenComparingInt(ShieldLayer::sortTicks);

    private final List<ShieldLayer> layers = new ArrayList<>();

    public synchronized void putOrReplace(ShieldLayer layer) {
        layers.removeIf(existing -> existing.layerId().equals(layer.layerId()));
        if (!layer.isDepleted()) {
            layers.add(layer);
            layers.sort(LAYER_ORDER);
        }
    }

    public synchronized boolean remove(String layerId) {
        return layers.removeIf(l -> l.layerId().equals(layerId));
    }

    public synchronized double absorb(NoctoDamageType damageType, double incomingDamage, List<String> brokenOut) {
        if (incomingDamage <= 0.0 || layers.isEmpty()) {
            return 0.0;
        }
        double remaining = incomingDamage;
        double totalAbsorbed = 0.0;

        Iterator<ShieldLayer> it = layers.iterator();
        while (it.hasNext() && remaining > 1e-6) {
            ShieldLayer layer = it.next();
            if (!layer.canAbsorb(damageType)) {
                continue;
            }
            double absorbed = layer.absorb(remaining);
            totalAbsorbed += absorbed;
            remaining -= absorbed;
            if (layer.isDepleted()) {
                it.remove();
                if (brokenOut != null) {
                    brokenOut.add(layer.layerId());
                }
            }
        }
        return totalAbsorbed;
    }

    public synchronized boolean tick(List<String> expiredOut) {
        if (layers.isEmpty()) {
            return false;
        }
        boolean changed = false;
        Iterator<ShieldLayer> it = layers.iterator();
        while (it.hasNext()) {
            ShieldLayer layer = it.next();
            if (layer.tickAndCheckExpired()) {
                it.remove();
                changed = true;
                if (expiredOut != null) {
                    expiredOut.add(layer.layerId());
                }
            }
        }
        return changed;
    }

    public synchronized double totalAmount() {
        double sum = 0.0;
        for (ShieldLayer layer : layers) {
            sum += layer.amount();
        }
        return sum;
    }

    public synchronized double totalMaxAmount() {
        double sum = 0.0;
        for (ShieldLayer layer : layers) {
            sum += layer.maxAmount();
        }
        return sum;
    }

    public synchronized boolean isEmpty() {
        return layers.isEmpty();
    }

    public synchronized int layerCount() {
        return layers.size();
    }
}
