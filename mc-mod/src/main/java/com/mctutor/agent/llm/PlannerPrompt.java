package com.mctutor.agent.llm;

import com.mctutor.client.engine.ChatMessage;

import java.util.ArrayList;
import java.util.List;

/** Builds the planning conversation. Pure string assembly so it can be tested and reused. */
public final class PlannerPrompt
{
    private PlannerPrompt()
    {
    }

    public static String systemPrompt(List<SkillSpec> catalog, String knowledge)
    {
        StringBuilder out = new StringBuilder();
        out.append("""
                You are the planner of a Minecraft companion NPC. You do not move or act yourself:
                you choose a short sequence of skills, and the game executes and verifies them.
                Each skill reports a verified result; if one fails you will be asked to replan with the reason.

                Rules:
                - Use only the skills listed below, with exactly the listed arguments.
                - Use full ids like minecraft:oak_log. Counts are totals for that step.
                - Prefer few, concrete steps (at most 12). Do not repeat a step that just failed the same way;
                  change the approach (another block variant, get a tool first, look elsewhere) or give up.
                - Order steps by dependency: get the tool, materials and fuel a step needs before that step
                  (logs -> planks -> crafting table and sticks -> wooden pickaxe -> stone -> furnace...).
                  The game also inserts missing tools and materials by itself when a step reports them missing.
                - Movement opens doors and gates, climbs, and where the player's zone rules allow, breaks or
                  places blocks to reach a target; a target reported unreachable needs another approach.
                - If the goal is already satisfied or impossible with these skills, return "done": true and say why
                  in "thought". Never claim something happened that a skill result did not report.
                - Reply with ONE JSON object and nothing else:
                  {"thought": "<one sentence>", "done": false, "steps": [{"skill": "<name>", "args": {...}}]}

                Skills:
                """);
        catalog.forEach(spec -> out.append(spec.promptLine()).append('\n'));
        if (knowledge != null && !knowledge.isBlank())
        {
            out.append("\nGame knowledge:\n").append(knowledge).append('\n');
        }
        return out.toString();
    }

    public static List<ChatMessage> build(List<SkillSpec> catalog, String knowledge, String goal, String observation,
                                          List<String> history, String feedback)
    {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(systemPrompt(catalog, knowledge)));
        StringBuilder user = new StringBuilder();
        user.append("Goal from the player: ").append(goal).append("\n\nCurrent world state (observed):\n")
                .append(observation).append('\n');
        if (!history.isEmpty())
        {
            user.append("\nWhat happened so far:\n");
            history.stream().skip(Math.max(0, history.size() - 12)).forEach(line -> user.append("- ").append(line).append('\n'));
        }
        if (feedback != null && !feedback.isBlank())
        {
            user.append("\nReplan needed because: ").append(feedback).append('\n');
        }
        user.append("\nReturn the JSON plan for the remaining work.");
        messages.add(ChatMessage.user(user.toString()));
        return messages;
    }

    /** Follow-up message asking the model to fix an invalid plan. */
    public static ChatMessage correction(List<String> errors)
    {
        return ChatMessage.user("Your plan was rejected by the validator:\n- " + String.join("\n- ", errors)
                + "\nReturn a corrected JSON object only.");
    }
}
