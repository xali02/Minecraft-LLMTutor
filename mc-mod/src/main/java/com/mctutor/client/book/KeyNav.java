package com.mctutor.client.book;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Keyboard moves in the book: the arrow keys step along a lesson's path, Tab cycles the lessons
 * of a chapter.
 */
public final class KeyNav
{
    private KeyNav()
    {
    }

    /** The quest ids of a lesson path from top to bottom, the order the arrow keys follow. */
    public static List<String> pathOrder(LessonPath.Layout layout)
    {
        return layout.nodes().stream().sorted(Comparator.comparingInt(LessonPath.Node::row))
                .map(LessonPath.Node::questId).toList();
    }

    /**
     * The item {@code delta} steps from {@code current} in {@code order}, stopping at either end.
     * With nothing selected (or a selection not in the list) a step forward selects the first item
     * and a step back the last. Empty for an empty list.
     */
    public static Optional<String> step(List<String> order, String current, int delta)
    {
        if (order.isEmpty())
        {
            return Optional.empty();
        }
        int at = current == null ? -1 : order.indexOf(current);
        if (at < 0)
        {
            return Optional.of(delta >= 0 ? order.get(0) : order.get(order.size() - 1));
        }
        return Optional.of(order.get(Math.max(0, Math.min(order.size() - 1, at + delta))));
    }

    /** The index {@code delta} places from {@code index} among {@code count}, wrapping around; 0 when there is none. */
    public static int cycle(int index, int count, int delta)
    {
        return count <= 0 ? 0 : Math.floorMod(index + delta, count);
    }
}
