package com.artillexstudios.axplayerwarps.compat;

import com.artillexstudios.axplayerwarps.category.CategoryManager;
import com.artillexstudios.axplayerwarps.warps.WarpManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CollectionApiCompatibilityTest {
    @TempDir
    Path directory;

    @Test
    void legacyCompiledCallerLinksAndMutatesTheLiveWarpRegistry() throws Exception {
        verifyCaller("ArrayList", "LinkedHashMap");
    }

    @Test
    void forkCompiledCallerStillLinksAndUsesTheSameRegistry() throws Exception {
        verifyCaller("List", "Map");
    }

    @SuppressWarnings("unchecked")
    private void verifyCaller(String listType, String mapType) throws Exception {
        Path warps = write("com/artillexstudios/axplayerwarps/warps/WarpManager.java", """
                package com.artillexstudios.axplayerwarps.warps;
                public class WarpManager {
                    public static java.util.%s getWarps() { return null; }
                }
                """.formatted(listType));
        Path categories = write("com/artillexstudios/axplayerwarps/category/CategoryManager.java", """
                package com.artillexstudios.axplayerwarps.category;
                public class CategoryManager {
                    public static java.util.%s getCategories() { return null; }
                }
                """.formatted(mapType));
        Path caller = write("CompiledCaller.java", """
                public class CompiledCaller {
                    public static Object warps() {
                        return com.artillexstudios.axplayerwarps.warps.WarpManager.getWarps();
                    }
                    public static Object categories() {
                        return com.artillexstudios.axplayerwarps.category.CategoryManager.getCategories();
                    }
                }
                """);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", directory.toString(), warps.toString(), categories.toString(), caller.toString()));
        // Parent-first loading uses the REAL managers, not the compiler-only API stubs.
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{directory.toUri().toURL()},
                WarpManager.class.getClassLoader())) {
            Class<?> compiled = loader.loadClass("CompiledCaller");
            List<Object> registry = (List<Object>) assertDoesNotThrow(() -> compiled.getMethod("warps").invoke(null));
            assertSame(WarpManager.getWarps(), registry);
            int initialSize = registry.size();
            try {
                registry.add(null);
                assertEquals(initialSize + 1, WarpManager.getWarps().size());
                registry.remove(registry.size() - 1);
                assertEquals(initialSize, WarpManager.getWarps().size());
                assertNotNull(assertDoesNotThrow(() -> compiled.getMethod("categories").invoke(null)));
            } finally {
                registry.clear();
            }
        }
    }

    @Test
    void legacyCategoriesAreAnOrderedSnapshotRatherThanMutableSharedState() throws Exception {
        var method = java.lang.invoke.MethodHandles.publicLookup().findStatic(CategoryManager.class,
                "getCategories", java.lang.invoke.MethodType.methodType(LinkedHashMap.class));
        try {
            @SuppressWarnings("unchecked")
            LinkedHashMap<String, Object> snapshot = (LinkedHashMap<String, Object>) method.invoke();
            snapshot.put("external", null);
            assertFalse(CategoryManager.getCategories().containsKey("external"));
        } catch (Throwable error) {
            fail(error);
        }
    }

    @Test
    void registryIterationStaysStableDuringConcurrentWrites() throws Exception {
        var registry = WarpManager.getWarps();
        registry.clear();
        registry.add(null);
        var iterator = registry.iterator();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var writer = executor.submit(() -> {
                for (int i = 0; i < 2000; i++) registry.add(null);
            });
            var reader = executor.submit(() -> {
                for (int i = 0; i < 200; i++) registry.stream().forEach(warp -> { });
            });
            writer.get(10, TimeUnit.SECONDS);
            reader.get(10, TimeUnit.SECONDS);
            assertNull(iterator.next());
            assertFalse(iterator.hasNext());
            assertEquals(2001, registry.size());
        } finally {
            registry.clear();
        }
    }

    private Path write(String relative, String source) throws Exception {
        Path target = directory.resolve(relative);
        Files.createDirectories(target.getParent());
        return Files.writeString(target, source);
    }
}
