package com.noctolisium.noctofabric.patch.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Заменяет целочисленную константу в байткоде целевого метода (например, лимит 255 -> 1_000_000).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(PatchReplaceInt.List.class)
public @interface PatchReplaceInt {
    String method() default "*";
    int from();
    int to();

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface List {
        PatchReplaceInt[] value();
    }
}
