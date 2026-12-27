package com.noctolisium.noctofabric.core.foundation;

import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Клиентская часть собственной базовой шины NoctoFabric (тики клиента без Fabric ClientTickEvents).
 */
public final class NoctoClientLifecycle {
    private static final List<Consumer<Minecraft>> CLIENT_TICK_END = new CopyOnWriteArrayList<>();

    private NoctoClientLifecycle() {}

    public static void onClientTickEnd(Consumer<Minecraft> listener) {
        if (listener != null) {
            CLIENT_TICK_END.add(listener);
        }
    }

    public static void fireClientTickEnd(Minecraft client) {
        for (Consumer<Minecraft> listener : CLIENT_TICK_END) {
            try {
                listener.accept(client);
            } catch (Throwable t) {
                NoctoFabricCore.LOGGER.error("[NoctoClientLifecycle] Ошибка в ClientTickEnd: {}", t.getMessage(), t);
            }
        }
    }
}
