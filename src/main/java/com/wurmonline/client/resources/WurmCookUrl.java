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

/** JAR-local PNG, independent of the client's installed resource packs. */
public final class WurmCookUrl extends ResourceUrl {
    private static final String PATH = "org/chamomilo/wurmcook/kitchen.png";
    private static final Path JAR = Paths.get("mods", "wurm-cook", "wurm-cook.jar");

    public WurmCookUrl() { super(PATH); }

    @Override public InputStream openStream() throws IOException {
        return asset(PATH);
    }
    public static InputStream outputRules() throws IOException {
        return asset("org/chamomilo/wurmcook/output.tsv");
    }
    public static InputStream ingredientGroups() throws IOException {
        return asset("org/chamomilo/wurmcook/ingredients.properties");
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
        if (WurmCookUrl.class.getResource("/" + PATH) != null) return true;
        try (ZipFile zip = new ZipFile(JAR.toFile())) {
            return zip.getEntry(PATH) != null;
        } catch (IOException missing) { return false; }
    }
    @Override public String getFilePath() { return PATH; }
    @Override public ResourceUrl derive(String relative) { return this; }
    @Override public ResourceUrl changeFilePath(String path) { return this; }
    @Override public Map<String, String> getOverrides() { return Collections.emptyMap(); }
    @Override long getSize() { return 0; }
    @Override public boolean equals(Object other) { return other instanceof WurmCookUrl; }
    @Override public String toString() { return "wurm-cook:" + PATH; }
}
