package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.world.ZoneDefinition;
import com.noctolisium.noctofabric.core.client.render.NoctoCombatFeelClient;
import com.noctolisium.noctofabric.core.client.render.NoctoDynamicLightsEngine;
import com.noctolisium.noctofabric.core.foundation.NoctoScheduler;
import com.noctolisium.noctofabric.core.machine.NoctoMachineEngine;
import com.noctolisium.noctofabric.core.machine.NoctoNetworkGraph;
import com.noctolisium.noctofabric.core.weapon.NoctoWeaponRegistry;
import com.noctolisium.noctofabric.core.world.NoctoStructureStreamer;
import com.noctolisium.noctofabric.core.world.NoctoZoneEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.DustParticleOptions;

import java.util.Locale;

/**
 * Визуальный Dev-режим отладки (/nocto dev):
 *  - Оверлей телеметрии ядра (механизмы, граф сетей, стример структур, телеграфы, динамический свет, кэш оружий).
 *  - 3D-подсветка границ ближайших Rust-зон в мире для быстрой отладки контент-модов.
 */
public final class NoctoDevOverlay {
    private static volatile boolean enabled = false;
    private static int tickCounter = 0;

    private NoctoDevOverlay() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void tickClient(Minecraft mc) {
        if (!enabled || mc == null || mc.level == null || mc.player == null) {
            return;
        }
        tickCounter++;
        if ((tickCounter % 5) != 0) {
            return;
        }

        // Подсвечиваем границы ближайших пространственных зон (голубой контур)
        String dim = mc.level.dimension().identifier().toString();
        double px = mc.player.getX();
        double py = mc.player.getY() + 0.3;
        double pz = mc.player.getZ();
        DustParticleOptions zoneDust = new DustParticleOptions(0x38BDF8, 1.0f);

        for (ZoneDefinition z : NoctoZoneEngine.allZones()) {
            if (!dim.equals(z.dimensionId())) {
                continue;
            }
            if (z.shape() == ZoneDefinition.Shape.SPHERE) {
                double dx = z.minX() - px;
                double dz = z.minZ() - pz;
                double r = z.maxX();
                if (dx * dx + dz * dz <= (r + 48.0) * (r + 48.0)) {
                    int pts = 24;
                    double step = (Math.PI * 2.0) / pts;
                    for (int i = 0; i < pts; i++) {
                        double a = i * step;
                        mc.level.addParticle(zoneDust, z.minX() + Math.cos(a) * r, py, z.minZ() + Math.sin(a) * r, 0, 0, 0);
                    }
                }
            }
        }
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!enabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        Font font = mc.font;
        int x = 8;
        int y = 8;
        int w = 236;
        int h = 84;

        g.fill(x, y, x + w, y + h, 0xB80A1018);
        g.fill(x, y, x + w, y + 1, 0xFF38BDF8);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF283A4E);

        int ty = y + 6;
        g.text(font, "NoctoFabric DEV Overlay (/noctodev)", x + 6, ty, 0xFF38BDF8, true);
        ty += 12;
        g.text(font, String.format(Locale.ROOT, "Механизмы: %d акт / %d сон (0 CPU) | %d мкс",
                NoctoMachineEngine.activeMachines(), NoctoMachineEngine.sleepingMachines(), NoctoMachineEngine.lastTickMicros()),
                x + 6, ty, 0xFFE2E8F0, false);
        ty += 11;
        g.text(font, String.format(Locale.ROOT, "Сети: %d граф / %d узл (%d мкс) | Задач: %d",
                NoctoNetworkGraph.totalNetworks(), NoctoNetworkGraph.totalNodes(),
                NoctoNetworkGraph.lastSolveMicros(), NoctoScheduler.activeTaskCount()),
                x + 6, ty, 0xFFCBD5E1, false);
        ty += 11;
        g.text(font, String.format(Locale.ROOT, "Стример структур: %d бл. (%d задач) | Оружий: %d",
                NoctoStructureStreamer.queuedBlockCount(), NoctoStructureStreamer.activeJobCount(),
                NoctoWeaponRegistry.archetypeCount()),
                x + 6, ty, 0xFFCBD5E1, false);
        ty += 11;
        g.text(font, String.format(Locale.ROOT, "Динам. свет: %d ист. | Телеграфы: %d | Зон: %d",
                NoctoDynamicLightsEngine.activeSourceCount(),
                NoctoCombatFeelClient.activeTelegraphCount(),
                NoctoZoneEngine.allZones().size()),
                x + 6, ty, 0xFF4ADE80, false);
    }
}
