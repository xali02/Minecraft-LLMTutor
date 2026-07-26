# MCTutor

MCTutor is an in-game AI tutor for Minecraft. Type a question with `/aitutor` in natural language, the mod gathers what's happening in your world—inventory, biome, dimension, position, installed mods, then sends it to a local Python service to call LLMs (currently support DeepSeek-V4-Flash. The answer comes back in chat.

## What's in this repo

The project is split into two parts:

`mc-mod/` — a Forge 1.20.1 mod that runs inside the game. It collects in-game context, calls the AI service over HTTP, and teachs how to play! Give a better insight in understanding the game. 

`ai-engine/` — a Python service that handles reasoning, knowledge lookup, and LLM calls. Implementation is still in progress.

## How it works

Simply run `/aitutor <question>`, the mod collects a snapshot of your game state, and you'll get the answer in the chat.

The request carries your question plus context: block position, dimension, biome, inventory, and mod list. The response includes `answer`, `sources`, `confidence`, and `next_steps` as JSON fields.

## Getting started

You need **JDK 17** (Eclipse Temurin) for the mod and **Python 3.12** for the AI engine. The Forge MDK (1.20.1, Forge 47.4.10) is already bundled under `mc-mod/`.

**The repo is still under construction. Check later to meet the aitutor!**