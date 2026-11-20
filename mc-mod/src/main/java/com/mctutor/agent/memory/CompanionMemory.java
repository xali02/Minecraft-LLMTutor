package com.mctutor.agent.memory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mctutor.agent.zone.ZonePolicy;

/**
 * What one companion remembers, kept small on purpose so it can go into every chat prompt:
 * condensed facts about the user (name, likes, instructions), a rolling summary of older
 * conversation, the last few turns verbatim, and game information (named places, recent events,
 * counters). Pure data with JSON round-trip; no Minecraft types, so it is unit-tested directly.
 */
public final class CompanionMemory
{
    public static final int MAX_FACTS = 40;
    public static final int MAX_RECENT = 10;
    public static final int MAX_EVENTS = 20;
    public static final int MAX_PLACES = 24;
    public static final int MAX_SUMMARY = 700;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class Fact
    {
        public String key;
        public String text;
        public long updated;
        public int mentions;

        Fact(String key, String text, long updated)
        {
            this.key = key;
            this.text = text;
            this.updated = updated;
            this.mentions = 1;
        }
    }

    public record Turn(String role, String text, long time)
    {
    }

    public record Place(String dimension, int x, int y, int z, String note)
    {
        String describe()
        {
            return x + " " + y + " " + z + (dimension.equals("minecraft:overworld") ? "" : " in " + dimension)
                    + (note == null || note.isBlank() ? "" : " (" + note + ")");
        }
    }

    private final Map<String, Fact> facts = new LinkedHashMap<>();
    private String summary = "";
    private final List<Turn> recent = new ArrayList<>();
    private final Map<String, Place> places = new LinkedHashMap<>();
    private final List<String> events = new ArrayList<>();
    private final Map<String, Integer> counters = new LinkedHashMap<>();
    private List<ZonePolicy.Zone> zones = new ArrayList<>();
    private String zoneMode = "auto";
    private String stance = "defensive";

    /** Adds or refreshes a fact; the key decides what counts as the same fact. Returns true if it is new or changed. */
    public synchronized boolean remember(String key, String text, long now)
    {
        String k = normalize(key);
        String t = text.trim();
        if (k.isEmpty() || t.isEmpty())
        {
            return false;
        }
        Fact existing = facts.get(k);
        if (existing != null)
        {
            boolean changed = !existing.text.equals(t);
            existing.text = t;
            existing.updated = now;
            existing.mentions++;
            return changed;
        }
        facts.put(k, new Fact(k, t, now));
        while (facts.size() > MAX_FACTS)
        {
            // Evict the least reinforced, oldest fact.
            facts.values().stream().min(Comparator.comparingInt((Fact f) -> f.mentions).thenComparingLong(f -> f.updated))
                    .ifPresent(f -> facts.remove(f.key));
        }
        return true;
    }

    public synchronized boolean forget(String key)
    {
        if (key.equals("all"))
        {
            boolean any = !facts.isEmpty();
            facts.clear();
            summary = "";
            recent.clear();
            return any;
        }
        return facts.remove(normalize(key)) != null;
    }

    public synchronized List<Fact> facts()
    {
        return List.copyOf(facts.values());
    }

    public synchronized void addTurn(String role, String text, long now)
    {
        recent.add(new Turn(role, text.length() > 400 ? text.substring(0, 400) + "..." : text, now));
    }

    /** True when older turns should be folded into the summary. */
    public synchronized boolean needsCompaction()
    {
        return recent.size() > MAX_RECENT;
    }

    /** Removes and returns the turns that should be folded into the summary, keeping the newest four. */
    public synchronized List<Turn> takeOldTurns()
    {
        int keep = Math.min(4, recent.size());
        List<Turn> old = new ArrayList<>(recent.subList(0, recent.size() - keep));
        recent.subList(0, recent.size() - keep).clear();
        return old;
    }

    public synchronized void setSummary(String text)
    {
        String t = text.trim();
        summary = t.length() > MAX_SUMMARY ? t.substring(t.length() - MAX_SUMMARY) : t;
    }

    public synchronized String summary()
    {
        return summary;
    }

    public synchronized List<Turn> recent()
    {
        return List.copyOf(recent);
    }

    public synchronized void setPlace(String name, Place place)
    {
        places.remove(normalize(name));
        places.put(normalize(name), place);
        while (places.size() > MAX_PLACES)
        {
            places.remove(places.keySet().iterator().next());
        }
    }

    public synchronized Map<String, Place> places()
    {
        return Map.copyOf(places);
    }

    public synchronized void addEvent(String event)
    {
        events.add(event.length() > 160 ? event.substring(0, 160) + "..." : event);
        while (events.size() > MAX_EVENTS)
        {
            events.remove(0);
        }
    }

    public synchronized List<String> events()
    {
        return List.copyOf(events);
    }

    public synchronized void count(String counter, int amount)
    {
        counters.merge(counter, amount, Integer::sum);
    }

    public synchronized Map<String, Integer> counters()
    {
        return Map.copyOf(counters);
    }

    public static final int MAX_ZONES = 16;

    /** Adds or replaces a zone by name. */
    public synchronized void setZone(ZonePolicy.Zone zone)
    {
        zones().removeIf(z -> z.name().equals(zone.name()));
        zones.add(zone);
        while (zones.size() > MAX_ZONES)
        {
            zones.remove(0);
        }
    }

    public synchronized boolean removeZone(String name)
    {
        return zones().removeIf(z -> z.name().equals(name));
    }

    public synchronized List<ZonePolicy.Zone> zoneList()
    {
        return List.copyOf(zones());
    }

    private List<ZonePolicy.Zone> zones()
    {
        if (zones == null)
        {
            zones = new ArrayList<>(); // memory files written before zones existed
        }
        return zones;
    }

    public synchronized ZonePolicy.Mode zoneMode()
    {
        return ZonePolicy.Mode.parse(zoneMode).orElse(ZonePolicy.Mode.AUTO);
    }

    public synchronized void setZoneMode(ZonePolicy.Mode mode)
    {
        zoneMode = mode.id();
    }

    /** Combat stance id: passive, defensive or aggressive. */
    public synchronized String stance()
    {
        return stance == null || stance.isBlank() ? "defensive" : stance;
    }

    public synchronized void setStance(String stance)
    {
        this.stance = stance;
    }

    /** Remembered places as zone landmarks. */
    public synchronized List<ZonePolicy.Landmark> landmarks()
    {
        List<ZonePolicy.Landmark> out = new ArrayList<>();
        places.forEach((name, p) -> out.add(new ZonePolicy.Landmark(name, p.dimension(), p.x(), p.y(), p.z())));
        return out;
    }

    /**
     * Compact memory text for a prompt, newest information first, cut at {@code maxChars}. Facts and
     * places come before events because they are what makes the companion seem to remember.
     */
    public synchronized String promptBlock(int maxChars)
    {
        StringBuilder out = new StringBuilder();
        if (!facts.isEmpty())
        {
            out.append("About the user:\n");
            facts.values().stream().sorted(Comparator.comparingLong((Fact f) -> f.updated).reversed())
                    .forEach(f -> out.append("- ").append(f.text).append('\n'));
        }
        if (!places.isEmpty())
        {
            out.append("Known places:\n");
            places.forEach((name, p) -> out.append("- ").append(name).append(": ").append(p.describe()).append('\n'));
        }
        if (!zones().isEmpty())
        {
            out.append("Areas (").append(zoneMode().id()).append(" mode):\n");
            zones.forEach(z -> out.append("- ").append(z.describe()).append('\n'));
        }
        if (!summary.isBlank())
        {
            out.append("Earlier conversation: ").append(summary).append('\n');
        }
        if (!events.isEmpty())
        {
            out.append("Recent events:\n");
            List<String> newest = new ArrayList<>(events);
            java.util.Collections.reverse(newest);
            newest.stream().limit(8).forEach(e -> out.append("- ").append(e).append('\n'));
        }
        if (!counters.isEmpty())
        {
            out.append("Totals: ");
            counters.forEach((k, v) -> out.append(k).append(' ').append(v).append(", "));
            out.setLength(out.length() - 2);
            out.append('\n');
        }
        return out.length() > maxChars ? out.substring(0, maxChars) + "..." : out.toString();
    }

    public synchronized String toJson()
    {
        return GSON.toJson(this);
    }

    public static CompanionMemory fromJson(String json)
    {
        CompanionMemory memory = GSON.fromJson(json, CompanionMemory.class);
        return memory == null ? new CompanionMemory() : memory;
    }

    static String normalize(String key)
    {
        return key.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", "_");
    }
}
