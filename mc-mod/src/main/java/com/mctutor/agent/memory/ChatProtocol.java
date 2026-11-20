package com.mctutor.agent.memory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mctutor.client.engine.ChatMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * The chat contract with the model, free of game types so it is unit-tested: the prompt (persona,
 * compact memory, a short observation, recent turns) and the lenient parse of the JSON reply
 * {@code {"reply", "goal", "remember", "forget"}}. A reply that is not JSON is used as plain text.
 */
public final class ChatProtocol
{
    public static final int MEMORY_CHARS = 1400;

    /**
     * @param goals separate requests in the order to do them (empty for conversation)
     * @param now   true when the user wants the current task dropped for these goals
     */
    public record Reply(String reply, List<String> goals, boolean now, List<FactExtractor.Extracted> remember, List<String> forget)
    {
        public Reply(String reply, String goal, List<FactExtractor.Extracted> remember, List<String> forget)
        {
            this(reply, goal == null ? List.of() : List.of(goal), false, remember, forget);
        }

        /** The first goal, or null. */
        public String goal()
        {
            return goals.isEmpty() ? null : goals.get(0);
        }
    }

    private ChatProtocol()
    {
    }

    public static List<ChatMessage> build(String name, String owner, List<String> skills, CompanionMemory memory,
                                          String observation, String message)
    {
        return build(name, owner, skills, memory, observation, message, "");
    }

    /**
     * @param guides mod guide passages retrieved for the message (one per line), or empty; they
     *               let the companion answer questions about installed mods from their guides
     */
    public static List<ChatMessage> build(String name, String owner, List<String> skills, CompanionMemory memory,
                                          String observation, String message, String guides)
    {
        String system = "You are " + name + ", a Minecraft companion NPC who belongs to " + owner + ". You talk with "
                + owner + " and you can act in the world. To act, put a short plain-English goal in \"goal\" (for example "
                + "\"collect 10 oak logs\", \"build a small house\", \"follow me\", \"smelt 5 iron ingots\"); a planner turns it "
                + "into these skills: " + String.join(", ", skills) + ". The planner works out tools and materials a goal needs. "
                + "When the user asks for several separate things, put them in \"goals\" as a list in the order to do them "
                + "instead of \"goal\". New requests wait until the current task is done; set \"now\": true only when the user "
                + "says to stop or drop what you are doing. Leave \"goal\" null for plain conversation or questions. "
                + "Reply briefly (one or two sentences) in the language the user writes in, in character, and never claim to have "
                + "done something you only plan to do. Use the memory below to stay consistent with what you were told before.\n"
                + "Answer ONLY with JSON: {\"reply\": string, \"goal\": string or null, \"goals\": [string] (optional), "
                + "\"now\": boolean (optional), \"remember\": [{\"key\": string, \"text\": string}], "
                + "\"forget\": [string]}. Put in \"remember\" only lasting facts worth recalling later (names, preferences, promises, "
                + "requests, places), each as one short third-person sentence with a stable key such as \"user.name\" or "
                + "\"likes.wool_colour\"; use [] for small talk. Put keys the user asks you to forget in \"forget\".";
        StringBuilder user = new StringBuilder();
        String block = memory.promptBlock(MEMORY_CHARS);
        if (!block.isBlank())
        {
            user.append("Memory:\n").append(block);
        }
        user.append("Now: ").append(observation).append('\n');
        if (guides != null && !guides.isBlank())
        {
            user.append("Mod guides (notes on the installed mods; when the user asks how a modded thing works, answer from "
                    + "these rather than from memory, and say so if they do not cover it):\n").append(guides.strip()).append('\n');
        }
        List<CompanionMemory.Turn> recent = memory.recent();
        if (!recent.isEmpty())
        {
            user.append("Recent conversation:\n");
            recent.forEach(t -> user.append(t.role().equals("user") ? owner : name).append(": ").append(t.text()).append('\n'));
        }
        user.append(owner).append(" says: ").append(message);
        return List.of(ChatMessage.system(system), ChatMessage.user(user.toString()));
    }

    public static List<ChatMessage> summarize(String previous, List<CompanionMemory.Turn> turns, String name, String owner)
    {
        StringBuilder text = new StringBuilder();
        if (!previous.isBlank())
        {
            text.append("Summary so far: ").append(previous).append('\n');
        }
        turns.forEach(t -> text.append(t.role().equals("user") ? owner : name).append(": ").append(t.text()).append('\n'));
        return List.of(ChatMessage.system("Condense this conversation between a Minecraft player and their companion into at most "
                        + "80 words. Keep names, requests, promises, preferences, places and outcomes; drop greetings and filler. "
                        + "Plain text only."),
                ChatMessage.user(text.toString()));
    }

    public static Reply parse(String raw)
    {
        String text = raw == null ? "" : raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start)
        {
            try
            {
                JsonObject o = JsonParser.parseString(text.substring(start, end + 1)).getAsJsonObject();
                String reply = o.has("reply") && !o.get("reply").isJsonNull() ? o.get("reply").getAsString() : "";
                String goal = o.has("goal") && !o.get("goal").isJsonNull() ? o.get("goal").getAsString().trim() : null;
                List<FactExtractor.Extracted> remember = new ArrayList<>();
                for (JsonElement e : array(o, "remember"))
                {
                    if (e.isJsonObject() && e.getAsJsonObject().has("key") && e.getAsJsonObject().has("text"))
                    {
                        remember.add(new FactExtractor.Extracted(e.getAsJsonObject().get("key").getAsString(),
                                e.getAsJsonObject().get("text").getAsString()));
                    }
                }
                List<String> forget = new ArrayList<>();
                array(o, "forget").forEach(e -> forget.add(e.getAsString()));
                List<String> goals = new ArrayList<>();
                for (JsonElement e : array(o, "goals"))
                {
                    if (e.isJsonPrimitive())
                    {
                        addGoal(goals, e.getAsString());
                    }
                }
                if (goals.isEmpty() && goal != null)
                {
                    addGoal(goals, goal);
                }
                boolean now = o.has("now") && o.get("now").isJsonPrimitive() && o.get("now").getAsBoolean();
                return new Reply(reply, List.copyOf(goals), now && !goals.isEmpty(), List.copyOf(remember), List.copyOf(forget));
            }
            catch (RuntimeException ignored)
            {
                // fall through to plain text
            }
        }
        return new Reply(text, null, List.of(), List.of());
    }

    /** At most this many goals are taken from one reply. */
    public static final int MAX_GOALS = 5;

    private static void addGoal(List<String> goals, String text)
    {
        String goal = text == null ? "" : text.trim();
        if (!goal.isEmpty() && !goal.equalsIgnoreCase("null") && goals.size() < MAX_GOALS && !goals.contains(goal))
        {
            goals.add(goal);
        }
    }

    private static JsonArray array(JsonObject o, String key)
    {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }
}
