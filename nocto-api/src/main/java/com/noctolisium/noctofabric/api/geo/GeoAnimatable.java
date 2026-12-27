package com.noctolisium.noctofabric.api.geo;

/**
 * Минимальный интерфейс для любых анимированных сущностей, боссов, оружия или блоков в контент-модах.
 * Аналог GeoAnimatable из GeckoLib без тяжёлого бойлерплейта.
 */
public interface GeoAnimatable {
    /**
     * Идентификатор ресурса .geo.json (например, "my_mod:geo/echo_boss.geo.json").
     */
    String getGeoModelId();

    /**
     * Идентификатор текстуры (например, "my_mod:textures/entity/echo_boss.png").
     */
    String getGeoTextureId();

    /**
     * Идентификатор ресурса .animation.json (может вернуть null для статических .geo.json моделей).
     */
    default String getGeoAnimationId() {
        return null;
    }

    /**
     * Контроллер анимации этой сущности/объекта.
     */
    GeoAnimationController getGeoAnimationController();
}
