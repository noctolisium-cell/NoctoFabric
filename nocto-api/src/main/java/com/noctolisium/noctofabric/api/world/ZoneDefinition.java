package com.noctolisium.noctofabric.api.world;

/**
 * Описание пространственной зоны огромной карты (AABB, сфера или цилиндр).
 * Для SPHERE: minX/minY/minZ — центр, maxX — радиус.
 * Для CYLINDER: minX/minZ — центр, minY..maxY — диапазон по высоте, maxX — радиус.
 */
public record ZoneDefinition(
        String zoneId,
        String displayName,
        String dimensionId,
        Shape shape,
        double minX,
        double minY,
        double minZ,
        double maxX,
        double maxY,
        double maxZ,
        int priority,
        int flagsMask
) {
    public enum Shape {
        AABB(0),
        SPHERE(1),
        CYLINDER(2);

        private final int nativeId;

        Shape(int nativeId) {
            this.nativeId = nativeId;
        }

        public int nativeId() {
            return nativeId;
        }
    }

    public boolean hasFlag(ZoneFlag flag) {
        return flag != null && (flagsMask & flag.bit()) != 0;
    }

    public boolean containsPointJava(double px, double py, double pz) {
        return switch (shape) {
            case SPHERE -> {
                double dx = px - minX;
                double dy = py - minY;
                double dz = pz - minZ;
                double r = Math.max(0.0, maxX);
                yield (dx * dx + dy * dy + dz * dz) <= (r * r);
            }
            case CYLINDER -> {
                if (py < minY || py > maxY) {
                    yield false;
                }
                double dx = px - minX;
                double dz = pz - minZ;
                double r = Math.max(0.0, maxX);
                yield (dx * dx + dz * dz) <= (r * r);
            }
            case AABB -> px >= minX && px <= maxX && py >= minY && py <= maxY && pz >= minZ && pz <= maxZ;
        };
    }

    public static ZoneDefinition aabb(
            String id, String displayName, String dimensionId,
            double x1, double y1, double z1, double x2, double y2, double z2,
            int priority, int flagsMask
    ) {
        return new ZoneDefinition(
                id, displayName, dimensionId.toLowerCase(), Shape.AABB,
                Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2),
                priority, flagsMask
        );
    }

    public static ZoneDefinition sphere(
            String id, String displayName, String dimensionId,
            double cx, double cy, double cz, double radius,
            int priority, int flagsMask
    ) {
        return new ZoneDefinition(
                id, displayName, dimensionId.toLowerCase(), Shape.SPHERE,
                cx, cy, cz, Math.max(0.5, radius), 0.0, 0.0,
                priority, flagsMask
        );
    }

    public static ZoneDefinition cylinder(
            String id, String displayName, String dimensionId,
            double cx, double cz, double minY, double maxY, double radius,
            int priority, int flagsMask
    ) {
        return new ZoneDefinition(
                id, displayName, dimensionId.toLowerCase(), Shape.CYLINDER,
                cx, Math.min(minY, maxY), cz, Math.max(0.5, radius), Math.max(minY, maxY), 0.0,
                priority, flagsMask
        );
    }
}
