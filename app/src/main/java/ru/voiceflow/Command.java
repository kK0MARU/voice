package ru.voiceflow;

import java.util.*;

/** Pure Java command matching, independent of Android. */
public final class Command {
    public final String id, name, action;
    public final List<String> phrases;
    public final boolean enabled;
    public Command(String id, String name, String action, List<String> phrases, boolean enabled) {
        this.id = id; this.name = name; this.action = action;
        this.phrases = Collections.unmodifiableList(new ArrayList<>(phrases)); this.enabled = enabled;
    }
    public static String normalize(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll(" +", " ");
    }
    public static List<String> parsePhrases(String input) {
        LinkedHashMap<String,String> unique = new LinkedHashMap<>();
        for (String p : input.split("[;\\r\\n]+")) {
            String key = normalize(p);
            if (!key.isEmpty()) unique.putIfAbsent(key, p.trim());
        }
        return new ArrayList<>(unique.values());
    }
    public static Command match(List<Command> commands, String spoken) {
        if (spoken == null || spoken.contains("[unk]")) return null;
        String key = normalize(spoken);
        if (key.isEmpty()) return null;
        for (Command c : commands) if (c.enabled) for (String p : c.phrases)
            if (key.equals(normalize(p))) return c;
        return null;
    }
    public static String duplicate(List<Command> commands, String ignoredId, List<String> phrases) {
        for (Command c : commands) if (!c.id.equals(ignoredId)) for (String p : c.phrases)
            for (String q : phrases) if (normalize(p).equals(normalize(q))) return p;
        return null;
    }
    public static final class Cooldown {
        private String lastId = ""; private long lastTime = -1;
        public boolean allow(String id, long now) {
            if (id.equals(lastId) && lastTime >= 0 && now - lastTime < 1800) return false;
            lastId = id; lastTime = now; return true;
        }
    }
}
