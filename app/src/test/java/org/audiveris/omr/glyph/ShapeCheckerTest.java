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
package org.audiveris.omr.glyph;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.awt.Rectangle;

/**
 * Class <code>ShapeCheckerTest</code> checks the box of tuplet candidates.
 */
public class ShapeCheckerTest
{
    /** A digit is about as wide as high, even in italic font. */
    @Test
    public void testDigit ()
    {
        assertFalse(ShapeChecker.isFlatTuplet(new Rectangle(0, 0, 14, 22)));
        assertFalse(ShapeChecker.isFlatTuplet(new Rectangle(0, 0, 20, 23)));
        assertFalse(ShapeChecker.isFlatTuplet(new Rectangle(0, 0, 26, 22)));
    }

    /** The open end of a wedge is no digit. */
    @Test
    public void testPieceOfWedge ()
    {
        assertTrue(ShapeChecker.isFlatTuplet(new Rectangle(0, 0, 46, 15)));
    }
}
