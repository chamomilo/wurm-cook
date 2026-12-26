package com.wurmonline.client.renderer.gui;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;

/** Only explicit check marks persist. Keep the existing file and tool keys. */
final class CookPins {
    private static final Path FILE=Paths.get("mods","wurm-cook","tool-pins.properties");
    private static final Logger LOG=Logger.getLogger("wurm-cook");
    private final Map<String,Long> ids=new HashMap<>();
    private String profile;

    void use(String server,String player) {
        if (CookTargets.blank(player)) return;
        String key=(server==null?"":server)+"/"+player+"/";
        if (key.equals(profile)) return;
        profile=key;
        ids.clear();
        try {
            Properties saved=read();
            for (String name:saved.stringPropertyNames()) {
                if (!name.startsWith(profile)) continue;
                try {
                    long id=Long.parseLong(saved.getProperty(name));
                    String slot=name.substring(profile.length());
                    if (id>0 || id==CookTargets.MAIN && slot.startsWith("receiver.")) ids.put(slot,id);
                } catch (NumberFormatException ignored) { /* Skip only the damaged entry. */ }
            }
        } catch (IOException | IllegalArgumentException e) {
            LOG.warning("Cannot read Cooking pins: "+e.getMessage());
        }
    }

    long get(String slot) { return ids.getOrDefault(slot,0L); }

    void toggle(String slot,long id) {
        if (get(slot)==id) ids.remove(slot);
        else ids.put(slot,id);
        if (profile==null) return;
        try {
            Properties saved=read();
            if (get(slot)==0) saved.remove(profile+slot);
            else saved.setProperty(profile+slot,Long.toString(id));
            Files.createDirectories(FILE.getParent());
            Path tmp=Files.createTempFile(FILE.getParent(),"tool-pins-",".tmp");
            try {
                try (Writer out=Files.newBufferedWriter(tmp)) { saved.store(out,"WURM KITCHEN recipe pins"); }
                try {
                    Files.move(tmp,FILE,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp,FILE,StandardCopyOption.REPLACE_EXISTING);
                }
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException | IllegalArgumentException e) {
            LOG.warning("Cannot save Cooking pins: "+e.getMessage());
        }
    }

    private static Properties read() throws IOException {
        Properties saved=new Properties();
        if (Files.isRegularFile(FILE)) {
            try (Reader in=Files.newBufferedReader(FILE)) { saved.load(in); }
        }
        return saved;
    }
}
