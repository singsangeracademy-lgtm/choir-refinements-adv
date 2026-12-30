//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                S t u c k B a r l i n e T e s t                                 //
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
package org.audiveris.omr.sheet.grid;

import org.audiveris.omr.CLI;
import org.audiveris.omr.Main;
import org.audiveris.omr.sheet.Book;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.step.OmrStep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Check that a barline is kept when a symbol is stuck to it in just one staff of the system.
 */
public class StuckBarlineTest
{
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void setCli ()
        throws Exception
    {
        final Field field = Main.class.getDeclaredField("cli");
        field.setAccessible(true);

        if (field.get(null) == null) {
            field.set(null, new CLI("AudiverisTest"));
        }
    }

    @Test
    public void testStuckSymbol ()
        throws Exception
    {
        final BufferedImage image = ImageIO.read(
                Book.class.getResource("/org/audiveris/omr/image/Dichterliebe01-1.png"));
        final List<SystemInfo> systems = retrieveSystems(image, "standard");
        final List<Integer> expected = barlineCounts(systems);

        // Draw a symbol stuck to the first inner barline, in the staff at the middle
        final SystemInfo system = systems.get(0);
        final Staff staff = system.getStaves().get(1);
        final int x = staff.getBarlines().get(1).getCenter().x;
        final int top = staff.getFirstLine().yAt(x);
        final int interline = staff.getSpecificInterline();
        final BufferedImage stuck = new BufferedImage(
                image.getWidth(),
                image.getHeight(),
                BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D g = stuck.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.setColor(Color.BLACK);
        // A diamond, so that there is no clear limit between barline and symbol
        final int mid = top + (2 * interline);
        final int dx = (3 * interline) / 4;
        final int dy = (7 * interline) / 4;
        g.fillPolygon(
                new int[] { x - dx, x, x + dx, x },
                new int[] { mid, mid - dy, mid, mid + dy },
                4);
        g.dispose();

        assertEquals(expected, barlineCounts(retrieveSystems(stuck, "stuck")));
    }

    private List<SystemInfo> retrieveSystems (BufferedImage image,
                                              String name)
        throws Exception
    {
        final File file = folder.newFile(name + ".png");
        ImageIO.write(image, "png", file);

        final Book book = new Book(file.toPath());
        book.createStubs();
        assertTrue(book.reachBookStep(OmrStep.GRID, false, book.getStubs(), false));

        return book.getStub(1).getSheet().getSystems();
    }

    private List<Integer> barlineCounts (List<SystemInfo> systems)
    {
        final List<Integer> counts = new ArrayList<>();
        systems.forEach(
                system -> system.getStaves().forEach(
                        staff -> counts.add(staff.getBarlines().size())));

        return counts;
    }
}
