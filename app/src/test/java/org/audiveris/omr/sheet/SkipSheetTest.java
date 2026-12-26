//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    S k i p S h e e t T e s t                                   //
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
package org.audiveris.omr.sheet;

import org.audiveris.omr.CLI;
import org.audiveris.omr.Main;
import org.audiveris.omr.step.OmrStep;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;

/**
 * Check that sheets without music do not prevent the processing of the other sheets of a book.
 */
public class SkipSheetTest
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
    public void testBlankPageThenMusic ()
        throws Exception
    {
        final Book book = createBook(true);

        assertTrue(book.reachBookStep(OmrStep.SCALE, false, book.getStubs(), false));
        assertFalse(book.getStub(1).isValid());
        assertTrue(book.getStub(2).isValid());

        // The skipped sheet must not be processed again
        assertTrue(book.reachBookStep(OmrStep.SCALE, false, book.getStubs(), false));
        assertEquals(1, book.getValidStubs().size());
    }

    @Test
    public void testNoMusicAtAll ()
        throws Exception
    {
        final Book book = createBook(false);

        assertFalse(book.reachBookStep(OmrStep.SCALE, false, book.getStubs(), false));
    }

    /** Build a book with a blank page, perhaps followed by a page of music. */
    private Book createBook (boolean withMusic)
        throws Exception
    {
        final File file = folder.newFile("book.pdf");

        try (InputStream is = Book.class.getResourceAsStream(
                "/org/audiveris/omr/image/Dichterliebe01.pdf");
                PDDocument music = Loader.loadPDF(is.readAllBytes());
                PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(music.getPage(0).getMediaBox()));

            if (withMusic) {
                doc.importPage(music.getPage(0));
            }

            doc.save(file);
        }

        final Book book = new Book(file.toPath());
        book.createStubs();

        return book;
    }
}
