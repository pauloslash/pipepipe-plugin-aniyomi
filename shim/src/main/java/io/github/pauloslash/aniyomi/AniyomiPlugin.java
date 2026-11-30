package io.github.pauloslash.aniyomi;

import android.os.Build;

import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.plugin.PipePipePlugin;
import org.schabi.newpipe.extractor.plugin.PluginContext;

import javax.annotation.Nonnull;

/**
 * Entry point, referenced by {@code entryClass} in plugin.json.
 *
 * <p>The service itself lives in {@code aniyomi-impl.zip} inside the package, together with the
 * libraries Aniyomi extensions link to (Kotlin, OkHttp, RxJava...). The host app ships some of
 * them too, shrunk by R8, so the implementation is loaded by a child-first class loader that
 * only takes the platform and the plugin API from the host (see {@link ImplClassLoader}).</p>
 */
public final class AniyomiPlugin implements PipePipePlugin {
    private static final String FACTORY_CLASS =
            "io.github.pauloslash.aniyomi.glue.AniyomiServiceFactory";

    @Nonnull
    @Override
    public StreamingService createService(final int serviceId,
                                          @Nonnull final PluginContext context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw new IllegalStateException("O plugin Aniyomi requer Android 8.0 ou mais novo");
        }
        try {
            final ClassLoader loader = ImplClassLoader.get(AniyomiPlugin.class);
            final Class<?> factory = Class.forName(FACTORY_CLASS, true, loader);
            return (StreamingService) factory
                    .getMethod("create", int.class, PluginContext.class)
                    .invoke(null, serviceId, context);
        } catch (final RuntimeException e) {
            throw e;
        } catch (final Exception e) {
            throw new IllegalStateException("Could not load the Aniyomi plugin", e);
        }
    }
}
