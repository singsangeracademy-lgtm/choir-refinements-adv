//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                              S y l l a b l e S p l i t t e r T e s t                           //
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
package org.audiveris.omr.text;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

import java.util.List;

/**
 * Unit tests for {@link SyllableSplitter}, with characters 10 pixels wide and interline 9 pixels,
 * which is a typical ratio in choral scores.
 */
public class SyllableSplitterTest
{
    /** In pattern, a '|' stands for a gap of 7 pixels, others gaps being 2 pixels. */
    private String split (String pattern,
                          double... notes)
    {
        final String value = pattern.replace("|", "");
        final int[] lefts = new int[value.length()];
        final int[] rights = new int[value.length()];
        int x = 0;
        int i = 0;

        for (char c : pattern.toCharArray()) {
            if (c == '|') {
                x += 5;
            } else {
                lefts[i] = x;
                rights[i] = x + 9;
                x += 12;
                i++;
            }
        }

        final List<Integer> cuts = new SyllableSplitter(value, lefts, rights, notes, 9).getCuts();
        final StringBuilder sb = new StringBuilder(value);

        for (int c = cuts.size() - 1; c >= 0; c--) {
            sb.insert((int) cuts.get(c), ' ');
        }

        return sb.toString();
    }

    @Test
    public void testGluedWords ()
    {
        assertEquals("sun day", split("sun|day", 18, 60));
    }

    @Test
    public void testNoVisibleGap ()
    {
        assertEquals("on sun", split("onsun", 10, 42));
    }

    @Test
    public void testPunctuation ()
    {
        assertEquals("rise, my sun, so", split("rise,my|sun,so", 25, 70, 115, 160));
    }

    @Test
    public void testSingleNote ()
    {
        assertEquals("sunday", split("sun|day", 40));
    }

    @Test
    public void testMelisma ()
    {
        // One syllable sung on two notes
        assertEquals("light", split("light", 10, 50));
        assertEquals("rose.", split("rose.", 10, 50));
        assertEquals("sound", split("sound", 5, 55));
    }

    @Test
    public void testMoreNotesThanVowels ()
    {
        assertEquals("sun day", split("sun|day", 5, 30, 62));
    }
}
