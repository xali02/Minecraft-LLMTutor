package com.mctutor.agent.llm;

import java.util.List;

/**
 * What the LLM is told about one plannable skill, and what the validator enforces.
 * Pure data: no Minecraft classes, so validation is unit-testable.
 */
public record SkillSpec(String name, String description, List<Param> params)
{
    public enum Type
    {
        INT, STRING, BLOCK_ID, ITEM_ID, ENTITY_ID
    }

    public record Param(String name, Type type, boolean required, int min, int max, String description)
    {
        public static Param integer(String name, int min, int max, boolean required, String description)
        {
            return new Param(name, Type.INT, required, min, max, description);
        }

        public static Param id(String name, Type type, boolean required, String description)
        {
            return new Param(name, type, required, 0, 0, description);
        }
    }

    public SkillSpec
    {
        params = List.copyOf(params);
    }

    /** One line per skill for the prompt, e.g. {@code gather_blocks(block: block id, count: 1..64)}. */
    public String promptLine()
    {
        StringBuilder out = new StringBuilder("- ").append(name).append('(');
        for (int i = 0; i < params.size(); i++)
        {
            Param p = params.get(i);
            out.append(i == 0 ? "" : ", ").append(p.name()).append(p.required() ? "" : "?").append(": ");
            out.append(switch (p.type())
            {
                case INT -> "int " + p.min() + ".." + p.max();
                case STRING -> "string";
                case BLOCK_ID -> "block id";
                case ITEM_ID -> "item id";
                case ENTITY_ID -> "entity type id";
            });
        }
        return out.append(") - ").append(description).toString();
    }
}
