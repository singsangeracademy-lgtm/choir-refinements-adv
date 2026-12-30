//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  D o t F a c t o r y T e s t                                   //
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
package org.audiveris.omr.sheet.symbol;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Check the minimum distance between a dot and a staff line, in a low resolution image.
 */
public class DotFactoryTest
{
    private static final double INTERLINE = 16;

    private static final double LINE_THICKNESS = 5;

    private static final double DOT_HEIGHT = 9;

    @Test
    public void testDotApartFromLine ()
    {
        assertTrue(isFarFromLine((INTERLINE - DOT_HEIGHT) / 2, INTERLINE - (DOT_HEIGHT / 2)));
    }

    @Test
    public void testDotTouchingLine ()
    {
        // Glyph includes the whole line thickness, plus the dot itself
        final double top = -LINE_THICKNESS / 2;
        final double bottom = (LINE_THICKNESS / 2) + DOT_HEIGHT;

        // Line ordinate is not known better than half a pixel
        for (double error : new double[] { -0.5, 0, 0.5 }) {
            assertTrue(isFarFromLine(top + error, bottom + error));
        }
    }

    @Test
    public void testPieceOfLine ()
    {
        assertFalse(isFarFromLine(-LINE_THICKNESS / 2, LINE_THICKNESS / 2));
        assertFalse(isFarFromLine(-LINE_THICKNESS / 2, LINE_THICKNESS));
    }

    /** All ordinates are relative to the middle of staff line. */
    private boolean isFarFromLine (double top,
                                   double bottom)
    {
        return DotFactory.isFarFromLine(((top + bottom) / 2) / INTERLINE);
    }
}
