package com.noctolisium.noctofabric.patch.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Встраивает новое поле напрямую в целевой класс (zero-overhead замена WeakHashMap / ECS-слот).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(PatchField.List.class)
public @interface PatchField {
    String name();
    String descriptor() default "Ljava/lang/Object;";

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface List {
        PatchField[] value();
    }
}
