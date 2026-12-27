package com.wurmonline.client.resources;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.ZipFile;
import java.util.Collections;
import java.util.Map;

/** JAR-local artwork, independent of the client's installed resource packs. */
public final class WurmCookUrl extends ResourceUrl {
    private static final String PATH = "org/chamomilo/wurmcook/art/book-pie-dish.png";
    private static final Path JAR = Paths.get("mods", "wurm-cook", "wurm-cook.jar");
    private final String path;

    public WurmCookUrl() { this(PATH); }
    public WurmCookUrl(String path) { super(path); this.path=path; }

    @Override public InputStream openStream() throws IOException {
        return asset(path);
    }
    public static InputStream outputRules() throws IOException {
        return asset("org/chamomilo/wurmcook/output.tsv");
    }
    public static InputStream danky() throws IOException {
        return asset("org/chamomilo/wurmcook/danky.tsv");
    }
    public static InputStream ingredientGroups() throws IOException {
        return asset("org/chamomilo/wurmcook/ingredients.properties");
    }
    public static InputStream productNames() throws IOException {
        return asset("org/chamomilo/wurmcook/products.tsv");
    }
    public static InputStream foodSizes() throws IOException {
        return asset("org/chamomilo/wurmcook/food-sizes.tsv");
    }
    private static InputStream asset(String path) throws IOException {
        InputStream input = WurmCookUrl.class.getResourceAsStream("/" + path);
        if (input != null) return input;
        // The shared Javassist loader can expose classes but hide their resources.
        URLConnection connection = new URL("jar:" + JAR.toUri().toASCIIString() + "!/" + path)
                .openConnection();
        connection.setUseCaches(false);
        return connection.getInputStream();
    }
    @Override public boolean exists() {
        if (WurmCookUrl.class.getResource("/" + path) != null) return true;
        try (ZipFile zip = new ZipFile(JAR.toFile())) {
            return zip.getEntry(path) != null;
        } catch (IOException missing) { return false; }
    }
    @Override public String getFilePath() { return path; }
    @Override public ResourceUrl derive(String relative) { return this; }
    @Override public ResourceUrl changeFilePath(String path) { return this; }
    @Override public Map<String, String> getOverrides() { return Collections.emptyMap(); }
    @Override long getSize() { return 0; }
    @Override public boolean equals(Object other) { return other instanceof WurmCookUrl && path.equals(((WurmCookUrl)other).path); }
    @Override public String toString() { return "wurm-cook:" + path; }
}
