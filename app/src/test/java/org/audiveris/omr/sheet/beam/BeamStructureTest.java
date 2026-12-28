//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                               B e a m S t r u c t u r e T e s t                                //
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
package org.audiveris.omr.sheet.beam;

import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.lag.BasicLag;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.Scale;
import org.audiveris.omr.sheet.beam.BeamsBuilder.ItemParameters;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import org.junit.Test;

import ij.process.ByteProcessor;

/**
 * Unit tests for {@link BeamStructure}, with interline 16 pixels and beam height 10 pixels.
 */
public class BeamStructureTest
{
    private static final int WIDTH = 134;

    private final ByteProcessor buffer = new ByteProcessor(WIDTH, 80);

    {
        buffer.setValue(255);
        buffer.fill();
    }

    /** Draw a beam portion, y being the top ordinate at x = 0 for a beam rising by 0.17. */
    private void draw (int x1,
                       int x2,
                       int y,
                       int height)
    {
        for (int x = x1; x <= x2; x++) {
            final int top = (int) Math.rint(y - (0.17 * x));

            for (int dy = 0; dy < height; dy++) {
                buffer.set(x, top + dy, 0);
            }
        }
    }

    private BeamStructure structure ()
    {
        final RunTable table = new RunTableFactory(Orientation.VERTICAL).createTable(buffer);
        final Scale scale = new Scale(
                new Scale.InterlineScale(15, 16, 17),
                null,
                new Scale.BeamScale(10, false),
                null,
                null);

        return new BeamStructure(
                new Glyph(0, 0, table),
                new BasicLag("test", Orientation.VERTICAL),
                new ItemParameters(scale, 10, false));
    }

    @Test
    public void testSingleBeam ()
    {
        draw(0, WIDTH - 1, 30, 10);

        final BeamStructure structure = structure();
        assertNotNull(structure.computeLines());
        assertEquals(1, structure.getLines().size());
    }

    @Test
    public void testHookStuckBelow ()
    {
        draw(0, WIDTH - 1, 30, 10);
        draw(75, 95, 40, 11);
        checkBeamAndHook(0, 1);
    }

    @Test
    public void testHookStuckAbove ()
    {
        draw(0, WIDTH - 1, 40, 10);
        draw(75, 95, 29, 11);
        checkBeamAndHook(1, 0);
    }

    @Test
    public void testTooThick ()
    {
        // No additional border must be invented, the item height will be rejected later
        draw(0, WIDTH - 1, 30, 25);

        final BeamStructure structure = structure();
        structure.computeLines();
        assertEquals(1, structure.getLines().size());
        assertEquals(25, structure.getLines().get(0).height, 1);
    }

    private void checkBeamAndHook (int beamIndex,
                                   int hookIndex)
    {
        final BeamStructure structure = structure();
        assertNotNull(structure.computeLines());
        assertEquals(2, structure.getLines().size());

        final BeamLine beam = structure.getLines().get(beamIndex);
        assertEquals(WIDTH, beam.median.getX2() - beam.median.getX1(), 3);
        assertEquals(10, beam.height, 1);

        final BeamLine hook = structure.getLines().get(hookIndex);
        assertEquals(75, hook.median.getX1(), 2);
        assertEquals(95, hook.median.getX2(), 2);
        assertEquals(10, hook.height, 1);
    }
}
