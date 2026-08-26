package com.mctutor.client.engine;

/**
 * Retrieved knowledge snippet for the prompt (Facts/RAG later).
 * Empty list is valid for the current milestone.
 *
 * @param source  evidence id, e.g. {@code recipe:oak_planks}
 * @param content human-readable evidence text
 */
public record PromptEvidence(String source, String content)
{
}
