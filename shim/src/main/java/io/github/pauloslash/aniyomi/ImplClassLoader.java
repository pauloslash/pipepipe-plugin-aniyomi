package io.github.pauloslash.aniyomi;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;

import dalvik.system.DexClassLoader;

/**
 * Child-first class loader over {@code aniyomi-impl.zip}.
 *
 * <p>Only the Android platform, the desugared library and the plugin API (extractor, nanojson)
 * are taken from the host; everything else (Kotlin, OkHttp, jsoup...) comes from the plugin's own
 * copies first, because the host's are shrunk by R8 and may miss what Aniyomi extensions use.</p>
 */
final class ImplClassLoader extends DexClassLoader {
    static final String IMPL_ENTRY = "aniyomi-impl.zip";

    private static final String[] HOST_PREFIXES = {
            "java.", "javax.", "android.", "dalvik.", "j$.", "org.json.", "org.xml.",
            "org.w3c.", "sun.", "libcore.", "org.apache.harmony.",
            "org.schabi.newpipe.extractor.", "com.grack.nanojson.",
            // the shim itself
            "io.github.pauloslash.aniyomi.AniyomiPlugin", "io.github.pauloslash.aniyomi.ImplClassLoader",
    };

    private static ImplClassLoader instance;

    private final ClassLoader host;

    private ImplClassLoader(final String dexPath, final ClassLoader parent) {
        super(dexPath, null, null, parent);
        this.host = parent;
    }

    static synchronized ClassLoader get(final Class<?> shimClass) throws IOException {
        if (instance == null) {
            final ClassLoader shimLoader = shimClass.getClassLoader();
            instance = new ImplClassLoader(extract(shimLoader).getPath(), shimLoader);
        }
        return instance;
    }

    /** Copies the implementation out of the plugin package, once per package version. */
    private static File extract(final ClassLoader shimLoader) throws IOException {
        final URL url = shimLoader.getResource(IMPL_ENTRY);
        if (url == null) {
            throw new IOException(IMPL_ENTRY + " missing from the plugin package");
        }
        final URLConnection connection = url.openConnection();
        connection.setUseCaches(false);
        long crc = 0;
        if (connection instanceof JarURLConnection) {
            crc = ((JarURLConnection) connection).getJarEntry().getCrc();
        }
        final File dir = new File(appContext().getCodeCacheDir(), "aniyomi-plugin");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        final File target = new File(dir, "impl-" + Long.toHexString(crc) + ".zip");
        if (crc != 0 && target.isFile()) {
            return target;
        }
        // remove older versions
        final File[] old = dir.listFiles((d, name) -> name.startsWith("impl-"));
        if (old != null) {
            for (final File f : old) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        final File tmp = new File(dir, "impl.tmp");
        try (InputStream in = connection.getInputStream();
             OutputStream out = new FileOutputStream(tmp)) {
            final byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        // Android 14+ refuses to load writable dex files
        //noinspection ResultOfMethodCallIgnored
        tmp.setReadOnly();
        if (!tmp.renameTo(target)) {
            throw new IOException("Could not write " + target);
        }
        return target;
    }

    static Context appContext() {
        try {
            final Class<?> activityThread = Class.forName("android.app.ActivityThread");
            final Object app = activityThread.getMethod("currentApplication").invoke(null);
            if (app == null) {
                throw new IllegalStateException("No application yet");
            }
            return (Context) app;
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("Could not get the application context", e);
        }
    }

    private static boolean fromHost(final String name) {
        for (final String prefix : HOST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected Class<?> loadClass(final String name, final boolean resolve)
            throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                if (fromHost(name)) {
                    c = host.loadClass(name);
                } else {
                    try {
                        c = findClass(name);
                    } catch (final ClassNotFoundException e) {
                        // e.g. androidx classes the host has and the plugin does not bundle
                        c = host.loadClass(name);
                    }
                }
            }
            return c;
        }
    }
}
