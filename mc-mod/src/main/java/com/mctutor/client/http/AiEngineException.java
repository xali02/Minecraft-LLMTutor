package com.mctutor.client.http;

/**
 * Extends RuntimeException, custom exception
 */
public final class AiEngineException extends RuntimeException
{
    public AiEngineException(String message)
    {
        super(message);
    }
}
