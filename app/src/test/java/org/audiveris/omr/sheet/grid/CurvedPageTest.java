//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  C u r v e d P a g e T e s t                                   //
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
import org.audiveris.omr.util.HorizontalSide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Check that staves are fully retrieved on a curved page, where the slope of staff lines varies
 * between the top and the bottom of the page.
 */
public class CurvedPageTest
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
    public void testCurvedPage ()
        throws Exception
    {
        final BufferedImage flat = ImageIO.read(
                Book.class.getResource("/org/audiveris/omr/image/Dichterliebe01-1.png"));
        final List<int[]> expected = retrieveStaves(flat, "flat");
        final List<int[]> actual = retrieveStaves(curve(flat, 0.055), "curved");

        assertEquals("Number of staves", expected.size(), actual.size());

        for (int i = 0; i < expected.size(); i++) {
            assertEquals("System of staff " + (i + 1), expected.get(i)[0], actual.get(i)[0]);
            assertEquals("Left of staff " + (i + 1), expected.get(i)[1], actual.get(i)[1], 10);
        }
    }

    /** Shift columns down, with a slope that decreases from top to middle of the image. */
    private BufferedImage curve (BufferedImage src,
                                 double topSlope)
    {
        final int w = src.getWidth();
        final int h = src.getHeight();
        final int mid = h / 2; // No shift below this ordinate
        final BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);

        for (int x = 0; x < w; x++) {
            final double shift = topSlope * x;

            for (int y = 0; y < h; y++) {
                // Inverse of: y = ySrc + shift * (1 - ySrc / mid)
                final int ySrc = (y >= mid) ? y
                        : (int) Math.rint((y - shift) / (1 - (shift / mid)));
                dst.setRGB(x, y, (ySrc >= 0) && (ySrc < h) ? src.getRGB(x, ySrc) : 0xFFFFFF);
            }
        }

        return dst;
    }

    /** Report system ID and left abscissa for every staff. */
    private List<int[]> retrieveStaves (BufferedImage image,
                                        String name)
        throws Exception
    {
        final File file = folder.newFile(name + ".png");
        ImageIO.write(image, "png", file);

        final Book book = new Book(file.toPath());
        book.createStubs();
        assertTrue(book.reachBookStep(OmrStep.GRID, false, book.getStubs(), false));

        final List<int[]> list = new ArrayList<>();

        for (SystemInfo system : book.getStub(1).getSheet().getSystems()) {
            for (Staff staff : system.getStaves()) {
                list.add(new int[] { system.getId(), staff.getAbscissa(HorizontalSide.LEFT) });
            }
        }

        return list;
    }
}
