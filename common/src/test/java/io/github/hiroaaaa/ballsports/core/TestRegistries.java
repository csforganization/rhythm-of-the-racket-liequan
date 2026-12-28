package io.github.hiroaaaa.ballsports.core;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

public final class TestRegistries {
    private TestRegistries() {
    }

    public static void prepare() {
        SharedConstants.tryDetectVersion();
        // Creating test blocks needs intrusive holders. A full bootstrap freezes the registries.
        try {
            java.lang.reflect.Field initialized = Bootstrap.class.getDeclaredField("isBootstrapped");
            initialized.setAccessible(true);
            initialized.setBoolean(null, true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }
}
