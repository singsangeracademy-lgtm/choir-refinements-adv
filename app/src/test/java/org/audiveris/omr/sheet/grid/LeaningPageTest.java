//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  L e a n i n g P a g e T e s t                                 //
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

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Check that systems are correctly retrieved on a page which leans on its left side only, as when
 * an open book is scanned.
 */
public class LeaningPageTest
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
    public void testLeaningPage ()
        throws Exception
    {
        final BufferedImage flat = ImageIO.read(
                Book.class.getResource("/org/audiveris/omr/image/Dichterliebe01-1.png"));
        final List<int[]> expected = retrieveStaves(flat, "flat");
        final List<int[]> actual = retrieveStaves(lean(flat, 0.09), "leaning");

        assertEquals("Number of staves", expected.size(), actual.size());

        for (int i = 0; i < expected.size(); i++) {
            assertEquals("System of staff " + (i + 1), expected.get(i)[0], actual.get(i)[0]);
        }
    }

    /** Shift rows to the left, progressively from top to bottom, right side being kept. */
    private BufferedImage lean (BufferedImage src,
                                double leftLean)
    {
        final int w = src.getWidth();
        final int h = src.getHeight();
        final BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);

        for (int y = 0; y < h; y++) {
            // Left side is shifted from +max (top) to -max (bottom)
            final double shift = leftLean * ((h / 2.0) - y);

            for (int x = 0; x < w; x++) {
                // Inverse of: x = xSrc + shift * (1 - xSrc / w)
                final int xSrc = (int) Math.rint((x - shift) / (1 - (shift / w)));
                dst.setRGB(x, y, (xSrc >= 0) && (xSrc < w) ? src.getRGB(xSrc, y) : 0xFFFFFF);
            }
        }

        return dst;
    }

    /** Report system ID for every staff. */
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
                list.add(new int[] { system.getId() });
            }
        }

        return list;
    }
}
