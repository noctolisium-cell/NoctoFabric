package com.noctolisium.noctofabric.patch.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Вставляет вызов помеченного public static void() метода в начало целевого метода (HEAD).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface PatchBefore {
    String method();
    String descriptor() default "*";
}
