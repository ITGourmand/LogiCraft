package io.github.itgourmand.logicraft.platform;

import java.util.ServiceLoader;

public final class Services {
    public static final PlatformHelper PLATFORM = load(PlatformHelper.class);

    private Services() {
    }

    private static <T> T load(Class<T> serviceType) {
        return ServiceLoader.load(serviceType, Services.class.getClassLoader())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No platform implementation for " + serviceType.getName()));
    }
}
