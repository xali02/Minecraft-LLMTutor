package com.mctutor.client.engine;

/**
 * Failure talking to DeepSeek (missing key, timeout, HTTP error, bad body).
 */
public final class DeepSeekException extends RuntimeException
{
    public DeepSeekException(String message)
    {
        super(message);
    }

    public DeepSeekException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
