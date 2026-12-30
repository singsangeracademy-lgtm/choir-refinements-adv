//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                              L e d g e r s B u i l d e r T e s t                               //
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
package org.audiveris.omr.sheet.ledger;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

import ij.process.ByteProcessor;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

/**
 * Check that a slice of note head is not mistaken for a ledger.
 */
public class LedgersBuilderTest
{
    private static final int MIN_LENGTH = 3;

    private static final int MAX_HEIGHT = 8;

    /** Head of 20x16 pixels, with a stem on its right side. */
    private static final Rectangle HEAD = new Rectangle(30, 40, 20, 16);

    @Test
    public void testHeadSlice ()
    {
        assertFalse(isProtruding(null, new Rectangle(30, 45, 20, 6)));
    }

    @Test
    public void testLedgerThroughHead ()
    {
        final Rectangle ledger = new Rectangle(23, 46, 34, 4);
        assertTrue(isProtruding(ledger, ledger));
    }

    @Test
    public void testLedgerAloneOrOneSided ()
    {
        final Rectangle alone = new Rectangle(60, 46, 34, 4);
        assertTrue(isProtruding(alone, alone));

        final Rectangle left = new Rectangle(23, 46, 27, 4);
        assertTrue(isProtruding(left, left));

        final Rectangle right = new Rectangle(30, 46, 27, 4);
        assertTrue(isProtruding(right, right));
    }

    private boolean isProtruding (Rectangle ledger,
                                  Rectangle candidate)
    {
        final BufferedImage image = new BufferedImage(100, 80, BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 100, 80);
        g.setColor(Color.BLACK);
        g.fillOval(HEAD.x, HEAD.y, HEAD.width, HEAD.height);
        g.fillRect((HEAD.x + HEAD.width) - 3, 0, 3, HEAD.y + (HEAD.height / 2));

        if (ledger != null) {
            g.fill(ledger);
        }

        g.dispose();

        return LedgersBuilder.isProtruding(
                new ByteProcessor(image),
                candidate,
                MIN_LENGTH,
                MAX_HEIGHT);
    }
}
