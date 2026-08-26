package com.mctutor.client.context.activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * In-memory ring buffer of recent player activities.
 * Enforces both a fixed event count and a rolling time window; thread-safe for
 * concurrent Forge event handlers.
 */
public final class ActivityLog
{
    public static final int DEFAULT_CAPACITY = 256;
    public static final long DEFAULT_TIME_WINDOW_MS = 10 * 60 * 1000L;

    private final int capacity;
    private final long timeWindowMs;
    private final ActivityEvent[] buffer;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private int head;
    private int size;

    public ActivityLog()
    {
        this(DEFAULT_CAPACITY, DEFAULT_TIME_WINDOW_MS);
    }

    public ActivityLog(int capacity, long timeWindowMs)
    {
        if (capacity <= 0)
        {
            throw new IllegalArgumentException("capacity must be positive");
        }
        if (timeWindowMs <= 0)
        {
            throw new IllegalArgumentException("timeWindowMs must be positive");
        }

        this.capacity = capacity;
        this.timeWindowMs = timeWindowMs;
        this.buffer = new ActivityEvent[capacity];
    }

    public int capacity()
    {
        return capacity;
    }

    public long timeWindowMillis()
    {
        return timeWindowMs;
    }

    /**
     * Appends an event, overwriting the oldest entry when at capacity.
     */
    public void append(ActivityEvent event)
    {
        if (event == null)
        {
            throw new NullPointerException("event");
        }

        lock.writeLock().lock();
        try
        {
            if (size < capacity)
            {
                buffer[indexOf(size)] = event;
                size++;
            }
            else
            {
                buffer[head] = event;
                head = nextIndex(head);
            }
        }
        finally
        {
            lock.writeLock().unlock();
        }
    }

    /**
     * Returns events within the configured time window, oldest first.
     */
    public List<ActivityEvent> snapshot()
    {
        lock.readLock().lock();
        try
        {
            long cutoff = System.currentTimeMillis() - timeWindowMs;
            List<ActivityEvent> events = new ArrayList<>(size);

            for (int i = 0; i < size; i++)
            {
                ActivityEvent event = buffer[indexOf(i)];
                if (event != null && event.timestampMillis() >= cutoff)
                {
                    events.add(event);
                }
            }

            return Collections.unmodifiableList(events);
        }
        finally
        {
            lock.readLock().unlock();
        }
    }

    /**
     * Number of events currently stored (may include entries outside the time window).
     */
    public int storedCount()
    {
        lock.readLock().lock();
        try
        {
            return size;
        }
        finally
        {
            lock.readLock().unlock();
        }
    }

    /**
     * Clears all stored events.
     */
    public void clear()
    {
        lock.writeLock().lock();
        try
        {
            for (int i = 0; i < capacity; i++)
            {
                buffer[i] = null;
            }
            head = 0;
            size = 0;
        }
        finally
        {
            lock.writeLock().unlock();
        }
    }

    private int indexOf(int offsetFromOldest)
    {
        return (head + offsetFromOldest) % capacity;
    }

    private int nextIndex(int index)
    {
        return (index + 1) % capacity;
    }
}
