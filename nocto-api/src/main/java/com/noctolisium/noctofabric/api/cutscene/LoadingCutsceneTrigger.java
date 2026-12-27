package com.noctolisium.noctofabric.api.cutscene;

/**
 * События, на которые может запускаться загрузочная катсцена NoctoFabric.
 */
public enum LoadingCutsceneTrigger {
    /** Запуск игры / первичная загрузка ресурсов. */
    GAME_STARTUP,
    /** Вход в одиночный мир или подключение к серверу. */
    WORLD_JOIN,
    /** Переход между измерениями (Незер, Энд, кастомные RPG-миры/данжи). */
    DIMENSION_CHANGE,
    /** Перезагрузка ресурспаков. */
    RESOURCE_RELOAD,
    /** Ручной запуск сюжетной катсцены или предпросмотр из команды / API. */
    STORY_EVENT
}
