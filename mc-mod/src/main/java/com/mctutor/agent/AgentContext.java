package com.mctutor.agent;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.observe.WorldObserver;
import net.minecraft.server.level.ServerLevel;

/** What a skill may touch: the companion, its level and its world observer. Server thread only. */
public record AgentContext(CompanionEntity companion, WorldObserver observer)
{
    public ServerLevel level()
    {
        return companion.serverLevel();
    }

    public long gameTime()
    {
        return level().getGameTime();
    }
}
