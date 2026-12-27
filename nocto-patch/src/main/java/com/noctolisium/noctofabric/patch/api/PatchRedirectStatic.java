package com.noctolisium.noctofabric.patch.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Перенаправляет вызов INVOKESTATIC на помеченный public static метод с той же сигнатурой.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface PatchRedirectStatic {
    String method() default "*";
    String owner();
    String name();
    String descriptor();
}
