//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  O t t a v a C l e f T e s t                                   //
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

import org.audiveris.omr.CLI;
import org.audiveris.omr.Main;
import org.audiveris.omr.glyph.Glyph;
import org.audiveris.omr.glyph.Shape;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.Book;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.sheet.SystemInfo;
import org.audiveris.omr.sig.inter.ClefInter;
import org.audiveris.omr.step.OmrStep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import ij.process.ByteProcessor;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Check that a small "8" digit located below a treble clef is taken into account.
 */
public class OttavaClefTest
{
    private static final String[] EIGHT = {
            "..####..", ".##..##.", "##....##", "##....##", ".##..##.", "..####..",
            ".##..##.", "##....##", "##....##", "##....##", ".##..##.", "..####.." };

    private static final String[] SIX = {
            "..####..", ".##..##.", "##......", "##......", "##.###..", "###..##.",
            "##....##", "##....##", "##....##", "##....##", ".##..##.", "..####.." };

    /** Thin strokes are broken at the top and at the bottom left. */
    private static final String[] BROKEN_EIGHT = {
            "....##..##....", "..##......##..", ".##........##.", ".##........##.",
            ".##........##.", ".###.......##.", "..####....##..", "...########...",
            "...########...", "..##...#####..", ".##......####.", "##........####",
            "##.........###", "##.........###", "##.........##.", ".##........##.",
            "..........##..", "....######...." };

    /** Two bays, but no hole. */
    private static final String[] THREE = {
            "...######.....", "..##....##....", ".##......##...", ".........##...",
            ".........##...", "........##....", ".....####.....", ".....#####....",
            ".........##...", "..........##..", "..........##..", "..........##..",
            ".##.......##..", "..##.....##...", "...#######...." };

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
    public void testHoles ()
    {
        assertTrue(OttavaDigit.hasTwoStackedHoles(glyph(EIGHT)));
        assertTrue(OttavaDigit.hasTwoStackedHoles(glyph(BROKEN_EIGHT)));
        assertFalse(OttavaDigit.hasTwoStackedHoles(glyph(SIX)));
        assertFalse(OttavaDigit.hasTwoStackedHoles(glyph(THREE)));
    }

    private Glyph glyph (String[] rows)
    {
        final ByteProcessor buffer = new ByteProcessor(rows[0].length(), rows.length);

        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                buffer.set(x, y, (rows[y].charAt(x) == '#') ? 0 : 255);
            }
        }

        return new Glyph(0, 0, new RunTableFactory(Orientation.VERTICAL).createTable(buffer));
    }

    @Test
    public void testOttavaBassa ()
        throws Exception
    {
        final BufferedImage image = ImageIO.read(
                Book.class.getResource("/org/audiveris/omr/image/Dichterliebe01-1.png"));
        final List<ClefInter> clefs = retrieveClefs(image, "standard");
        final List<Shape> expected = shapes(clefs);
        assertEquals(Shape.G_CLEF, expected.get(0));

        final Rectangle box = clefs.get(0).getGlyph().getBounds();
        final int interline = clefs.get(0).getStaff().getSpecificInterline();

        // Another digit must have no impact
        assertEquals(expected, shapes(retrieveClefs(draw(image, SIX, box, interline), "six")));

        // Only the modified clef must change
        expected.set(0, Shape.G_CLEF_8VB);
        assertEquals(expected, shapes(retrieveClefs(draw(image, EIGHT, box, interline), "eight")));
    }

    /** Draw the digit below the clef, with digit height equal to interline. */
    private BufferedImage draw (BufferedImage src,
                                String[] digit,
                                Rectangle clefBox,
                                int interline)
    {
        final BufferedImage dst = new BufferedImage(
                src.getWidth(),
                src.getHeight(),
                BufferedImage.TYPE_BYTE_GRAY);
        dst.createGraphics().drawImage(src, 0, 0, null);

        final int height = interline;
        final int width = (interline * digit[0].length()) / digit.length;
        final int left = (int) Math.rint(clefBox.getCenterX() - (width / 2.0));
        final int top = clefBox.y + clefBox.height + 3;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                final String row = digit[(y * digit.length) / height];

                if (row.charAt((x * row.length()) / width) == '#') {
                    dst.setRGB(left + x, top + y, 0);
                }
            }
        }

        return dst;
    }

    private List<ClefInter> retrieveClefs (BufferedImage image,
                                           String name)
        throws Exception
    {
        final File file = folder.newFile(name + ".png");
        ImageIO.write(image, "png", file);

        final Book book = new Book(file.toPath());
        book.createStubs();
        assertTrue(book.reachBookStep(OmrStep.HEADERS, false, book.getStubs(), false));

        final List<ClefInter> clefs = new ArrayList<>();

        for (SystemInfo system : book.getStub(1).getSheet().getSystems()) {
            for (Staff staff : system.getStaves()) {
                clefs.add(staff.getHeader().clef);
            }
        }

        return clefs;
    }

    private List<Shape> shapes (List<ClefInter> clefs)
    {
        final List<Shape> shapes = new ArrayList<>();
        clefs.forEach(clef -> shapes.add(clef.getShape()));

        return shapes;
    }
}
