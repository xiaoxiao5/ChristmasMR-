package com.example.christmasmr.p14ed8f63.scene;

import com.pico.spatial.core.ecs.Entity;

/**
 * Thin Java bridge for Entity member calls that are exposed on the JVM API but
 * obfuscated/hidden in Kotlin metadata after R8 minification.
 */
public final class EntityBridge {
    private EntityBridge() {}

    public static void setName(Entity entity, String name) {
        entity.setName(name);
    }

    public static String getName(Entity entity) {
        return entity.getName();
    }

    public static void setEnabled(Entity entity, boolean enabled) {
        entity.setEnabled(enabled);
    }

    public static boolean isEnabled(Entity entity) {
        return entity.isEnabled();
    }

    public static Entity[] getChildren(Entity entity) {
        return entity.getChildren();
    }

    public static Entity getParent(Entity entity) {
        return entity.getParent();
    }

    public static long getId(Entity entity) {
        return entity.getId();
    }

    public static boolean destroy(Entity entity, boolean recursively) {
        return entity.destroy(recursively);
    }
}
