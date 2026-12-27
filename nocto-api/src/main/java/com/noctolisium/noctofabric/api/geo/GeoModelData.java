package com.noctolisium.noctofabric.api.geo;

import java.util.List;
import java.util.Map;

/**
 * Распарсенная модель Blockbench / Bedrock (.geo.json, формат 1.12.0+).
 * Хранит иерархию костей (parent -> children), кубы с Box-UV и Per-Face UV.
 */
public record GeoModelData(
        String identifier,
        int textureWidth,
        int textureHeight,
        List<GeoBoneData> rootBones,
        Map<String, GeoBoneData> bonesByName
) {
    public record GeoBoneData(
            String name,
            String parent,
            float pivotX,
            float pivotY,
            float pivotZ,
            float rotX,
            float rotY,
            float rotZ,
            List<GeoCubeData> cubes,
            List<GeoBoneData> children
    ) {}

    public record FaceUv(float u, float v, float uSize, float vSize) {}

    public record GeoCubeData(
            float originX,
            float originY,
            float originZ,
            float sizeX,
            float sizeY,
            float sizeZ,
            float pivotX,
            float pivotY,
            float pivotZ,
            float rotX,
            float rotY,
            float rotZ,
            float inflate,
            boolean mirror,
            float boxU,
            float boxV,
            Map<String, FaceUv> perFaceUv // null если используется стандартный Box-UV
    ) {
        public boolean hasPerFaceUv() {
            return perFaceUv != null && !perFaceUv.isEmpty();
        }
    }
}
