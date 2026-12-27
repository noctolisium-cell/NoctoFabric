package com.noctolisium.noctofabric.patch.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Помечает Java-класс как патч NoctoPatch (собственный аналог Mixin на базе Java 25 Class-File API).
 * Не требует refmap, поддерживает приоритеты и безопасный режим optional.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface NoctoPatch {
    /**
     * Полное имя целевого класса (например, "net.minecraft.world.entity.LivingEntity").
     */
    String target();

    /**
     * Уникальный идентификатор патча (по умолчанию — полное имя класса патча).
     */
    String id() default "";

    /**
     * Приоритет применения (чем выше число, тем раньше выполняется патч в конвейере).
     */
    int priority() default 100;

    /**
     * Если true, отсутствие целевого метода в новой версии MC не вызовет краш — патч аккуратно пропустится.
     */
    boolean optional() default true;
}
