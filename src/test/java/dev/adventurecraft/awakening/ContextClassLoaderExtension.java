package dev.adventurecraft.awakening;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Fabric Loader loads the tests, but Gradle puts its own class loader back on the thread that runs them. Rhino finds
 * its services with that one, and fails as they are then not of the same class.
 */
public final class ContextClassLoaderExtension implements BeforeAllCallback {

    public @Override void beforeAll(ExtensionContext context) {
        Thread.currentThread().setContextClassLoader(context.getRequiredTestClass().getClassLoader());
    }
}
