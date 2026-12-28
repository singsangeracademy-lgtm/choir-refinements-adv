//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                     O t t a v a D i g i t                                      //
//                                                                                                //
//------------------------------------------------------------------------------------------------//
// <editor-fold defaultstate="collapsed" desc="hdr">
//
//  Copyright © Audiveris 2026. All rights reserved.
//
//  This program is free software: you can redistribute it and/or modify it under the terms of the
//  GNU Affero General Public License as published by the Free Software Foundation, either version
//  3 of the License, or (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
//  without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
//  See the GNU Affero General Public License for more details.
//
//  You should have received a copy of the GNU Affero General Public License along with this
//  program.  If not, see <http://www.gnu.org/licenses/>.
//------------------------------------------------------------------------------------------------//
// </editor-fold>
package org.audiveris.omr.sheet.clef;

import org.audiveris.omr.glyph.Glyph;

import ij.process.ByteProcessor;

import java.awt.Rectangle;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Class <code>OttavaDigit</code> recognizes the small "8" digit which is located right below a treble
 * clef, typically for a tenor voice.
 * <p>
 * This digit is much smaller than the clef, so a classifier working on the whole symbol can hardly
 * tell the difference with a standard clef.
 */
class OttavaDigit
{
    //~ Static fields/initializers -----------------------------------------------------------------

    // All values are specified as ratios of interline
    private static final double MIN_HEIGHT = 0.6;

    private static final double MAX_HEIGHT = 1.6;

    private static final double MIN_WIDTH = 0.3;

    private static final double MAX_WIDTH = 1.2;

    /** Maximum vertical distance between clef bottom and digit top. */
    private static final double MAX_GAP = 0.6;

    /** Maximum horizontal distance between clef center and digit center. */
    private static final double MAX_SHIFT = 0.7;

    //~ Constructors -------------------------------------------------------------------------------

    private OttavaDigit ()
    {
    }

    //~ Static Methods -----------------------------------------------------------------------------

    /**
     * Check whether the provided glyph is an ottava digit for the clef.
     *
     * @param glyph     the candidate glyph
     * @param clefBox   bounds of the clef glyph
     * @param interline staff interline
     * @return true if so
     */
    static boolean isBelow (Glyph glyph,
                            Rectangle clefBox,
                            int interline)
    {
        final Rectangle box = glyph.getBounds();
        final double gap = box.y - (clefBox.y + clefBox.height);
        final double shift = box.getCenterX() - clefBox.getCenterX();

        return (box.height >= (MIN_HEIGHT * interline)) //
                && (box.height <= (MAX_HEIGHT * interline)) //
                && (box.width >= (MIN_WIDTH * interline)) //
                && (box.width <= (MAX_WIDTH * interline)) //
                && (box.width < box.height) //
                && (gap >= 0) && (gap <= (MAX_GAP * interline)) //
                && (Math.abs(shift) <= (MAX_SHIFT * interline)) //
                && hasTwoStackedHoles(glyph);
    }

    /**
     * Check whether the glyph exhibits exactly two holes, one above the other, like an "8".
     * <p>
     * Thin strokes may be slightly broken, so a second attempt is made with thicker strokes.
     *
     * @param glyph the glyph to check
     * @return true if so
     */
    static boolean hasTwoStackedHoles (Glyph glyph)
    {
        final ByteProcessor buffer = glyph.getRunTable().getBuffer();

        return hasTwoStackedHoles(buffer) || hasTwoStackedHoles(thicken(buffer));
    }

    private static boolean hasTwoStackedHoles (ByteProcessor buffer)
    {
        final int width = buffer.getWidth();
        final int height = buffer.getHeight();
        final boolean[][] visited = new boolean[width][height];
        int holes = 0;
        double upperCenter = 0;
        double lowerCenter = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (visited[x][y] || (buffer.get(x, y) == 0)) {
                    continue;
                }

                // Browse this background region
                final Deque<int[]> points = new ArrayDeque<>();
                points.add(new int[] { x, y });
                visited[x][y] = true;

                boolean open = false;
                int count = 0;
                double sumY = 0;

                while (!points.isEmpty()) {
                    final int[] p = points.poll();
                    count++;
                    sumY += p[1];
                    open |= (p[0] == 0) || (p[1] == 0) || (p[0] == (width - 1))
                            || (p[1] == (height - 1));

                    for (int[] d : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                        final int nx = p[0] + d[0];
                        final int ny = p[1] + d[1];

                        if ((nx >= 0) && (nx < width) && (ny >= 0) && (ny < height)
                                && !visited[nx][ny] && (buffer.get(nx, ny) != 0)) {
                            visited[nx][ny] = true;
                            points.add(new int[] { nx, ny });
                        }
                    }
                }

                if (!open) {
                    if (++holes == 1) {
                        upperCenter = sumY / count;
                    } else {
                        lowerCenter = sumY / count;
                    }
                }
            }
        }

        return (holes == 2) && (upperCenter < (height / 2.0)) && (lowerCenter > (height / 2.0));
    }

    /**
     * Report a copy of the buffer, with foreground extended by one pixel in every direction.
     *
     * @param source the source buffer
     * @return the extended buffer
     */
    private static ByteProcessor thicken (ByteProcessor source)
    {
        final ByteProcessor target = new ByteProcessor(
                source.getWidth() + 2,
                source.getHeight() + 2);
        target.setValue(255);
        target.fill();

        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                if (source.get(x, y) == 0) {
                    for (int dy = 0; dy <= 2; dy++) {
                        for (int dx = 0; dx <= 2; dx++) {
                            target.set(x + dx, y + dy, 0);
                        }
                    }
                }
            }
        }

        return target;
    }
}
