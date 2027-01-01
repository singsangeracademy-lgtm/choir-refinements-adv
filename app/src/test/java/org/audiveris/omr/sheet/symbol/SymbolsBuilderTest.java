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

import org.audiveris.omr.classifier.Evaluation;
import org.audiveris.omr.glyph.Shape;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.awt.Rectangle;

/**
 * Class <code>SymbolsBuilderTest</code> checks when a low-graded eighth rest is accepted.
 */
public class SymbolsBuilderTest
{
    private static final int INTERLINE = 19;

    private static final Rectangle BOX = new Rectangle(0, 0, 21, 40);

    private static Evaluation[] evals (Shape first,
                                       double firstGrade,
                                       Shape second,
                                       double secondGrade)
    {
        return new Evaluation[]
        {
                new Evaluation(first, firstGrade),
                new Evaluation(second, secondGrade) };
    }

    @Test
    public void testClearWinner ()
    {
        final Evaluation[] evals = evals(Shape.EIGHTH_REST, 0.46, Shape.FLAG_1, 0.03);
        assertTrue(SymbolsBuilder.isClearRest(evals, BOX, INTERLINE));
    }

    @Test
    public void testCloseSecond ()
    {
        final Evaluation[] evals = evals(Shape.EIGHTH_REST, 0.46, Shape.FLAG_1, 0.2);
        assertFalse(SymbolsBuilder.isClearRest(evals, BOX, INTERLINE));
    }

    @Test
    public void testNoShape ()
    {
        assertFalse(SymbolsBuilder.isClearRest(new Evaluation[0], BOX, INTERLINE));
    }

    @Test
    public void testOtherShape ()
    {
        final Evaluation[] evals = evals(Shape.FLAG_1, 0.5, Shape.EIGHTH_REST, 0.03);
        assertFalse(SymbolsBuilder.isClearRest(evals, BOX, INTERLINE));
    }

    @Test
    public void testSize ()
    {
        final Evaluation[] evals = evals(Shape.EIGHTH_REST, 0.46, Shape.FLAG_1, 0.03);
        assertFalse(SymbolsBuilder.isClearRest(evals, new Rectangle(0, 0, 30, 40), INTERLINE));
        assertFalse(SymbolsBuilder.isClearRest(evals, new Rectangle(0, 0, 12, 20), INTERLINE));
    }

    @Test
    public void testTooWeak ()
    {
        final Evaluation[] evals = evals(Shape.EIGHTH_REST, 0.1, Shape.FLAG_1, 0.001);
        assertFalse(SymbolsBuilder.isClearRest(evals, BOX, INTERLINE));
    }
}
