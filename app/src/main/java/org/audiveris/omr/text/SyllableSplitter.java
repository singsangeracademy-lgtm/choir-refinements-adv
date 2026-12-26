//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                  S y l l a b l e S p l i t t e r                               //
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Class <code>SyllableSplitter</code> decides how to split a lyrics word when OCR has glued several
 * words or syllables together.
 * <p>
 * In printed lyrics, each syllable is located close to its note. Hence, if several notes are found
 * right above (or below) a single word, this word is likely to be made of several syllables.
 * The cuts are chosen, so that:
 * <ul>
 * <li>Each resulting syllable is close to a separate note,
 * <li>Each resulting syllable contains at least one vowel,
 * <li>Cuts are preferably located after a punctuation mark or on a wide gap between characters.
 * </ul>
 * This class does not depend on any language dictionary.
 *
 * @author Audiveris contributors
 */
public class SyllableSplitter
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final String VOWELS = "aeiouyàáâãäåæèéêëìíîïòóôõöøœùúûüýÿ";

    private static final String PUNCTUATION = ",;:.!?";

    /** Cost of a cut located just after a punctuation mark. */
    private static final double PUNCTUATION_CUT = -1.0;

    /** Cost of a cut with no visible gap. */
    private static final double BLIND_CUT = 2.2;

    /** Cost reduction, per mean char width in gap excess. */
    private static final double GAP_BONUS = 10.0;

    /** Minimum gap excess, as a ratio of mean char width, for a visible gap. */
    private static final double VISIBLE_GAP = 0.15;

    /** End of word whose vowel is generally silent, as in "love" or "times". */
    private static final Pattern SILENT_END = Pattern.compile(
            "[^" + VOWELS + "]*e[ds]?\\P{L}*",
            Pattern.CASE_INSENSITIVE);

    /** Cost of a note left without syllable. */
    private static final double ORPHAN_NOTE = 1.5;

    //~ Instance fields ----------------------------------------------------------------------------

    private final String value;

    private final int[] lefts;

    private final int[] rights;

    private final double[] notes;

    /** Unit used for distances. */
    private final double unit;

    private final double[] cutCosts;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a <code>SyllableSplitter</code> object.
     *
     * @param value  the word value
     * @param lefts  left abscissa of each character
     * @param rights right abscissa of each character
     * @param notes  abscissae of notes located within word abscissa range, from left to right
     * @param unit   reference distance (typically the staff interline)
     */
    public SyllableSplitter (String value,
                             int[] lefts,
                             int[] rights,
                             double[] notes,
                             double unit)
    {
        this.value = value;
        this.lefts = lefts;
        this.rights = rights;
        this.notes = notes;
        this.unit = unit;

        cutCosts = computeCutCosts();
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-----------------//
    // computeCutCosts //
    //-----------------//
    /** For each index i, compute the cost of a cut right before character i. */
    private double[] computeCutCosts ()
    {
        final int n = value.length();
        final double[] costs = new double[n];

        if (n < 2) {
            return costs;
        }

        final int[] gaps = new int[n - 1];
        double width = 0;

        for (int i = 0; i < n; i++) {
            width += (rights[i] - lefts[i] + 1);

            if (i > 0) {
                gaps[i - 1] = lefts[i] - rights[i - 1];
            }
        }

        width /= n;

        final int[] sorted = gaps.clone();
        Arrays.sort(sorted);
        final double medianGap = sorted[(sorted.length - 1) / 2];

        for (int i = 1; i < n; i++) {
            if (isPunctuation(value.charAt(i - 1)) && Character.isLetter(value.charAt(i))) {
                costs[i] = PUNCTUATION_CUT;
            } else {
                final double excess = Math.max(0, gaps[i - 1] - medianGap) / width;
                costs[i] = ((excess < VISIBLE_GAP) && !isBlindCutPossible(i))
                        ? Double.POSITIVE_INFINITY
                        : Math.max(PUNCTUATION_CUT, BLIND_CUT - (GAP_BONUS * excess));
            }
        }

        return costs;
    }

    //---------//
    // getCuts //
    //---------//
    /**
     * Report the best sequence of cuts.
     *
     * @return the index of first character for each syllable but the first one, perhaps empty
     */
    public List<Integer> getCuts ()
    {
        if ((notes.length < 2) || (value.length() < 3)) {
            return Collections.emptyList();
        }

        // best[i][j]: best cost with the chars before i dispatched, and notes before j used
        final int n = value.length();
        final int k = notes.length;
        final double[][] best = new double[n + 1][k + 1];
        final int[][] prevChar = new int[n + 1][k + 1];
        final int[][] prevNote = new int[n + 1][k + 1];

        for (double[] row : best) {
            Arrays.fill(row, Double.MAX_VALUE);
        }

        best[0][0] = 0;

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < k; j++) {
                if (best[i][j] == Double.MAX_VALUE) {
                    continue;
                }

                for (int i2 = i + 1; i2 <= n; i2++) {
                    if (!isValidPart(i, i2)) {
                        continue;
                    }

                    // Note j2 is assigned to this part, notes between j and j2 are orphans
                    for (int j2 = j; j2 < k; j2++) {
                        final double cost = best[i][j] + ((i > 0) ? cutCosts[i] : 0)
                                + (ORPHAN_NOTE * (j2 - j)) + distance(i, i2, notes[j2]);

                        if (cost < best[i2][j2 + 1]) {
                            best[i2][j2 + 1] = cost;
                            prevChar[i2][j2 + 1] = i;
                            prevNote[i2][j2 + 1] = j;
                        }
                    }
                }
            }
        }

        // Final orphans
        int bestJ = -1;
        double bestCost = Double.MAX_VALUE;

        for (int j = 1; j <= k; j++) {
            if (best[n][j] != Double.MAX_VALUE) {
                final double cost = best[n][j] + (ORPHAN_NOTE * (k - j));

                if (cost < bestCost) {
                    bestCost = cost;
                    bestJ = j;
                }
            }
        }

        final List<Integer> cuts = new ArrayList<>();

        if (bestJ != -1) {
            int i = n;
            int j = bestJ;

            while (i > 0) {
                final int pi = prevChar[i][j];
                j = prevNote[i][j];
                i = pi;

                if (i > 0) {
                    cuts.add(0, i);
                }
            }
        }

        return cuts;
    }

    //----------//
    // distance //
    //----------//
    /** Normalized distance from note to the center of the part. */
    private double distance (int start,
                             int stop,
                             double note)
    {
        final double center = (lefts[start] + rights[stop - 1]) / 2.0;

        return Math.abs(center - note) / unit;
    }

    //--------------------//
    // isBlindCutPossible //
    //--------------------//
    /** Check whether a cut before character i makes sense, although there is no visible gap. */
    private boolean isBlindCutPossible (int i)
    {
        return !(isVowel(value.charAt(i - 1)) && isVowel(value.charAt(i))) //
                && !SILENT_END.matcher(value.substring(i)).matches();
    }

    //-------------//
    // isValidPart //
    //-------------//
    private boolean isValidPart (int start,
                                 int stop)
    {
        // A part cannot start with a punctuation mark or an apostrophe
        if (!Character.isLetterOrDigit(value.charAt(start)) && (start > 0)) {
            return false;
        }

        for (int i = start; i < stop; i++) {
            if (isVowel(value.charAt(i))) {
                return true;
            }
        }

        return false;
    }

    //~ Static Methods -----------------------------------------------------------------------------

    private static boolean isPunctuation (char c)
    {
        return PUNCTUATION.indexOf(c) != -1;
    }

    private static boolean isVowel (char c)
    {
        return VOWELS.indexOf(Character.toLowerCase(c)) != -1;
    }
}
