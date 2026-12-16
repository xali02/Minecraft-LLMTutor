package com.mctutor.client.book;

import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestKind;

import java.util.ArrayList;
import java.util.List;

/**
 * The outline of a quest node: a square for an item quest, a circle for a task quest, a star for
 * a lesson's milestone and a hexagon for a boss. {@link #spans} gives the pixels to fill, so the
 * screen draws any shape with plain rectangles.
 */
public enum NodeShape
{
    SQUARE,
    CIRCLE,
    STAR,
    HEXAGON;

    /** Ratio of a star's inner corners to its tips; wide enough to hold an item icon. */
    private static final double STAR_INNER = 0.55;

    /** A boss quest is a hexagon; otherwise a milestone is a star, an item quest a square and any other quest a circle. */
    public static NodeShape of(Quest quest, boolean milestone)
    {
        if (quest.kind() == QuestKind.KILL_ENTITY)
        {
            return HEXAGON;
        }
        if (milestone)
        {
            return STAR;
        }
        return quest.kind().targetsItem() ? SQUARE : CIRCLE;
    }

    /**
     * The shape of {@code radius} around the origin as horizontal runs of pixels, one
     * {@code {y, x0, x1}} per run with {@code x1} exclusive; a row of a star can hold two runs.
     */
    public List<int[]> spans(int radius)
    {
        List<int[]> out = new ArrayList<>();
        if (radius <= 0)
        {
            return out;
        }
        if (this == SQUARE)
        {
            for (int y = -radius; y < radius; y++)
            {
                out.add(new int[]{y, -radius, radius});
            }
            return out;
        }
        if (this == CIRCLE)
        {
            for (int y = -radius; y < radius; y++)
            {
                double yc = y + 0.5;
                double half = Math.sqrt(Math.max(0, radius * (double) radius - yc * yc));
                int x0 = (int) Math.ceil(-half - 0.5);
                int x1 = (int) Math.floor(half - 0.5) + 1;
                if (x1 > x0)
                {
                    out.add(new int[]{y, x0, x1});
                }
            }
            return out;
        }
        // Both shapes are mirror images left to right: cross the left half's outline and mirror each crossing.
        double[][] polygon = this == STAR ? star(radius) : hexagon(radius);
        for (int y = -radius; y < radius; y++)
        {
            double yc = y + 0.5;
            List<Double> crossings = new ArrayList<>();
            for (int i = 0; i < polygon.length; i++)
            {
                double[] a = polygon[i];
                double[] b = polygon[(i + 1) % polygon.length];
                if (a[0] > 1e-9 || b[0] > 1e-9)
                {
                    continue;
                }
                if ((a[1] <= yc && yc < b[1]) || (b[1] <= yc && yc < a[1]))
                {
                    double x = Math.min(0, a[0] + (yc - a[1]) * (b[0] - a[0]) / (b[1] - a[1]));
                    crossings.add(x);
                    crossings.add(-x);
                }
            }
            crossings.sort(Double::compare);
            for (int i = 0; i + 1 < crossings.size(); i += 2)
            {
                int x0 = (int) Math.ceil(crossings.get(i) - 0.5);
                int x1 = (int) Math.floor(crossings.get(i + 1) - 0.5) + 1;
                if (x1 > x0)
                {
                    out.add(new int[]{y, x0, x1});
                }
            }
        }
        return out;
    }

    /** A five-pointed star with a tip at the top, moved down so it is as high above the centre as below. */
    private static double[][] star(int radius)
    {
        double shift = radius * (1 - Math.cos(Math.PI / 5)) / 2;
        double[][] points = new double[10][];
        for (int i = 0; i < 10; i++)
        {
            double r = i % 2 == 0 ? radius : radius * STAR_INNER;
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            points[i] = new double[]{r * Math.cos(angle), r * Math.sin(angle) + shift};
        }
        return points;
    }

    /** A hexagon with flat top and bottom. */
    private static double[][] hexagon(int radius)
    {
        double[][] points = new double[6][];
        for (int i = 0; i < 6; i++)
        {
            double angle = i * Math.PI / 3;
            points[i] = new double[]{radius * Math.cos(angle), radius * Math.sin(angle)};
        }
        return points;
    }
}
