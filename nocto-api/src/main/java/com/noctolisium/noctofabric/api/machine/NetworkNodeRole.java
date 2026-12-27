package com.noctolisium.noctofabric.api.machine;

/**
 * Роль узла в графе фабричной сети NoctoNetworkGraph.
 */
public enum NetworkNodeRole {
    /** Провод / труба / шина передачи (не тикает отдельно — участвует только в топологии). */
    CONDUIT,
    /** Генератор / источник ресурса. */
    PRODUCER,
    /** Потребитель (станок, турель, печь). */
    CONSUMER,
    /** Буфер / батарея / резервуар. */
    STORAGE
}
