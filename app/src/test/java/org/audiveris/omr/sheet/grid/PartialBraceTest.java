//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  P a r t i a l B r a c e T e s t                               //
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
import org.audiveris.omr.sheet.Part;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.step.OmrStep;
import org.audiveris.omr.util.HorizontalSide;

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
 * Check that a piano part is still retrieved when one half of its brace has been erased, for example
 * by a punch hole.
 */
public class PartialBraceTest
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
    public void testPartialBraces ()
        throws Exception
    {
        final BufferedImage image = ImageIO.read(
                Book.class.getResource("/org/audiveris/omr/image/Dichterliebe01-1.png"));
        final List<SystemInfo> systems = retrieveSystems(image, "full");
        final List<Integer> expected = partSizes(systems);
        assertTrue("Piano part", expected.contains(2));

        assertEquals("No bottom", expected, partSizes(retrieveSystems(erase(image, systems, false), "noBottom")));
        assertEquals("No top", expected, partSizes(retrieveSystems(erase(image, systems, true), "noTop")));
    }

    /** Erase one half of each brace. */
    private BufferedImage erase (BufferedImage src,
                                 List<SystemInfo> systems,
                                 boolean top)
    {
        final BufferedImage dst = new BufferedImage(
                src.getWidth(),
                src.getHeight(),
                BufferedImage.TYPE_BYTE_GRAY);
        final Graphics2D g = dst.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.setColor(Color.WHITE);

        for (SystemInfo system : systems) {
            for (Part part : system.getParts()) {
                if (part.getStaves().size() == 2) {
                    final Staff s1 = part.getFirstStaff();
                    final Staff s2 = part.getLastStaff();
                    final int il = s1.getSpecificInterline();
                    final int left = Math.min(
                            s1.getAbscissa(HorizontalSide.LEFT),
                            s2.getAbscissa(HorizontalSide.LEFT));
                    final int y1 = s1.getFirstLine().yAt(left);
                    final int y2 = s2.getLastLine().yAt(left);
                    final int mid = (y1 + y2) / 2;
                    final int yMin = top ? (y1 - il) : mid;
                    final int yMax = top ? mid : (y2 + il);
                    g.fillRect(0, yMin, left - (il / 4), yMax - yMin);
                }
            }
        }

        g.dispose();

        return dst;
    }

    /** Report the number of staves in every part. */
    private List<Integer> partSizes (List<SystemInfo> systems)
    {
        final List<Integer> sizes = new ArrayList<>();
        systems.forEach(s -> s.getParts().forEach(p -> sizes.add(p.getStaves().size())));

        return sizes;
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
}
