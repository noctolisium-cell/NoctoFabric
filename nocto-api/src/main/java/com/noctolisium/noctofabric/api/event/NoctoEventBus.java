package com.noctolisium.noctofabric.api.event;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Потокобезопасная шина событий в стиле Forge (EventBus), скрывающая внутрянку Fabric/Mixin.
 */
public final class NoctoEventBus {
    public static final NoctoEventBus CORE = new NoctoEventBus();

    private record Listener(Object target, Method method, int priority) {}

    private final Map<Class<?>, List<Listener>> listeners = new ConcurrentHashMap<>();

    public void register(Object listenerInstance) {
        for (Method method : listenerInstance.getClass().getDeclaredMethods()) {
            SubscribeEvent ann = method.getAnnotation(SubscribeEvent.class);
            if (ann == null || method.getParameterCount() != 1) {
                continue;
            }
            Class<?> eventType = method.getParameterTypes()[0];
            method.setAccessible(true);
            List<Listener> list = listeners.computeIfAbsent(eventType, _ -> new CopyOnWriteArrayList<>());
            list.add(new Listener(listenerInstance, method, ann.priority()));
            list.sort(Comparator.comparingInt(Listener::priority).reversed());
        }
    }

    public <T> T post(T event) {
        List<Listener> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) {
            return event;
        }
        for (Listener listener : list) {
            try {
                listener.method().invoke(listener.target(), event);
            } catch (Exception e) {
                throw new RuntimeException("Ошибка в обработчике события " + event.getClass().getSimpleName(), e);
            }
        }
        return event;
    }
}
