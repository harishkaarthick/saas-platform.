package com.saas.platform.audit;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {
    String action() default "";
    String category() default "GENERAL";
    String entityType() default "";
    String entityId() default "";
    String entityName() default "";
}
