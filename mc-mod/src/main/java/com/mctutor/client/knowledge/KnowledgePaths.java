package com.mctutor.client.knowledge;

import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;

/**
 * Default on-disk location of the knowledge pack ({@code <gamedir>/mctutor-knowledge}).
 */
public final class KnowledgePaths
{
    public static final String DIRECTORY_NAME = "mctutor-knowledge";

    private KnowledgePaths()
    {
    }

    public static Path exportDir()
    {
        return FMLPaths.GAMEDIR.get().resolve(DIRECTORY_NAME);
    }
}
